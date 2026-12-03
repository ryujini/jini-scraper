package com.jinisoft.jiniscraper.ui

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jinisoft.jiniscraper.fichier.FichierFilter
import com.jinisoft.jiniscraper.fichier.FichierGroup
import com.jinisoft.jiniscraper.fichier.FichierItem
import com.jinisoft.jiniscraper.fichier.FichierLink
import com.jinisoft.jiniscraper.fichier.FichierPhase
import com.jinisoft.jiniscraper.fichier.FichierRequest
import com.jinisoft.jiniscraper.fichier.FichierSearchUrl
import com.jinisoft.jiniscraper.fichier.FichierState
import com.jinisoft.jiniscraper.fichier.ItemStatus
import com.jinisoft.jiniscraper.ui.theme.JiniColors

/**
 * 1fichier 주소 추출 화면.
 *
 * 위쪽에 주소·검색어·조회 건수 입력, 아래쪽에 항목별 결과가 **찾는 즉시** 하나씩 쌓입니다.
 * 결과는 `CUSA57767 – USA` 같은 코드·지역 묶음 단위로 모아 보여 주고, 묶음 아래에 지원 언어를
 * 함께 적습니다. 스크랩이 끝나도 입력란(주소·검색어·건수·결과 필터)은 지우지 않습니다.
 */
@Composable
fun FichierScreen(
    state: FichierState,
    address: String,
    keyword: String,
    count: String,
    filter: String,
    onAddressChange: (String) -> Unit,
    onKeywordChange: (String) -> Unit,
    onCountChange: (String) -> Unit,
    onFilterChange: (String) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onClear: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLink: (String) -> Unit,
    onRetryItem: (String) -> Unit,
    onRetryManual: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val running = state.phase == FichierPhase.RUNNING
    val visibleItems = FichierFilter.apply(state.items, filter)

    fun copy(text: String) {
        clipboard.setText(AnnotatedString(text))
        Toast.makeText(context, "복사했습니다", Toast.LENGTH_SHORT).show()
    }

    fun share() {
        val text = state.allLinks().joinToString("\n")
        if (text.isBlank()) {
            Toast.makeText(context, "공유할 1fichier 주소가 없습니다", Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "1fichier 주소 공유"))
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 8.dp, top = 14.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "지니스크랩",
                    style = MaterialTheme.typography.headlineSmall,
                    color = JiniColors.OnDark,
                )
                Text(
                    text = "1fichier 주소 추출",
                    style = MaterialTheme.typography.bodySmall,
                    color = JiniColors.Mint,
                )
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Filled.Settings, contentDescription = "설정", tint = JiniColors.Muted)
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 14.dp,
                end = 14.dp,
                top = 4.dp,
                bottom = 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "input") {
                InputCard(
                    address = address,
                    keyword = keyword,
                    count = count,
                    onAddressChange = onAddressChange,
                    onKeywordChange = onKeywordChange,
                    onCountChange = onCountChange,
                    running = running,
                    state = state,
                    onStart = onStart,
                    onStop = onStop,
                )
            }

            if (state.phase != FichierPhase.IDLE) {
                item(key = "progress") {
                    ProgressCard(
                        state = state,
                        onCopyAll = { copy(state.allLinks().joinToString("\n")) },
                        onShare = { share() },
                        onClear = onClear,
                        onRetryManual = onRetryManual,
                    )
                }
            }

            if (state.items.isNotEmpty()) {
                item(key = "filter") {
                    FilterCard(
                        value = filter,
                        onChange = onFilterChange,
                        shown = visibleItems.size,
                        total = state.items.size,
                    )
                }
            }

            if (state.items.isEmpty() && state.phase == FichierPhase.IDLE) {
                item(key = "guide") { GuideCard() }
            }

            if (state.items.isNotEmpty() && visibleItems.isEmpty()) {
                item(key = "no-match") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = JiniColors.Surface),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "‘$filter’에 맞는 항목이 없습니다. 필터를 지우면 전체가 다시 보입니다.",
                            style = MaterialTheme.typography.bodySmall,
                            color = JiniColors.Muted,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            }

            items(visibleItems, key = { it.id }) { item ->
                ItemCard(
                    item = item,
                    onOpenLink = onOpenLink,
                    onCopy = { text -> copy(text) },
                    onRetry = { onRetryItem(item.id) },
                )
            }
        }
    }
}

