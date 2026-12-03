package com.jinisoft.jiniscraper.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jinisoft.jiniscraper.BuildConfig
import com.jinisoft.jiniscraper.core.DownloadLink
import com.jinisoft.jiniscraper.core.LinkKind
import com.jinisoft.jiniscraper.core.ProcessMode
import com.jinisoft.jiniscraper.core.ResultFilter
import com.jinisoft.jiniscraper.core.ResultFormatter
import com.jinisoft.jiniscraper.core.ResultKind
import com.jinisoft.jiniscraper.core.ScrapeOptions
import com.jinisoft.jiniscraper.core.ScrapeProgress
import com.jinisoft.jiniscraper.core.ScrapeRequest
import com.jinisoft.jiniscraper.core.ScrapeResult
import com.jinisoft.jiniscraper.core.SearchLink
import com.jinisoft.jiniscraper.core.TargetKind
import com.jinisoft.jiniscraper.core.VideoDetector
import com.jinisoft.jiniscraper.data.ExternalNetwork
import com.jinisoft.jiniscraper.data.UrlHistoryStore
import com.jinisoft.jiniscraper.scraper.ScrapePhase
import com.jinisoft.jiniscraper.scraper.ScrapeState
import com.jinisoft.jiniscraper.ui.theme.JiniColors

