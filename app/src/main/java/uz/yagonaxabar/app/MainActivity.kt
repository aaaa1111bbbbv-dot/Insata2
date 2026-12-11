package uz.yagonaxabar.app

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import org.json.JSONArray
import org.json.JSONObject
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AccountProfile(
    val id: String,
    val name: String,
    val platform: String,
    val url: String
)

data class LivePanel(
    val id: Int,
    val title: String,
    val url: String,
    val useDesktopUa: Boolean = false
)

data class InboxMessage(
    val id: String,
    val appName: String,
    val sender: String,
    val text: String,
    val time: String
)

object AppStorage {
    private const val PREFS = "yagona_xabar_prefs"
    private const val KEY_ACCOUNTS = "accounts_json"
    private const val KEY_PANELS = "live_panels_json"
    private const val KEY_MESSAGES = "inbox_messages_json"

    fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun defaultUrlFor(platform: String): String = when (platform) {
        "Instagram" -> "https://www.instagram.com/"
        "Telegram" -> "https://web.telegram.org/k/"
        "WhatsApp" -> "https://web.whatsapp.com/"
        "TikTok" -> "https://m.tiktok.com/"
        else -> "https://www.instagram.com/"
    }

    fun accountUrlFor(platform: String): String = when (platform) {
        "Instagram" -> "https://www.instagram.com/accounts/login/"
        "Telegram" -> "https://web.telegram.org/k/"
        "WhatsApp" -> "https://web.whatsapp.com/"
        "TikTok" -> "https://m.tiktok.com/"
        else -> "https://www.instagram.com/accounts/login/"
    }

    fun defaultPanels(): List<LivePanel> = listOf(
        LivePanel(1, "Instagram", "https://www.instagram.com/", false),
        LivePanel(2, "Telegram", "https://web.telegram.org/k/", false),
        LivePanel(3, "WhatsApp", "https://web.whatsapp.com/", true),
        LivePanel(4, "TikTok", "https://m.tiktok.com/", false)
    )

    fun loadAccounts(context: Context): List<AccountProfile> {
        val raw = prefs(context).getString(KEY_ACCOUNTS, null)
        if (raw.isNullOrBlank()) {
            val defaults = listOf(
                AccountProfile("1", "Instagram #1", "Instagram", accountUrlFor("Instagram")),
                AccountProfile("2", "Instagram #2", "Instagram", accountUrlFor("Instagram")),
                AccountProfile("3", "Telegram #1", "Telegram", accountUrlFor("Telegram")),
                AccountProfile("4", "WhatsApp #1", "WhatsApp", accountUrlFor("WhatsApp"))
            )
            saveAccounts(context, defaults)
            return defaults
        }
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                AccountProfile(
                    id = o.optString("id", "${i + 1}"),
                    name = o.optString("name", "Akkaunt #${i + 1}"),
                    platform = o.optString("platform", "Instagram"),
                    url = o.optString("url", accountUrlFor("Instagram"))
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveAccounts(context: Context, list: List<AccountProfile>) {
        val arr = JSONArray()
        list.forEach { a ->
            arr.put(JSONObject().apply {
                put("id", a.id)
                put("name", a.name)
                put("platform", a.platform)
                put("url", a.url)
            })
        }
        prefs(context).edit().putString(KEY_ACCOUNTS, arr.toString()).apply()
    }

    fun loadPanels(context: Context): List<LivePanel> {
        val raw = prefs(context).getString(KEY_PANELS, null)
        if (raw.isNullOrBlank()) {
            val defaults = defaultPanels()
            savePanels(context, defaults)
            return defaults
        }
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                LivePanel(
                    id = o.optInt("id", i + 1),
                    title = o.optString("title", "Oyna #${i + 1}"),
                    url = o.optString("url", "https://www.instagram.com/"),
                    useDesktopUa = o.optBoolean("useDesktopUa", false)
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun savePanels(context: Context, list: List<LivePanel>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.id)
                put("title", p.title)
                put("url", p.url)
                put("useDesktopUa", p.useDesktopUa)
            })
        }
        prefs(context).edit().putString(KEY_PANELS, arr.toString()).apply()
    }

