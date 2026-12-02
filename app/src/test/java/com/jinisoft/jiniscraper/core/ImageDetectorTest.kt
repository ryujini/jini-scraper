package com.jinisoft.jiniscraper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageDetectorTest {

    @Test
    fun `이미지 확장자를 알아본다`() {
        assertTrue(ImageDetector.isImageUrl("https://example.com/a/photo.jpg"))
        assertTrue(ImageDetector.isImageUrl("https://example.com/a/photo.jpeg"))
        assertTrue(ImageDetector.isImageUrl("https://example.com/a/photo.png"))
        assertTrue(ImageDetector.isImageUrl("https://example.com/a/photo.webp"))
        assertTrue(ImageDetector.isImageUrl("https://example.com/a/photo.gif"))
        assertTrue(ImageDetector.isImageUrl("https://example.com/a/photo.avif"))
        assertTrue(ImageDetector.isImageUrl("https://example.com/a/photo.svg"))
    }

    @Test
    fun `이미지 CDN 주소를 알아본다`() {
        assertTrue(ImageDetector.isImageUrl("https://i.imgur.com/AbCdEf.png"))
        assertTrue(ImageDetector.isImageUrl("https://postfiles.pstatic.net/MjAyNjEy/filename?type=w966"))
        assertTrue(ImageDetector.isImageUrl("https://res.cloudinary.com/demo/image/upload/sample"))
    }

    @Test
    fun `1x1 픽셀과 아이콘 배지는 사진이 아니다`() {
        assertFalse(ImageDetector.isImageUrl("https://example.com/pixel/1x1.gif"))
        assertFalse(ImageDetector.isImageUrl("https://example.com/img/spacer.png"))
        assertFalse(ImageDetector.isImageUrl("https://example.com/static/logo.png"))
        assertFalse(ImageDetector.isImageUrl("https://example.com/icon/favicon.ico"))
        assertFalse(ImageDetector.isImageUrl("https://example.com/badge/sale.svg"))
        assertFalse(ImageDetector.isImageUrl("https://example.com/ads/banner.png"))
    }

    @Test
    fun `광고 링크는 사진에서 뺀다`() {
        assertFalse(ImageDetector.isImageUrl("https://doubleclick.net/photo.jpg"))
    }

    @Test
    fun `img 요소에서 온 링크는 확장자가 없어도 사진`() {
        val fromImg = RawLink("https://cdn.example.com/render?id=42", "사진", image = true)
        assertTrue(ImageDetector.isImageLink(fromImg))
        assertFalse(ImageDetector.isImageLink(RawLink("https://example.com/notice/1", "공지")))
    }

    @Test
    fun `srcset 에서 가장 큰 후보를 고른다`() {
        assertEquals(
            "https://example.com/big.jpg",
            ImageDetector.largestFromSrcset("https://example.com/small.jpg 480w, https://example.com/big.jpg 1200w"),
        )
        assertEquals(
            "https://example.com/x2.jpg",
            ImageDetector.largestFromSrcset("https://example.com/x1.jpg 1x, https://example.com/x2.jpg 2x"),
        )
        assertNull(ImageDetector.largestFromSrcset(""))
    }

    @Test
    fun `extract 는 중복을 없애고 종류를 표시한다`() {
        val links = listOf(
            RawLink("https://example.com/a/photo.jpg", "사진1"),
            RawLink("https://example.com/a/photo.jpg", "중복"),
            RawLink("https://example.com/a/photo2.png", ""),
            RawLink("https://example.com/a/logo.png", ""),
        )
        val found = ImageDetector.extract(links, "https://example.com", limit = 10)
        assertEquals(2, found.size)
        assertTrue(found.all { it.kind == LinkKind.IMAGE })
        assertEquals("사진1", found[0].label)
        assertEquals("photo2.png", found[1].label)
    }
}
