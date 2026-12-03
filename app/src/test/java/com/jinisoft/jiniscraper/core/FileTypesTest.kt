package com.jinisoft.jiniscraper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileTypesTest {

    @Test
    fun `문서형 Content-Type 은 파일로 본다`() {
        assertTrue(FileTypes.isFileContentType("application/pdf", "https://example.com/a"))
        assertTrue(FileTypes.isFileContentType("application/zip", "https://example.com/download"))
        assertTrue(FileTypes.isFileContentType("application/vnd.hancom.hwp", "https://example.com/x"))
        assertTrue(
            FileTypes.isFileContentType(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "https://example.com/x",
            ),
        )
    }

    @Test
    fun `HTML 은 파일이 아니다`() {
        assertFalse(FileTypes.isFileContentType("text/html; charset=utf-8", "https://example.com/board/1"))
        assertFalse(FileTypes.isFileContentType("application/json", "https://example.com/api"))
        assertFalse(FileTypes.isFileContentType(null, "https://example.com"))
    }

    @Test
    fun `일반 텍스트는 다운로드 모양일 때만 파일`() {
        assertFalse(FileTypes.isFileContentType("text/plain", "https://example.com/board/1"))
        assertTrue(FileTypes.isFileContentType("text/plain", "https://example.com/files/note.txt"))
        assertTrue(FileTypes.isFileContentType("application/octet-stream", "https://example.com/getfile?id=3"))
    }

    @Test
    fun `확장자가 없어도 파일 경로 모양을 알아본다`() {
        assertTrue(FileTypes.looksLikeDownload("https://example.com/atchfile/1234"))
        assertTrue(FileTypes.looksLikeDownload("https://example.com/view?fileName=report"))
        assertTrue(FileTypes.looksLikeDownload("https://example.com/attach/99"))
        assertFalse(FileTypes.looksLikeDownload("https://example.com/board/view?id=12"))
        assertFalse(FileTypes.looksLikeDownload("https://example.com/news/2026/12/03"))
    }

    @Test
    fun `Content-Type 으로 붙일 파일 이름을 고른다`() {
        assertEquals("1.pdf", FileTypes.suggestedName("application/pdf", "https://example.com/atchfile/1"))
        assertEquals("보고서.hwp", FileTypes.suggestedName("application/x-hwp", "https://example.com/%EB%B3%B4%EA%B3%A0%EC%84%9C.hwp"))
    }
}