    fun updatePanelLastUrl(context: Context, panelId: Int, lastUrl: String) {
        if (!lastUrl.startsWith("http")) return
        val current = loadPanels(context)
        val updated = current.map {
            if (it.id == panelId && it.url != lastUrl) it.copy(url = lastUrl) else it
        }
        savePanels(context, updated)
    }

    fun loadMessages(context: Context): List<InboxMessage> {
        val raw = prefs(context).getString(KEY_MESSAGES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                InboxMessage(
                    id = o.optString("id", "$i"),
                    appName = o.optString("appName", ""),
                    sender = o.optString("sender", ""),
                    text = o.optString("text", ""),
                    time = o.optString("time", "")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addMessage(context: Context, msg: InboxMessage) {
        val current = loadMessages(context).toMutableList()
        current.add(0, msg)
        val trimmed = current.take(100)
        val arr = JSONArray()
        trimmed.forEach { m ->
            arr.put(JSONObject().apply {
                put("id", m.id)
                put("appName", m.appName)
                put("sender", m.sender)
                put("text", m.text)
                put("time", m.time)
            })
        }
        prefs(context).edit().putString(KEY_MESSAGES, arr.toString()).apply()
    }

    fun clearMessages(context: Context) {
        prefs(context).edit().remove(KEY_MESSAGES).apply()
    }
}

class BackgroundWebView(context: Context) : WebView(context) {
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(View.VISIBLE)
    }
}

class ScaledWebContainer(context: Context) : FrameLayout(context) {
    var scaleFactor: Float = 0.5f
        set(value) {
            if (field != value) {
                field = value
                requestLayout()
            }
        }

    init {
        clipChildren = true
        clipToPadding = true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        val childW = (w / scaleFactor).toInt().coerceAtLeast(1)
        val childH = (h / scaleFactor).toInt().coerceAtLeast(1)
        val cwSpec = MeasureSpec.makeMeasureSpec(childW, MeasureSpec.EXACTLY)
        val chSpec = MeasureSpec.makeMeasureSpec(childH, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) {
            getChildAt(i).measure(cwSpec, chSpec)
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val w = right - left
        val h = bottom - top
        val childW = (w / scaleFactor).toInt().coerceAtLeast(1)
        val childH = (h / scaleFactor).toInt().coerceAtLeast(1)
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            child.pivotX = 0f
            child.pivotY = 0f
            child.scaleX = scaleFactor
            child.scaleY = scaleFactor
            child.layout(0, 0, childW, childH)
        }
    }
}

fun attachWebView(container: ScaledWebContainer, webView: WebView, scale: Float) {
    container.scaleFactor = scale
    val oldParent = webView.parent as? ViewGroup
    if (oldParent !== container) {
        oldParent?.removeView(webView)
        container.removeAllViews()
        container.addView(
            webView,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    } else {
        container.requestLayout()
    }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
fun configureWebView(
    webView: WebView,
    useDesktopUa: Boolean = false,
    onUrlChanged: ((String) -> Unit)? = null
) {
    val mobileUa =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    val desktopUa =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    webView.isFocusable = true
    webView.isFocusableInTouchMode = true

    webView.setOnTouchListener { v, event ->
        if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_MOVE) {
            var p = v.parent
            while (p != null) {
                p.requestDisallowInterceptTouchEvent(true)
                p = p.parent
            }
        }
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            v.requestFocusFromTouch()
        }
        false
    }

    webView.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        databaseEnabled = true
        javaScriptCanOpenWindowsAutomatically = true
        setSupportMultipleWindows(false)
        useWideViewPort = true
        loadWithOverviewMode = true
        builtInZoomControls = false
        displayZoomControls = false
        mediaPlaybackRequiresUserGesture = false
        mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        cacheMode = WebSettings.LOAD_DEFAULT
        setNeedInitialFocus(false)
        userAgentString = if (useDesktopUa) desktopUa else mobileUa
    }

    val cm = CookieManager.getInstance()
    cm.setAcceptCookie(true)
    cm.setAcceptThirdPartyCookies(webView, true)

    webView.webChromeClient = WebChromeClient()
    webView.webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            val url = request?.url?.toString() ?: return false
            if (url.startsWith("http://") || url.startsWith("https://")) {
                return false
            }
            return true
        }

