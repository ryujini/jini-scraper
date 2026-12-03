package com.jinisoft.jiniscraper.scraper

import android.util.Log
import com.jinisoft.jiniscraper.core.PageRecord
import com.jinisoft.jiniscraper.core.ScrapeCoordinator
import com.jinisoft.jiniscraper.core.ScrapeOptions
import com.jinisoft.jiniscraper.core.ScrapeOutcome
import com.jinisoft.jiniscraper.core.ScrapeRequest
import com.jinisoft.jiniscraper.core.ScrapeResume
import com.jinisoft.jiniscraper.core.ScrapeResult
import com.jinisoft.jiniscraper.core.SearchLink
import com.jinisoft.jiniscraper.data.PageDatabase
import com.jinisoft.jiniscraper.net.OkHttpStaticSource
import com.jinisoft.jiniscraper.web.WebViewDynamicSource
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
 * 앱 전체에서 하나뿐인 스크랩 실행기.
 *
 * 화면이 사라지거나 앱이 백그라운드로 내려가도 이 객체의 코루틴이 계속 돌기 때문에,
 * 포그라운드 서비스가 살아 있는 동안 스크랩이 끝까지 진행됩니다.
 *
 * 사람 확인이 필요하면 상태가 [ScrapePhase.NEEDS_MANUAL] 로 바뀌며 멈추고,
 * [resumeAfterManualCheck] 로 멈춘 지점부터, [skipBlockedPage] 로 그 페이지만 건너뛰고 이어집니다.
 */
object ScrapeCenter {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val machine = ScrapeStateMachine()
    private val _state = MutableStateFlow(machine.state)
    val state: StateFlow<ScrapeState> = _state.asStateFlow()

    private var job: Job? = null
    private var runId = 0
    private var resume: ScrapeResume? = null
    private var staticSource: OkHttpStaticSource? = null
    private var dynamicSource: WebViewDynamicSource? = null
    private var onRunStarted: (() -> Unit)? = null
    private var onResultSaved: ((ScrapeResult) -> Unit)? = null
    private var onResultCleared: (() -> Unit)? = null
    private var pageDatabase: PageDatabase? = null
    private var options: ScrapeOptions = ScrapeOptions()

    fun install(
        static: OkHttpStaticSource,
        dynamic: WebViewDynamicSource?,
        scrapeOptions: ScrapeOptions = ScrapeOptions(),
        onRunStarted: (() -> Unit)? = null,
        onResultSaved: ((ScrapeResult) -> Unit)? = null,
        onResultCleared: (() -> Unit)? = null,
        pages: PageDatabase? = null,
    ) {
        staticSource = static
        dynamicSource = dynamic
        options = scrapeOptions
        this.onRunStarted = onRunStarted
        this.onResultSaved = onResultSaved
        this.onResultCleared = onResultCleared
        this.pageDatabase = pages
    }

    /** 앱을 다시 열었을 때 지난번 결과를 화면에 올려 둡니다(기기 안 저장본). */
    fun restoreSaved(result: ScrapeResult?) {
        if (result == null || state.value.isActive) return
        publish(machine.restore(ScrapeState(phase = ScrapePhase.DONE, result = result)))
    }

    fun updateOptions(newOptions: ScrapeOptions) {
        options = newOptions
    }

