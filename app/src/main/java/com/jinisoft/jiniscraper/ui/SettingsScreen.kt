package com.jinisoft.jiniscraper.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jinisoft.jiniscraper.BuildConfig
import com.jinisoft.jiniscraper.data.ExternalNetwork
import com.jinisoft.jiniscraper.data.ScrapeSettingsSpec
import com.jinisoft.jiniscraper.data.SettingsStore
import com.jinisoft.jiniscraper.data.ThemeMode
import com.jinisoft.jiniscraper.scraper.ScrapeCenter
import com.jinisoft.jiniscraper.ui.theme.JiniColors
import com.jinisoft.jiniscraper.update.InstallOutcome
import com.jinisoft.jiniscraper.update.UpdateManager
import com.jinisoft.jiniscraper.update.UpdateStatus
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun SettingsScreen(
    themeMode: ThemeMode,
    onThemeChange: (ThemeMode) -> Unit,
    externalNetworkAllowed: Boolean,
    onExternalNetworkChange: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val manager = remember { UpdateManager(context) }
    val store = remember { SettingsStore(context) }

    var checking by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<UpdateStatus?>(null) }
    var downloading by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableStateOf(0f) }
    var downloadedFile by remember { mutableStateOf<File?>(null) }
    var note by remember { mutableStateOf<String?>(null) }

    var maxLinks by remember { mutableStateOf(store.maxSearchLinks()) }
    var followLinks by remember { mutableStateOf(store.followLinks()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = "뒤로", tint = JiniColors.OnDark)
                }
                Text("설정", style = MaterialTheme.typography.titleLarge)
            }
        }

        item {
            SectionCard(title = "앱 정보") {
                Text("지니스크랩", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "현재 버전 v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.bodySmall,
                    color = JiniColors.Muted,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = BuildConfig.APPLICATION_ID,
                    style = MaterialTheme.typography.bodySmall,
                    color = JiniColors.Muted,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "해당 검색 결과는 서버에 저장하지 않습니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = JiniColors.Mint,
                )
            }
        }

        item {
            SectionCard(title = "화면 테마") {
                SegmentedRow(
                    options = listOf(
                        ThemeMode.LIGHT to "기본(라이트)",
                        ThemeMode.DARK to "다크",
                    ),
                    selected = themeMode,
                    onSelect = onThemeChange,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "고르는 즉시 화면에 반영되고 기기에 저장됩니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = JiniColors.Muted,
                )
            }
        }

        item {
            SectionCard(title = "외부 인터넷 연결") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("외부 인터넷 연결 허용", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "끄면 스크랩·검색·업데이트 확인을 비롯한 모든 바깥 연결을 막습니다. " +
                                "저장된 결과 보기, 테마 변경, 주소 목록 관리는 그대로 됩니다.",
                            style = MaterialTheme.typography.bodySmall,
                            color = JiniColors.Muted,
                        )
                    }
                    androidx.compose.material3.Switch(
                        checked = externalNetworkAllowed,
                        onCheckedChange = onExternalNetworkChange,
                        colors = androidx.compose.material3.SwitchDefaults.colors(
                            checkedThumbColor = JiniColors.OnMint,
                            checkedTrackColor = JiniColors.Mint,
                            uncheckedThumbColor = JiniColors.Muted,
                            uncheckedTrackColor = JiniColors.SurfaceHigh,
                        ),
                    )
                }
                if (!externalNetworkAllowed) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = ExternalNetwork.BLOCKED_MESSAGE,
                        style = MaterialTheme.typography.bodySmall,
                        color = JiniColors.Amber,
                    )
                }
            }
        }

        item {
            SectionCard(title = "최신 업데이트") {
                when (val current = status) {
                    is UpdateStatus.Newer -> {
                        Text(
                            text = "새 버전 v${current.release.versionName}",
                            style = MaterialTheme.typography.titleMedium,
                            color = JiniColors.Mint,
                        )
                        Text(
                            text = "지금 쓰는 버전 v${current.current}",
                            style = MaterialTheme.typography.bodySmall,
                            color = JiniColors.Muted,
                        )
                        if (current.release.notes.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = current.release.notes,
                                style = MaterialTheme.typography.bodySmall,
                                color = JiniColors.OnDark,
                                maxLines = 5,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        if (downloading) {
                            LinearProgressIndicator(
                                progress = { downloadProgress.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp),
                                color = JiniColors.Mint,
                                trackColor = JiniColors.SurfaceHigh,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "내려받는 중 ${(downloadProgress * 100).toInt()}%",
                                style = MaterialTheme.typography.bodySmall,
                                color = JiniColors.Muted,
                            )
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                val file = downloadedFile
                                if (file != null && file.exists()) {
                                    Button(
                                        onClick = {
                                            when (val outcome = manager.install(file)) {
                                                is InstallOutcome.Launched ->
                                                    note = "설치 화면을 열었습니다. 화면 안내대로 설치해 주세요."
                                                is InstallOutcome.NeedsPermission -> {
                                                    note = "'알 수 없는 앱 설치'를 허용한 뒤 다시 눌러 주세요."
                                                    manager.openInstallPermissionSettings()
                                                }
                                                is InstallOutcome.Failed -> note = outcome.message
                                            }
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = JiniColors.Amber,
                                            contentColor = JiniColors.OnAmber,
                                        ),
                                    ) {
                                        Text("지금 설치")
                                    }
                                } else {
                                    Button(
                                        onClick = {
                                            val release = current.release
                                            if (release.apkUrl == null) {
                                                note = "릴리스에 APK 파일이 없습니다. 릴리스 페이지에서 받아 주세요."
                                                return@Button
                                            }
                                            scope.launch {
                                                downloading = true
                                                downloadProgress = 0f
                                                note = null
                                                try {
                                                    downloadedFile = manager.download(release) { done, total ->
                                                        if (total > 0) downloadProgress = done.toFloat() / total
                                                    }
                                                    UpdateManager.rememberReady(context, release.versionName)
                                                    note = "다운로드가 끝났습니다. '지금 설치'를 눌러 주세요."
                                                } catch (e: Exception) {
                                                    note = "다운로드하지 못했습니다: " + (e.message ?: "알 수 없는 오류")
                                                } finally {
                                                    downloading = false
                                                }
                                            }
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        enabled = !downloading,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = JiniColors.Mint,
                                            contentColor = JiniColors.OnMint,
                                        ),
                                    ) {
                                        Text("새 버전 내려받기")
                                    }
                                }
                                OutlinedButton(
                                    onClick = { manager.openReleasePage(current.release.pageUrl) },
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Text("릴리스 페이지")
                                }
                            }
                        }
                    }

                    is UpdateStatus.Latest -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Check, contentDescription = null, tint = JiniColors.Mint)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "이미 최신 버전입니다 (v${current.current})",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }

                    is UpdateStatus.Unknown -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Info, contentDescription = null, tint = JiniColors.Amber)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = current.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = JiniColors.Muted,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = { manager.openReleasePage(BuildConfig.RELEASE_PAGE_URL) }) {
                            Text("릴리스 페이지 열기", color = JiniColors.Mint)
                        }
                    }

                    null -> {
                        Text(
                            text = "버튼을 누르면 GitHub 최신 릴리스와 지금 버전을 비교합니다.",
                            style = MaterialTheme.typography.bodySmall,
                            color = JiniColors.Muted,
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        scope.launch {
                            checking = true
                            note = null
                            downloadedFile = null
                            status = manager.check(BuildConfig.VERSION_NAME)
                            checking = false
                        }
                    },
                    enabled = !checking && !downloading,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = JiniColors.SurfaceHigh,
                        contentColor = JiniColors.OnDark,
                    ),
                ) {
                    if (checking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = JiniColors.Mint,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("확인하는 중")
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("최신 버전 확인")
                    }
                }

                note?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = JiniColors.Amber)
                }
            }
        }

        item {
            SectionCard(title = "스크랩 기본값") {
                Text("한 번에 살펴볼 검색 링크 수", style = MaterialTheme.typography.labelMedium, color = JiniColors.Muted)
                Spacer(Modifier.height(6.dp))
                SegmentedRow(
                    options = ScrapeSettingsSpec.MAX_LINK_OPTIONS.map { it to "${it}개" },
                    selected = maxLinks,
                    onSelect = {
                        maxLinks = it
                        store.setMaxSearchLinks(it)
                        ScrapeCenter.updateOptions(store.scrapeOptions())
                    },
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("검색 링크 내부까지 들어가기", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "다운로드 링크까지 찾을지 정합니다.",
                            style = MaterialTheme.typography.bodySmall,
                            color = JiniColors.Muted,
                        )
                    }
                    androidx.compose.material3.Switch(
                        checked = followLinks,
                        onCheckedChange = {
                            followLinks = it
                            store.setFollowLinks(it)
                            ScrapeCenter.updateOptions(store.scrapeOptions())
                        },
                        colors = androidx.compose.material3.SwitchDefaults.colors(
                            checkedThumbColor = JiniColors.OnMint,
                            checkedTrackColor = JiniColors.Mint,
                            uncheckedThumbColor = JiniColors.Muted,
                            uncheckedTrackColor = JiniColors.SurfaceHigh,
                        ),
                    )
                }
            }
        }

        item {
            SectionCard(title = "알림과 백그라운드") {
                Text(
                    "스크랩이 시작되면 상태바에 진행 상황이 뜨고, 알림의 '중지' 버튼으로 멈출 수 있습니다. " +
                        "앱을 내리거나 화면을 꺼도 작업은 끝까지 이어집니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = JiniColors.Muted,
                )
            }
        }

        item {
            SectionCard(title = "만든 곳") {
                Text(
                    "지니소프트 · github.com/ryujini/jini-scraper",
                    style = MaterialTheme.typography.bodySmall,
                    color = JiniColors.Muted,
                )
            }
        }

        item {
            TextButton(
                onClick = {
                    manager.openReleasePage(BuildConfig.RELEASE_PAGE_URL)
                    Toast.makeText(context, "릴리스 페이지를 엽니다", Toast.LENGTH_SHORT).show()
                },
            ) {
                Text("GitHub에서 소스 보기", color = JiniColors.Mint)
            }
        }
    }
}