        override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
            super.doUpdateVisitedHistory(view, url, isReload)
            if (url != null) {
                onUrlChanged?.invoke(url)
            }
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            super.onPageFinished(view, url)
            if (url != null) {
                onUrlChanged?.invoke(url)
            }
            CookieManager.getInstance().flush()
        }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        Thread.setDefaultUncaughtExceptionHandler { _, e ->
            val sw = StringWriter()
            e.printStackTrace(PrintWriter(sw))
            getSharedPreferences("yagona_crash", MODE_PRIVATE)
                .edit()
                .putString("last", sw.toString())
                .commit()
        }

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Color(0xFF0F1117),
                    surface = Color(0xFF181B24),
                    primary = Color(0xFF9C7CF4),
                    onBackground = Color.White,
                    onSurface = Color.White
                )
            ) {
                MainScreen()
            }
        }
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
    }

    override fun onStop() {
        super.onStop()
        CookieManager.getInstance().flush()
    }
}

@Composable
fun MainScreen() {
    var selectedTab by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    var accounts by remember { mutableStateOf(AppStorage.loadAccounts(context)) }
    val webViewPool = remember { mutableStateMapOf<Int, BackgroundWebView>() }

    val activity = context as? ComponentActivity
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                webViewPool.forEach { (id, wv) ->
                    wv.url?.let { AppStorage.updatePanelLastUrl(context, id, it) }
                }
                CookieManager.getInstance().flush()
            } else if (event == Lifecycle.Event.ON_RESUME) {
                webViewPool.values.forEach { it.resumeTimers() }
            }
        }
        activity?.lifecycle?.addObserver(observer)
        onDispose {
            activity?.lifecycle?.removeObserver(observer)
        }
    }

    Scaffold(
        containerColor = Color(0xFF0F1117),
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF181B24)) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.GridView, contentDescription = "Jonli") },
                    label = { Text("Jonli") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Apps, contentDescription = "Akkauntlar") },
                    label = { Text("Akkauntlar (${accounts.size})") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Inbox, contentDescription = "Xabarlar") },
                    label = { Text("Xabarlar") }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                0 -> LiveGridScreen(webViewPool = webViewPool)
                1 -> AccountsScreen(
                    accounts = accounts,
                    onAccountsChanged = { updated ->
                        accounts = updated
                        AppStorage.saveAccounts(context, updated)
                    }
                )
                2 -> UnifiedInboxScreen()
            }
        }
    }
}

fun getOrCreatePanelWebView(
    context: Context,
    panel: LivePanel,
    webViewPool: MutableMap<Int, BackgroundWebView>
): BackgroundWebView {
    val existing = webViewPool[panel.id]
    if (existing != null) return existing

    val wv = BackgroundWebView(context).apply {
        configureWebView(
            webView = this,
            useDesktopUa = panel.useDesktopUa,
            onUrlChanged = { url ->
                AppStorage.updatePanelLastUrl(context, panel.id, url)
            }
        )
        loadUrl(panel.url)
    }
    webViewPool[panel.id] = wv
    return wv
}

