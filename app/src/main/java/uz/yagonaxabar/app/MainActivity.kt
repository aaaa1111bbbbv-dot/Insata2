package uz.yagonaxabar.app

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class AccountProfile(
    val id: String,
    val title: String,
    val platform: String,
    val url: String,
    val desktopMode: Boolean = false
)

data class IncomingMessage(
    val id: String,
    val packageName: String,
    val appLabel: String,
    val sender: String,
    val text: String,
    val timestamp: Long,
    val replyAction: ReplyAction? = null
)

data class ReplyAction(
    val pendingIntent: PendingIntent,
    val remoteInput: RemoteInput
)

class UnifiedNotificationListener : NotificationListenerService() {
    companion object {
        private val SUPPORTED_PACKAGES = mapOf(
            "org.telegram.messenger" to "Telegram",
            "org.telegram.messenger.web" to "Telegram",
            "org.thunderdog.challegram" to "Telegram X",
            "com.instagram.android" to "Instagram",
            "com.whatsapp" to "WhatsApp",
            "com.whatsapp.w4b" to "WhatsApp Business",
            "com.facebook.orca" to "Messenger",
            "com.zhiliaoapp.musically" to "TikTok",
            "com.ss.android.ugc.trill" to "TikTok"
        )

        private val _messages = MutableStateFlow<List<IncomingMessage>>(emptyList())
        val messages: StateFlow<List<IncomingMessage>> = _messages.asStateFlow()

        fun loadSaved(context: Context) {
            if (_messages.value.isNotEmpty()) return
            val raw = context.getSharedPreferences("yagona_inbox", Context.MODE_PRIVATE)
                .getString("msgs_json", null) ?: return
            try {
                val arr = JSONArray(raw)
                _messages.value = (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    IncomingMessage(
                        id = o.getString("id"),
                        packageName = o.getString("packageName"),
                        appLabel = o.getString("appLabel"),
                        sender = o.getString("sender"),
                        text = o.getString("text"),
                        timestamp = o.getLong("timestamp"),
                        replyAction = null
                    )
                }
            } catch (_: Exception) {}
        }

        private fun persist(context: Context, list: List<IncomingMessage>) {
            val arr = JSONArray()
            list.take(100).forEach { m ->
                arr.put(JSONObject().apply {
                    put("id", m.id)
                    put("packageName", m.packageName)
                    put("appLabel", m.appLabel)
                    put("sender", m.sender)
                    put("text", m.text)
                    put("timestamp", m.timestamp)
                })
            }
            context.getSharedPreferences("yagona_inbox", Context.MODE_PRIVATE).edit()
                .putString("msgs_json", arr.toString())
                .apply()
        }

        fun clearAll(context: Context) {
            _messages.value = emptyList()
            context.getSharedPreferences("yagona_inbox", Context.MODE_PRIVATE).edit()
                .remove("msgs_json")
                .apply()
        }

        fun sendQuickReply(context: Context, message: IncomingMessage, replyText: String): Boolean {
            val action = message.replyAction ?: return false
            return try {
                val intent = Intent()
                val bundle = Bundle()
                bundle.putCharSequence(action.remoteInput.resultKey, replyText)
                RemoteInput.addResultsToIntent(arrayOf(action.remoteInput), intent, bundle)
                action.pendingIntent.send(context, 0, intent)
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        loadSaved(applicationContext)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val pkg = sbn.packageName ?: return
        val appLabel = SUPPORTED_PACKAGES[pkg] ?: return
        val notification = sbn.notification ?: return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (title.isEmpty() || text.isEmpty()) return

        val item = IncomingMessage(
            id = "${sbn.key}_${sbn.postTime}",
            packageName = pkg,
            appLabel = appLabel,
            sender = title,
            text = text,
            timestamp = sbn.postTime,
            replyAction = extractReplyAction(notification)
        )
        _messages.update { current ->
            val updated = (listOf(item) + current).distinctBy { it.id }.take(100)
            persist(applicationContext, updated)
            updated
        }
    }

    private fun extractReplyAction(notification: Notification): ReplyAction? {
        val actions = notification.actions ?: return null
        for (action in actions) {
            val remoteInputs = action.remoteInputs ?: continue
            for (ri in remoteInputs) {
                if (ri.allowFreeFormInput) return ReplyAction(action.actionIntent, ri)
            }
        }
        return null
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun configureWebView(webView: WebView, desktopMode: Boolean, url: String) {
    CookieManager.getInstance().setAcceptCookie(true)
    CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
    webView.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        databaseEnabled = true
        javaScriptCanOpenWindowsAutomatically = true
        cacheMode = WebSettings.LOAD_DEFAULT
        useWideViewPort = true
        loadWithOverviewMode = true
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        userAgentString = if (desktopMode) {
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        } else {
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        }
    }
    webView.webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            val target = request?.url?.toString() ?: return false
            return !(target.startsWith("http://") || target.startsWith("https://"))
        }

        override fun onPageFinished(view: WebView?, loadedUrl: String?) {
            super.onPageFinished(view, loadedUrl)
            CookieManager.getInstance().flush()
        }
    }
    webView.webChromeClient = WebChromeClient()
    webView.loadUrl(url)
}

class AccountBrowserActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val profileId = (intent.getStringExtra("profileId") ?: "default")
            .replace(Regex("[^A-Za-z0-9_]"), "_")
        val title = intent.getStringExtra("title") ?: "Akkaunt"
        val platform = intent.getStringExtra("platform") ?: ""
        val url = intent.getStringExtra("url") ?: "https://www.instagram.com/accounts/login/"
        val desktopMode = intent.getBooleanExtra("desktopMode", false)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WebView.setDataDirectorySuffix("p_$profileId")
        }

        var webView: WebView? = null
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView?.canGoBack() == true) {
                    webView?.goBack()
                } else {
                    CookieManager.getInstance().flush()
                    finish()
                }
            }
        })

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = {
                                Text(
                                    text = if (platform.isNotEmpty()) "$title • $platform" else title,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            navigationIcon = {
                                IconButton(onClick = {
                                    CookieManager.getInstance().flush()
                                    finish()
                                }) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Orqaga")
                                }
                            },
                            actions = {
                                IconButton(onClick = { webView?.reload() }) {
                                    Icon(Icons.Default.Refresh, contentDescription = "Yangilash")
                                }
                            }
                        )
                    }
                ) { innerPadding ->
                    Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                    configureWebView(this, desktopMode, url)
                                    webView = this
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onPause() { CookieManager.getInstance().flush(); super.onPause() }
    override fun onStop() { CookieManager.getInstance().flush(); super.onStop() }
    override fun onDestroy() {
        CookieManager.getInstance().flush()
        super.onDestroy()
        Handler(Looper.getMainLooper()).postDelayed({ Process.killProcess(Process.myPid()) }, 300)
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("yagona_crash", Context.MODE_PRIVATE)
        val lastCrash = prefs.getString("err", null)
        if (!lastCrash.isNullOrEmpty()) {
            prefs.edit().remove("err").apply()
            val tv = android.widget.TextView(this).apply {
                text = "OLDINGI XATO:\n\n$lastCrash"
                setTextColor(android.graphics.Color.WHITE)
                setBackgroundColor(android.graphics.Color.parseColor("#7F1D1D"))
                setPadding(36, 72, 36, 36)
                textSize = 13f
            }
            setContentView(android.widget.ScrollView(this).apply { addView(tv) })
            return
        }

        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            prefs.edit().putString("err", throwable.stackTraceToString()).commit()
            defaultHandler?.uncaughtException(thread, throwable)
        }

        try {
            setContent {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    YagonaXabarApp()
                }
            }
        } catch (e: Throwable) {
            val tv = android.widget.TextView(this).apply {
                text = "XATO:\n\n${e.stackTraceToString()}"
                setTextColor(android.graphics.Color.WHITE)
                setBackgroundColor(android.graphics.Color.parseColor("#7F1D1D"))
                setPadding(36, 72, 36, 36)
                textSize = 13f
            }
            setContentView(android.widget.ScrollView(this).apply { addView(tv) })
        }
    }

    override fun onPause() {
        CookieManager.getInstance().flush()
        super.onPause()
    }
}

