package com.jinisoft.jiniscraper.fichier

import com.jinisoft.jiniscraper.core.PageContent
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/** 목록 → 상세 → 경유 페이지를 따라가며 항목별로 바로 내보내는지. */
class FichierCoordinatorTest {

    private val listUrl = "https://dlpsgame.com/?s=God+of+war"
    private val itemOne = "https://dlpsgame.com/god-of-war-ragnarok-ps5/"
    private val itemTwo = "https://dlpsgame.com/god-of-war-2-ps2-free/"
    private val itemThree = "https://dlpsgame.com/god-of-war-ps4-pkg/"
    private val intermediate = "https://downloadgameps3.net/archives/44304"

    private fun payload(html: String): String {
        val encoded = Base64.getEncoder().encodeToString(html.toByteArray())
        return """<div class="secure-data" data-payload="$encoded"></div>"""
    }

    private val listHtml = """
        <div class="post">
          <h2 class="post-title entry-title"><a href="$itemOne">God Of War Ragnarok</a></h2>
        </div>
        <div class="post">
          <h2 class="post-title entry-title"><a href="$itemTwo">God of War 2</a></h2>
        </div>
        <div class="post">
          <h2 class="post-title entry-title"><a href="$itemThree">God of War</a></h2>
        </div>
    """.trimIndent()

    private val itemOneHtml = """
        <div class="post-body">
          <p><a href="https://1fichier.com/?f5p7ifnfqe7dvvprknx6&amp;af=123">1File</a></p>
          ${payload("""<p><a href="https://downloadgameps3.net/archives/44304">Akia</a></p><p><a href="https://1fichier.com/?5ep1nhlq8yazw295xchw">1File</a></p>""")}
        </div>
    """.trimIndent()

    private val intermediateHtml = """
        <div class="post-body">
          <p><a href="https://1fichier.com/?tzmt9ek8v6dc04nlk2cv">1File</a></p>
          <p><a href="https://downloadgameps3.com/guide-download-game/">Guide</a></p>
        </div>
    """.trimIndent()

    private class FakeSource(private val pages: Map<String, PageContent>) : FichierPageSource {
        override val hasDynamic: Boolean get() = true
        val requests = mutableListOf<String>()

        override suspend fun fetch(url: String, prefer: FichierFetch, referer: String?): PageContent {
            requests += url
            return pages[url] ?: throw IllegalStateException("페이지 없음: $url")
        }
    }

    private fun source() = FakeSource(
        mapOf(
            listUrl to PageContent(finalUrl = listUrl, html = listHtml),
            itemOne to PageContent(finalUrl = itemOne, html = itemOneHtml),
            intermediate to PageContent(finalUrl = intermediate, html = intermediateHtml),
            itemTwo to PageContent(finalUrl = itemTwo, html = "<html><body>Just a moment...</body></html>", statusCode = 403),
            itemThree to PageContent(finalUrl = itemThree, html = "<html><body><p>설명만 있는 글</p></body></html>"),
        ),
    )

    @Test
    fun `목록부터 상세·경유 페이지까지 따라가 최종 주소를 모은다`() = runBlocking {
        val fake = source()
        val snapshots = mutableListOf<Pair<List<FichierItem>, FichierProgress>>()
        val coordinator = FichierCoordinator(
            source = fake,
            clock = { 1L },
            sleeper = { },
            delayPicker = { 0L },
        )

        val result = coordinator.run(
            FichierRequest(address = "https://dlpsgame.com/", keyword = "God of war"),
        ) { items, progress -> snapshots += items.toList() to progress }

        assertEquals(3, result.items.size)
        assertTrue(!result.failed)

        val first = result.items[0]
        assertEquals(ItemStatus.DONE, first.status)
        assertEquals(3, first.links.size)
        assertEquals(
            setOf(
                "https://1fichier.com/?f5p7ifnfqe7dvvprknx6",
                "https://1fichier.com/?5ep1nhlq8yazw295xchw",
                "https://1fichier.com/?tzmt9ek8v6dc04nlk2cv",
            ),
            first.links.map { it.url }.toSet(),
        )
        assertEquals("downloadgameps3.net", first.links.first { it.url.contains("tzmt9ek8") }.via)
        assertTrue(fake.requests.contains(intermediate))
    }