@Composable
fun LiveGridScreen(webViewPool: MutableMap<Int, BackgroundWebView>) {
    val context = LocalContext.current
    var panels by remember { mutableStateOf(AppStorage.loadPanels(context)) }
    var fullscreenPanel by remember { mutableStateOf<LivePanel?>(null) }
    var editingPanel by remember { mutableStateOf<LivePanel?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    if (fullscreenPanel != null) {
        val fp = fullscreenPanel!!
        Column(modifier = Modifier.fillMaxSize().background(Color(0xFF0F1117))) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1E222E))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        val wv = webViewPool[fp.id]
                        if (wv != null && wv.canGoBack()) {
                            wv.goBack()
                        } else {
                            fullscreenPanel = null
                        }
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Orqaga", tint = Color.White)
                    }
                    Text(fp.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
                Row {
                    IconButton(onClick = { webViewPool[fp.id]?.reload() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Yangilash", tint = Color.White)
                    }
                    IconButton(onClick = { fullscreenPanel = null }) {
                        Icon(Icons.Default.FullscreenExit, contentDescription = "Kichraytirish", tint = Color.White)
                    }
                }
            }
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    ScaledWebContainer(ctx).apply {
                        val wv = getOrCreatePanelWebView(ctx, fp, webViewPool)
                        attachWebView(this, wv, 1.0f)
                    }
                },
                update = { container ->
                    val wv = getOrCreatePanelWebView(container.context, fp, webViewPool)
                    attachWebView(container, wv, 1.0f)
                }
            )
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF161922))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Jonli (${panels.size} ta)",
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (panels.size > 4) {
                    TextButton(
                        onClick = {
                            val defaults = AppStorage.defaultPanels()
                            webViewPool.values.forEach { it.destroy() }
                            webViewPool.clear()
                            panels = defaults
                            AppStorage.savePanels(context, defaults)
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("4 taga qaytarish", fontSize = 12.sp, color = Color(0xFFE56B6F))
                    }
                }
                TextButton(
                    onClick = { showAddDialog = true },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Qo‘shish", fontSize = 13.sp)
                }
            }
        }

        if (panels.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Button(onClick = { showAddDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Oyna qo‘shish")
                }
            }
        } else if (panels.size <= 4) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val rows = panels.chunked(2)
                rows.forEach { rowPanels ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        rowPanels.forEach { panel ->
                            key(panel.id) {
                                LivePanelCard(
                                    panel = panel,
                                    webViewPool = webViewPool,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                    onReload = { webViewPool[panel.id]?.reload() },
                                    onExpand = { fullscreenPanel = panel },
                                    onEdit = { editingPanel = panel }
                                )
                            }
                        }
                    }
                }
            }
        } else {
            val scrollState = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val rows = panels.chunked(2)
                rows.forEach { rowPanels ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(320.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        rowPanels.forEach { panel ->
                            key(panel.id) {
                                LivePanelCard(
                                    panel = panel,
                                    webViewPool = webViewPool,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                    onReload = { webViewPool[panel.id]?.reload() },
                                    onExpand = { fullscreenPanel = panel },
                                    onEdit = { editingPanel = panel }
                                )
                            }
                        }
                        if (rowPanels.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        val nextId = (panels.maxOfOrNull { it.id } ?: 0) + 1
        var selectedPlatform by remember { mutableStateOf("Instagram") }
        var titleInput by remember { mutableStateOf("Instagram") }
        var urlInput by remember { mutableStateOf(AppStorage.defaultUrlFor("Instagram")) }
        var desktopUa by remember { mutableStateOf(false) }
        val platforms = listOf("Instagram", "Telegram", "WhatsApp", "TikTok")

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Yangi oyna qo‘shish") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        platforms.forEach { p ->
                            FilterChip(
                                selected = selectedPlatform == p,
                                onClick = {
                                    selectedPlatform = p
                                    titleInput = p
                                    urlInput = AppStorage.defaultUrlFor(p)
                                    desktopUa = (p == "WhatsApp")
                                },
                                label = { Text(p, fontSize = 10.sp) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it },
                        label = { Text("Nomi") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text("Sayt manzili (URL)") },
                        singleLine = true
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = desktopUa, onCheckedChange = { desktopUa = it })
                        Text("Kompyuter rejimi (WhatsApp)", fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val fixedUrl = if (urlInput.startsWith("http")) urlInput else "https://$urlInput"
                    val updated = panels + LivePanel(
                        id = nextId,
                        title = titleInput.ifBlank { selectedPlatform },
                        url = fixedUrl,
                        useDesktopUa = desktopUa
                    )
                    panels = updated
                    AppStorage.savePanels(context, updated)
                    showAddDialog = false
                }) { Text("Qo‘shish") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Bekor qilish") }
            }
        )
    }

    if (editingPanel != null) {
        val target = editingPanel!!
        val index = panels.indexOfFirst { it.id == target.id }
        var titleInput by remember(target.id) { mutableStateOf(target.title) }
        var urlInput by remember(target.id) { mutableStateOf(target.url) }
        var desktopUa by remember(target.id) { mutableStateOf(target.useDesktopUa) }
        val platforms = listOf("Instagram", "Telegram", "WhatsApp", "TikTok")

        AlertDialog(
            onDismissRequest = { editingPanel = null },
            title = { Text("Oynani sozlash va tartib") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        platforms.forEach { p ->
                            FilterChip(
                                selected = titleInput == p,
                                onClick = {
                                    titleInput = p
                                    urlInput = AppStorage.defaultUrlFor(p)
                                    desktopUa = (p == "WhatsApp")
                                },
                                label = { Text(p, fontSize = 10.sp) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it },
                        label = { Text("Nomi") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text("Sayt manzili (URL)") },
                        singleLine = true
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = desktopUa, onCheckedChange = { desktopUa = it })
                        Text("Kompyuter rejimi (WhatsApp)", fontSize = 13.sp)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (index > 0) {
                                    val mutable = panels.toMutableList()
                                    val item = mutable.removeAt(index)
                                    mutable.add(index - 1, item)
                                    panels = mutable
                                    AppStorage.savePanels(context, mutable)
                                    editingPanel = null
                                }
                            },
                            enabled = index > 0,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Default.KeyboardArrowUp, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Oldinga", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                if (index >= 0 && index < panels.lastIndex) {
                                    val mutable = panels.toMutableList()
                                    val item = mutable.removeAt(index)
                                    mutable.add(index + 1, item)
                                    panels = mutable
                                    AppStorage.savePanels(context, mutable)
                                    editingPanel = null
                                }
                            },
                            enabled = index >= 0 && index < panels.lastIndex,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Keyinga", fontSize = 12.sp)
                        }
                    }
                    TextButton(
                        onClick = {
                            val updated = panels.filterNot { it.id == target.id }
                            panels = updated
                            AppStorage.savePanels(context, updated)
                            webViewPool.remove(target.id)?.destroy()
                            editingPanel = null
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFE56B6F))
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Bu oynani o‘chirish")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val fixedUrl = if (urlInput.startsWith("http")) urlInput else "https://$urlInput"
                    val updated = panels.map {
                        if (it.id == target.id) it.copy(title = titleInput, url = fixedUrl, useDesktopUa = desktopUa)
                        else it
                    }
                    panels = updated
                    AppStorage.savePanels(context, updated)
                    webViewPool[target.id]?.let { wv ->
                        configureWebView(
                            webView = wv,
                            useDesktopUa = desktopUa,
                            onUrlChanged = { url ->
                                AppStorage.updatePanelLastUrl(context, target.id, url)
                            }
                        )
                        wv.loadUrl(fixedUrl)
                    }
                    editingPanel = null
                }) {
                    Text("Saqlash")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingPanel = null }) {
                    Text("Bekor qilish")
                }
            }
        )
    }
}

