package com.jinisoft.jiniscraper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoDetectorTest {

    @Test
    fun `영상 확장자를 알아본다`() {
        assertTrue(VideoDetector.isVideoUrl("https://example.com/media/clip.mp4"))
        assertTrue(VideoDetector.isVideoUrl("https://example.com/hls/playlist.m3u8"))
        assertTrue(VideoDetector.isVideoUrl("https://example.com/video/movie.webm"))
        assertTrue(VideoDetector.isVideoUrl("https://example.com/video/movie.mkv"))
        assertTrue(VideoDetector.isVideoUrl("https://example.com/video/movie.avi"))
        assertTrue(VideoDetector.isVideoUrl("https://example.com/video/movie.mov"))
        assertTrue(VideoDetector.isVideoUrl("https://example.com/dash/manifest.mpd"))
    }

    @Test
    fun `영상 사이트 재생 주소를 알아본다`() {
        assertTrue(VideoDetector.isVideoUrl("https://www.youtube.com/watch?v=abc123"))
        assertTrue(VideoDetector.isVideoUrl("https://youtu.be/abc123"))
        assertTrue(VideoDetector.isVideoUrl("https://vimeo.com/123456789"))
        assertFalse(VideoDetector.isVideoUrl("https://www.youtube.com/feed/subscriptions"))
    }

    @Test
    fun `일반 페이지와 문서는 동영상이 아니다`() {
        assertFalse(VideoDetector.isVideoUrl("https://example.com/notice/1"))
        assertFalse(VideoDetector.isVideoUrl("https://example.com/files/report.pdf"))
        assertFalse(VideoDetector.isVideoUrl("mailto:a@b.com"))
    }

    @Test
    fun `video source iframe 에서 온 링크는 확장자가 없어도 동영상`() {
        val fromVideo = RawLink("https://player.example.com/embed/abc", "플레이어", media = true)
        assertTrue(VideoDetector.isVideoLink(fromVideo))
        val plain = RawLink("https://example.com/notice/1", "공지")
        assertFalse(VideoDetector.isVideoLink(plain))
    }

    @Test
    fun `광고 링크는 동영상에서 뺀다`() {
        assertFalse(VideoDetector.isVideoUrl("https://doubleclick.net/video.mp4"))
    }

    @Test
    fun `extract 는 중복을 없애고 종류를 표시한다`() {
        val links = listOf(
            RawLink("https://example.com/a/clip.mp4", "영상1"),
            RawLink("https://example.com/a/clip.mp4", "중복"),
            RawLink("https://example.com/a/stream.m3u8", ""),
            RawLink("https://example.com/a/report.pdf", "문서"),
        )
        val found = VideoDetector.extract(links, "https://example.com", limit = 10)
        assertEquals(2, found.size)
        assertTrue(found.all { it.kind == LinkKind.VIDEO })
        assertEquals("영상1", found[0].label)
        assertEquals("stream.m3u8", found[1].label)
    }
}
