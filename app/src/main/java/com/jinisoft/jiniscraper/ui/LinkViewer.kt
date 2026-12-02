package com.jinisoft.jiniscraper.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.jinisoft.jiniscraper.data.ExternalNetwork
import com.jinisoft.jiniscraper.net.OkHttpStaticSource
import com.jinisoft.jiniscraper.ui.theme.JiniColors
import com.jinisoft.jiniscraper.web.Downloads

/**
 * 결과의 링크를 앱 안에서 바로 보여 주는 화면(내장 WebView).
 *
 * 닫기·새로고침·외부 열기·URL 복사를 제공하고, 파일 링크를 누르면 다운로드 관리자로 넘깁니다.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LinkViewerScreen(url: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var webView by remember { mutableStateOf<WebView?>(null) }
    var title by remember { mutableStateOf(url) }
    var progress by remember { mutableStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }
    var loadedUrl by remember { mutableStateOf<String?>(null) }
    val networkAllowed by ExternalNetwork.allowed.collectAsState()

    val goBack: () -> Unit = {
        val view = webView
        if (view != null && view.canGoBack()) {
            view.goBack()
        } else {
            onClose()
        }
    }

    BackHandler { goBack() }

    LaunchedEffect(url, webView, networkAllowed) {
        val view = webView ?: return@LaunchedEffect
        if (!networkAllowed) {
            view.stopLoading()
            loadedUrl = null
            return@LaunchedEffect
        }
        if (loadedUrl != url) {
            loadedUrl = url
            view.loadUrl(url)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(JiniColors.Background),
    ) {
        Surface(color = JiniColors.Surface) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, contentDescription = "닫기", tint = JiniColors.OnDark)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title.ifBlank { url },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = url,
                        style = MaterialTheme.typography.bodySmall,
                        color = JiniColors.Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { webView?.reload() }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "새로고침", tint = JiniColors.Muted)
                }
            }
        }

        if (progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp),
                color = JiniColors.Mint,
                trackColor = JiniColors.SurfaceHigh,
            )
        }

        if (!networkAllowed) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = ExternalNetwork.BLOCKED_MESSAGE,
                    style = MaterialTheme.typography.titleMedium,
                    color = JiniColors.Amber,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "설정에서 '외부 인터넷 연결 허용'을 켜면 앱 안에서 페이지를 열 수 있습니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = JiniColors.Muted,
                )
            }
        } else {
        AndroidView(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        useWideViewPort = true
                        loadWithOverviewMode = true
                        builtInZoomControls = true
                        displayZoomControls = false
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP) {
                            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                        }
                        userAgentString = OkHttpStaticSource.USER_AGENT
                    }
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                            progress = 10
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            progress = 100
                            title = view?.title.orEmpty().ifBlank { url.orEmpty() }
                            canGoBack = view?.canGoBack() == true
                        }
                    }
                    setDownloadListener { downloadUrl, _, contentDisposition, mimeType, _ ->
                        if (!ExternalNetwork.isAllowed()) {
                            Toast.makeText(ctx, ExternalNetwork.BLOCKED_MESSAGE, Toast.LENGTH_SHORT).show()
                            return@setDownloadListener
                        }
                        val ok = Downloads.enqueue(ctx, downloadUrl, mimeType, contentDisposition)
                        val name = Downloads.fileName(downloadUrl, contentDisposition)
                        Toast.makeText(
                            ctx,
                            if (ok) "다운로드를 시작했습니다: $name" else "다운로드를 시작하지 못했습니다",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                    webView = this
                }
            },
        )
        }

        Surface(color = JiniColors.Surface) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (canGoBack) {
                    OutlinedButton(onClick = goBack) { Text("뒤로") }
                    Spacer(Modifier.width(8.dp))
                }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }.onFailure {
                            Toast.makeText(context, "외부 브라우저를 열지 못했습니다", Toast.LENGTH_SHORT).show()
                        }
                    },
                ) {
                    Text("외부 열기")
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = {
                        runCatching { clipboard.setText(AnnotatedString(url)) }
                        Toast.makeText(context, "URL을 복사했습니다", Toast.LENGTH_SHORT).show()
                    },
                ) {
                    Text("URL 복사")
                }
                Spacer(Modifier.weight(1f))
            }
        }
    }
}
