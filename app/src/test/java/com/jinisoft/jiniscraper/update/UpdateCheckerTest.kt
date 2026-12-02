package com.jinisoft.jiniscraper.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    private val releaseJson = """
        {
          "tag_name": "v1.0.1",
          "name": "지니스크랩 v1.0.1",
          "body": "동적 페이지 개선",
          "html_url": "https://github.com/ryujini/jini-scraper/releases/tag/v1.0.1",
          "assets": [
            {"name": "jini-scraper-v1.0.1.apk", "browser_download_url": "https://github.com/ryujini/jini-scraper/releases/download/v1.0.1/jini-scraper-v1.0.1.apk", "size": 8123456},
            {"name": "notes.txt", "browser_download_url": "https://example.com/notes.txt", "size": 10}
          ]
        }
    """.trimIndent()

    @Test
    fun `새 버전이 있으면 APK 주소까지 읽는다`() {
        val status = UpdateChecker.parse(releaseJson, "1.0.0")
        assertTrue(status is UpdateStatus.Newer)
        val newer = status as UpdateStatus.Newer
        assertEquals("1.0.1", newer.release.versionName)
        assertEquals("지니스크랩 v1.0.1", newer.release.title)
        assertEquals(
            "https://github.com/ryujini/jini-scraper/releases/download/v1.0.1/jini-scraper-v1.0.1.apk",
            newer.release.apkUrl,
        )
        assertEquals(8123456L, newer.release.apkSize)
        assertTrue(newer.release.notes.contains("동적"))
    }

    @Test
    fun `같은 버전이면 최신`() {
        val status = UpdateChecker.parse(releaseJson, "1.0.1")
        assertTrue(status is UpdateStatus.Latest)
        assertEquals("1.0.1", (status as UpdateStatus.Latest).current)
    }

    @Test
    fun `APK 가 없는 릴리스도 읽는다`() {
        val json = """{"tag_name":"v2.0.0","name":"2.0.0","html_url":"https://x","assets":[{"name":"a.zip"}]}"""
        val status = UpdateChecker.parse(json, "1.0.0")
        assertTrue(status is UpdateStatus.Newer)
        assertNull((status as UpdateStatus.Newer).release.apkUrl)
    }

    @Test
    fun `버전 표기가 없는 응답은 알 수 없음`() {
        assertTrue(UpdateChecker.parse("""{"message":"API rate limit exceeded"}""", "1.0.0") is UpdateStatus.Unknown)
        assertTrue(UpdateChecker.parse("", "1.0.0") is UpdateStatus.Unknown)
        assertTrue(UpdateChecker.parse("not json", "1.0.0") is UpdateStatus.Unknown)
    }

    @Test
    fun `이전 버전 태그는 최신으로 본다`() {
        val json = """{"tag_name":"v0.9.0","name":"0.9.0","html_url":"https://x","assets":[]}"""
        val status = UpdateChecker.parse(json, "1.0.0")
        assertTrue(status is UpdateStatus.Latest)
    }

    @Test
    fun `릴리스 정보가 온전하다`() {
        val newer = UpdateChecker.parse(releaseJson, "1.0.0") as UpdateStatus.Newer
        assertNotNull(newer.release.pageUrl)
    }
}
