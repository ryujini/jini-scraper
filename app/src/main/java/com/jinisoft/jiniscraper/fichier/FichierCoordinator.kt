package com.jinisoft.jiniscraper.fichier

import com.jinisoft.jiniscraper.core.PageContent
import com.jinisoft.jiniscraper.core.PageHeuristics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/** 페이지를 가져오는 방식. */
enum class FichierFetch { AUTO, STATIC, DYNAMIC }

/** 정적(OkHttp)·동적(WebView) 엔진을 감싼 창구 — 테스트에서는 가짜로 바꿔 끼웁니다. */
interface FichierPageSource {
    val hasDynamic: Boolean

    suspend fun fetch(
        url: String,
        prefer: FichierFetch = FichierFetch.AUTO,
        referer: String? = null,
    ): PageContent
}

/**
 * 1fichier 주소 추출 진행자.
 *
 * 1. 주소 + 검색어로 목록(검색 결과) 페이지를 받아 글 목록(제목 + 상세 주소)을 뽑습니다.
 * 2. 글마다 상세 페이지를 열어 1fichier 링크와 경유 페이지(`downloadgameps3.net/archives/…`,
 *    `filecrypt.cc/Container/…`)를 찾고, 경유 페이지까지 따라가 최종 `1fichier.com` 주소를 모읍니다.
 * 3. **항목 하나가 끝날 때마다 바로바로** [onUpdate] 로 결과를 내보냅니다(모아 두었다가 한 번에 주지 않음).
 * 4. 사람 확인(캡차·Cloudflare) 화면을 만나면 그 항목만 [ItemStatus.MANUAL] 로 표시하고
 *    다음 항목으로 계속 진행합니다 — 무한 대기하지 않습니다.
 * 5. 한 페이지의 글을 다 봤는데 **건수(`maxItems`)가 모자라면 다음 페이지로 자동으로** 넘어갑니다.
 *    건수를 비워 두면 다음 페이지 링크가 없을 때까지 끝까지 이어 갑니다(같은 페이지는 다시 열지 않음).
 */
