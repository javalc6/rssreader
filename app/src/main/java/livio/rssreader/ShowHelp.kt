package livio.rssreader

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.preference.PreferenceManager
import livio.rssreader.ui.theme.RSSReaderTheme
import kotlinx.coroutines.launch
import proto.BaseActivity
import livio.rssreader.ui.theme.isDarkTheme
import tools.FormFactorUtils
import tools.InfoDialog
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.io.UnsupportedEncodingException
import java.net.URLDecoder
import java.util.Locale

/*
The activity ShowHelp processes the parameter 'help' when called as intent, this parameter contains the filename of the help file and optionally the section marked by /

For the internal navigation use scheme help:
 */
class ShowHelp : BaseActivity() {
    private var help_filename: String? = null
    private val help_content = ArrayList<String>()

    private var currentPositionState: MutableState<Int> = mutableStateOf(0)
    private var navigateToPageCallback: ((Int) -> Unit)? = null

    /** Called to save instance state: put critical variables here!  */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(SAVE_currentItem_ID, currentPositionState.value)
        outState.putString(SAVE_helpfilename_ID, help_filename)
    }

    @SuppressLint("NewApi")
    public override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.i(tag, "onCreate")

        var position: Int
        if (savedInstanceState == null) {
            position = 0 //default
            help_filename = intent.getStringExtra("help")
            if (help_filename == null) help_filename =
                getString(R.string.helpfile) //default help file

            var idx = help_filename!!.indexOf('/')
            var selector: String? = null
            var anchor: String? = null
            if (idx != -1) {
                selector = help_filename!!.substring(idx + 1)
                help_filename = help_filename!!.substring(0, idx)
            } else {
                idx = help_filename!!.indexOf('#')
                if (idx != -1) {
                    anchor = help_filename!!.substring(idx + 1)
                    help_filename = help_filename!!.substring(0, idx)
                }
            }
            readHelpFile(help_content)
            if (selector != null) position = getPos(selector)
            else if (anchor != null) position = getPosAnchor(anchor)
            if (position < 0)  // getPos may return -1 if not found, reset to 0
                position = 0
        } else {
            position = savedInstanceState.getInt(SAVE_currentItem_ID)
            help_filename = savedInstanceState.getString(SAVE_helpfilename_ID)
            readHelpFile(help_content)
        }

        currentPositionState.value = position
        val prefs: SharedPreferences = PreferenceManager.getDefaultSharedPreferences(this)
        val isDarkTheme = isDarkTheme(prefs, resources)

        setContent {
            val showAboutDialog = remember { mutableStateOf(false) }

            RSSReaderTheme(darkTheme = isDarkTheme) {
                ShowHelpScreen(
                    helpContent = help_content,
                    initialPosition = position,
                    isDark = isDarkTheme,
                    showBackNav = !FormFactorUtils.isArc(this),
                    onBackClick = { finish() },
                    onAboutClick = { showAboutDialog.value = true },
                    onOverrideUrlLoading = { url -> overrideUrlLoading(url) },
                    onRenderProcessGone = {
                        finish()//safe exit
                    },
                    onPageChanged = { page -> currentPositionState.value = page },
                    registerNavigateCallback = { callback -> navigateToPageCallback = callback }
                )

                if (showAboutDialog.value) {
                    InfoDialog(
                        iconRes = R.drawable.ab_icon,
                        title = stringResource(R.string.app_name) + " " + BuildConfig.VERSION_NAME,
                        message = stringResource(R.string.app_descrip),
                        onDismissRequest = { showAboutDialog.value = false },
                    )
                }
            }
            if (!isDarkTheme) {//ensure the legibility of the navigation bar's system symbols in light mode when system theme is dark
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.isAppearanceLightNavigationBars = true
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        Log.i(tag, "onTrimMemory, level: $level")
        super.onTrimMemory(level)
    }

    private fun readHelpFile(help_content: ArrayList<String>) {
        if (help_filename == null) {
            Log.d(tag, "missing help file")
            return
        }
        var reader: BufferedReader? = null
        try {
            reader = BufferedReader(
                InputStreamReader(
                    assets.open(
                        "$BASE_DIRECTORY_HELP$help_filename." + Locale.getDefault()
                            .language + ".hlp"
                    )
                )
            )
        } catch (_: IOException) {
            try {
                reader = BufferedReader(
                    InputStreamReader(assets.open("$BASE_DIRECTORY_HELP$help_filename.hlp"))
                )
            } catch (ex: IOException) {
                Log.d(tag, "IOException: $ex")
            }
        } finally {
            if (reader != null) {
                try {
                    help_content.clear()
                    var mLine: String?
                    while ((reader.readLine().also { mLine = it }) != null) {
                        if (!mLine!!.startsWith("//"))
                            help_content.add(mLine)
                    }
                    reader.close()
                } catch (e: IOException) {
                    Log.d(tag, "IOException: $e")
                }
            }
        }
    }

    private fun getPos(word: String): Int {
        if (word.isNotEmpty()) {
            val match = "<h3>$word</h3>"
            for ((pos, item) in help_content.withIndex()) {
                if (item.startsWith(match)) return pos
            }
        }
        return -1
    }

    private fun getPosAnchor(word: String): Int {
        if (word.isNotEmpty()) {
            val match = "<a name=\"$word\"></a>"
            for ((pos, item) in help_content.withIndex()) {
                if (item.contains(match)) return pos
            }
        }
        return -1
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (currentPositionState.value > 0) {
                        navigateToPageCallback?.invoke(currentPositionState.value - 1)
                    }
                    return true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (currentPositionState.value < help_content.size - 1) {
                        navigateToPageCallback?.invoke(currentPositionState.value + 1)
                    }
                    return true
                }
                else -> {}
            }
        }
        return super.dispatchKeyEvent(event)
    }

    fun overrideUrlLoading(urlInput: String): Boolean {
        var url = urlInput.trim { it <= ' ' }
        Log.d(tag, "shouldOverrideUrlLoading, url: $url")
        if (url.startsWith("http:") || url.startsWith("https:")) {
            val myIntent = Intent(Intent.ACTION_VIEW, url.toUri())
            try {
                startActivity(myIntent)
            } catch (e: ActivityNotFoundException) {
                Log.d(tag, "Exception: " + e.message)
                return false
            } catch (e: SecurityException) {
                Log.d(tag, "Exception: " + e.message)
                return false
            }
            return true
        } else if (url.startsWith(HELP_SCHEME)) {
            try {
                url = url.substring(HELP_SCHEME.length)
                val word = URLDecoder.decode(url, "UTF-8")
                var pos = getPos(word)
                if (pos == -1) pos = getPosAnchor(word)
                if (pos != -1) {
                    navigateToPageCallback?.invoke(pos)
                }
            } catch (e: IllegalArgumentException) {
                Log.d(tag, "IllegalArgumentException on: $url")
            } catch (e: UnsupportedEncodingException) {
                Log.d(tag, "UnsupportedEncodingException")
            }
            return true
        } else return false
    }

    companion object {
        const val tag = "ShowHelp"
        private const val BASE_DIRECTORY_HELP = "help/"

        const val HELP_SCHEME: String = "help:"

        private const val SAVE_currentItem_ID = "currentitem"
        private const val SAVE_helpfilename_ID = "filename"

        internal const val dark_style =
            "body{background-color:#%06x;color:#%06x;}A{color:#%06x;}"
        internal const val help_style =
            "#main{display:flex;}#section1{order:1;margin:10px}#section2{order:2;}@media screen and (max-width: 560px) {#main{flex-wrap:wrap;}} img{max-width:100%;height:auto; display:block;margin-left:auto;margin-right:auto} A{text-decoration:none}"
    }
}

