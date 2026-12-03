package com.jinisoft.jiniscraper.service

import com.jinisoft.jiniscraper.scraper.ScrapePhase
import com.jinisoft.jiniscraper.scraper.ScrapeState

/**
 * 알림에 들어갈 문구(안드로이드에 기대지 않는 순수 함수 — 단위 테스트로 검증).
 */
object ScrapeNotificationText {

    const val CHANNEL_PROGRESS = "jini_scraper_progress"
    const val CHANNEL_RESULT = "jini_scraper_result"

    fun title(state: ScrapeState): String = when (state.phase) {
        ScrapePhase.IDLE -> "지니스크랩"
        ScrapePhase.RUNNING -> "지니스크랩 · 스크랩 중"
        ScrapePhase.NEEDS_MANUAL -> "지니스크랩 · 사람 확인 필요"
        ScrapePhase.DONE -> "지니스크랩 완료"
        ScrapePhase.STOPPED -> "지니스크랩 · 중지됨"
        ScrapePhase.FAILED -> "지니스크랩 · 실패"
    }

    fun text(state: ScrapeState): String = when (state.phase) {
        ScrapePhase.IDLE -> "스크랩을 시작하면 진행 상황이 여기에 표시됩니다"
        ScrapePhase.RUNNING -> runningText(state)
        ScrapePhase.NEEDS_MANUAL ->
            (state.manualReason ?: "사람 확인 화면이 떴습니다") + " · 눌러서 확인해 주세요"
        ScrapePhase.DONE -> doneText(state)
        ScrapePhase.STOPPED -> "스크랩을 중지했습니다"
        ScrapePhase.FAILED -> state.message ?: "스크랩을 마치지 못했습니다"
    }

    private fun runningText(state: ScrapeState): String {
        val progress = state.progress ?: return "페이지를 불러오는 중입니다"
        val base = progress.message
        val counts = when {
            progress.total > 0 -> " · ${progress.collected}/${progress.total}"
            progress.collected > 0 -> " · 수집 ${progress.collected}개"
            else -> ""
        }
        return base + counts
    }

    private fun doneText(state: ScrapeState): String {
        val result = state.result ?: return "스크랩을 마쳤습니다"
        val ads = if (result.adSkipped > 0) " · 광고 ${result.adSkipped}건 제외" else ""
        val prefix = if (result.targetReached) "목표 건수 도달 · " else ""
        val extra = buildString {
            if (result.newsCount > 0) append(" · 뉴스 ${result.newsCount}건")
            if (result.imageCount > 0) append(" · 사진 ${result.imageCount}건")
            if (result.otherCount > 0) append(" · 기타 ${result.otherCount}건")
        }
        return prefix + "다운로드 ${result.downloadCount}건 · 동영상 ${result.videoCount}건" +
            extra + " 수집 완료 (검색 링크 ${result.links.size}개)$ads"
    }

    fun showsStopAction(phase: ScrapePhase): Boolean =
        phase == ScrapePhase.RUNNING || phase == ScrapePhase.NEEDS_MANUAL

    fun isTerminal(phase: ScrapePhase): Boolean =
        phase == ScrapePhase.DONE || phase == ScrapePhase.STOPPED || phase == ScrapePhase.FAILED
}
