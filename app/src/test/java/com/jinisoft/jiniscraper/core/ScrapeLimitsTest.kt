package com.jinisoft.jiniscraper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrapeLimitsTest {

    @Test
    fun `사양서 기본 상한을 그대로 쓴다`() {
        assertEquals(5, ScrapeLimits.MAX_DEPTH)
        assertEquals(500, ScrapeLimits.MAX_URL_COUNT)
        assertEquals(5, ScrapeLimits.MAX_SEARCH_MORE)
        assertEquals(20_000L, ScrapeLimits.MAX_PAGE_WAIT_MS)
        assertEquals(20_000L, ScrapeLimits.MAX_LOAD_WAIT_MS)
        assertEquals(25_000L, ScrapeLimits.MAX_SEARCH_WAIT_MS)
    }

    @Test
    fun `깊이는 1에서 5 사이로 맞춘다`() {
        assertEquals(1, ScrapeLimits.clampDepth(0))
        assertEquals(5, ScrapeLimits.clampDepth(9))
        assertEquals(3, ScrapeLimits.clampDepth(3))
    }

    @Test
    fun `URL 상한을 넘으면 더 넣지 않는다`() {
        assertTrue(ScrapeLimits.withinUrlBudget(queued = 100, done = 399))
        assertFalse(ScrapeLimits.withinUrlBudget(queued = 100, done = 400))
    }

    @Test
    fun `더보기 버튼 문구를 알아본다`() {
        assertEquals(MoreAction.MORE, MoreButtonPolicy.decision("더보기"))
        assertEquals(MoreAction.MORE, MoreButtonPolicy.decision("결과 더보기"))
        assertEquals(MoreAction.MORE, MoreButtonPolicy.decision("More results"))
        assertEquals(MoreAction.MORE, MoreButtonPolicy.decision("show more"))
        assertEquals(MoreAction.NEXT, MoreButtonPolicy.decision("다음"))
        assertEquals(MoreAction.NEXT, MoreButtonPolicy.decision("다음 페이지"))
        assertEquals(MoreAction.NEXT, MoreButtonPolicy.decision("Next"))
    }

    @Test
    fun `더보기가 아닌 버튼은 누르지 않는다`() {
        assertEquals(MoreAction.NONE, MoreButtonPolicy.decision("다음 글"))
        assertEquals(MoreAction.NONE, MoreButtonPolicy.decision("다음 뉴스"))
        assertEquals(MoreAction.NONE, MoreButtonPolicy.decision("검색"))
        assertEquals(MoreAction.NONE, MoreButtonPolicy.decision(""))
        assertEquals(MoreAction.NONE, MoreButtonPolicy.decision("아주 긴 안내 문구가 들어 있는 버튼입니다"))
    }

    @Test
    fun `더보기를 다음 페이지보다 먼저 고른다`() {
        assertTrue(MoreButtonPolicy.priority(MoreAction.MORE) > MoreButtonPolicy.priority(MoreAction.NEXT))
        assertTrue(MoreButtonPolicy.priority(MoreAction.NEXT) > MoreButtonPolicy.priority(MoreAction.NONE))
    }

    @Test
    fun `문서가 완료되고 사진이 다 받아지고 두 번 같은 상태면 안정`() {
        val sample = PageSample(
            complete = true, height = 1200, elements = 300, textLength = 900,
            pendingImages = 0, linkCount = 30,
        )
        assertFalse(PageStability.isStable(previous = null, current = sample, sameRounds = 2))
        assertFalse(PageStability.isStable(previous = sample, current = sample, sameRounds = 1))
        assertTrue(PageStability.isStable(previous = sample, current = sample, sameRounds = 2))
        assertFalse(
            PageStability.isStable(
                previous = sample,
                current = sample.copy(pendingImages = 2),
                sameRounds = 3,
            ),
        )
        assertFalse(
            PageStability.isStable(previous = sample, current = sample.copy(complete = false), sameRounds = 3),
        )
    }

    @Test
    fun `바닥이 아니면 스크롤하고 횟수 상한을 지킨다`() {
        val sample = PageSample(true, 3000, 100, 500, 0, 10, atBottom = false)
        assertTrue(PageStability.shouldScroll(sample, scrolls = 0))
        assertFalse(PageStability.shouldScroll(sample.copy(atBottom = true), scrolls = 0))
        assertFalse(PageStability.shouldScroll(sample, ScrapeLimits.MAX_SCROLL_ROUNDS))
    }
}
