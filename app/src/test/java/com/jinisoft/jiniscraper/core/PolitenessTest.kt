package com.jinisoft.jiniscraper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class PolitenessTest {

    @Test
    fun `대기 시간은 08초에서 20초 사이`() {
        val random = Random(42)
        repeat(300) {
            val delay = Politeness.nextDelay(random)
            assertTrue("delay=$delay", delay in Politeness.MIN_DELAY_MS..Politeness.MAX_DELAY_MS)
        }
    }

    @Test
    fun `고정값이면 그 값을 그대로`() {
        assertEquals(0L, Politeness.nextDelay(Random(1), 0, 0))
        assertEquals(1500L, Politeness.nextDelay(Random(1), 1500, 1500))
    }

    @Test
    fun `값이 계속 바뀐다(기계적으로 같은 간격이 아니다)`() {
        val random = Random(7)
        val samples = (1..30).map { Politeness.nextDelay(random) }.toSet()
        assertTrue(samples.size > 1)
    }

    @Test
    fun `뒤집힌 범위도 안전하게 처리`() {
        val delay = Politeness.nextDelay(Random(3), 2000, 800)
        assertTrue(delay in 800..2000)
    }
}
