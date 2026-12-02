package com.jinisoft.jiniscraper

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jinisoft.jiniscraper.core.ScrapeRequest
import com.jinisoft.jiniscraper.data.SettingsStore
import com.jinisoft.jiniscraper.scraper.ScrapeCenter
import com.jinisoft.jiniscraper.scraper.ScrapePhase
import com.jinisoft.jiniscraper.scraper.ScrapeState
import com.jinisoft.jiniscraper.ui.LinkViewerScreen
import com.jinisoft.jiniscraper.ui.MainScreen
import com.jinisoft.jiniscraper.ui.SettingsScreen
import com.jinisoft.jiniscraper.ui.theme.JiniColors
import com.jinisoft.jiniscraper.ui.theme.JiniScraperTheme

/**
 * 지니스크랩의 유일한 화면.
 *
 * 뒤쪽에는 WebView 하나를 항상 띄워 두고(동적 스크랩·수동 확인에 같은 것을 씁니다),
 * 그 위에 입력·결과 화면이나 설정 화면을 그립니다.
 */
class MainActivity : ComponentActivity() {

    companion object {
        /** 알림을 눌러 들어왔을 때 결과부터 보여 주기 위한 표시. */
        const val EXTRA_OPEN_RESULTS = "open_results"
    }

    private lateinit var app: JiniScraperApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = application as JiniScraperApp

        setContent {
            JiniScraperTheme {
                val state by ScrapeCenter.state.collectAsStateWithLifecycle()
                val context = LocalContext.current
                val store = remember { SettingsStore(context) }
                val scrapeOptions = remember { store.scrapeOptions() }
                var showSettings by rememberSaveable { mutableStateOf(false) }
                var viewerUrl by rememberSaveable { mutableStateOf<String?>(null) }

                val notificationPermission = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission(),
                ) { /* 거절해도 스크랩은 그대로 진행됩니다. */ }

                fun askNotificationPermission() {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!granted) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }

                BackHandler(enabled = showSettings) { showSettings = false }

                LaunchedEffect(state.phase) {
                    app.dynamicSource.setInteractive(state.phase == ScrapePhase.NEEDS_MANUAL)
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(JiniColors.Background),
                ) {
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).also { view -> app.dynamicSource.attach(view) }
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                alpha = if (state.phase == ScrapePhase.NEEDS_MANUAL) 1f else 0f
                            },
                    )

                    when {
                        viewerUrl != null -> LinkViewerScreen(
                            url = viewerUrl.orEmpty(),
                            onClose = { viewerUrl = null },
                        )

                        showSettings -> Surface(color = JiniColors.Background, modifier = Modifier.fillMaxSize()) {
                            SettingsScreen(onBack = { showSettings = false })
                        }

                        state.phase == ScrapePhase.NEEDS_MANUAL -> ManualCheckSheet(
                            state = state,
                            onLoad = { url -> app.dynamicSource.loadForUser(url) },
                            onContinue = { ScrapeCenter.resumeAfterManualCheck() },
                            onSkip = { ScrapeCenter.skipBlockedPage() },
                            onStop = { ScrapeCenter.stop() },
                        )

                        else -> MainScreen(
                            state = state,
                            scrapeOptions = scrapeOptions,
                            onStart = { request: ScrapeRequest ->
                                askNotificationPermission()
                                ScrapeCenter.start(request)
                            },
                            onStop = { ScrapeCenter.stop() },
                            onClear = { ScrapeCenter.clear() },
                            onOpenSettings = { showSettings = true },
                            onOpenLink = { link -> viewerUrl = link },
                        )
                    }
                }
            }
        }
    }
}

/**
 * 구글 봇 확인 같은 화면을 사용자가 직접 통과하는 판.
 * 가운데는 비워 두어 뒤의 WebView 가 그대로 보이고 만져집니다.
 */
@Composable
private fun ManualCheckSheet(
    state: ScrapeState,
    onLoad: (String) -> Unit,
    onContinue: () -> Unit,
    onSkip: () -> Unit,
    onStop: () -> Unit,
) {
    val url = state.manualUrl
    LaunchedEffect(url) {
        if (url != null) onLoad(url)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(color = JiniColors.Surface, tonalElevation = 2.dp) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            ) {
                Text(
                    text = "직접 확인이 필요합니다",
                    style = MaterialTheme.typography.titleLarge,
                    color = JiniColors.OnDark,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = state.manualReason ?: "사람 확인 화면이 떴습니다",
                    style = MaterialTheme.typography.bodySmall,
                    color = JiniColors.Amber,
                )
                Text(
                    text = "아래 화면에서 확인을 마친 뒤 '확인 완료 · 이어서 진행'을 누르면 멈췄던 곳부터 이어집니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = JiniColors.Mint,
                )
                state.progress?.let { progress ->
                    Text(
                        text = "지금까지 살펴본 곳 ${state.resume?.done?.size ?: 0}곳 · 남은 곳 ${state.resume?.queue?.size ?: 0}곳 · 모은 링크 ${state.resume?.totalFiles ?: 0}개",
                        style = MaterialTheme.typography.bodySmall,
                        color = JiniColors.Muted,
                    )
                }
            }
        }

        // 여기는 비워 둡니다 — 뒤에 깔린 WebView 가 보이고 조작됩니다.
        Spacer(modifier = Modifier.weight(1f))

        Surface(color = JiniColors.Surface) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onStop,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("중지", color = JiniColors.Danger)
                }
                Spacer(Modifier.width(6.dp))
                OutlinedButton(
                    onClick = onSkip,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("건너뛰기")
                }
                Spacer(Modifier.weight(1f))
                if (url != null) {
                    OutlinedButton(
                        onClick = { onLoad(url) },
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("다시 열기")
                    }
                }
                Spacer(Modifier.padding(horizontal = 4.dp))
                Button(
                    onClick = onContinue,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = JiniColors.Mint,
                        contentColor = Color(0xFF00251F),
                    ),
                ) {
                    Text("확인 완료 · 이어서 진행")
                }
            }
        }
    }
}
