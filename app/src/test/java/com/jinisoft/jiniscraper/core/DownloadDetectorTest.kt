package com.jinisoft.jiniscraper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadDetectorTest {

    @Test
    fun `파일 확장자를 알아본다`() {
        assertTrue(DownloadDetector.isDownloadUrl("https://example.com/files/report.pdf"))
        assertTrue(DownloadDetector.isDownloadUrl("https://example.com/a/data.zip"))
        assertTrue(DownloadDetector.isDownloadUrl("https://example.com/a/data.tar.gz"))
        assertTrue(DownloadDetector.isDownloadUrl("https://example.com/app.apk"))
        assertTrue(DownloadDetector.isDownloadUrl("https://example.com/doc/plan.hwp"))
        assertTrue(DownloadDetector.isDownloadUrl("https://example.com/doc/sheet.xlsx"))
        assertTrue(DownloadDetector.isDownloadUrl("https://example.com/media/clip.mp4"))
        assertTrue(DownloadDetector.isDownloadUrl("https://example.com/media/song.mp3"))
    }

    @Test
    fun `다운로드 경로와 파라미터를 알아본다`() {
        assertTrue(DownloadDetector.isDownloadUrl("https://example.com/download/1234"))
        assertTrue(DownloadDetector.isDownloadUrl("https://example.com/board/download.php?id=9"))
        assertTrue(DownloadDetector.isDownloadUrl("https://example.com/getfile?no=42"))
        assertTrue(DownloadDetector.isDownloadUrl("https://example.com/attachment/77"))
        assertTrue(DownloadDetector.isDownloadUrl("https://example.com/view?file=report"))
    }

    @Test
    fun `일반 페이지는 다운로드가 아니다`() {
        assertFalse(DownloadDetector.isDownloadUrl("https://example.com/notice/123"))
        assertFalse(DownloadDetector.isDownloadUrl("https://example.com/board/list?page=2"))
        assertFalse(DownloadDetector.isDownloadUrl("https://example.com/article.html"))
        assertFalse(DownloadDetector.isDownloadUrl("mailto:a@b.com"))
    }

    @Test
    fun `광고 링크는 다운로드에서 뺀다`() {
        assertFalse(DownloadDetector.isDownloadUrl("https://doubleclick.net/file.pdf"))
    }

    @Test
    fun `download 속성이 붙은 링크는 확장자가 없어도 다운로드`() {
        val link = RawLink("https://example.com/get?id=9", "자료 받기", downloadAttr = true)
        assertTrue(DownloadDetector.isDownloadLink(link))
    }

    @Test
    fun `extract 는 중복을 없애고 라벨을 정한다`() {
        val links = listOf(
            RawLink("https://example.com/a/report.pdf", "보고서 PDF"),
            RawLink("https://example.com/a/report.pdf", "중복"),
            RawLink("https://example.com/download/1", "다운로드"),
            RawLink("https://example.com/notice", "공지"),
        )
        val found = DownloadDetector.extract(links, "https://example.com", limit = 10)
        assertEquals(2, found.size)
        assertEquals("보고서 PDF", found[0].label)
        assertEquals("1", found[1].label)
    }

    @Test
    fun `파일 이름 뽑기`() {
        assertEquals("보고서.pdf", DownloadDetector.fileName("https://example.com/a/%EB%B3%B4%EA%B3%A0%EC%84%9C.pdf?x=1"))
    }
}
