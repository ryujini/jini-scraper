package com.jinisoft.jiniscraper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeywordMatcherTest {

    @Test
    fun `키워드가 비면 모두 통과`() {
        assertTrue(KeywordMatcher.matches("아무 제목", "https://example.com", ""))
    }

    @Test
    fun `띄어 쓴 단어가 모두 있어야 한다`() {
        assertTrue(KeywordMatcher.matches("2026 예산 보고서", "https://example.com/a", "2026 예산"))
        assertFalse(KeywordMatcher.matches("2026 결산 보고서", "https://example.com/a", "2026 예산"))
    }

    @Test
    fun `대소문자를 가리지 않고 URL 도 본다`() {
        assertTrue(KeywordMatcher.matches("Report", "https://example.com/Files/annual.ZIP", "report"))
        assertTrue(KeywordMatcher.matches("제목", "https://example.com/plan/2026", "2026"))
    }

    @Test
    fun `단어 나누기`() {
        assertEquals(listOf("a", "b", "c"), KeywordMatcher.tokens("  A  b   c "))
    }

    @Test
    fun `쉼표는 합집합(하나라도 포함)`() {
        assertTrue(KeywordMatcher.matches("에임드바이오 공시", "https://x.com", "에임드바이오, 현대무벡스"))
        assertTrue(KeywordMatcher.matches("현대무벡스 소식", "https://x.com", "에임드바이오, 현대무벡스"))
        assertFalse(KeywordMatcher.matches("삼성전자 실적", "https://x.com", "에임드바이오, 현대무벡스"))
    }

    @Test
    fun `그룹 안의 공백은 교집합(모두 포함)`() {
        assertTrue(
            KeywordMatcher.matches(
                "에임드바이오 보호예수 해제",
                "https://x.com",
                "에임드바이오 보호예수, 현대무벡스",
            ),
        )
        assertFalse(KeywordMatcher.matches("에임드바이오 공시", "https://x.com", "에임드바이오 보호예수"))
    }

    @Test
    fun `그룹 나누기`() {
        assertEquals(
            listOf(listOf("에임드바이오", "보호예수"), listOf("현대무벡스")),
            KeywordMatcher.groups("에임드바이오 보호예수, 현대무벡스"),
        )
        assertEquals(
            listOf(listOf("에임드바이오", "보호예수"), listOf("현대무벡스")),
            KeywordMatcher.groupsRaw("에임드바이오 보호예수, 현대무벡스"),
        )
    }

    @Test
    fun `쉼표만 있으면 빈 그룹`() {
        assertTrue(KeywordMatcher.groups(" , ").isEmpty())
        assertTrue(KeywordMatcher.matches("아무거나", "https://x", " , "))
    }
}