@Composable
fun YagonaXabarApp() {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var profiles by remember { mutableStateOf(loadProfiles(context)) }
    var editingProfile by remember { mutableStateOf<AccountProfile?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    Scaffold(
        floatingActionButton = {
            if (selectedTab == 1) {
                FloatingActionButton(onClick = { showAddDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = "Yangi akkaunt")
                }
            }
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.ViewModule, contentDescription = null) },
                    label = { Text("Jonli") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.GridView, contentDescription = null) },
                    label = { Text("Akkauntlar (${profiles.size})") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Inbox, contentDescription = null) },
                    label = { Text("Xabarlar") }
                )
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (selectedTab) {
                0 -> LiveGridScreen()
                1 -> AccountsGridScreen(
                    profiles = profiles,
                    onOpenProfile = { profile -> launchProfile(context, profile) },
                    onEditProfile = { profile -> editingProfile = profile },
                    onDeleteProfile = { id ->
                        profiles = profiles.filterNot { it.id == id }
                        saveProfiles(context, profiles)
                    }
                )
                2 -> UnifiedInboxScreen()
            }
        }
    }

    if (showAddDialog) {
        ProfileEditorDialog(
            initial = AccountProfile(
                id = UUID.randomUUID().toString().replace("-", "").take(12),
                title = "Akkaunt #${profiles.size + 1}",
                platform = "Instagram",
                url = "https://www.instagram.com/accounts/login/",
                desktopMode = false
            ),
            isNew = true,
            onDismiss = { showAddDialog = false },
            onSave = { newProfile ->
                profiles = profiles + newProfile
                saveProfiles(context, profiles)
                showAddDialog = false
            }
        )
    }

    editingProfile?.let { profile ->
        ProfileEditorDialog(
            initial = profile,
            isNew = false,
            onDismiss = { editingProfile = null },
            onSave = { updated ->
                profiles = profiles.map { if (it.id == updated.id) updated else it }
                saveProfiles(context, profiles)
                editingProfile = null
            }
        )
    }
}