class FichierCoordinator(
    private val source: FichierPageSource,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val sleeper: suspend (Long) -> Unit = { delay(it) },
    private val delayPicker: () -> Long = { 700L + (0..600).random() },
) {

    /** 한 번 사람 확인(Cloudflare 등)에 막힌 호스트 — 실행 중에는 같은 호스트를 다시 기다리지 않습니다. */
    private val blockedHosts = LinkedHashSet<String>()

    data class RunResult(
        val items: List<FichierItem>,
        val failed: Boolean = false,
        val message: String? = null,
    )

    suspend fun run(
        request: FichierRequest,
        onUpdate: (List<FichierItem>, FichierProgress) -> Unit,
    ): RunResult {
        val searchUrl = FichierSearchUrl.build(request.address, request.keyword)
        val maxItems = request.maxItems?.takeIf { it > 0 }?.coerceAtMost(FichierRequest.MAX_ITEMS_LIMIT)
        var progress = FichierProgress(stage = "목록을 불러오는 중", itemsTotal = maxItems ?: 0)
        onUpdate(emptyList(), progress)

        val items = ArrayList<FichierItem>()
        val seenDetails = LinkedHashSet<String>()
        val visitedPages = LinkedHashSet<String>()
        var pageUrl: String? = searchUrl
        var pageNumber = 0
        var resolvedCount = 0
        var message: String? = null

        while (pageUrl != null) {
            currentCoroutineContext().ensureActive()
            if (!visitedPages.add(Pagination.key(pageUrl))) break
            pageNumber++
            val firstPage = pageNumber == 1
            progress = progress.copy(
                stage = if (firstPage) "목록을 불러오는 중" else "${pageNumber}페이지 목록을 불러오는 중",
                page = pageNumber,
                itemsTotal = maxItems ?: items.size,
            )
            if (!firstPage) onUpdate(items.toList(), progress)

            val listPage = try {
                source.fetch(pageUrl, FichierFetch.AUTO, referer = if (firstPage) null else pageUrl)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                if (items.isEmpty()) {
                    return RunResult(
                        items = emptyList(),
                        failed = true,
                        message = "목록 페이지를 열지 못했습니다: " + (e.message ?: "알 수 없는 오류"),
                    )
                }
                message = "${pageNumber}페이지를 열지 못해 여기서 마쳤습니다"
                break
            }

            PageHeuristics.blockReason(listPage)?.let { reason ->
                if (items.isEmpty()) {
                    return RunResult(
                        items = emptyList(),
                        failed = true,
                        message = "목록 페이지에서 사람 확인이 필요합니다 · $reason\n" +
                            "아래 주소를 브라우저에서 한 번 열어 확인한 뒤 다시 시작해 주세요.\n$searchUrl",
                    )
                }
                message = "${pageNumber}페이지에서 사람 확인이 필요해 여기서 마쳤습니다"
                return RunResult(items = items.toList(), message = message)
            }

            var entries = parseEntries(listPage, FichierRequest.PAGE_ITEM_LIMIT)
            // 정적 HTML 에 목록이 없으면(자바스크립트로 그리는 목록) WebView 로 한 번 더 읽습니다.
            if (entries.isEmpty() && source.hasDynamic && firstPage) {
                val rendered = try {
                    source.fetch(pageUrl, FichierFetch.DYNAMIC, referer = null)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    null
                }
                if (rendered != null && PageHeuristics.blockReason(rendered) == null) {
                    entries = ListPageParser.parseLinks(
                        rendered.linksOrParse(),
                        rendered.finalUrl,
                        FichierRequest.PAGE_ITEM_LIMIT,
                    )
                }
            }

            if (firstPage && entries.isEmpty()) {
                return RunResult(
                    items = emptyList(),
                    failed = true,
                    message = "목록에서 글을 찾지 못했습니다. 주소와 검색어를 확인해 주세요.\n$searchUrl",
                )
            }

            val fresh = entries.filter { seenDetails.add(Pagination.key(it.url)) }
                .let { list ->
                    // 건수를 넘겨 상세 페이지를 여는 일이 없도록, 남은 자리만큼만 받습니다.
                    val remaining = maxItems?.minus(items.size) ?: Int.MAX_VALUE
                    list.take(remaining.coerceAtLeast(0))
                }
            if (fresh.isEmpty() && !firstPage) {
                message = "${pageNumber}페이지에서 새 글을 찾지 못해 여기서 마쳤습니다"
                break
            }
            if (fresh.isNotEmpty()) {
                fresh.forEach { items += FichierItem(title = it.title, detailUrl = it.url) }
                progress = progress.copy(
                    stage = "${pageNumber}페이지에서 글 ${fresh.size}개를 찾았습니다",
                    itemsTotal = maxItems ?: items.size,
                )
                onUpdate(items.toList(), progress)
            }

            for (item in fresh) {
                if (maxItems != null && resolvedCount >= maxItems) break
                currentCoroutineContext().ensureActive()
                val index = items.indexOfFirst { it.detailUrl == item.url }
                if (index < 0) continue
                val current = items[index]
                progress = progress.copy(
                    stage = "상세 페이지 확인 중",
                    currentTitle = current.title,
                    currentUrl = current.detailUrl,
                    linksFound = items.sumOf { it.links.size },
                    page = pageNumber,
                )
                items[index] = current.copy(status = ItemStatus.RUNNING, note = null)
                onUpdate(items.toList(), progress)

                val resolved = resolveItem(current, referer = searchUrl) { updated ->
                    // 항목 하나를 확인하는 도중에도 찾은 주소를 바로 화면에 올립니다.
                    items[index] = updated
                    onUpdate(
                        items.toList(),
                        progress.copy(linksFound = items.sumOf { it.links.size }),
                    )
                }
                items[index] = resolved
                resolvedCount++
                progress = progress.copy(
                    itemsDone = items.count { it.status != ItemStatus.PENDING && it.status != ItemStatus.RUNNING },
                    linksFound = items.sumOf { it.links.size },
                    stage = "확인 중",
                    currentTitle = current.title,
                )
                onUpdate(items.toList(), progress)

                if (maxItems == null || resolvedCount < maxItems) sleeper(delayPicker())
            }

            if (maxItems != null && resolvedCount >= maxItems) break

            val next = Pagination.nextUrl(listPage.html, listPage.finalUrl)
            if (next == null || Pagination.key(next) in visitedPages) break
            pageUrl = next
        }

        // 남은 대기 항목은 '중지'된 것으로 남기지 않고, 확인하지 못한 채 끝났다고 표시합니다.
        items.forEachIndexed { index, item ->
            if (item.status == ItemStatus.PENDING) items[index] = item.copy(note = "확인하지 못했습니다")
        }

        progress = progress.copy(stage = "완료", currentUrl = "", currentTitle = "", itemsDone = items.count { it.status != ItemStatus.PENDING })
        onUpdate(items.toList(), progress)
        return RunResult(items = items.toList(), message = message)
    }

    private fun parseEntries(page: PageContent, limit: Int): List<ListPageParser.Entry> = when {
        !page.html.isNullOrBlank() -> ListPageParser.parse(page.html, page.finalUrl, limit)
        else -> ListPageParser.parseLinks(page.linksOrParse(), page.finalUrl, limit)
    }

    /** 글 하나를 확인해 1fichier 주소를 모읍니다. */
    suspend fun resolveItem(
        item: FichierItem,
        referer: String? = null,
        onUpdate: (FichierItem) -> Unit = {},
    ): FichierItem {
        val links = LinkedHashMap<String, FichierLink>()
        val manualUrls = LinkedHashSet<String>()
        val notes = ArrayList<String>()

        var current = item.copy(status = ItemStatus.RUNNING, links = emptyList(), note = null, languages = "")
        val detail = tryFetch(item.detailUrl, FichierFetch.AUTO, referer)
        if (detail == null) {
            return current.copy(
                status = ItemStatus.FAILED,
                note = "상세 페이지를 열지 못했습니다",
                checkedAt = clock(),
            )
        }

        val detailBlock = PageHeuristics.blockReason(detail)
        if (detailBlock != null) {
            manualUrls += detail.finalUrl.ifBlank { item.detailUrl }
            notes += detailBlock
            blockedHosts += FichierLinks.hostOf(item.detailUrl)
        } else {
            val extraction = DetailExtractor.extract(detail)
            extraction.links.forEach { links.putIfAbsent(it.url, it.copy(via = FichierLinks.hostOf(detail.finalUrl))) }
            current = current.copy(links = links.values.toList(), languages = extraction.languages)
            onUpdate(current)

            followIntermediates(
                seeds = extraction.seeds,
                referer = item.detailUrl,
                links = links,
                manualUrls = manualUrls,
                notes = notes,
                onUpdate = {
                    current = current.copy(links = links.values.toList())
                    onUpdate(current)
                },
            )
        }

        val found = links.values.toList()
        val manual = manualUrls.firstOrNull()
        val note = when {
            found.isNotEmpty() && manualUrls.isNotEmpty() ->
                "경유 페이지 ${manualUrls.size}곳은 사람 확인이 필요합니다"
            notes.isNotEmpty() -> notes.first()
            found.isEmpty() -> "1fichier 주소가 없습니다"
            else -> null
        }
        val status = when {
            found.isNotEmpty() -> ItemStatus.DONE
            manual != null || manualUrls.isNotEmpty() -> ItemStatus.MANUAL
            else -> ItemStatus.NO_LINK
        }
        return current.copy(
            status = status,
            links = found,
            note = note,
            manualUrl = manual,
            checkedAt = clock(),
        )
    }

    /** 경유 페이지를 따라가며 1fichier 주소를 더 모읍니다. 묶음 제목·버전 설명은 넘겨받아 이어 붙입니다. */
    private suspend fun followIntermediates(
        seeds: List<DetailExtractor.Seed>,
        referer: String?,
        links: MutableMap<String, FichierLink>,
        manualUrls: MutableSet<String>,
        notes: MutableList<String>,
        onUpdate: () -> Unit,
    ) {
        val queue = ArrayDeque<QueuedPage>()
        val visited = LinkedHashSet<String>()
        seeds.forEach { seed ->
            if (visited.add(seed.url)) {
                queue += QueuedPage(seed.url, 1, seed.heading, seed.label)
            }
        }
        var followed = 0

        while (queue.isNotEmpty() && followed < MAX_INTERMEDIATES) {
            currentCoroutineContext().ensureActive()
            val queued = queue.removeFirst()
            followed++
            if (FichierLinks.hostOf(queued.url) in blockedHosts) {
                manualUrls += queued.url
                continue
            }
            val page = tryFetch(queued.url, FichierFetch.AUTO, referer)
            if (page == null) {
                notes += "경유 페이지를 열지 못했습니다: " + FichierLinks.hostOf(queued.url)
                continue
            }
            val blocked = PageHeuristics.blockReason(page)
            if (blocked != null) {
                manualUrls += page.finalUrl.ifBlank { queued.url }
                notes += blocked
                blockedHosts += FichierLinks.hostOf(queued.url)
                continue
            }
            val extraction = DetailExtractor.extract(page)
            val via = FichierLinks.hostOf(page.finalUrl)
            val before = links.size
            extraction.links.forEach { found ->
                val merged = found.copy(
                    via = via,
                    group = found.group.ifBlank { queued.heading },
                    label = found.label.ifBlank { queued.label },
                )
                val existing = links[merged.url]
                links[merged.url] = when {
                    existing == null -> merged
                    existing.group.isBlank() && merged.group.isNotBlank() -> existing.copy(
                        group = merged.group,
                        label = existing.label.ifBlank { merged.label },
                        languages = existing.languages.ifBlank { merged.languages },
                    )
                    else -> existing
                }
            }
            if (links.size != before) onUpdate()

            if (queued.depth < MAX_DEPTH) {
                extraction.seeds.forEach { next ->
                    if (visited.add(next.url)) {
                        queue += QueuedPage(
                            url = next.url,
                            depth = queued.depth + 1,
                            heading = next.heading.ifBlank { queued.heading },
                            label = next.label.ifBlank { queued.label },
                        )
                    }
                }
            }
        }
    }

    private data class QueuedPage(
        val url: String,
        val depth: Int,
        val heading: String,
        val label: String,
    )

    private suspend fun tryFetch(url: String, prefer: FichierFetch, referer: String?): PageContent? = try {
        source.fetch(url, prefer, referer)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (e: Exception) {
        null
    }

    companion object {
        /** 한 글에서 따라가 볼 경유 페이지 수 상한. */
        const val MAX_INTERMEDIATES = 10

        /** 경유 페이지를 따라가는 깊이(경유 → 그 안의 컨테이너까지). */
        const val MAX_DEPTH = 2
    }
}
