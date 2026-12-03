package com.jinisoft.jiniscraper.fichier

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 결과 화면에서 링크를 코드·지역 묶음으로 모으고, 결과 필터를 적용하는지. */
class FichierGroupingFilterTest {

    private fun link(
        url: String,
        label: String,
        group: String = "",
        languages: String = "",
    ) = FichierLink(url = url, label = label, group = group, languages = languages)

    private val twoGroups = FichierItem(
        title = "God Of War Ragnarok",
        detailUrl = "https://dlpsgame.com/god-of-war-ragnarok-ps5/",
        status = ItemStatus.DONE,
        links = listOf(
            link(
                "https://1fichier.com/?aaaaaaaaaaaa1111",
                "Game + Update 1.01 (7.00+)",
                "CUSA57767 – USA",
                "Voice: English, Korean\nScreen Languages: Korean",
            ),
            link("https://1fichier.com/?bbbbbbbbbbbb2222", "DLC", "CUSA57767 – USA", ""),
            link(
                "https://1fichier.com/?cccccccccccc3333",
                "Game (v05.005)",
                "PPSA08330 – EUR",
                "Voice: English, French",
            ),
        ),
    )

    @Test
    fun `링크를 묶음 제목 단위로 모은다`() {
        val groups = twoGroups.groups()
        assertEquals(2, groups.size)
        assertEquals("CUSA57767 – USA", groups[0].title)
        assertEquals(2, groups[0].links.size)
        assertTrue(groups[0].languages.contains("Voice: English, Korean"))
        assertEquals("PPSA08330 – EUR", groups[1].title)
        assertEquals(1, groups[1].links.size)
    }

    @Test
    fun `묶음 제목이 없으면 글 전체 언어를 그 묶음 언어로 쓴다`() {
        val item = FichierItem(
            title = "Some Game",
            detailUrl = "https://dlpsgame.com/some/",
            languages = "Language: English, Korean",
            links = listOf(link("https://1fichier.com/?dddddddddddd4444", "Game")),
        )
        val group = item.groups().single()
        assertEquals("", group.title)
        assertEquals("Language: English, Korean", group.languages)
    }

    @Test
    fun `필터가 비면 모든 항목이 그대로 보인다`() {
        assertEquals(listOf(twoGroups), FichierFilter.apply(listOf(twoGroups), "  "))
        assertTrue(FichierFilter.matches(twoGroups, ""))
    }

    @Test
    fun `대소문자 구분 없이 부분 일치로 찾는다`() {
        assertEquals(1, FichierFilter.apply(listOf(twoGroups), "korea").size)
        assertTrue(FichierFilter.matches(twoGroups, "KOREAN"))
        assertFalse(FichierFilter.matches(twoGroups, "japanese"))
    }

    @Test
    fun `여러 단어는 모두 들어 있어야 한다`() {
        assertTrue(FichierFilter.matches(twoGroups, "Korean English"))
        assertTrue(FichierFilter.matches(twoGroups, "Korean,English"))
        assertFalse(FichierFilter.matches(twoGroups, "Korean Japanese"))
    }

    @Test
    fun `묶음 제목이나 링크 라벨로도 찾는다`() {
        assertTrue(FichierFilter.matches(twoGroups, "CUSA57767"))
        assertTrue(FichierFilter.matches(twoGroups, "Update 1.01"))
        assertTrue(FichierFilter.matches(twoGroups, "DLC"))
    }

    @Test
    fun `묶음 하나만 맞으면 그 묶음의 링크만 남긴다`() {
        val filtered = FichierFilter.apply(listOf(twoGroups), "French").single()
        val groups = filtered.groups()
        assertEquals(1, groups.size)
        assertEquals("PPSA08330 – EUR", groups[0].title)
        assertEquals(1, filtered.links.size)
        assertEquals("https://1fichier.com/?cccccccccccc3333", filtered.links.single().url)
    }

    @Test
    fun `글 제목이 맞으면 모든 묶음이 그대로 보인다`() {
        val filtered = FichierFilter.apply(listOf(twoGroups), "Ragnarok").single()
        assertEquals(2, filtered.groups().size)
        assertEquals(3, filtered.links.size)
    }

    @Test
    fun `맞는 것이 하나도 없으면 빈 목록`() {
        assertTrue(FichierFilter.apply(listOf(twoGroups), "Nintendo Switch").isEmpty())
    }
}
