package com.vellum.latex.ui.preview

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import com.vellum.latex.data.ExportConfig
import org.json.JSONObject

class PreviewController {
    var webView: WebView? = null
    var isPageReady: Boolean = false
    private var pendingPayload: String? = null

    fun attach(wv: WebView) {
        webView = wv
        isPageReady = false
    }

    fun detachIfOwned(wv: WebView?) {
        if (wv != null && webView === wv) {
            webView = null
            isPageReady = false
        }
    }

    fun render(
        source: String,
        bibContent: String,
        projectFiles: Map<String, String>,
        docId: String,
        userMacros: Map<String, String>,
        config: ExportConfig
    ) {
        val json = JSONObject().apply {
            put("source", source)
            put("bibContent", bibContent)
            put("projectFiles", JSONObject(projectFiles))
            put("projectBaseUrl", "https://appassets.androidplatform.net/project-files/vellum_workspace/docs/$docId/")
            put("userMacros", JSONObject(userMacros))
            put("paperTheme", config.paperTheme.name)
            put("fontFamily", config.fontFamily.name)
            put("fontSizePt", config.fontSizePt)
            put("marginMm", config.marginMm)
            put("paperSize", config.paperSize.name)
            put("columns", config.columns)
            put("bibStyle", config.bibStyle.key)
            put("showPageNumbers", config.showPageNumbers)
            put("runningHeader", config.runningHeader)
        }
        val b64 = Base64.encodeToString(json.toString().toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        pendingPayload = b64
        val wv = webView
        if (isPageReady && wv != null) {
            wv.post { wv.evaluateJavascript("window.vellumRender('$b64');", null) }
        }
    }

    fun onPageLoaded(wv: WebView?) {
        if (wv != null && webView === wv) {
            isPageReady = true
            pendingPayload?.let { b64 ->
                wv.post { wv.evaluateJavascript("window.vellumRender('$b64');", null) }
            }
        }
    }

    fun syncToLine(line: Int) {
        val wv = webView ?: return
        if (!isPageReady) return
        wv.post { wv.evaluateJavascript("window.vellumSyncToLine($line);", null) }
    }

    fun requestEquationSvg(latex: String) {
        val wv = webView ?: return
        if (!isPageReady) return
        val escaped = JSONObject.quote(latex)
        wv.post { wv.evaluateJavascript("window.vellumExportEquationPng($escaped, 3);", null) }
    }
}

@SuppressLint("SetJavaScriptEnabled")
fun createHardenedPreviewWebView(
    context: Context,
    controller: PreviewController,
    onTapLine: (Int) -> Unit = {},
    onEquationLongPress: (String) -> Unit = {},
    onEquationSvgReady: (String, String) -> Unit = { _, _ -> },
    onRenderComplete: () -> Unit = {}
): WebView {
    val mainHandler = Handler(Looper.getMainLooper())
    val assetLoader = WebViewAssetLoader.Builder()
        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
        .addPathHandler("/project-files/", WebViewAssetLoader.InternalStoragePathHandler(context, context.filesDir))
        .build()

    return WebView(context).apply {
        setBackgroundColor(Color.TRANSPARENT)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = false
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.setSupportZoom(true)
        settings.cacheMode = WebSettings.LOAD_NO_CACHE
        settings.blockNetworkLoads = true

        addJavascriptInterface(object {
            @JavascriptInterface
            fun onTapLine(line: Int) {
                mainHandler.post { onTapLine(line) }
            }

            @JavascriptInterface
            fun onEquationLongPress(latex: String) {
                mainHandler.post { onEquationLongPress(latex) }
            }

            @JavascriptInterface
            fun onEquationSvgReady(svg: String, latex: String) {
                mainHandler.post { onEquationSvgReady(svg, latex) }
            }

            @JavascriptInterface
            fun onRenderComplete() {
                mainHandler.post { onRenderComplete() }
            }
        }, "VellumBridge")

        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                return assetLoader.shouldInterceptRequest(request.url)
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                return true
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                controller.onPageLoaded(view)
            }
        }

        controller.attach(this)
        loadUrl("https://appassets.androidplatform.net/assets/latex_engine/preview.html")
    }
}

@Composable
fun LatexPreviewPane(
    controller: PreviewController,
    source: String,
    bibContent: String,
    projectFiles: Map<String, String>,
    docId: String,
    userMacros: Map<String, String>,
    config: ExportConfig,
    modifier: Modifier = Modifier,
    onTapLine: (Int) -> Unit = {},
    onEquationLongPress: (String) -> Unit = {},
    onEquationSvgReady: (String, String) -> Unit = { _, _ -> }
) {
    var ownedWebView by remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(source, bibContent, projectFiles, docId, userMacros, config, ownedWebView) {
        controller.render(source, bibContent, projectFiles, docId, userMacros, config)
    }

    DisposableEffect(Unit) {
        onDispose {
            val wv = ownedWebView
            controller.detachIfOwned(wv)
            wv?.destroy()
            ownedWebView = null
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            createHardenedPreviewWebView(
                context = ctx,
                controller = controller,
                onTapLine = onTapLine,
                onEquationLongPress = onEquationLongPress,
                onEquationSvgReady = onEquationSvgReady
            ).also { ownedWebView = it }
        }
    )
}
