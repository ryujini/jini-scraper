package com.jinisoft.jiniscraper.fichier

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 앱 전체에서 하나뿐인 추출 실행기.
 *
 * 화면이 사라지거나 앱이 백그라운드로 내려가도 이 객체의 코루틴이 계속 돌기 때문에,
 * 포그라운드 서비스가 살아 있는 동안 추출이 끝까지 진행됩니다.
 * 항목 하나가 확인될 때마다 [state] 가 즉시 갱신되어 화면과 알림이 바로바로 따라옵니다.
 */
object FichierCenter {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(FichierState())
    val state: StateFlow<FichierState> = _state.asStateFlow()

    private var job: Job? = null
    private var runId = 0
    private var source: FichierPageSource? = null
    private var onRunStarted: (() -> Unit)? = null
    private var onSaved: ((FichierState) -> Unit)? = null

    fun install(
        pageSource: FichierPageSource,
        onRunStarted: (() -> Unit)? = null,
        onSaved: ((FichierState) -> Unit)? = null,
    ) {
        source = pageSource
        this.onRunStarted = onRunStarted
        this.onSaved = onSaved
    }

    /** 앱을 다시 열었을 때 지난번 결과를 화면에 올려 둡니다(기기 안 저장본). */
    fun restore(saved: FichierState?) {
        if (saved == null || _state.value.isActive) return
        _state.value = saved
    }

    fun start(request: FichierRequest) {
        val pageSource = source ?: return
        job?.cancel()
        val id = ++runId
        val started = System.currentTimeMillis()
        _state.value = FichierState(
            phase = FichierPhase.RUNNING,
            request = request,
            searchUrl = FichierSearchUrl.build(request.address, request.keyword),
            startedAt = started,
            progress = FichierProgress(stage = "시작하는 중"),
        )
        onRunStarted?.invoke()

        val coordinator = FichierCoordinator(pageSource)
        job = scope.launch {
            try {
                val result = coordinator.run(request) { items, progress ->
                    if (id == runId) {
                        _state.value = _state.value.copy(items = items, progress = progress)
                    }
                }
                if (id != runId) return@launch
                _state.value = _state.value.copy(
                    phase = if (result.failed) FichierPhase.FAILED else FichierPhase.DONE,
                    items = if (result.items.isEmpty()) _state.value.items else result.items,
                    message = result.message,
                    progress = _state.value.progress.copy(stage = if (result.failed) "실패" else "완료", currentUrl = "", currentTitle = ""),
                    finishedAt = System.currentTimeMillis(),
                )
                onSaved?.invoke(_state.value)
            } catch (cancelled: CancellationException) {
                if (id == runId) {
                    _state.value = _state.value.copy(
                        phase = FichierPhase.STOPPED,
                        message = "추출을 중지했습니다",
                        finishedAt = System.currentTimeMillis(),
                    )
                    onSaved?.invoke(_state.value)
                }
                throw cancelled
            } catch (e: Exception) {
                if (id == runId) {
                    _state.value = _state.value.copy(
                        phase = FichierPhase.FAILED,
                        message = "추출 중 문제가 생겼습니다: " + (e.message ?: "알 수 없는 오류"),
                        finishedAt = System.currentTimeMillis(),
                    )
                    onSaved?.invoke(_state.value)
                }
            }
        }
    }

    fun stop() {
        if (!_state.value.isActive) return
        runId++
        job?.cancel()
        job = null
        _state.value = _state.value.copy(
            phase = FichierPhase.STOPPED,
            message = "추출을 중지했습니다",
            finishedAt = System.currentTimeMillis(),
            items = _state.value.items.map {
                if (it.status == ItemStatus.RUNNING) it.copy(status = ItemStatus.PENDING, note = "중지했습니다") else it
            },
        )
        onSaved?.invoke(_state.value)
    }

    /** 사람 확인이 필요한 항목 전부를 다시 추출합니다(브라우저에서 확인을 마친 뒤). */
    fun retryManual() {
        val targets = _state.value.items.filter { it.status == ItemStatus.MANUAL }.map { it.id }
        retry(targets)
    }

    /** 항목 하나를 다시 추출합니다. */
    fun retryItem(itemId: String) {
        retry(listOf(itemId))
    }

    private fun retry(targets: List<String>) {
        if (targets.isEmpty() || _state.value.isActive) return
        val pageSource = source ?: return
        job?.cancel()
        val id = ++runId
        _state.value = _state.value.copy(
            phase = FichierPhase.RUNNING,
            message = null,
            finishedAt = 0L,
            progress = _state.value.progress.copy(stage = "다시 추출하는 중"),
        )
        onRunStarted?.invoke()

        val coordinator = FichierCoordinator(pageSource)
        job = scope.launch {
            try {
                var items = _state.value.items
                var index = 0
                for (target in targets) {
                    val position = items.indexOfFirst { it.id == target }
                    if (position < 0) continue
                    index++
                    val current = items[position].copy(status = ItemStatus.RUNNING, note = null)
                    items = items.toMutableList().also { it[position] = current }
                    _state.value = _state.value.copy(
                        items = items,
                        progress = _state.value.progress.copy(
                            stage = "다시 추출하는 중 ($index/${targets.size})",
                            currentTitle = current.title,
                            currentUrl = current.detailUrl,
                        ),
                    )
                    val resolved = coordinator.resolveItem(current, referer = _state.value.searchUrl.ifBlank { null }) { updated ->
                        val list = items.toMutableList()
                        val at = list.indexOfFirst { it.id == updated.id }
                        if (at >= 0) list[at] = updated
                        items = list
                        _state.value = _state.value.copy(items = items)
                    }
                    val list = items.toMutableList()
                    val at = list.indexOfFirst { it.id == resolved.id }
                    if (at >= 0) list[at] = resolved
                    items = list
                    _state.value = _state.value.copy(items = items)
                }
                val done = _state.value.items
                _state.value = _state.value.copy(
                    phase = FichierPhase.DONE,
                    items = done,
                    progress = _state.value.progress.copy(
                        stage = "완료",
                        currentTitle = "",
                        currentUrl = "",
                        itemsDone = done.count { it.status != ItemStatus.PENDING && it.status != ItemStatus.RUNNING },
                        linksFound = done.sumOf { it.links.size },
                    ),
                    finishedAt = System.currentTimeMillis(),
                )
                onSaved?.invoke(_state.value)
            } catch (cancelled: CancellationException) {
                if (id == runId) {
                    _state.value = _state.value.copy(phase = FichierPhase.STOPPED, message = "추출을 중지했습니다")
                    onSaved?.invoke(_state.value)
                }
                throw cancelled
            } catch (e: Exception) {
                if (id == runId) {
                    _state.value = _state.value.copy(
                        phase = FichierPhase.DONE,
                        message = "다시 추출 중 문제가 생겼습니다: " + (e.message ?: "알 수 없는 오류"),
                    )
                    onSaved?.invoke(_state.value)
                }
            }
        }
    }

    fun clear() {
        if (_state.value.isActive) return
        runId++
        job?.cancel()
        job = null
        _state.value = FichierState()
        onSaved?.invoke(_state.value)
    }
}