    fun start(request: ScrapeRequest, resume: ScrapeResume? = null) {
        val static = staticSource ?: return
        job?.cancel()
        val id = ++runId
        this.resume = resume
        publish(machine.begin(request, resume))
        onRunStarted?.invoke()

        val source = CombinedPageSource(static, dynamicSource)
        val runOptions = options.copy(
            followSearchLinks = request.followSearchLinks,
            maxSearchLinks = request.maxSearchLinks,
            targetCount = request.targetCount,
        )
        val coordinator = ScrapeCoordinator(
            source = source,
            options = runOptions,
            onPage = { record -> savePageRecord(record) },
        )

        job = scope.launch {
            try {
                val outcome = coordinator.run(
                    request = request,
                    resume = resume,
                    onProgress = { progress ->
                        if (id == runId) publish(machine.progress(progress))
                    },
                    onPartial = { partial ->
                        if (id == runId) publish(machine.partial(partial))
                    },
                )
                if (id != runId) return@launch
                when (outcome) {
                    is ScrapeOutcome.Success -> {
                        publish(machine.succeed(outcome.result))
                        onResultSaved?.invoke(outcome.result)
                        // 단계별 수집 통계를 logcat 에도 남깁니다.
                        Log.i(TAG, "스크랩 완료: ${outcome.result.stats.summary()}")
                    }
                    is ScrapeOutcome.NeedsManualCheck -> publish(
                        machine.needsManual(outcome.url, outcome.reason, outcome.resume),
                    )
                    is ScrapeOutcome.Failed -> {
                        publish(machine.fail(outcome.message))
                        persistPartial()
                    }
                }
            } catch (cancelled: CancellationException) {
                if (id == runId) publish(machine.stop())
                throw cancelled
            } catch (e: Exception) {
                if (id == runId) {
                    publish(machine.fail("스크랩 중 문제가 생겼습니다: " + (e.message ?: "알 수 없는 오류")))
                }
            }
        }
    }

    /** 사람 확인을 마친 뒤, 멈춘 지점부터 같은 요청으로 이어서 돕니다. */
    fun resumeAfterManualCheck() {
        val current = state.value
        val request = current.request ?: return
        start(request.copy(manualVerified = true), current.resume ?: this.resume)
    }

    /** 확인이 어려운 페이지만 건너뛰고 다음 페이지부터 이어서 돕니다. */
    fun skipBlockedPage() {
        val current = state.value
        val request = current.request ?: return
        val point = current.resume
        val head = point?.queue?.firstOrNull()
        if (point != null && head == null && !point.targetReady && point.rootIndex < point.roots.size) {
            // 검색 결과 페이지 자체가 막힌 경우 그 검색만 건너킵니다.
            start(request.copy(manualVerified = true), point.copy(rootIndex = point.rootIndex + 1, blockedUrl = null))
            return
        }
        if (point == null || head == null) {
            runId++
            job?.cancel()
            job = null
            publish(machine.fail("건너뛰었습니다. 이 페이지에서는 결과를 얻지 못했습니다."))
            return
        }
        val skipped = SearchLink(
            title = head.title.ifBlank { head.url },
            url = head.url,
            note = "사용자가 건너뛰었습니다",
        )
        val next = point.copy(
            queue = point.queue.drop(1),
            done = point.done + skipped,
            blockedUrl = null,
        )
        start(request.copy(manualVerified = true), next)
    }

    fun stop() {
        if (!state.value.isActive) return
        runId++
        job?.cancel()
        job = null
        resume = null
        publish(machine.stop())
        persistPartial()
        dynamicSource?.stopLoading()
    }

    fun clear() {
        if (state.value.isActive) return
        resume = null
        publish(machine.clear())
        onResultCleared?.invoke()
    }

    fun fail(message: String) {
        if (!state.value.isActive) return
        runId++
        job?.cancel()
        job = null
        publish(machine.fail(message))
        persistPartial()
    }

    /** 페이지 단위 수집 결과를 SQLite DB 에 쌓습니다(같은 URL 은 병합). */
    private fun savePageRecord(record: PageRecord) {
        val database = pageDatabase ?: return
        runCatching { database.upsert(record) }
            .onFailure { Log.w(TAG, "페이지 저장 실패(${record.url}): ${it.message}") }
    }

    /** 중지·실패로 끝나도 지금까지 모은 결과를 기기에 남깁니다. */
    private fun persistPartial() {
        val current = state.value
        val result = current.result ?: current.partialResult ?: return
        onResultSaved?.invoke(result)
    }

    private fun publish(newState: ScrapeState) {
        _state.value = newState
    }

    private const val TAG = "JiniScrape"
}
