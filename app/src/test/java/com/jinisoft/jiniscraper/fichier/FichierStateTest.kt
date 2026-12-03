package com.jinisoft.jiniscraper.fichier

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 결과 상태 요약(알림·화면 머리). */
class FichierStateTest {

    private fun item(status: ItemStatus, vararg urls: String, title: String = "게임") =
        FichierItem(
            title = title,
            detailUrl = "https://dlpsgame.com/$title/",
            status = status,
            links = urls.map { FichierLink(it) },
        )

    @Test
    fun `찾은 주소를 중복 없이 모은다`() {
        val state = FichierState(
            items = listOf(
                item(ItemStatus.DONE, "https://1fichier.com/?a1", "https://1fichier.com/?a2", title = "one"),
                item(ItemStatus.DONE, "https://1fichier.com/?a2", title = "two"),
            ),
        )
        assertEquals(listOf("https://1fichier.com/?a1", "https://1fichier.com/?a2"), state.allLinks())
        assertEquals(3, state.linkCount)
        assertEquals(2, state.foundCount)
    }

    @Test
    fun `요약에 확인 수와 주소 수가 들어간다`() {
        val state = FichierState(
            phase = FichierPhase.DONE,
            items = listOf(
                item(ItemStatus.DONE, "https://1fichier.com/?a1", title = "one"),
                item(ItemStatus.MANUAL, title = "two"),
                item(ItemStatus.PENDING, title = "three"),
            ),
        )
        val summary = state.summary()
        assertTrue(summary.contains("3개 중 2개"))
        assertTrue(summary.contains("1fichier 1개"))
        assertTrue(summary.contains("확인 필요 1곳"))
    }

    @Test
    fun `진행 문구는 확인 수와 찾은 주소를 보여 준다`() {
        val text = FichierProgress(
            itemsDone = 4,
            itemsTotal = 20,
            linksFound = 7,
            currentTitle = "God of War",
        ).text()
        assertTrue(text.contains("확인 4/20"))
        assertTrue(text.contains("1fichier 7개"))
        assertTrue(text.contains("God of War"))
    }
}