@Composable
fun ShowHelpTopAppBar(
    onBackClick: () -> Unit,
    onAboutClick: () -> Unit,
    showBackNav: Boolean
) {
    TopAppBar(
        title = { Text(stringResource(R.string.app_name)) },
        navigationIcon = {
            if (showBackNav) {
                IconButton(onClick = onBackClick) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back"
                    )
                }
            }
        },
        actions = {
            IconButton(onClick = onAboutClick) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = stringResource(R.string.menu_about)
                )
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = colorResource(R.color.top_app_bar),
            titleContentColor = MaterialTheme.colorScheme.onPrimary,
            navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
            actionIconContentColor = MaterialTheme.colorScheme.onPrimary
        )
    )
}

@Composable
fun HelpWebView(
    htmlContent: String,
    dark: Boolean,
    onOverrideUrlLoading: (String) -> Boolean,
    modifier: Modifier = Modifier,
    onRenderProcessGone: () -> Unit = {}
) {
    val htmlDocument = remember(htmlContent, dark) {
        val darkStyle = if (dark) {
            val background = 0x444444
            val textColor = android.graphics.Color.WHITE
            val linkColor = android.graphics.Color.YELLOW
            String.format(
                ShowHelp.dark_style,
                background and 0xFFFFFF,
                textColor and 0xFFFFFF,
                linkColor and 0xFFFFFF
            )
        } else {
            ""
        }
        "<!DOCTYPE html><html><head><meta name=\"viewport\" content=\"width=device-width, initial-scale=1\"><style>$darkStyle${ShowHelp.help_style}</style></head><body>$htmlContent</body></html>"
    }

    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null) //flicker-free
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
                        return onOverrideUrlLoading(url)
                    }

                    override fun shouldOverrideUrlLoading(
                        view: WebView,
                        request: WebResourceRequest
                    ): Boolean {
                        return onOverrideUrlLoading(request.url.toString())
                    }

                    override fun onRenderProcessGone(
                        view: WebView,
                        detail: RenderProcessGoneDetail
                    ): Boolean {
                        val didCrash = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O && detail.didCrash()
                        Log.e(ShowHelp.tag, "onRenderProcessGone: renderer process gone (didCrash: $didCrash)")
                        onRenderProcessGone()
                        return true
                    }
                }
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
        },
        update = { wv ->
            wv.loadDataWithBaseURL("file:///android_asset/", htmlDocument, "text/html", "utf-8", null)
        },
        onRelease = { wv ->
            try {
                wv.webChromeClient = null
                wv.stopLoading()
                (wv.parent as? ViewGroup)?.removeView(wv)
                wv.removeAllViews()
                wv.destroy()
            } catch (t: Throwable) {
                Log.w(ShowHelp.tag, "Error destroying WebView on release", t)
            }
        },
        modifier = modifier
    )
}

