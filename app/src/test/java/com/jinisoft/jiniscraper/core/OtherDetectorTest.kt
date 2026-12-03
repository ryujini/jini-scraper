package com.jinisoft.jiniscraper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OtherDetectorTest {

    @Test
    fun `어디에도 해당하지 않는 일반 링크는 기타로 남긴다`() {
        val links = listOf(
            RawLink("https://example.com/board/1", "게시판"),
            RawLink("https://example.com/about", "회사 소개"),
            RawLink("https://example.com/files/a.pdf", "보고서"),
            RawLink("https://example.com/media/clip.mp4", "영상"),
            RawLink("https://n.news.naver.com/mnews/article/001/0012345678", "기사"),
            RawLink("https://example.com/img/photo.jpg", "사진"),
        )
        val found = OtherDetector.extract(links, "https://example.com", limit = 10)

        assertEquals(2, found.size)
        assertTrue(found.all { it.kind == LinkKind.OTHER })
        assertTrue(found.none { it.url.endsWith(".pdf") || it.url.endsWith(".mp4") || it.url.endsWith(".jpg") })
    }

    @Test
    fun `광고 자원 현재 페이지 링크는 기타에서 뺀다`() {
        val links = listOf(
            RawLink("https://doubleclick.net/ad/1", "광고"),
            RawLink("https://example.com/style/app.css", "스타일"),
            RawLink("https://example.com/app.js", "스크립트"),
            RawLink("https://example.com/board", "현재 페이지"),
            RawLink("https://example.com/board/2", "다음 글"),
        )
        val found = OtherDetector.extract(links, "https://example.com/board", limit = 10)
        assertEquals(listOf("https://example.com/board/2"), found.map { it.url })
    }

    @Test
    fun `다음 단계에서 따로 보여 줄 링크는 기타에서 뺀다`() {
        val links = listOf(
            RawLink("https://example.com/a", "A"),
            RawLink("https://example.com/b", "B"),
        )
        val found = OtherDetector.extract(
            links = links,
            fromUrl = "https://example.com",
            limit = 10,
            exclude = setOf("https://example.com/a"),
        )
        assertEquals(listOf("https://example.com/b"), found.map { it.url })
    }

    @Test
    fun `상한을 지킨다`() {
        val links = (1..10).map { RawLink("https://example.com/p/$it", "글 $it") }
        val found = OtherDetector.extract(links, "https://example.com", limit = 3)
        assertEquals(3, found.size)
    }

    @Test
    fun `제목이 없으면 호스트와 경로로 이름을 짓는다`() {
        val found = OtherDetector.extract(
            listOf(RawLink("https://example.com/notice/9", "")),
            "https://example.com",
            limit = 5,
        )
        assertEquals("example.com/notice/9", found.first().label)
    }
}
