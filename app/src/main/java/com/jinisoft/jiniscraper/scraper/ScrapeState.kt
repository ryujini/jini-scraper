package com.jinisoft.jiniscraper.scraper

import com.jinisoft.jiniscraper.core.ScrapeProgress
import com.jinisoft.jiniscraper.core.ScrapeRequest
import com.jinisoft.jiniscraper.core.ScrapeResume
import com.jinisoft.jiniscraper.core.ScrapeResult

/** 스크랩 화면·서비스가 함께 보는 단계. */
enum class ScrapePhase { IDLE, RUNNING, NEEDS_MANUAL, DONE, STOPPED, FAILED }

/** 앱 전체가 공유하는 스크랩 상태(화면과 포그라운드 알림이 같은 값을 봅니다). */
data class ScrapeState(
    val phase: ScrapePhase = ScrapePhase.IDLE,
    val request: ScrapeRequest? = null,
    val progress: ScrapeProgress? = null,
    val result: ScrapeResult? = null,
    val message: String? = null,
    val manualUrl: String? = null,
    val manualReason: String? = null,
    val resume: ScrapeResume? = null,
    /** 진행 중에도 계속 늘어나는 중간 결과(완료 전에도 목록을 볼 수 있게). */
    val partialResult: ScrapeResult? = null,
    val startedAt: Long = 0L,
) {
    val isActive: Boolean
        get() = phase == ScrapePhase.RUNNING || phase == ScrapePhase.NEEDS_MANUAL

    val isFinished: Boolean
        get() = phase == ScrapePhase.DONE || phase == ScrapePhase.STOPPED || phase == ScrapePhase.FAILED

    /** 지금까지 모아 둔 결과(멈춤·중지 상태에서도 보여 줄 수 있음). */
    val partialLinks: Int
        get() = (resume?.done?.size ?: 0)
}

/**
 * 상태 전이 규칙만 모아 둔 기계(안드로이드에 기대지 않아 단위 테스트로 검증합니다).
 *
 * - 진행 상황은 '실행 중'일 때만 반영합니다(멈춘 뒤 늦게 도착한 값이 덮어쓰지 않게).
 * - 중지·실패는 지금까지의 결과를 지우지 않습니다.
 */
class ScrapeStateMachine(private val clock: () -> Long = { System.currentTimeMillis() }) {

    var state: ScrapeState = ScrapeState()
        private set

    fun begin(request: ScrapeRequest, resume: ScrapeResume? = null): ScrapeState {
        state = ScrapeState(
            phase = ScrapePhase.RUNNING,
            request = request,
            resume = resume,
            startedAt = clock(),
        )
        return state
    }

    fun progress(progress: ScrapeProgress): ScrapeState {
        if (state.phase != ScrapePhase.RUNNING && state.phase != ScrapePhase.NEEDS_MANUAL) return state
        state = state.copy(progress = progress)
        return state
    }

    /** 스크랩 중간중간 지금까지 모은 결과를 바로바로 반영합니다. */
    fun partial(result: ScrapeResult): ScrapeState {
        if (!state.isActive) return state
        state = state.copy(partialResult = result)
        return state
    }

    fun needsManual(url: String, reason: String, resume: ScrapeResume): ScrapeState {
        if (!state.isActive) return state
        state = state.copy(
            phase = ScrapePhase.NEEDS_MANUAL,
            manualUrl = url,
            manualReason = reason,
            resume = resume,
            message = reason,
        )
        return state
    }

    fun succeed(result: ScrapeResult): ScrapeState {
        if (!state.isActive) return state
        state = state.copy(
            phase = ScrapePhase.DONE,
            result = result,
            message = null,            manualUrl = null,
            manualReason = null,
            resume = null,
            progress = ScrapeProgress(
                stage = ScrapeProgress.Stage.DONE,
                message = "완료 · 검색 링크 ${result.links.size}개 · 다운로드 ${result.downloadCount}개 · 동영상 ${result.videoCount}개 · " +
                    "뉴스 ${result.newsCount}개 · 사진 ${result.imageCount}개 · 기타 ${result.otherCount}개 (전체 ${result.fileCount}개)" +
                    if (result.stats.pagesVisited > 0) " · " + result.stats.summary() else "",
                collected = result.fileCount,
                total = result.links.size,
            ),
        )
        return state
    }

    fun fail(message: String): ScrapeState {
        if (!state.isActive) return state
        state = state.copy(
            phase = ScrapePhase.FAILED,
            message = message,
            manualUrl = null,
            manualReason = null,
            resume = null,
        )
        return state
    }

    fun stop(): ScrapeState {
        if (!state.isActive) return state
        state = state.copy(
            phase = ScrapePhase.STOPPED,
            message = "스크랩을 중지했습니다",
            manualUrl = null,
            manualReason = null,
            resume = null,
        )
        return state
    }

    fun clear(): ScrapeState {
        if (state.isActive) return state
        state = ScrapeState()
        return state
    }

    fun restore(state: ScrapeState): ScrapeState {
        this.state = state
        return state
    }
}