@Composable
fun MainScreen(
    state: ScrapeState,
    scrapeOptions: ScrapeOptions,
    externalNetworkAllowed: Boolean,
    onStart: (ScrapeRequest) -> Unit,
    onStop: () -> Unit,
    onClear: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLink: (String) -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val focus = LocalFocusManager.current
    val snackbar = remember { SnackbarHostState() }
    val urlHistoryStore = remember { UrlHistoryStore(context) }

    var targetKind by rememberSaveable { mutableStateOf(TargetKind.GOOGLE) }
    var keyword by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf(ProcessMode.AUTO) }
    var followLinks by rememberSaveable { mutableStateOf(true) }
    var maxLinks by rememberSaveable { mutableStateOf(ScrapeRequest.DEFAULT_MAX_LINKS) }
    var collectKind by rememberSaveable { mutableStateOf(ResultKind.ALL) }
    var targetText by rememberSaveable { mutableStateOf("20") }
    var depth by rememberSaveable { mutableStateOf(2) }
    var error by remember { mutableStateOf<String?>(null) }
    var resultKind by rememberSaveable { mutableStateOf(ResultKind.ALL) }
    var urlHistory by remember { mutableStateOf(urlHistoryStore.list()) }

    val busy = state.isActive
    val result = state.result ?: state.partialResult
    val visibleLinks = if (result != null) ResultFilter.apply(result, resultKind) else emptyList()

    fun copy(text: String, message: String) {
        runCatching { clipboard.setText(AnnotatedString(text)) }
            .onSuccess { Toast.makeText(context, message, Toast.LENGTH_SHORT).show() }
            .onFailure { Toast.makeText(context, "복사하지 못했습니다", Toast.LENGTH_SHORT).show() }
    }

    fun open(target: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)))
        }.onFailure {
            Toast.makeText(context, "이 주소를 열 수 있는 앱이 없습니다", Toast.LENGTH_SHORT).show()
        }
    }

    fun startNow() {
        if (!ExternalNetwork.isAllowed()) {
            error = ExternalNetwork.BLOCKED_MESSAGE
            return
        }
        val problem = when {
            (targetKind == TargetKind.GOOGLE || targetKind == TargetKind.NAVER) && keyword.isBlank() ->
                "검색할 키워드를 넣어 주세요"
            targetKind == TargetKind.URL && !url.trim().startsWith("http") ->
                "주소는 https:// 로 시작해야 합니다"
            else -> null
        }
        if (problem != null) {
            error = problem
            return
        }
        error = null
        resultKind = collectKind
        if (targetKind == TargetKind.URL) {
            // 직접 입력해 조회한 주소는 주소 콤보에 남겨 둡니다.
            urlHistory = urlHistoryStore.add(url.trim())
        }
        onStart(
            ScrapeRequest(
                targetKind = targetKind,
                url = if (targetKind == TargetKind.URL) url.trim() else keyword.trim(),
                keyword = keyword.trim(),
                mode = mode,
                followSearchLinks = followLinks,
                maxSearchLinks = maxLinks,
                targetCount = targetText.trim().toIntOrNull() ?: 0,
                collectKind = collectKind,
                maxDepth = depth,
            ),
        )
    }

    Scaffold(
        containerColor = JiniColors.Background,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                BrandHeader(
                    title = "지니스크랩",
                    subtitle = "검색 링크부터 다운로드 주소까지 · v${BuildConfig.VERSION_NAME}",
                    trailing = {
                        IconButton(onClick = onOpenSettings) {
                            Icon(Icons.Filled.Settings, contentDescription = "설정", tint = JiniColors.Muted)
                        }
                    },
                )
            }

            if (!externalNetworkAllowed) {
                item {
                    SectionCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Info, contentDescription = null, tint = JiniColors.Amber)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = ExternalNetwork.BLOCKED_MESSAGE,
                                style = MaterialTheme.typography.titleMedium,
                                color = JiniColors.Amber,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "설정에서 '외부 인터넷 연결 허용'을 켜면 검색·다운로드·업데이트를 다시 쓸 수 있습니다. " +
                                "저장된 결과 보기, 테마 변경, 주소 목록 관리는 지금도 그대로 됩니다.",
                            style = MaterialTheme.typography.bodySmall,
                            color = JiniColors.Muted,
                        )
                    }
                }
            }

            item { TargetCard(targetKind = targetKind, enabled = !busy, onSelect = { targetKind = it }) }

            item {
                SectionCard(title = if (targetKind == TargetKind.URL) "주소와 키워드" else "검색 키워드") {
                    if (targetKind == TargetKind.URL) {
                        // 직접 URL 모드: 주소가 위, 키워드가 아래.
                        UrlField(
                            url = url,
                            history = urlHistory,
                            enabled = !busy,
                            onUrlChange = { url = it },
                            onPick = { picked ->
                                url = picked
                                error = null
                            },
                            onDelete = { target -> urlHistory = urlHistoryStore.remove(target) },
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "게시판·검색 페이지 등 원하는 주소를 넣으면 그 안의 링크를 모읍니다.",
                            style = MaterialTheme.typography.bodySmall,
                            color = JiniColors.Muted,
                        )
                        Spacer(Modifier.height(12.dp))
                        Text("키워드(선택)", style = MaterialTheme.typography.labelMedium, color = JiniColors.Muted)
                        Spacer(Modifier.height(6.dp))
                    }

                    OutlinedTextField(
                        value = keyword,
                        onValueChange = { keyword = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        enabled = !busy,
                        placeholder = {
                            Text("예: 삼성전자", color = JiniColors.Muted)
                        },
                        supportingText = {
                            Text(
                                text = if (targetKind == TargetKind.URL) {
                                    "비워도 되고, 넣으면 그 말이 들어간 링크만 남깁니다."
                                } else {
                                    "2개 이상: 공백=모두 포함(교집합), 쉼표(,)=하나라도 포함(합집합)"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = JiniColors.Muted,
                            )
                        },
                        leadingIcon = {
                            Icon(Icons.Filled.Search, contentDescription = null, tint = JiniColors.Muted)
                        },
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        // 입력 중에는 아무것도 시작하지 않습니다. '스크랩 시작'을 눌러야만 돕니다.
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                            onSearch = { focus.clearFocus() },
                        ),
                        colors = fieldColors(),
                    )
                }
            }

            item {
                SectionCard(title = "검색 조건") {
                    Text("탐색 깊이", style = MaterialTheme.typography.labelMedium, color = JiniColors.Muted)
                    Spacer(Modifier.height(6.dp))
                    SegmentedRow(
                        options = (1..5).map { it to "${it}단계" },
                        selected = depth,
                        enabled = !busy,
                        onSelect = { depth = it },
                    )
                    Text(
                        text = if (depth == 1) {
                            "1단계는 지금 페이지에서만 링크를 찾고, 그 안으로는 들어가지 않습니다."
                        } else {
                            "${depth}단계까지 들어가며 링크를 찾습니다. 페이지가 많을수록 오래 걸립니다."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = JiniColors.Muted,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("추출 종류", style = MaterialTheme.typography.labelMedium, color = JiniColors.Muted)
                    Spacer(Modifier.height(6.dp))
                    SegmentedRow(
                        options = ResultKind.values().map { it to it.shortLabel },
                        selected = collectKind,
                        enabled = !busy,
                        onSelect = { collectKind = it },
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("목표 추출 건수", style = MaterialTheme.typography.labelMedium, color = JiniColors.Muted)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = targetText,
                        onValueChange = { input ->
                            targetText = input.filter { it.isDigit() }.take(4)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        enabled = !busy,
                        placeholder = { Text("예: 20", color = JiniColors.Muted) },
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done,
                        ),
                        colors = fieldColors(),
                    )
                    Text(
                        text = "이 건수에 도달하면 남은 페이지는 살펴보지 않고 바로 마칩니다. " +
                            "0 또는 빈칸이면 제한 없음.",
                        style = MaterialTheme.typography.bodySmall,
                        color = JiniColors.Muted,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }

            item {
                SectionCard(title = "페이지 처리 방식") {
                    SegmentedRow(
                        options = listOf(
                            ProcessMode.AUTO to "자동",
                            ProcessMode.STATIC to "정적",
                            ProcessMode.DYNAMIC to "동적",
                        ),
                        selected = mode,
                        enabled = !busy,
                        onSelect = { mode = it },
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = when (mode) {
                            ProcessMode.AUTO -> "정적으로 먼저 받아 보고, 자바스크립트로 그려지는 페이지면 WebView로 다시 읽습니다."
                            ProcessMode.STATIC -> "OkHttp + Jsoup. 빠르지만 스크립트로 늦게 뜨는 링크는 놓칠 수 있습니다."
                            ProcessMode.DYNAMIC -> "WebView로 실제 화면을 그린 뒤 읽습니다. 느리지만 동적 페이지에 강합니다."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = JiniColors.Muted,
                    )
                }
            }

            item {
                SectionCard(title = "옵션") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("검색 링크 내부까지 들어가기", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "끄면 검색 링크만 모으고, 켜면 그 링크 안의 다운로드 주소까지 찾습니다.",
                                style = MaterialTheme.typography.bodySmall,
                                color = JiniColors.Muted,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Switch(
                            checked = followLinks,
                            onCheckedChange = { followLinks = it },
                            enabled = !busy,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = JiniColors.OnMint,
                                checkedTrackColor = JiniColors.Mint,
                                uncheckedThumbColor = JiniColors.Muted,
                                uncheckedTrackColor = JiniColors.SurfaceHigh,
                            ),
                        )
                    }
                    if (followLinks) {
                        Spacer(Modifier.height(12.dp))
                        Text("한 번에 살펴볼 검색 링크 수", style = MaterialTheme.typography.labelMedium, color = JiniColors.Muted)
                        Spacer(Modifier.height(6.dp))
                        SegmentedRow(
                            options = listOf(10, 20, 30, 50).map { it to "${it}개" },
                            selected = maxLinks,
                            enabled = !busy,
                            onSelect = { maxLinks = it },
                        )
                    }
                }
            }

            item {
                if (state.isActive) {
                    Button(
                        onClick = onStop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = JiniColors.SurfaceHigh,
                            contentColor = JiniColors.Danger,
                        ),
                        border = BorderStroke(1.dp, JiniColors.Outline),
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("스크랩 중지", style = MaterialTheme.typography.titleMedium)
                    }
                } else {
                    Button(
                        onClick = { startNow() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = JiniColors.Mint,
                            contentColor = JiniColors.OnMint,
                        ),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("스크랩 시작", style = MaterialTheme.typography.titleMedium)
                    }
                }
                error?.let {
                    Text(
                        text = it,
                        color = JiniColors.Danger,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }

            if (state.isActive) {
                item {
                    ProgressCard(
                        state = state,
                        maxLinks = scrapeOptions.maxSearchLinks,
                    )
                }
            }

            if (state.phase == ScrapePhase.FAILED || state.phase == ScrapePhase.STOPPED) {
                item {
                    SectionCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Info, contentDescription = null, tint = JiniColors.Amber)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = state.message ?: "스크랩을 마치지 못했습니다",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { startNow() },
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("다시 시작")
                            }
                            if (state.result != null || state.partialResult != null) {
                                TextButton(onClick = onClear) { Text("결과 지우기") }
                            }
                        }
                    }
                }
            }

            if (result != null) {
                item {
                    ResultSummary(
                        result = result,
                        live = state.isActive,
                        selectedKind = resultKind,
                        onSelectKind = { resultKind = it },
                        onCopyAll = { copy(ResultFormatter.toPlainText(result), "전체 링크를 복사했습니다") },
                        onShare = {
                            val share = Intent(Intent.ACTION_SEND)
                                .setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, ResultFormatter.toPlainText(result))
                            runCatching {
                                context.startActivity(Intent.createChooser(share, "스크랩 결과 공유"))
                            }
                        },
                        onClear = onClear,
                    )
                }

                if (visibleLinks.isEmpty()) {
                    item {
                        Text(
                            text = if (resultKind == ResultKind.ALL) {
                                "링크를 찾지 못했습니다. 페이지가 동적이라면 '동적'으로 바꿔 다시 시도해 보세요."
                            } else {
                                "'${resultKind.label}'에 해당하는 링크가 없습니다. 위 콤보에서 다른 종류를 골라 보세요."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = JiniColors.Muted,
                        )
                    }
                }

                items(visibleLinks, key = { it.url }) { link ->
                    SearchLinkCard(
                        link = link,
                        onCopy = { copy(it, "주소를 복사했습니다") },
                        onOpen = onOpenLink,
                    )
                }
            }

            item {
                Text(
                    text = "해당 검색 결과는 서버에 저장하지 않습니다. 결과는 이 기기 안에만 남습니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = JiniColors.Muted,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Text(
                    text = "범용 스크래핑 도구입니다. 저작권과 사이트 이용 규칙을 지켜 사용해 주세요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = JiniColors.Muted.copy(alpha = 0.75f),
                    modifier = Modifier.padding(top = 6.dp, bottom = 24.dp),
                )
            }
        }
    }
}