@Composable
fun PagerIndicators(
    pageCount: Int,
    currentPage: Int,
    dark: Boolean,
    onIndicatorClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val backgroundColor = if (dark) Color(0xFF444444) else Color.White
    val indicatorCenters = remember(pageCount) { mutableStateMapOf<Int, Float>() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .background(backgroundColor)
            .pointerInput(pageCount) {
                detectTapGestures { offset ->
                    if (indicatorCenters.isNotEmpty()) {
                        val closestPage = indicatorCenters.entries.minByOrNull { (_, centerX) ->
                            kotlin.math.abs(offset.x - centerX)
                        }?.key ?: currentPage
                        onIndicatorClick(closestPage)
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (i in 0 until pageCount) {
                val isSelected = i == currentPage
                val width = if (isSelected) 20.dp else 8.dp
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(horizontal = 4.dp)
                        .onGloballyPositioned { itemCoordinates ->
                            val parentRow = itemCoordinates.parentLayoutCoordinates
                            val container = parentRow?.parentLayoutCoordinates
                            if (container != null && container.isAttached && itemCoordinates.isAttached) {
                                val localPos = container.localPositionOf(itemCoordinates, Offset.Zero)
                                indicatorCenters[i] = localPos.x + itemCoordinates.size.width / 2f
                            }
                        }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onIndicatorClick(i) },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = width, height = 8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                            )
                    )
                }
            }
        }
    }
}