@Composable
private fun LiveGridScreen() {
    var livePanels by remember {
        mutableStateOf(
            listOf(
                AccountProfile("live_ig", "Instagram", "Instagram", "https://www.instagram.com/accounts/login/", false),
                AccountProfile("live_tg", "Telegram", "Telegram", "https://web.telegram.org/k/", false),
                AccountProfile("live_wa", "WhatsApp", "WhatsApp", "https://web.whatsapp.com/", true),
                AccountProfile("live_tt", "TikTok", "TikTok", "https://www.tiktok.com/", false)
            )
        )
    }
    var expandedId by remember { mutableStateOf<String?>(null) }
    val expanded = livePanels.find { it.id == expandedId }

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFF0F1115))) {
        if (expanded != null) {
            LiveWebCard(
                profile = expanded,
                isExpanded = true,
                onToggleExpand = { expandedId = null },
                modifier = Modifier.fillMaxSize().padding(6.dp)
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(livePanels, key = { it.id }) { panel ->
                    LiveWebCard(
                        profile = panel,
                        isExpanded = false,
                        onToggleExpand = { expandedId = panel.id },
                        modifier = Modifier.fillMaxWidth().height(320.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveWebCard(
    profile: AccountProfile,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF1A1D24))
            .border(1.dp, Color(0xFF2D3342), RoundedCornerShape(12.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF222631))
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(profile.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row {
                IconButton(onClick = { webViewRef?.reload() }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Refresh, contentDescription = "Yangilash", tint = Color.LightGray, modifier = Modifier.size(15.dp))
                }
                IconButton(onClick = onToggleExpand, modifier = Modifier.size(28.dp)) {
                    Icon(
                        if (isExpanded) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        contentDescription = "Kattalashtirish",
                        tint = Color.LightGray,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }

        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    configureWebView(this, profile.desktopMode, profile.url)
                    webViewRef = this
                }
            }
        )
    }
}

@Composable
private fun AccountsGridScreen(
    profiles: List<AccountProfile>,
    onOpenProfile: (AccountProfile) -> Unit,
    onEditProfile: (AccountProfile) -> Unit,
    onDeleteProfile: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().background(Color(0xFF0F1115)).padding(12.dp)) {
        Text("Cheksiz Akkauntlar (${profiles.size} ta)", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("Har bir akkaunt alohida papkada saqlanadi — bir-biriga aralashmaydi.", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 72.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(profiles, key = { it.id }) { profile ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1D24)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(profile.platform, color = Color(0xFF60A5FA), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                            Row {
                                IconButton(onClick = { onEditProfile(profile) }, modifier = Modifier.size(26.dp)) {
                                    Icon(Icons.Default.Edit, contentDescription = "Tahrirlash", tint = Color.LightGray, modifier = Modifier.size(15.dp))
                                }
                                IconButton(onClick = { onDeleteProfile(profile.id) }, modifier = Modifier.size(26.dp)) {
                                    Icon(Icons.Default.Delete, contentDescription = "O'chirish", tint = Color(0xFFF87171), modifier = Modifier.size(15.dp))
                                }
                            }
                        }
                        Text(profile.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, modifier = Modifier.padding(vertical = 4.dp))
                        Button(onClick = { onOpenProfile(profile) }, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 8.dp)) {
                            Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Ochish", fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileEditorDialog(initial: AccountProfile, isNew: Boolean, onDismiss: () -> Unit, onSave: (AccountProfile) -> Unit) {
    var title by remember { mutableStateOf(initial.title) }
    var platform by remember { mutableStateOf(initial.platform) }
    var url by remember { mutableStateOf(initial.url) }
    var desktopMode by remember { mutableStateOf(initial.desktopMode) }
    val presets = listOf(
        Triple("Instagram", "https://www.instagram.com/accounts/login/", false),
        Triple("Telegram", "https://web.telegram.org/k/", false),
        Triple("WhatsApp", "https://web.whatsapp.com/", true),
        Triple("TikTok", "https://www.tiktok.com/", false)
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Yangi akkaunt qo'shish" else "Akkauntni tahrirlash") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.take(2).forEach { (pName, pUrl, pDesk) ->
                        FilterChip(selected = platform == pName, onClick = { platform = pName; url = pUrl; desktopMode = pDesk }, label = { Text(pName, fontSize = 12.sp) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.drop(2).forEach { (pName, pUrl, pDesk) ->
                        FilterChip(selected = platform == pName, onClick = { platform = pName; url = pUrl; desktopMode = pDesk }, label = { Text(pName, fontSize = 12.sp) })
                    }
                }
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Akkaunt nomi") }, singleLine = true)
                OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("Sayt manzili (URL)") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(onClick = { if (title.isNotBlank() && url.startsWith("http")) onSave(initial.copy(title = title.trim(), platform = platform, url = url.trim(), desktopMode = desktopMode)) }) { Text("Saqlash") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Bekor qilish") } }
    )
}

@Composable
fun UnifiedInboxScreen() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { UnifiedNotificationListener.loadSaved(context) }
    val messages by UnifiedNotificationListener.messages.collectAsState()
    var selectedFilter by remember { mutableStateOf("Barchasi") }
    var replyTarget by remember { mutableStateOf<IncomingMessage?>(null) }
    val hasPermission = remember(messages) { isNotificationServiceEnabled(context) }
    val filters = listOf("Barchasi", "Telegram", "Instagram", "WhatsApp", "Messenger", "TikTok")
    val filtered = if (selectedFilter == "Barchasi") messages else messages.filter { it.appLabel.contains(selectedFilter, ignoreCase = true) }

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFF0F1115)).padding(12.dp)) {
        if (!hasPermission) {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF2B2218)), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = Color(0xFFFFB74D))
                        Spacer(Modifier.width(8.dp))
                        Text("Bildirishnomalarga ruxsat kerak", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Telefondagi Telegram, Instagram va boshqa ilovalardan kelgan xabarlarni bitta lentada ko'rish uchun ruxsat bering.", color = Color.LightGray, fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) { Text("Ruxsat berish") }
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Kelgan xabarlar (${filtered.size})", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            if (messages.isNotEmpty()) {
                IconButton(onClick = { UnifiedNotificationListener.clearAll(context) }) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = "Tozalash", tint = Color.LightGray)
                }
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            items(filters) { filter -> FilterChip(selected = selectedFilter == filter, onClick = { selectedFilter = filter }, label = { Text(filter) }) }
        }
        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Hozircha yangi xabarlar yo'q.\nKelgan xabarlar shu yerda ko'rinadi.", color = Color.Gray, fontSize = 14.sp)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
                items(filtered, key = { it.id }) { msg ->
                    val timeText = remember(msg.timestamp) { SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(msg.timestamp)) }
                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1D24)), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                AssistChip(onClick = {}, label = { Text(msg.appLabel, fontSize = 11.sp) })
                                Text(timeText, color = Color.Gray, fontSize = 12.sp)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(msg.sender, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                            Spacer(Modifier.height(2.dp))
                            Text(msg.text, color = Color(0xFFD0D5DD), fontSize = 14.sp)
                            if (msg.replyAction != null) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    TextButton(onClick = { replyTarget = msg }) {
                                        Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Javob yozish")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    replyTarget?.let { target ->
        var replyText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { replyTarget = null },
            title = { Text("${target.sender} (${target.appLabel})") },
            text = { OutlinedTextField(value = replyText, onValueChange = { replyText = it }, label = { Text("Javob matni") }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(onClick = { if (replyText.isNotBlank()) { UnifiedNotificationListener.sendQuickReply(context, target, replyText.trim()); replyTarget = null } }) { Text("Yuborish") }
            },
            dismissButton = { TextButton(onClick = { replyTarget = null }) { Text("Bekor qilish") } }
        )
    }
}