/** 직접 입력한 주소 칸 — 최근 주소 콤보와 지우기 버튼을 함께 둡니다. */
@Composable
private fun UrlField(
    url: String,
    history: List<String>,
    enabled: Boolean,
    onUrlChange: (String) -> Unit,
    onPick: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    Box {
        OutlinedTextField(
            value = url,
            onValueChange = onUrlChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            enabled = enabled,
            placeholder = {
                Text("https://example.com/board/list", color = JiniColors.Muted)
            },
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                onDone = { focus.clearFocus() },
            ),
            trailingIcon = {
                IconButton(
                    onClick = { if (enabled) expanded = true },
                    enabled = enabled,
                ) {
                    Icon(
                        Icons.Filled.ArrowDropDown,
                        contentDescription = "최근 주소 보기",
                        tint = JiniColors.Mint,
                    )
                }
            },
            colors = fieldColors(),
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (history.isEmpty()) {
                DropdownMenuItem(
                    text = { Text("저장된 주소가 없습니다", color = JiniColors.Muted) },
                    onClick = { expanded = false },
                )
            } else {
                history.forEach { item ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = item,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = JiniColors.OnDark,
                            )
                        },
                        onClick = {
                            onPick(item)
                            expanded = false
                        },
                        trailingIcon = {
                            IconButton(onClick = { onDelete(item) }) {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = "주소 삭제",
                                    tint = JiniColors.Danger,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TargetCard(targetKind: TargetKind, enabled: Boolean, onSelect: (TargetKind) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = Color.Transparent,
    ) {
        Box(
            modifier = Modifier.background(Brush.linearGradient(JiniColors.BrandGradient)),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "스크랩 대상",
                    style = MaterialTheme.typography.labelMedium,
                    color = JiniColors.Mint,
                )
                Spacer(Modifier.height(10.dp))
                SegmentedRow(
                    options = listOf(
                        TargetKind.GOOGLE to "Google 검색",
                        TargetKind.NAVER to "네이버 검색",
                        TargetKind.URL to "직접 URL",
                    ),
                    selected = targetKind,
                    enabled = enabled,
                    onSelect = onSelect,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = when (targetKind) {
                        TargetKind.GOOGLE -> "키워드로 구글 검색 결과를 모으고, 그 안의 링크를 찾습니다."
                        TargetKind.NAVER -> "키워드로 네이버 뉴스 검색 결과와 기사 링크를 모읍니다."
                        TargetKind.URL -> "게시판·자료실 등 원하는 페이지의 링크를 모읍니다."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = JiniColors.Muted,
                )
            }
        }
    }
}

@Composable
private fun ProgressCard(state: ScrapeState, maxLinks: Int) {
    val progress = state.progress
    SectionCard(title = "진행 상황") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = JiniColors.Mint,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = progress?.message ?: "시작하는 중입니다",
                style = MaterialTheme.typography.bodyMedium,
                color = JiniColors.OnDark,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        progress?.currentUrl?.let { current ->
            Spacer(Modifier.height(6.dp))
            Text(
                text = current,
                style = MaterialTheme.typography.bodySmall,
                color = JiniColors.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(12.dp))
        if (progress != null && progress.total > 0) {
            LinearProgressIndicator(
                progress = { (progress.collected.toFloat() / progress.total).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
                color = JiniColors.Mint,
                trackColor = JiniColors.SurfaceHigh,
            )
        } else {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
                color = JiniColors.Mint,
                trackColor = JiniColors.SurfaceHigh,
            )
        }
        Spacer(Modifier.height(12.dp))
        // 검색 링크 상한은 단계에 따라 비어 있을 수 있으니, 값이 있을 때만 보여 줍니다.
        val searchLimit = progress?.total?.takeIf { it > 0 } ?: maxLinks
        val foundLinks = progress?.collected ?: 0
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InfoChip("검색 링크 ${searchLimit}개까지")
            if (progress?.stage == ScrapeProgress.Stage.DOWNLOADS) {
                InfoChip("다운로드 ${foundLinks}개", color = JiniColors.Amber)
            } else {
                // 페이지를 여는 중에도 찾은 링크 수가 실시간으로 늘어납니다.
                InfoChip("찾은 링크 ${foundLinks}개", color = JiniColors.Amber)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "알림을 내려도 스크랩은 계속됩니다. 상태바에서 진행 상황을 볼 수 있어요.",
            style = MaterialTheme.typography.bodySmall,
            color = JiniColors.Muted,
        )
    }
}

@Composable
private fun ResultSummary(
    result: ScrapeResult,
    live: Boolean,
    selectedKind: ResultKind,
    onSelectKind: (ResultKind) -> Unit,
    onCopyAll: () -> Unit,
    onShare: () -> Unit,
    onClear: () -> Unit,
) {
    SectionCard(title = "결과") {
        Text(result.targetLabel, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (live) {
                InfoChip("지금까지 수집 · 진행 중", color = JiniColors.Mint)
            }
            InfoChip("검색 링크 ${result.links.size}")
            InfoChip("전체 ${result.fileCount}", color = JiniColors.OnDark)
            InfoChip("다운로드 ${result.downloadCount}", color = JiniColors.Amber)
            InfoChip("동영상 ${result.videoCount}", color = JiniColors.Video)
            InfoChip("뉴스 ${result.newsCount}", color = JiniColors.News)
            InfoChip("사진 ${result.imageCount}", color = JiniColors.Image)
            InfoChip("기타 ${result.otherCount}", color = JiniColors.Muted)
            if (result.adSkipped > 0) {
                InfoChip("광고 ${result.adSkipped} 제외", color = JiniColors.Muted)
            }
        }
        // 단계별 수집 통계 — 방문·수집·중복·실패를 한 줄로 보여 줍니다.
        val stats = result.stats
        if (stats.pagesVisited > 0 || stats.contentsCollected > 0 || stats.failedPages > 0) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = buildString {
                    if (stats.searchResults > 0) append("검색 결과 ${stats.searchResults}건 · ")
                    append("방문 ${stats.pagesVisited}곳 · 내용 ${stats.contentsCollected}곳 · ")
                    append("중복 ${stats.duplicatesRemoved} · 실패 ${stats.failedPages}")
                },
                style = MaterialTheme.typography.bodySmall,
                color = JiniColors.Muted,
            )
        }
        Spacer(Modifier.height(12.dp))
        Text("종류별 보기", style = MaterialTheme.typography.labelMedium, color = JiniColors.Muted)
        Spacer(Modifier.height(6.dp))
        KindComboBox(
            selected = selectedKind,
            counts = { kind -> ResultFilter.count(result, kind) },
            onSelect = onSelectKind,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onCopyAll,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = JiniColors.Mint,
                    contentColor = JiniColors.OnMint,
                ),
            ) {
                Text("전체 링크 복사")
            }
            OutlinedButton(onClick = onShare, shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("텍스트 공유")
            }
            if (!live) {
                TextButton(onClick = onClear) {
                    Text("결과 지우기", color = JiniColors.Muted)
                }
            }
        }
    }
}