@Composable
fun ShowHelpScreen(
    helpContent: List<String>,
    initialPosition: Int,
    isDark: Boolean,
    showBackNav: Boolean,
    onBackClick: () -> Unit,
    onAboutClick: () -> Unit,
    onOverrideUrlLoading: (String) -> Boolean,
    onRenderProcessGone: () -> Unit = onBackClick,
    onPageChanged: (Int) -> Unit = {},
    registerNavigateCallback: ((Int) -> Unit) -> Unit = {}
) {
    val pageCount = helpContent.size
    val pagerState = rememberPagerState(
        initialPage = if (initialPosition in 0 until pageCount) initialPosition else 0,
        pageCount = { pageCount }
    )
    val coroutineScope = rememberCoroutineScope()

    remember(pagerState.currentPage) {
        onPageChanged(pagerState.currentPage)
        pagerState.currentPage
    }

    registerNavigateCallback { targetPage ->
        if (targetPage in 0 until pageCount) {
            coroutineScope.launch {
                pagerState.animateScrollToPage(targetPage)
            }
        }
    }

    Scaffold(
        topBar = {
            ShowHelpTopAppBar(
                onBackClick = onBackClick,
                onAboutClick = onAboutClick,
                showBackNav = showBackNav
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            if (helpContent.isNotEmpty()) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    HelpWebView(
                        htmlContent = helpContent[page],
                        dark = isDark,
                        onOverrideUrlLoading = onOverrideUrlLoading,
                        onRenderProcessGone = onRenderProcessGone,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                if (pageCount > 1) {
                    val backgroundColor = if (isDark) Color(0xFF444444) else Color.White
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp) // Match IconButton height
                            .background(backgroundColor) // Apply background to the entire bottom bar container
                            .align(Alignment.BottomCenter)
                    ) {
                        PagerIndicators(
                            pageCount = pageCount,
                            currentPage = pagerState.currentPage,
                            dark = isDark,
                            onIndicatorClick = { page ->
                                coroutineScope.launch {
                                    pagerState.animateScrollToPage(page)
                                }
                            },
                            modifier = Modifier.fillMaxHeight() // Fill full container height
                        )

                        if (pagerState.currentPage > 0) {
                            IconButton(
                                onClick = {
                                    coroutineScope.launch {
                                        pagerState.animateScrollToPage(pagerState.currentPage - 1)
                                    }
                                },
                                modifier = Modifier.align(Alignment.CenterStart)
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.arrow_back),
                                    contentDescription = "Previous Page",
                                    tint = Color.Unspecified
                                )
                            }
                        }

                        if (pagerState.currentPage < pageCount - 1) {
                            IconButton(
                                onClick = {
                                    coroutineScope.launch {
                                        pagerState.animateScrollToPage(pagerState.currentPage + 1)
                                    }
                                },
                                modifier = Modifier.align(Alignment.CenterEnd)
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.arrow_fwd),
                                    contentDescription = "Next Page",
                                    tint = Color.Unspecified
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Preview(name = "ShowHelp Light Preview", showBackground = true)
@Composable
fun ShowHelpScreenPreviewLight() {
    RSSReaderTheme(darkTheme = false) {
        ShowHelpScreen(
            helpContent = listOf(
                "<h3>Getting Started</h3><p>Welcome to pRSSReader help section.</p>",
                "<h3>Feeds</h3><p>Manage your RSS feeds easily.</p>"
            ),
            initialPosition = 0,
            isDark = false,
            showBackNav = true,
            onBackClick = {},
            onAboutClick = {},
            onOverrideUrlLoading = { false }
        )
    }
}

@Preview(name = "ShowHelp Dark Preview", showBackground = true)
@Composable
fun ShowHelpScreenPreviewDark() {
    RSSReaderTheme(darkTheme = true) {
        ShowHelpScreen(
            helpContent = listOf(
                "<h3>Getting Started</h3><p>Welcome to pRSSReader help section.</p>",
                "<h3>Feeds</h3><p>Manage your RSS feeds easily.</p>"
            ),
            initialPosition = 0,
            isDark = true,
            showBackNav = true,
            onBackClick = {},
            onAboutClick = {},
            onOverrideUrlLoading = { false }
        )
    }
}


