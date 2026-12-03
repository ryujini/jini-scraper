package com.jinisoft.jiniscraper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageRecordTest {

    private fun record(
        title: String = "",
        images: List<String> = emptyList(),
        files: List<String> = emptyList(),
        links: List<String> = emptyList(),
        status: String = PageRecord.STATUS_OK,
        collectedAt: String = "2026-12-03T00:00:00Z",
    ) = PageRecord(
        url = "https://example.com/board/1",
        title = title,
        images = images,
        files = files,
        links = links,
        parentUrl = "https://example.com/board",
        depth = 2,
        domain = "example.com",
        status = status,
        collectedAt = collectedAt,
    )

    @Test
    fun `페이지 내용으로 저장 레코드를 만든다`() {
        val page = PageContent(
            finalUrl = "https://example.com/board/1/",
            title = "자료실",
            description = "설명",
            content = "본문",
            images = listOf("https://example.com/img/a.jpg"),
            files = listOf("https://example.com/a.pdf"),
            links = listOf(RawLink("https://example.com/b")),
        )
        val out = PageRecord.fromPage(page, parentUrl = "https://example.com/board", depth = 2)
        assertEquals("https://example.com/board/1", out.url)
        assertEquals("자료실", out.title)
        assertEquals("example.com", out.domain)
        assertEquals("https://example.com/board", out.parentUrl)
        assertEquals(listOf("https://example.com/b"), out.links)
        assertEquals(PageRecord.STATUS_OK, out.status)
    }

    @Test
    fun `같은 URL 이면 새 행을 만들지 않고 새 항목만 합친다`() {
        val existing = record(
            title = "자료실",
            images = listOf("https://example.com/a.jpg"),
            files = listOf("https://example.com/a.pdf"),
            links = listOf("https://example.com/1"),
        )
        val incoming = record(
            images = listOf("https://example.com/a.jpg", "https://example.com/b.jpg"),
            files = listOf("https://example.com/b.hwp"),
            links = listOf("https://example.com/2"),
        )
        val merged = PageRecordMerger.merge(existing, incoming)
        assertEquals("자료실", merged.title)
        assertEquals(
            listOf("https://example.com/a.jpg", "https://example.com/b.jpg"),
            merged.images,
        )
        assertEquals(
            listOf("https://example.com/a.pdf", "https://example.com/b.hwp"),
            merged.files,
        )
        assertEquals(
            listOf("https://example.com/1", "https://example.com/2"),
            merged.links,
        )
    }

    @Test
    fun `성공 기록은 실패로 덮어쓰지 않는다` () {
        val success = record(status = PageRecord.STATUS_OK)
        val failed = record(status = PageRecord.STATUS_FAILED)
        assertEquals(PageRecord.STATUS_OK, PageRecordMerger.merge(success, failed).status)
        // 실패였다가 나중에 열리면 성공으로 갱신합니다.
        assertEquals(PageRecord.STATUS_OK, PageRecordMerger.merge(failed, success).status)
    }

    @Test
    fun `처음 보는 URL 이면 그대로 저장한다`() {
        val incoming = record(title = "새 글")
        assertEquals(incoming, PageRecordMerger.merge(null, incoming))
        assertTrue(PageRecordMerger.merge(null, incoming).content.isEmpty())
    }
}