    @Test
    fun `차단된 항목은 사람 확인으로 표시하고 다음 항목을 계속한다`() = runBlocking {
        val fake = source()
        val coordinator = FichierCoordinator(source = fake, clock = { 1L }, sleeper = { }, delayPicker = { 0L })

        val result = coordinator.run(
            FichierRequest(address = "https://dlpsgame.com/", keyword = "God of war"),
        ) { _, _ -> }

        val second = result.items[1]
        assertEquals(ItemStatus.MANUAL, second.status)
        assertEquals(itemTwo, second.manualUrl)
        assertTrue(second.note.orEmpty().contains("403"))

        // 차단된 항목 뒤의 항목도 끝까지 확인했습니다(멈추지 않음).
        val third = result.items[2]
        assertEquals(ItemStatus.NO_LINK, third.status)
        assertTrue(fake.requests.contains(itemThree))
    }

    @Test
    fun `항목이 확인될 때마다 진행 상황을 바로 내보낸다`() = runBlocking {
        val coordinator = FichierCoordinator(source = source(), clock = { 1L }, sleeper = { }, delayPicker = { 0L })
        val snapshots = mutableListOf<List<FichierItem>>()

        coordinator.run(FichierRequest(address = "https://dlpsgame.com/", keyword = "God of war")) { items, _ ->
            snapshots += items.toList()
        }

        // 목록을 찾은 직후(모두 대기), 첫 항목 완료, ... 마지막까지 여러 번 나뉘어 나옵니다.
        assertTrue(snapshots.size >= 6)
        assertTrue(snapshots.first().all { it.status == ItemStatus.PENDING })
        assertTrue(snapshots.any { snapshot -> snapshot.firstOrNull()?.links?.isNotEmpty() == true })
        val doneBeforeLast = snapshots.dropLast(1).any { snapshot ->
            snapshot.getOrNull(1)?.status == ItemStatus.PENDING &&
                snapshot.firstOrNull()?.status == ItemStatus.DONE
        }
        assertTrue("첫 항목 결과가 마지막 항목 확인 전에 이미 나와야 합니다", doneBeforeLast)
    }

    @Test
    fun `목록 페이지 자체가 막히면 시작하지 않고 이유를 알려 준다`() = runBlocking {
        val blocked = FakeSource(
            mapOf(listUrl to PageContent(finalUrl = listUrl, html = "<html>Just a moment...</html>", statusCode = 403)),
        )
        val coordinator = FichierCoordinator(source = blocked, clock = { 1L }, sleeper = { }, delayPicker = { 0L })

        val result = coordinator.run(FichierRequest(address = "https://dlpsgame.com/", keyword = "God of war")) { _, _ -> }

        assertTrue(result.failed)
        assertTrue(result.items.isEmpty())
        assertTrue(result.message.orEmpty().contains("사람 확인"))
    }

    @Test
    fun `목록이 비면 안내 문구와 함께 실패한다`() = runBlocking {
        val empty = FakeSource(
            mapOf(listUrl to PageContent(finalUrl = listUrl, html = "<html><body><p>결과 없음</p></body></html>")),
        )
        val coordinator = FichierCoordinator(source = empty, clock = { 1L }, sleeper = { }, delayPicker = { 0L })

        val result = coordinator.run(FichierRequest(address = "https://dlpsgame.com/", keyword = "God of war")) { _, _ -> }

        assertTrue(result.failed)
        assertTrue(result.message.orEmpty().contains("찾지 못했습니다"))
    }

    @Test
    fun `항목 하나만 다시 추출할 수 있다`() = runBlocking {
        val fake = source()
        val coordinator = FichierCoordinator(source = fake, clock = { 1L }, sleeper = { }, delayPicker = { 0L })

        val retried = coordinator.resolveItem(FichierItem(title = "God Of War Ragnarok", detailUrl = itemOne))

        assertEquals(ItemStatus.DONE, retried.status)
        assertEquals(3, retried.links.size)
    }
}
