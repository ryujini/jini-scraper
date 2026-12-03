package com.jinisoft.jiniscraper.fichier

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1fichier 주소 정리·경유 페이지 판별·제외 규칙. */
class FichierLinksTest {

    @Test
    fun `제휴 파라미터를 떼고 표준형으로 만든다`() {
        assertEquals(
            "https://1fichier.com/?7ube447bnspmn1j7lbk6",
            FichierLinks.normalizeFichier("https://1fichier.com/?7ube447bnspmn1j7lbk6&af=2899507"),
        )
        assertEquals(
            "https://1fichier.com/?5ep1nhlq8yazw295xchw",
            FichierLinks.normalizeFichier("https://www.1fichier.com/?5ep1nhlq8yazw295xchw"),
        )
        assertEquals(
            "https://1fichier.com/?abc123",
            FichierLinks.normalizeFichier("http://1fichier.com/?abc123#top"),
        )
    }

    @Test
    fun `1fichier 가 아니거나 id 가 없으면 null`() {
        assertNull(FichierLinks.normalizeFichier("https://downloadgameps3.net/archives/55454"))
        assertNull(FichierLinks.normalizeFichier("https://1fichier.com/"))
        assertNull(FichierLinks.normalizeFichier("https://not1fichier.com/?abcd1234"))
    }

    @Test
    fun `1fichier 호스트 판별`() {
        assertTrue(FichierLinks.isFichier("https://1fichier.com/?abc"))
        assertTrue(FichierLinks.isFichier("https://www.1fichier.com/?abc"))
        assertFalse(FichierLinks.isFichier("https://1fichier.com.evil.com/?abc"))
    }

    @Test
    fun `경유 페이지는 다운로드 아카이브와 컨테이너만`() {
        assertTrue(FichierLinks.isIntermediate("https://downloadgameps3.net/archives/55454"))
        assertTrue(FichierLinks.isIntermediate("https://downloadgameps3.com/archives/18667"))
        assertTrue(FichierLinks.isIntermediate("https://filecrypt.cc/Container/1B5BA4BD77.html"))
        assertFalse(FichierLinks.isIntermediate("https://downloadgameps3.com/guide-download-game/"))
        assertFalse(FichierLinks.isIntermediate("https://downloadgameps3.net/"))
        assertFalse(FichierLinks.isIntermediate("https://1fichier.com/?abc123"))
    }

    @Test
    fun `가이드·SNS·광고·이미지는 제외한다`() {
        assertTrue(FichierLinks.isIgnored("https://downloadgameps3.com/guide-download-game/"))
        assertTrue(FichierLinks.isIgnored("https://downloadgameps3.com/guide-download-game-use-jdownload/"))
        assertTrue(FichierLinks.isIgnored("https://x.com/qtr_703/status/1995035936737137116"))
        assertTrue(FichierLinks.isIgnored("https://www.youtube.com/playlist?list=PLn7"))
        assertTrue(FichierLinks.isIgnored("https://blogger.googleusercontent.com/img/b/R29vZ2xl/1.jpg"))
        assertTrue(FichierLinks.isIgnored("https://ad.a-ads.com/2059396?size=728x90"))
        assertTrue(FichierLinks.isIgnored("https://clk.sh/xyz"))
        assertFalse(FichierLinks.isIgnored("https://downloadgameps3.net/archives/55454"))
    }

    @Test
    fun `목록 페이지에서 글 링크가 아닌 것을 거른다`() {
        assertTrue(FichierLinks.isListNoise("https://dlpsgame.com/category/simulation/"))
        assertTrue(FichierLinks.isListNoise("https://dlpsgame.com/page/2/?s=God+of+war"))
        assertTrue(FichierLinks.isListNoise("https://dlpsgame.com/all-guide-install-ps5-2024/"))
        assertFalse(FichierLinks.isListNoise("https://dlpsgame.com/god-of-war-ps4-pkg/"))
    }
}
