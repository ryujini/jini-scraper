package com.jinisoft.jiniscraper.fichier

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 주소 + 검색어 → 사이트 검색 주소 조합. */
class FichierSearchUrlTest {

    @Test
    fun `기본 주소와 검색어는 사이트 검색 주소가 된다`() {
        assertEquals(
            "https://dlpsgame.com/?s=God+of+war",
            FichierSearchUrl.build("https://dlpsgame.com/", "God of war"),
        )
    }

    @Test
    fun `분류 경로가 있어도 사이트 루트에서 검색한다`() {
        assertEquals(
            "https://dlpsgame.com/?s=God+of+war",
            FichierSearchUrl.build("https://dlpsgame.com/category/ps5/", "God of war"),
        )
    }

    @Test
    fun `이미 검색 주소면 검색어를 바꿔 넣는다`() {
        assertEquals(
            "https://dlpsgame.com/?s=God+of+war",
            FichierSearchUrl.build("https://dlpsgame.com/?s=old", "God of war"),
        )
    }

    @Test
    fun `query 자리표시자를 쓰는 주소는 그 자리에 넣는다`() {
        assertEquals(
            "https://search.example.com/find?q=God+of+war&type=game",
            FichierSearchUrl.build("https://search.example.com/find?q={query}&type=game", "God of war"),
        )
    }

    @Test
    fun `검색어가 비면 주소를 목록 페이지로 그대로 쓴다`() {
        assertEquals(
            "https://dlpsgame.com/list-game-ps5/",
            FichierSearchUrl.build("https://dlpsgame.com/list-game-ps5/", "  "),
        )
    }

    @Test
    fun `주소가 비면 기본 주소를 쓴다`() {
        assertEquals(
            "https://dlpsgame.com/?s=God+of+war",
            FichierSearchUrl.build("", "God of war"),
        )
    }

    @Test
    fun `스킴이 없어도 https 로 붙인다`() {
        assertEquals(
            "https://dlpsgame.com/?s=God+of+war",
            FichierSearchUrl.build("dlpsgame.com", "God of war"),
        )
    }

    @Test
    fun `한글 검색어도 인코딩한다`() {
        val url = FichierSearchUrl.build("https://dlpsgame.com/", "갓 오브 워")
        assertTrue(url.startsWith("https://dlpsgame.com/?s="))
        assertTrue(url.contains("%EA%B0%93"))
    }
}