@Composable
private fun InputCard(
    address: String,
    keyword: String,
    count: String,
    onAddressChange: (String) -> Unit,
    onKeywordChange: (String) -> Unit,
    onCountChange: (String) -> Unit,
    running: Boolean,
    state: FichierState,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = JiniColors.Surface),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            OutlinedTextField(
                value = address,
                onValueChange = onAddressChange,
                label = { Text("주소") },
                placeholder = { Text(FichierRequest.DEFAULT_ADDRESS) },
                singleLine = true,
                enabled = !running,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Next,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = keyword,
                onValueChange = onKeywordChange,
                label = { Text("검색어") },
                placeholder = { Text(FichierRequest.DEFAULT_KEYWORD) },
                singleLine = true,
                enabled = !running,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = count,
                onValueChange = { input -> onCountChange(input.filter { it.isDigit() }.take(3)) },
                label = { Text("조회 건수") },
                placeholder = { Text("비우면 끝까지") },
                supportingText = {
                    Text(
                        text = if (count.isBlank()) {
                            "비워 두면 다음 페이지가 없을 때까지 이어서 추출합니다"
                        } else {
                            "정확히 ${count}개 항목만 확인하고, 모자라면 다음 페이지로 넘어갑니다"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = JiniColors.Muted,
                    )
                },
                singleLine = true,
                enabled = !running,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Search,
                ),
                keyboardActions = KeyboardActions(onSearch = { if (!running) onStart() }),
                modifier = Modifier.fillMaxWidth(),
            )
            val preview = FichierSearchUrl.build(address, keyword)
            if (preview.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "검색 주소 · $preview",
                    style = MaterialTheme.typography.labelSmall,
                    color = JiniColors.Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (state.request != null && !running) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "지난 조건 · ${state.request.address} · ${state.request.keyword} · " +
                        (state.request.maxItems?.let { "${it}개" } ?: "끝까지"),
                    style = MaterialTheme.typography.labelSmall,
                    color = JiniColors.Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { if (running) onStop() else onStart() },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (running) JiniColors.Danger else JiniColors.Mint,
                        contentColor = if (running) JiniColors.OnDark else JiniColors.OnMint,
                    ),
                    modifier = Modifier.weight(1f),
                ) {
                    if (running) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = JiniColors.OnDark,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("추출 중지")
                    } else {
                        Text("1fichier 주소 추출 시작")
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterCard(
    value: String,
    onChange: (String) -> Unit,
    shown: Int,
    total: Int,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = JiniColors.Surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            OutlinedTextField(
                value = value,
                onValueChange = onChange,
                label = { Text("결과 필터") },
                placeholder = { Text("결과 필터 (예: Korean English)") },
                singleLine = true,
                trailingIcon = {
                    if (value.isNotEmpty()) {
                        TextButton(onClick = { onChange("") }) {
                            Text("지우기", style = MaterialTheme.typography.labelSmall, color = JiniColors.Muted)
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = if (value.isBlank()) {
                    "결과 ${total}개 · 제목·묶음 제목·라벨·지원 언어에서 찾습니다"
                } else {
                    "결과 ${shown}개 / 전체 ${total}개 · 입력한 단어가 모두 들어간 항목만 (예: Korean)"
                },
                style = MaterialTheme.typography.labelSmall,
                color = JiniColors.Muted,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp),
            )
        }
    }
}

@Composable
private fun ProgressCard(
    state: FichierState,
    onCopyAll: () -> Unit,
    onShare: () -> Unit,
    onClear: () -> Unit,
    onRetryManual: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = JiniColors.SurfaceHigh),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            if (state.phase == FichierPhase.RUNNING) {
                val total = state.progress.itemsTotal
                if (total > 0) {
                    LinearProgressIndicator(
                        progress = { state.progress.itemsDone.toFloat() / total },
                        color = JiniColors.Mint,
                        trackColor = JiniColors.Outline,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                    )
                } else {
                    LinearProgressIndicator(
                        color = JiniColors.Mint,
                        trackColor = JiniColors.Outline,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
            }

            Text(
                text = when (state.phase) {
                    FichierPhase.RUNNING -> state.progress.text()
                    FichierPhase.DONE -> state.summary() + (state.message?.let { " · $it" } ?: "")
                    FichierPhase.STOPPED -> "중지됨 · ${state.summary()}"
                    FichierPhase.FAILED -> state.message ?: "실패했습니다"
                    FichierPhase.IDLE -> ""
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (state.phase == FichierPhase.FAILED) JiniColors.Danger else JiniColors.OnDark,
            )

            if (state.phase == FichierPhase.FAILED && !state.message.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = state.message.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = JiniColors.Muted,
                )
            }

            if (state.manualCount > 0 && state.phase != FichierPhase.RUNNING) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onRetryManual,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("사람 확인한 항목 다시 추출 (${state.manualCount})")
                }
            }

            if (state.items.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = onCopyAll, shape = RoundedCornerShape(12.dp)) {
                        Text("전체 복사")
                    }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = onShare, shape = RoundedCornerShape(12.dp)) {
                        Text("공유")
                    }
                    Spacer(Modifier.weight(1f))
                    if (!state.isActive) {
                        TextButton(onClick = onClear) {
                            Text("지우기", color = JiniColors.Muted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideCard() {
    Card(
        colors = CardDefaults.cardColors(containerColor = JiniColors.Surface),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "이렇게 동작합니다",
                style = MaterialTheme.typography.titleSmall,
                color = JiniColors.OnDark,
            )
            Spacer(Modifier.height(6.dp))
            listOf(
                "1. 주소 + 검색어로 목록을 먼저 받습니다. 조회 건수를 비우면 끝까지, 쓰면 그 수만큼 받습니다.",
                "2. 각 글의 상세 페이지에서 접힌 다운로드 영역까지 열어 1fichier 링크를 찾습니다.",
                "3. 링크는 CUSA57767 – USA 같은 코드·지역 묶음으로 모으고, 지원 언어를 함께 보여 줍니다.",
                "4. 중간 경유 페이지(다운로드 아카이브 등)를 따라가 최종 1fichier.com 주소만 모읍니다.",
                "5. 찾는 즉시 아래에 하나씩 쌓이고, 앱을 나가도 백그라운드에서 계속됩니다.",
            ).forEach { line ->
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall,
                    color = JiniColors.Muted,
                    modifier = Modifier.padding(vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun ItemCard(
    item: FichierItem,
    onOpenLink: (String) -> Unit,
    onCopy: (String) -> Unit,
    onRetry: () -> Unit,
) {
    val groups = item.groups()
    Card(
        colors = CardDefaults.cardColors(containerColor = JiniColors.Surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusChip(item)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = item.title.ifBlank { item.detailUrl },
                    style = MaterialTheme.typography.titleSmall,
                    color = JiniColors.OnDark,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { onOpenLink(item.detailUrl) }) {
                    Text("상세", style = MaterialTheme.typography.labelSmall, color = JiniColors.Muted)
                }
            }

            when (item.status) {
                ItemStatus.RUNNING -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = JiniColors.Mint,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("상세 페이지를 확인하는 중", style = MaterialTheme.typography.bodySmall, color = JiniColors.Muted)
                }

                ItemStatus.PENDING -> Text(
                    text = "아직 확인 전",
                    style = MaterialTheme.typography.bodySmall,
                    color = JiniColors.Muted,
                )

                ItemStatus.NO_LINK -> Text(
                    text = item.note ?: "1fichier 주소가 없습니다",
                    style = MaterialTheme.typography.bodySmall,
                    color = JiniColors.Muted,
                )

                ItemStatus.MANUAL -> Column {
                    Text(
                        text = item.note ?: "사람 확인이 필요합니다",
                        style = MaterialTheme.typography.bodySmall,
                        color = JiniColors.Amber,
                    )
                    item.manualUrl?.let { url ->
                        Text(
                            text = url,
                            style = MaterialTheme.typography.labelSmall,
                            color = JiniColors.Muted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row {
                        OutlinedButton(
                            onClick = { item.manualUrl?.let(onOpenLink) },
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("열어서 확인")
                        }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(onClick = onRetry, shape = RoundedCornerShape(10.dp)) {
                            Text("다시 추출")
                        }
                    }
                }

                ItemStatus.FAILED -> Text(
                    text = item.note ?: "확인하지 못했습니다",
                    style = MaterialTheme.typography.bodySmall,
                    color = JiniColors.Danger,
                )

                ItemStatus.DONE -> Unit
            }

            groups.forEach { group -> GroupBlock(group, onOpenLink = onOpenLink, onCopy = onCopy) }
        }
    }
}

/** 코드·지역 묶음 하나 — 제목, 지원 언어, 그 아래 링크들. */
@Composable
private fun GroupBlock(
    group: FichierGroup,
    onOpenLink: (String) -> Unit,
    onCopy: (String) -> Unit,
) {
    if (group.title.isBlank() && group.links.isEmpty()) return
    Spacer(Modifier.height(10.dp))
    Surface(
        color = JiniColors.SurfaceHigh,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            if (group.title.isNotBlank()) {
                Text(
                    text = group.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = JiniColors.Mint,
                )
            }
            if (group.languages.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                group.languages.split('\n').filter { it.isNotBlank() }.forEach { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.labelSmall,
                        color = JiniColors.Muted,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(vertical = 1.dp),
                    )
                }
            }
            group.links.forEach { link -> LinkBlock(link, onOpenLink = onOpenLink, onCopy = onCopy) }
        }
    }
}

@Composable
private fun LinkBlock(
    link: FichierLink,
    onOpenLink: (String) -> Unit,
    onCopy: (String) -> Unit,
) {
    Spacer(Modifier.height(8.dp))
    Surface(
        color = JiniColors.Surface,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = link.label.ifBlank { "1fichier" },
                    style = MaterialTheme.typography.labelSmall,
                    color = JiniColors.Mint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (link.via.isNotBlank()) {
                    Text(
                        text = link.via,
                        style = MaterialTheme.typography.labelSmall,
                        color = JiniColors.Muted,
                    )
                }
                TextButton(onClick = { onCopy(link.url) }) {
                    Text("복사", style = MaterialTheme.typography.labelSmall)
                }
                TextButton(onClick = { onOpenLink(link.url) }) {
                    Text("열기", style = MaterialTheme.typography.labelSmall)
                }
            }
            Text(
                text = link.url,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                ),
                color = JiniColors.OnDark,
            )
        }
    }
}

@Composable
private fun StatusChip(item: FichierItem) {
    val (label, color) = when (item.status) {
        ItemStatus.PENDING -> "대기" to JiniColors.Muted
        ItemStatus.RUNNING -> "확인 중" to JiniColors.Mint
        ItemStatus.DONE -> "${item.links.size}개" to JiniColors.Mint
        ItemStatus.NO_LINK -> "없음" to JiniColors.Muted
        ItemStatus.MANUAL -> "확인 필요" to JiniColors.Amber
        ItemStatus.FAILED -> "실패" to JiniColors.Danger
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .background(color, CircleShape),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
        )
    }
}
