package com.jinisoft.jiniscraper.scraper

import com.jinisoft.jiniscraper.core.ProcessMode
import com.jinisoft.jiniscraper.core.ScrapeProgress
import com.jinisoft.jiniscraper.core.ScrapeRequest
import com.jinisoft.jiniscraper.core.ScrapeResult
import com.jinisoft.jiniscraper.core.TargetKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrapeStateMachineTest {

    private val request = ScrapeRequest(TargetKind.GOOGLE, "", "예산", mode = ProcessMode.AUTO)

    private fun sampleResult() = ScrapeResult(
        targetLabel = "Google 검색 · 예산",
        targetUrl = "https://www.google.com/search?q=예산",
        keyword = "예산",
        mode = ProcessMode.AUTO,
        links = emptyList(),
    )

    @Test
    fun `시작하면 실행 중이 된다`() {
        val machine = ScrapeStateMachine { 1000L }
        val state = machine.begin(request)
        assertEquals(ScrapePhase.RUNNING, state.phase)
        assertEquals(1000L, state.startedAt)
        assertTrue(state.isActive)
        assertTrue(!state.isFinished)
    }

    @Test
    fun `진행 상황을 반영한다`() {
        val machine = ScrapeStateMachine()
        machine.begin(request)
        val state = machine.progress(
            ScrapeProgress(ScrapeProgress.Stage.DOWNLOADS, "찾는 중", "https://a.com", 2, 5),
        )
        assertEquals("찾는 중", state.progress?.message)
        assertEquals(2, state.progress?.collected)
    }

    @Test
    fun `끝난 뒤 늦게 온 진행 상황은 무시한다`() {
        val machine = ScrapeStateMachine()
        machine.begin(request)
        machine.succeed(sampleResult())
        val state = machine.progress(
            ScrapeProgress(ScrapeProgress.Stage.DOWNLOADS, "늦은 값", null, 9, 9),
        )
        assertEquals(ScrapePhase.DONE, state.phase)
        assertTrue(machine.state.progress?.message != "늦은 값")
        // DONE 상태의 완료 문구는 그대로 유지됩니다.
        assertNotNull(machine.state.result)
    }

    @Test
    fun `완료하면 결과를 담는다`() {
        val machine = ScrapeStateMachine()
        machine.begin(request)
        val state = machine.succeed(sampleResult())
        assertEquals(ScrapePhase.DONE, state.phase)
        assertNotNull(state.result)
        assertTrue(state.isFinished)
        assertNull(state.manualUrl)
    }

    @Test
    fun `수동 확인 상태를 기록한다`() {
        val machine = ScrapeStateMachine()
        machine.begin(request)
        val resume = com.jinisoft.jiniscraper.core.ScrapeResume(
            targetLabel = "Google 검색 · 예산",
            targetUrl = "https://www.google.com/search?q=예산",
            blockedUrl = "https://www.google.com/sorry",
        )
        val state = machine.needsManual("https://www.google.com/sorry", "봇 확인", resume)
        assertEquals(ScrapePhase.NEEDS_MANUAL, state.phase)
        assertEquals("https://www.google.com/sorry", state.manualUrl)
        assertEquals(resume, state.resume)
        assertTrue(state.isActive)
    }

    @Test
    fun `중간 결과를 상태에 담는다`() {
        val machine = ScrapeStateMachine()
        machine.begin(request)
        val partial = sampleResult()
        val state = machine.partial(partial)
        assertEquals(partial, state.partialResult)
        machine.stop()
        // 멈춘 뒤에도 지금까지 모은 결과는 화면에 남습니다.
        assertEquals(partial, machine.state.partialResult)
    }

    @Test
    fun `중지는 결과를 지우지 않는다`() {
        val machine = ScrapeStateMachine()
        machine.begin(request)
        machine.succeed(sampleResult())
        val state = machine.stop()
        assertEquals(ScrapePhase.DONE, state.phase)
    }

    @Test
    fun `실행 중 중지하면 중지됨`() {
        val machine = ScrapeStateMachine()
        machine.begin(request)
        val state = machine.stop()
        assertEquals(ScrapePhase.STOPPED, state.phase)
        assertEquals("스크랩을 중지했습니다", state.message)
        assertTrue(state.isFinished)
    }

    @Test
    fun `실패하면 메시지를 남긴다`() {
        val machine = ScrapeStateMachine()
        machine.begin(request)
        val state = machine.fail("페이지를 열지 못했습니다")
        assertEquals(ScrapePhase.FAILED, state.phase)
        assertEquals("페이지를 열지 못했습니다", state.message)
    }

    @Test
    fun `지우기는 끝난 뒤에만 된다`() {
        val machine = ScrapeStateMachine()
        machine.begin(request)
        assertEquals(ScrapePhase.RUNNING, machine.clear().phase)
        machine.stop()
        assertEquals(ScrapePhase.IDLE, machine.clear().phase)
        assertNull(machine.state.request)
    }

    @Test
    fun `실행 중이 아닐 때 완료 처리는 무시된다`() {
        val machine = ScrapeStateMachine()
        assertEquals(ScrapePhase.IDLE, machine.succeed(sampleResult()).phase)
    }
}
