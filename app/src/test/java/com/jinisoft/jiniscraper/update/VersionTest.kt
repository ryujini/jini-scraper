package com.jinisoft.jiniscraper.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionTest {

    @Test
    fun `버전을 숫자로 나눈다`() {
        assertEquals(listOf(1, 0, 0), Version.parts("v1.0.0"))
        assertEquals(listOf(2, 10, 3), Version.parts("2.10.3"))
        assertEquals(listOf(1, 2), Version.parts("1.2-beta"))
    }

    @Test
    fun `새 버전 판별`() {
        assertTrue(Version.isNewer("v1.0.1", "1.0.0"))
        assertTrue(Version.isNewer("1.10.0", "1.9.9"))
        assertFalse(Version.isNewer("1.0.0", "1.0.0"))
        assertFalse(Version.isNewer("1.0", "1.0.0"))
        assertFalse(Version.isNewer("0.9.9", "1.0.0"))
    }

    @Test
    fun `숫자가 없으면 새 버전이라 하지 않는다`() {
        assertFalse(Version.isNewer("latest", "1.0.0"))
        assertFalse(Version.isNewer("", "1.0.0"))
        assertEquals(0, Version.compare("abc", "1.0.0"))
    }

    @Test
    fun `자리 수가 달라도 비교한다`() {
        assertTrue(Version.compare("1.0.1", "1.0") > 0)
        assertEquals(0, Version.compare("v1.0", "1.0.0"))
    }
}