@Composable
fun LivePanelCard(
    panel: LivePanel,
    webViewPool: MutableMap<Int, BackgroundWebView>,
    modifier: Modifier = Modifier,
    onReload: () -> Unit,
    onExpand: () -> Unit,
    onEdit: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF1C202B))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .background(Color(0xFF252A38))
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = panel.title,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onEdit, modifier = Modifier.size(26.dp)) {
                    Icon(Icons.Default.Edit, contentDescription = "Sozlash", tint = Color(0xFFB0B8CC), modifier = Modifier.size(15.dp))
                }
                IconButton(onClick = onReload, modifier = Modifier.size(26.dp)) {
                    Icon(Icons.Default.Refresh, contentDescription = "Yangilash", tint = Color.White, modifier = Modifier.size(15.dp))
                }
                IconButton(onClick = onExpand, modifier = Modifier.size(26.dp)) {
                    Icon(Icons.Default.Fullscreen, contentDescription = "Kattalashtirish", tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }
        }

        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Color.White),
            factory = { ctx ->
                ScaledWebContainer(ctx).apply {
                    val wv = getOrCreatePanelWebView(ctx, panel, webViewPool)
                    attachWebView(this, wv, 0.5f)
                }
            },
            update = { container ->
                val wv = getOrCreatePanelWebView(container.context, panel, webViewPool)
                attachWebView(container, wv, 0.5f)
            }
        )
    }
}

