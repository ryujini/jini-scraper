package com.jinisoft.jiniscraper

import android.Manifest
import android.content.Intent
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jinisoft.jiniscraper.data.ExternalNetwork
import com.jinisoft.jiniscraper.data.QueryMemory
import com.jinisoft.jiniscraper.data.SettingsStore
import com.jinisoft.jiniscraper.data.ThemeMode
import com.jinisoft.jiniscraper.fichier.FichierCenter
import com.jinisoft.jiniscraper.fichier.FichierRequest
import com.jinisoft.jiniscraper.ui.FichierScreen
import com.jinisoft.jiniscraper.ui.LinkViewerScreen
import com.jinisoft.jiniscraper.ui.SettingsScreen
import com.jinisoft.jiniscraper.ui.theme.DarkPalette
import com.jinisoft.jiniscraper.ui.theme.JiniScraperTheme
import com.jinisoft.jiniscraper.ui.theme.LightPalette
import com.jinisoft.jiniscraper.update.InstallOutcome
import com.jinisoft.jiniscraper.update.UpdateBus
import com.jinisoft.jiniscraper.update.UpdateManager
import com.jinisoft.jiniscraper.update.UpdateService

/**
 * 지니스크랩의 유일한 화면(1fichier 주소 추출).
 *
 * 뒤쪽에는 WebView 하나를 항상 띄워 두고(동적 처리·사람 확인 쿠키 공유용), 그 위에 화면을 그립니다.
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
            val context = LocalContext.current
            val store = remember { SettingsStore(context) }
            var themeMode by rememberSaveable { mutableStateOf(store.themeMode()) }
            val dark = themeMode == ThemeMode.DARK

            LaunchedEffect(dark) {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
                val barColor = android.graphics.Color.parseColor(if (dark) "#070D14" else "#F4F8FA")
                @Suppress("DEPRECATION")
                window.statusBarColor = barColor
                @Suppress("DEPRECATION")
                window.navigationBarColor = barColor
                window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(barColor))
            }

            JiniScraperTheme(darkTheme = dark) {
                val state by FichierCenter.state.collectAsStateWithLifecycle()
                val externalAllowed by ExternalNetwork.allowed.collectAsStateWithLifecycle()
                val updateState by UpdateBus.state.collectAsStateWithLifecycle()
                val updateManager = remember { UpdateManager(context) }
                var showSettings by rememberSaveable { mutableStateOf(false) }
                var viewerUrl by rememberSaveable { mutableStateOf<String?>(null) }

                // 입력란 기본값: 지난번에 돌린 조건이 있으면 그대로, 없으면 기억해 둔 값·테스트용 기본값.
                val memory = remember { store.lastQuery() }
                var address by rememberSaveable {
                    mutableStateOf(
                        state.request?.address
                            ?: memory.address.ifBlank { FichierRequest.DEFAULT_ADDRESS },
                    )
                }
                var keyword by rememberSaveable {
                    mutableStateOf(
                        state.request?.keyword
                            ?: memory.keyword.ifBlank { FichierRequest.DEFAULT_KEYWORD },
                    )
                }
                var count by rememberSaveable {
                    mutableStateOf(state.request?.maxItems?.toString() ?: memory.count)
                }
                var filter by rememberSaveable { mutableStateOf(memory.filter) }

                LaunchedEffect(address, keyword, count, filter) {
                    store.setLastQuery(
                        QueryMemory(address = address, keyword = keyword, count = count, filter = filter),
                    )
                }

                val notificationPermission = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission(),
                ) { /* 거절해도 추출은 그대로 진행됩니다. */ }

                fun askNotificationPermission() {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!granted) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }

                // 앱을 열 때마다 새 버전을 조용히 확인하고 미리 받아 둡니다(인터넷 허용일 때만).
                LaunchedEffect(Unit) {
                    if (ExternalNetwork.isAllowed()) UpdateService.checkAndDownload(context)
                }

                BackHandler(enabled = showSettings || viewerUrl != null) {
                    when {
                        viewerUrl != null -> viewerUrl = null
                        showSettings -> showSettings = false
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(if (dark) DarkPalette.background else LightPalette.background),
                ) {
                    // 동적 처리용 WebView — 화면에는 보이지 않게 두고, 같은 쿠키를 씁니다.
                    AndroidView(
                        factory = { ctx -> WebView(ctx).also { view -> app.dynamicSource.attach(view) } },
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = 0f },
                    )

                    when {
                        viewerUrl != null -> LinkViewerScreen(
                            url = viewerUrl.orEmpty(),
                            onClose = { viewerUrl = null },
                        )

                        showSettings -> Surface(
                            color = if (dark) DarkPalette.background else LightPalette.background,
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            SettingsScreen(
                                themeMode = themeMode,
                                onThemeChange = { mode ->
                                    themeMode = mode
                                    store.setThemeMode(mode)
                                },
                                externalNetworkAllowed = externalAllowed,
                                onExternalNetworkChange = { allowed ->
                                    ExternalNetwork.setAllowed(context, allowed)
                                    if (!allowed) {
                                        FichierCenter.stop()
                                        app.dynamicSource.clear()
                                        runCatching {
                                            context.stopService(Intent(context, UpdateService::class.java))
                                        }
                                        UpdateBus.idle()
                                    }
                                },
                                onBack = { showSettings = false },
                            )
                        }

                        else -> FichierScreen(
                            state = state,
                            address = address,
                            keyword = keyword,
                            count = count,
                            filter = filter,
                            onAddressChange = { address = it },
                            onKeywordChange = { keyword = it },
                            onCountChange = { count = it },
                            onFilterChange = { filter = it },
                            onStart = {
                                askNotificationPermission()
                                FichierCenter.start(
                                    FichierRequest(
                                        address = address,
                                        keyword = keyword,
                                        maxItems = count.trim().toIntOrNull()
                                            ?.takeIf { it > 0 }
                                            ?.coerceAtMost(FichierRequest.MAX_ITEMS_LIMIT),
                                    ),
                                )
                            },
                            onStop = { FichierCenter.stop() },
                            onClear = { FichierCenter.clear() },
                            onOpenSettings = { showSettings = true },
                            onOpenLink = { link -> viewerUrl = link },
                            onRetryItem = { id -> FichierCenter.retryItem(id) },
                            onRetryManual = { FichierCenter.retryManual() },
                        )
                    }
                }

                // 백그라운드로 받아 둔 새 버전이 준비되면 앱 안에서 바로 설치할지 묻습니다.
                val readyVersion = updateState.readyVersion
                if (readyVersion != null) {
                    UpdateReadyDialog(
                        version = readyVersion,
                        onInstall = {
                            val file = UpdateManager.downloadedFile(context, readyVersion)
                            if (file == null) {
                                UpdateBus.idle()
                                return@UpdateReadyDialog
                            }
                            when (val outcome = updateManager.install(file)) {
                                is InstallOutcome.Launched -> UpdateBus.consume()
                                is InstallOutcome.NeedsPermission -> {
                                    updateManager.openInstallPermissionSettings()
                                    UpdateBus.consume()
                                }
                                is InstallOutcome.Failed -> UpdateBus.fail(outcome.message)
                            }
                        },
                        onLater = {
                            UpdateManager.defer(context, readyVersion)
                            UpdateBus.consume()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun UpdateReadyDialog(version: String, onInstall: () -> Unit, onLater: () -> Unit) {
    AlertDialog(
        onDismissRequest = { },
        title = { Text("새 버전 v$version 준비됨") },
        text = {
            Text(
                "새 버전을 미리 받아 두었습니다. 지금 바로 업데이트할까요?\n" +
                    "'나중에'를 누르면 이 버전은 다시 묻지 않습니다.",
            )
        },
        confirmButton = {
            Button(
                onClick = onInstall,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text("지금 설치")
            }
        },
        dismissButton = {
            TextButton(onClick = onLater) { Text("나중에") }
        },
    )
}