/** 다운로드/동영상/전체를 고르는 콤보박스. */
@Composable
private fun KindComboBox(
    selected: ResultKind,
    counts: (ResultKind) -> Int,
    onSelect: (ResultKind) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = JiniColors.SurfaceHigh,
            border = BorderStroke(1.dp, JiniColors.Outline),
            modifier = Modifier.clickable { expanded = true },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${selected.label} · ${counts(selected)}개",
                    style = MaterialTheme.typography.labelLarge,
                    color = JiniColors.OnDark,
                )
                Spacer(Modifier.width(6.dp))
                Icon(
                    Icons.Filled.ArrowDropDown,
                    contentDescription = "종류 선택",
                    tint = JiniColors.Mint,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            ResultKind.values().forEach { kind ->
                DropdownMenuItem(
                    text = {
                        Text(
                            "${kind.label} (${counts(kind)}개)",
                            color = if (kind == selected) JiniColors.Mint else JiniColors.OnDark,
                        )
                    },
                    onClick = {
                        onSelect(kind)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun SearchLinkCard(
    link: SearchLink,
    onCopy: (String) -> Unit,
    onOpen: (String) -> Unit,
) {
    SectionCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpen(link.url) },
        ) {
            Text(
                text = link.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            link.snippet?.takeIf { it.isNotBlank() }?.let { snippet ->
                Spacer(Modifier.height(4.dp))
                Text(
                    text = snippet,
                    style = MaterialTheme.typography.bodySmall,
                    color = JiniColors.Muted,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            link.source?.takeIf { it.isNotBlank() }?.let { source ->
                Text(
                    text = "출처: $source",
                    style = MaterialTheme.typography.bodySmall,
                    color = JiniColors.Muted.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = link.url,
                style = MaterialTheme.typography.bodySmall,
                color = JiniColors.Muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = { onCopy(link.url) },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
            ) {
                Text("복사", color = JiniColors.Mint)
            }
            TextButton(
                onClick = { onOpen(link.url) },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
            ) {
                Text("앱에서 열기", color = JiniColors.Mint)
            }
            Spacer(Modifier.weight(1f))
            if (link.downloads.isNotEmpty()) {
                InfoChip("파일 ${link.downloads.size}", color = JiniColors.Amber)
            }
            if (link.videos.isNotEmpty()) {
                Spacer(Modifier.width(4.dp))
                InfoChip("동영상 ${link.videos.size}", color = JiniColors.Video)
            }
            if (link.news.isNotEmpty()) {
                Spacer(Modifier.width(4.dp))
                InfoChip("뉴스 ${link.news.size}", color = JiniColors.News)
            }
            if (link.images.isNotEmpty()) {
                Spacer(Modifier.width(4.dp))
                InfoChip("사진 ${link.images.size}", color = JiniColors.Image)
            }
            if (link.others.isNotEmpty()) {
                Spacer(Modifier.width(4.dp))
                InfoChip("기타 ${link.others.size}", color = JiniColors.Muted)
            }
        }
        link.links.forEach { item ->
            LinkRow(item = item, onCopy = onCopy, onOpen = onOpen)
        }
        link.note?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = JiniColors.Muted,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun LinkRow(item: DownloadLink, onCopy: (String) -> Unit, onOpen: (String) -> Unit) {
    // '영상 보기'는 실제로 재생되는 영상 링크에만 붙입니다(저장된 옛 결과까지 다시 검사).
    val isVideo = VideoDetector.isPlayable(item)
    val isNews = item.kind == LinkKind.NEWS
    val isImage = item.kind == LinkKind.IMAGE
    val isDownload = item.kind == LinkKind.DOWNLOAD
    val tag = when {
        isVideo -> "동영상"
        isNews -> "뉴스"
        isImage -> "사진"
        isDownload -> "파일"
        else -> "기타"
    }
    val tagColor = when {
        isVideo -> JiniColors.Video
        isNews -> JiniColors.News
        isImage -> JiniColors.Image
        isDownload -> JiniColors.Amber
        else -> JiniColors.Muted
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(JiniColors.SurfaceHigh)
            .clickable { onOpen(item.url) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            InfoChip(text = tag, color = tagColor)
            Spacer(Modifier.width(8.dp))
            Text(
                text = item.label,
                style = MaterialTheme.typography.labelLarge,
                color = JiniColors.OnDark,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = item.url,
            style = MaterialTheme.typography.bodySmall,
            color = JiniColors.Muted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Row {
            TextButton(
                onClick = { onCopy(item.url) },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
            ) {
                Text("복사", color = JiniColors.Mint)
            }
            TextButton(
                onClick = { onOpen(item.url) },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
            ) {
                Text(
                    text = when {
                        isVideo -> "영상 보기"
                        isNews -> "기사 보기"
                        isImage -> "사진 보기"
                        isDownload -> "파일 열기"
                        else -> "링크 열기"
                    },
                    color = JiniColors.Mint,
                )
            }
        }
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = JiniColors.Mint,
    unfocusedBorderColor = JiniColors.Outline,
    focusedContainerColor = JiniColors.SurfaceHigh,
    unfocusedContainerColor = JiniColors.SurfaceHigh,
    focusedTextColor = JiniColors.OnDark,
    unfocusedTextColor = JiniColors.OnDark,
    cursorColor = JiniColors.Mint,
)