@Composable
fun AccountsScreen(
    accounts: List<AccountProfile>,
    onAccountsChanged: (List<AccountProfile>) -> Unit
) {
    val context = LocalContext.current
    var showAddDialog by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<AccountProfile?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
            Text(
                text = "Cheksiz Akkauntlar (${accounts.size} ta)",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Text(
                text = "Har bir akkaunt alohida xotirada saqlanadi.",
                fontSize = 12.sp,
                color = Color(0xFF9AA3B8),
                modifier = Modifier.padding(top = 2.dp, bottom = 12.dp)
            )

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(accounts, key = { it.id }) { acc ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1E29)),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = acc.platform,
                                    color = Color(0xFF7CA7F8),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Row {
                                    IconButton(
                                        onClick = { editingAccount = acc },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(Icons.Default.Edit, contentDescription = "Tahrirlash", tint = Color.LightGray, modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(
                                        onClick = {
                                            onAccountsChanged(accounts.filterNot { it.id == acc.id })
                                        },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = "O‘chirish", tint = Color(0xFFE56B6F), modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                            Text(
                                text = acc.name,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                            Button(
                                onClick = {
                                    val intent = Intent(context, AccountBrowserActivity::class.java).apply {
                                        putExtra("profile_id", acc.id)
                                        putExtra("profile_name", acc.name)
                                        putExtra("profile_platform", acc.platform)
                                        putExtra("profile_url", acc.url)
                                    }
                                    context.startActivity(intent)
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Ochish", fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showAddDialog = true },
            containerColor = Color(0xFF6B53C8),
            contentColor = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = "Qo‘shish")
        }
    }

    if (showAddDialog) {
        val nextNum = (accounts.maxOfOrNull { it.id.toIntOrNull() ?: 0 } ?: 0) + 1
        var selectedPlatform by remember { mutableStateOf("Instagram") }
        var nameInput by remember { mutableStateOf("Akkaunt #$nextNum") }
        val platforms = listOf("Instagram", "Telegram", "WhatsApp", "TikTok")

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Yangi akkaunt qo‘shish") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        platforms.forEach { p ->
                            FilterChip(
                                selected = selectedPlatform == p,
                                onClick = { selectedPlatform = p },
                                label = { Text(p, fontSize = 11.sp) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("Akkaunt nomi") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val newProfile = AccountProfile(
                        id = nextNum.toString(),
                        name = nameInput.ifBlank { "$selectedPlatform #$nextNum" },
                        platform = selectedPlatform,
                        url = AppStorage.accountUrlFor(selectedPlatform)
                    )
                    onAccountsChanged(accounts + newProfile)
                    showAddDialog = false
                }) {
                    Text("Qo‘shish")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text("Bekor qilish")
                }
            }
        )
    }

    if (editingAccount != null) {
        val target = editingAccount!!
        var nameInput by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { editingAccount = null },
            title = { Text("Nomini o‘zgartirish") },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("Nomi") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onAccountsChanged(accounts.map { if (it.id == target.id) it.copy(name = nameInput) else it })
                    editingAccount = null
                }) { Text("Saqlash") }
            },
            dismissButton = {
                TextButton(onClick = { editingAccount = null }) { Text("Bekor qilish") }
            }
        )
    }
}

