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
        assertTrue(VideoDetector.isVideoUrl("https://example.com/media/clip.mp4?token=abc"))
    }

    @Test
    fun `영상 사이트 재생 주소를 알아본다`() {
        assertTrue(VideoDetector.isVideoUrl("https://www.youtube.com/watch?v=abc123"))
        assertTrue(VideoDetector.isVideoUrl("https://m.youtube.com/watch?v=abc123&list=PL1"))
        assertTrue(VideoDetector.isVideoUrl("https://youtu.be/abc123"))
        assertTrue(VideoDetector.isVideoUrl("https://www.youtube.com/shorts/abc123"))
        assertTrue(VideoDetector.isVideoUrl("https://www.youtube.com/embed/abc123"))
        assertTrue(VideoDetector.isVideoUrl("https://www.youtube.com/live/abc123"))
        assertTrue(VideoDetector.isVideoUrl("https://vimeo.com/123456789"))
        assertTrue(VideoDetector.isVideoUrl("https://www.dailymotion.com/video/x8abc123"))
        assertTrue(VideoDetector.isVideoUrl("https://tv.naver.com/v/12345678"))
        assertFalse(VideoDetector.isVideoUrl("https://www.youtube.com/feed/subscriptions"))
    }

    @Test
    fun `유튜브 채널 홈 목록 검색은 영상이 아니다`() {
        assertFalse(VideoDetector.isVideoUrl("https://www.youtube.com/"))
        assertFalse(VideoDetector.isVideoUrl("https://www.youtube.com/@somechannel"))
        assertFalse(VideoDetector.isVideoUrl("https://www.youtube.com/channel/UCabc123"))
        assertFalse(VideoDetector.isVideoUrl("https://www.youtube.com/c/SomeChannel"))
        assertFalse(VideoDetector.isVideoUrl("https://www.youtube.com/feed/trending"))
        assertFalse(VideoDetector.isVideoUrl("https://www.youtube.com/results?search_query=budget"))
        assertFalse(VideoDetector.isVideoUrl("https://www.youtube.com/playlist?list=PL123456"))
        assertFalse(VideoDetector.isVideoUrl("https://www.youtube.com/watch"))
        assertFalse(VideoDetector.isVideoUrl("https://www.youtube.com/watch?list=PL123456"))
        assertFalse(VideoDetector.isVideoUrl("https://youtu.be/"))
    }

    @Test
    fun `주소에 video 라는 단어만 있으면 영상이 아니다`() {
        assertFalse(VideoDetector.isVideoUrl("https://example.com/video/guide"))
        assertFalse(VideoDetector.isVideoUrl("https://example.com/videos"))
        assertFalse(VideoDetector.isVideoUrl("https://example.com/video?id=123"))
        assertFalse(VideoDetector.isVideoUrl("https://news.example.com/video/2026/12/03/abc"))
        assertFalse(VideoDetector.isVideoUrl("https://example.com/board/video-notice"))
        assertFalse(VideoDetector.isVideoUrl("https://i.ytimg.com/vi/abc123/hqdefault.jpg"))
        assertFalse(VideoDetector.isVideoUrl("https://example.com/thumb/video.jpg"))
    }

    @Test
    fun `일반 페이지와 문서는 동영상이 아니다`() {
        assertFalse(VideoDetector.isVideoUrl("https://example.com/notice/1"))
        assertFalse(VideoDetector.isVideoUrl("https://example.com/files/report.pdf"))
        assertFalse(VideoDetector.isVideoUrl("https://vimeo.com/channels/staffpicks"))
        assertFalse(VideoDetector.isVideoUrl("https://www.dailymotion.com/channel/news"))
        assertFalse(VideoDetector.isVideoUrl("mailto:a@b.com"))
    }

    @Test
    fun `video source 요소에서 온 링크는 동영상`() {
        val fromVideo = RawLink("https://cdn.example.com/stream", "플레이어", media = true)
        assertTrue(VideoDetector.isVideoLink(fromVideo))
        val plain = RawLink("https://example.com/notice/1", "공지")
        assertFalse(VideoDetector.isVideoLink(plain))
    }

    @Test
    fun `iframe 은 주소가 영상 재생 주소일 때만 동영상`() {
        // 유튜브 채널 페이지를 끼워 넣은 iframe — 영상이 아닙니다.
        val channel = RawLink("https://www.youtube.com/channel/UCabc123", "채널", media = true, embed = true)
        assertFalse(VideoDetector.isVideoLink(channel))
        // 지도·위젯 iframe — 영상이 아닙니다.
        val map = RawLink("https://maps.google.com/maps?q=Seoul", "지도", media = true, embed = true)
        assertFalse(VideoDetector.isVideoLink(map))
        // 유튜브 재생 주소를 끼워 넣은 iframe — 영상입니다.
        val player = RawLink("https://www.youtube.com/embed/abc123", "재생", media = true, embed = true)
        assertTrue(VideoDetector.isVideoLink(player))
    }

    @Test
    fun `영상 보기 버튼은 실제 재생 주소에만 붙인다`() {
        assertTrue(
            VideoDetector.isPlayable(
                DownloadLink("https://example.com/a.mp4", "a.mp4", "https://example.com", LinkKind.VIDEO),
            ),
        )
        assertTrue(
            VideoDetector.isPlayable(
                DownloadLink("https://youtu.be/abc123", "영상", "https://example.com", LinkKind.VIDEO),
            ),
        )
        // 예전 버전이 잘못 동영상으로 저장해 둔 링크는 버튼을 띄우지 않습니다.
        assertFalse(
            VideoDetector.isPlayable(
                DownloadLink(
                    "https://www.youtube.com/channel/UCabc123",
                    "채널",
                    "https://example.com",
                    LinkKind.VIDEO,
                ),
            ),
        )
        assertFalse(
            VideoDetector.isPlayable(
                DownloadLink("https://example.com/video/guide", "안내", "https://example.com", LinkKind.VIDEO),
            ),
        )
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
            RawLink("https://www.youtube.com/channel/UCabc123", "채널"),
        )
        val found = VideoDetector.extract(links, "https://example.com", limit = 10)
        assertEquals(2, found.size)
        assertTrue(found.all { it.kind == LinkKind.VIDEO })
        assertEquals("영상1", found[0].label)
        assertEquals("stream.m3u8", found[1].label)
    }
}
