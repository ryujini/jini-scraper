package com.jinisoft.jiniscraper.service

import com.jinisoft.jiniscraper.core.ProcessMode
import com.jinisoft.jiniscraper.core.ScrapeProgress
import com.jinisoft.jiniscraper.core.ScrapeRequest
import com.jinisoft.jiniscraper.core.ScrapeResult
import com.jinisoft.jiniscraper.core.TargetKind
import com.jinisoft.jiniscraper.scraper.ScrapePhase
import com.jinisoft.jiniscraper.scraper.ScrapeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrapeNotificationTextTest {

    private val request = ScrapeRequest(TargetKind.GOOGLE, "", "예산", mode = ProcessMode.AUTO)

    @Test
    fun `실행 중에는 단계와 개수를 보여 준다`() {
        val state = ScrapeState(
            phase = ScrapePhase.RUNNING,
            request = request,
            progress = ScrapeProgress(ScrapeProgress.Stage.DOWNLOADS, "다운로드 링크를 찾는 중 (3/12)", "https://a.com", 4, 12),
        )
        assertEquals("지니스크랩 · 스크랩 중", ScrapeNotificationText.title(state))
        assertTrue(ScrapeNotificationText.text(state).contains("3/12"))
        assertTrue(ScrapeNotificationText.text(state).contains("4"))
    }

    @Test
    fun `진행 값이 없으면 기본 문구`() {
        val state = ScrapeState(phase = ScrapePhase.RUNNING, request = request)
        assertEquals("페이지를 불러오는 중입니다", ScrapeNotificationText.text(state))
    }

    @Test
    fun `완료 알림에는 결과 개수가 들어간다`() {
        val state = ScrapeState(
            phase = ScrapePhase.DONE,
            request = request,
            result = ScrapeResult(
                targetLabel = "Google 검색 · 예산",
                targetUrl = "https://www.google.com/search?q=예산",
                keyword = "예산",
                mode = ProcessMode.AUTO,
                links = emptyList(),
                adSkipped = 3,
            ),
        )
        val text = ScrapeNotificationText.text(state)
        assertTrue(text.contains("검색 링크 0개"))
        assertTrue(text.contains("광고 3건 제외"))
        assertTrue(text.contains("다운로드 0건"))
        assertEquals("지니스크랩 완료", ScrapeNotificationText.title(state))
    }

    @Test
    fun `목표 건수에 도달한 완료 안내`() {
        val state = ScrapeState(
            phase = ScrapePhase.DONE,
            request = request,
            result = ScrapeResult(
                targetLabel = "example.com",
                targetUrl = "https://example.com",
                keyword = "",
                mode = ProcessMode.AUTO,
                links = listOf(
                    com.jinisoft.jiniscraper.core.SearchLink(
                        title = "자료",
                        url = "https://example.com/a",
                        links = listOf(
                            com.jinisoft.jiniscraper.core.DownloadLink(
                                "https://example.com/a.pdf", "a.pdf", "https://example.com/a",
                            ),
                            com.jinisoft.jiniscraper.core.DownloadLink(
                                "https://example.com/b.mp4", "b.mp4", "https://example.com/a",
                                com.jinisoft.jiniscraper.core.LinkKind.VIDEO,
                            ),
                        ),
                    ),
                ),
                targetReached = true,
            ),
        )
        val text = ScrapeNotificationText.text(state)
        assertTrue(text.startsWith("목표 건수 도달"))
        assertTrue(text.contains("다운로드 1건"))
        assertTrue(text.contains("동영상 1건"))
        assertEquals("지니스크랩 완료", ScrapeNotificationText.title(state))
    }

    @Test
    fun `수동 확인 문구`() {
        val state = ScrapeState(
            phase = ScrapePhase.NEEDS_MANUAL,
            request = request,
            manualReason = "봇 확인(캡차) 화면이 떴습니다",
        )
        assertTrue(ScrapeNotificationText.text(state).contains("봇 확인"))
        assertTrue(ScrapeNotificationText.showsStopAction(state.phase))
    }

    @Test
    fun `중지 버튼은 진행 중일 때만`() {
        assertTrue(ScrapeNotificationText.showsStopAction(ScrapePhase.RUNNING))
        assertTrue(ScrapeNotificationText.showsStopAction(ScrapePhase.NEEDS_MANUAL))
        assertFalse(ScrapeNotificationText.showsStopAction(ScrapePhase.DONE))
        assertFalse(ScrapeNotificationText.showsStopAction(ScrapePhase.STOPPED))
    }

    @Test
    fun `끝난 단계 판별`() {
        assertTrue(ScrapeNotificationText.isTerminal(ScrapePhase.DONE))
        assertTrue(ScrapeNotificationText.isTerminal(ScrapePhase.STOPPED))
        assertTrue(ScrapeNotificationText.isTerminal(ScrapePhase.FAILED))
        assertFalse(ScrapeNotificationText.isTerminal(ScrapePhase.RUNNING))
        assertFalse(ScrapeNotificationText.isTerminal(ScrapePhase.NEEDS_MANUAL))
    }

    @Test
    fun `실패 문구는 메시지를 그대로`() {
        val state = ScrapeState(phase = ScrapePhase.FAILED, message = "페이지를 열지 못했습니다")
        assertEquals("페이지를 열지 못했습니다", ScrapeNotificationText.text(state))
    }
}