class AccountBrowserActivity : ComponentActivity() {
    private var webViewRef: BackgroundWebView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        val profileId = intent.getStringExtra("profile_id") ?: "1"
        val profileName = intent.getStringExtra("profile_name") ?: "Akkaunt"
        val platform = intent.getStringExtra("profile_platform") ?: "Instagram"
        val url = intent.getStringExtra("profile_url") ?: AppStorage.accountUrlFor(platform)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                WebView.setDataDirectorySuffix("p_$profileId")
            } catch (_: Exception) {
            }
        }

        super.onCreate(savedInstanceState)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val wv = webViewRef
                if (wv != null && wv.canGoBack()) {
                    wv.goBack()
                } else {
                    finish()
                }
            }
        })

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Column(modifier = Modifier.fillMaxSize().background(Color(0xFF0F1117))) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF1A1E29))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { finish() }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Orqaga", tint = Color.White)
                            }
                            Text(
                                text = "$profileName • $platform",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                        }
                        IconButton(onClick = { webViewRef?.reload() }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Yangilash", tint = Color.White)
                        }
                    }

                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            BackgroundWebView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                configureWebView(
                                    webView = this,
                                    useDesktopUa = (platform == "WhatsApp")
                                )
                                loadUrl(url)
                                webViewRef = this
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
    }

    override fun onDestroy() {
        CookieManager.getInstance().flush()
        super.onDestroy()
        Process.killProcess(Process.myPid())
    }
}

@Composable
fun UnifiedInboxScreen() {
    val context = LocalContext.current
    var messages by remember { mutableStateOf(AppStorage.loadMessages(context)) }
    val hasPermission = remember { mutableStateOf(isNotificationListenerEnabled(context)) }

    DisposableEffect(Unit) {
        val prefs = AppStorage.prefs(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            Handler(Looper.getMainLooper()).post {
                messages = AppStorage.loadMessages(context)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Yagona Xabarlar", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Row {
                IconButton(onClick = {
                    hasPermission.value = isNotificationListenerEnabled(context)
                    messages = AppStorage.loadMessages(context)
                }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Yangilash", tint = Color.White)
                }
                if (messages.isNotEmpty()) {
                    IconButton(onClick = {
                        AppStorage.clearMessages(context)
                        messages = emptyList()
                    }) {
                        Icon(Icons.Default.Delete, contentDescription = "Tozalash", tint = Color(0xFFE56B6F))
                    }
                }
            }
        }

        if (!hasPermission.value) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF282038)),
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        "Bildirishnomalarni o‘qish ruxsati yoqilmagan.",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(6.dp))
                    Button(onClick = {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    }) {
                        Text("Ruxsat berish")
                    }
                }
            }
        }

        if (messages.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Hozircha xabarlar yo‘q", color = Color(0xFF8891A5))
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(messages, key = { it.id }) { msg ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1E29)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(msg.appName, color = Color(0xFF9C7CF4), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Text(msg.time, color = Color(0xFF8891A5), fontSize = 11.sp)
                            }
                            Text(msg.sender, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(msg.text, color = Color(0xFFD0D5E2), fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

fun isNotificationListenerEnabled(context: Context): Boolean {
    val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
    val cn = ComponentName(context, UnifiedNotificationListener::class.java)
    return flat.contains(cn.flattenToString())
}

class UnifiedNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val pkg = sbn.packageName ?: return
        val appLabel = when {
            pkg.contains("instagram") -> "Instagram"
            pkg.contains("telegram") -> "Telegram"
            pkg.contains("whatsapp") -> "WhatsApp"
            pkg.contains("tiktok") || pkg.contains("musically") || pkg.contains("trill") -> "TikTok"
            else -> return
        }
        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence("android.title")?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence("android.text")?.toString()?.trim().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        AppStorage.addMessage(
            applicationContext,
            InboxMessage(
                id = "${System.currentTimeMillis()}_${sbn.id}",
                appName = appLabel,
                sender = title.ifBlank { appLabel },
                text = text,
                time = timeStr
            )
        )
    }
}