private fun isNotificationServiceEnabled(context: Context): Boolean {
    val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
    return flat.split(":").any { ComponentName.unflattenFromString(it)?.packageName == context.packageName }
}

private fun launchProfile(context: Context, profile: AccountProfile) {
    context.startActivity(Intent(context, AccountBrowserActivity::class.java).apply {
        putExtra("profileId", profile.id)
        putExtra("title", profile.title)
        putExtra("platform", profile.platform)
        putExtra("url", profile.url)
        putExtra("desktopMode", profile.desktopMode)
    })
}

private fun loadProfiles(context: Context): List<AccountProfile> {
    val prefs = context.getSharedPreferences("yagona_profiles", Context.MODE_PRIVATE)
    val raw = prefs.getString("profiles_json", null)
    if (raw.isNullOrBlank()) {
        val defaults = (1..4).map { i ->
            val p = if (i <= 2) "Instagram" else "Telegram"
            val u = if (i <= 2) "https://www.instagram.com/accounts/login/" else "https://web.telegram.org/k/"
            AccountProfile("acc_$i", "$p #$i", p, u, false)
        }
        saveProfiles(context, defaults)
        return defaults
    }
    val arr = JSONArray(raw)
    return (0 until arr.length()).map { idx ->
        val obj = arr.getJSONObject(idx)
        AccountProfile(obj.getString("id"), obj.getString("title"), obj.getString("platform"), obj.getString("url"), obj.optBoolean("desktopMode", false))
    }
}

private fun saveProfiles(context: Context, profiles: List<AccountProfile>) {
    val arr = JSONArray()
    profiles.forEach { p ->
        arr.put(JSONObject().apply {
            put("id", p.id); put("title", p.title); put("platform", p.platform); put("url", p.url); put("desktopMode", p.desktopMode)
        })
    }
    context.getSharedPreferences("yagona_profiles", Context.MODE_PRIVATE).edit().putString("profiles_json", arr.toString()).apply()
}
