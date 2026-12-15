package com.vellum.latex.ui.editor

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.util.Base64
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import com.vellum.latex.data.ActiveMathSpan
import com.vellum.latex.ui.theme.LocalVellumPalette
import org.json.JSONObject

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LiveMathLensOverlay(
    activeMath: ActiveMathSpan?,
    userMacros: Map<String, String>,
    modifier: Modifier = Modifier
) {
    val palette = LocalVellumPalette.current
    var lensWebView by remember { mutableStateOf<WebView?>(null) }
    var isReady by remember { mutableStateOf(false) }

    LaunchedEffect(activeMath, isReady, palette.isDark, userMacros) {
        val wv = lensWebView ?: return@LaunchedEffect
        if (!isReady || activeMath == null) return@LaunchedEffect
        val payload = JSONObject().apply {
            put("math", activeMath.rawMath)
            put("displayMode", activeMath.displayMode)
            put("dark", palette.isDark)
            put("macros", JSONObject(userMacros))
        }
        val b64 = Base64.encodeToString(payload.toString().toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        wv.evaluateJavascript("window.renderLens('$b64');", null)
    }

    AnimatedVisibility(
        visible = activeMath != null,
        enter = fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) +
            slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { -it / 2 },
        exit = fadeOut(spring(stiffness = Spring.StiffnessMedium)) +
            slideOutVertically(spring(stiffness = Spring.StiffnessMedium)) { -it / 2 },
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .shadow(10.dp, RoundedCornerShape(14.dp), spotColor = palette.inkPrimary.copy(alpha = 0.14f))
                .clip(RoundedCornerShape(14.dp))
                .background(palette.surfaceTranslucent)
                .border(0.5.dp, palette.hairline, RoundedCornerShape(14.dp))
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (activeMath?.displayMode == true) "DISPLAY MATH" else "INLINE MATH",
                        style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                        color = palette.inkTertiary
                    )
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(RoundedCornerShape(50))
                            .background(palette.accent)
                    )
                }

                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp, max = 124.dp),
                    factory = { ctx ->
                        val loader = WebViewAssetLoader.Builder()
                            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(ctx))
                            .build()
                        WebView(ctx).apply {
                            setBackgroundColor(AndroidColor.TRANSPARENT)
                            settings.javaScriptEnabled = true
                            settings.blockNetworkLoads = true
                            settings.cacheMode = WebSettings.LOAD_NO_CACHE
                            webViewClient = object : WebViewClient() {
                                override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? =
                                    loader.shouldInterceptRequest(r.url)

                                override fun onPageFinished(v: WebView?, url: String?) {
                                    isReady = true
                                }
                            }
                            loadUrl("https://appassets.androidplatform.net/assets/latex_engine/math_lens.html")
                            lensWebView = this
                        }
                    }
                )
            }
        }
    }
}
