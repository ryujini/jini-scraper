package com.jinisoft.jiniscraper.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** 페이지를 가져오는 두 엔진(정적·동적)의 공통 창구. */
interface PageSource {
    val hasDynamic: Boolean
    suspend fun staticFetch(url: String): PageContent
    suspend fun dynamicFetch(url: String): PageContent
}

/**
 * 너비 우선(BFS) 스크랩 진행자.
 *
 * - 검색 프리셋에서 쉼표로 나뉜 키워드 그룹은 그룹마다 검색 주소를 만들어 차례로 모읍니다.
 * - 대상 페이지(깊이 1)에서 링크를 모으고, 지정한 깊이까지 한 단계씩 들어가며
 *   다운로드·동영상·뉴스 링크를 찾습니다. `visited`로 중복 방문·무한 반복을 막습니다.
 * - 페이지 사이에는 사람처럼 랜덤 대기(기본 0.8~2.0초)를 둡니다.
 * - 캡차·Cloudflare·403/429 같은 '사람 확인' 화면을 만나면 그 자리에서 멈추고
 *   [ScrapeResume]을 들려 돌려줍니다. 확인이 끝나면 멈춘 지점부터 이어집니다.
 * - 페이지를 하나 살펴볼 때마다 [ScrapeResult]를 조각조각 내보내([onPartial])
 *   화면에서 진행 중에도 결과를 볼 수 있게 합니다.
 */
class ScrapeCoordinator(
    private val source: PageSource,
    private val options: ScrapeOptions,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val sleeper: suspend (Long) -> Unit = { delay(it) },
    private val delayPicker: () -> Long = { Politeness.nextDelay() },
) {

    suspend fun run(
        request: ScrapeRequest,
        resume: ScrapeResume? = null,
        onProgress: (ScrapeProgress) -> Unit,
        onPartial: (ScrapeResult) -> Unit = {},
    ): ScrapeOutcome {
        val started = clock()
        val roots = targetUrlsOf(request)
        val primary = roots.firstOrNull().orEmpty()
        if (roots.isEmpty() || !UrlTools.isHttp(primary)) {
            return ScrapeOutcome.Failed("주소가 올바르지 않습니다. https:// 로 시작하는 주소를 넣어 주세요.")
        }
        if ((request.targetKind == TargetKind.GOOGLE || request.targetKind == TargetKind.NAVER) &&
            request.keyword.isBlank()
        ) {
            return ScrapeOutcome.Failed("검색할 키워드를 넣어 주세요.")
        }

        val maxDepth = if (!options.followSearchLinks) 1 else request.maxDepth.coerceIn(1, 5)
        val targetCount = if (request.targetCount > 0) request.targetCount else options.targetCount

        var state = resume ?: ScrapeResume(
            targetLabel = labelOf(request, primary),
            targetUrl = primary,
            roots = roots,
            rootIndex = 0,
            targetReady = false,
        )

        // 1) 루트 페이지(검색 결과 또는 직접 주소)를 차례로 살펴봅니다.
        while (!state.targetReady && state.rootIndex < state.roots.size) {
            val root = state.roots[state.rootIndex]
            val loadingMessage = if (state.roots.size > 1) {
                "검색 ${state.rootIndex + 1}/${state.roots.size} 불러오는 중"
            } else {
                "대상 페이지를 불러오는 중입니다"
            }
            onProgress(ScrapeProgress(ScrapeProgress.Stage.LOADING, loadingMessage, root))

            val page = try {
                fetchPage(root, request, preferDynamic = request.manualVerified && state.blockedUrl == root)
            } catch (e: ScrapeException) {
                return ScrapeOutcome.Failed(e.message ?: "페이지를 열지 못했습니다.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return ScrapeOutcome.Failed("페이지를 열지 못했습니다: " + (e.message ?: "알 수 없는 오류"))
            }

            PageHeuristics.blockReason(page)?.let { reason ->
                return ScrapeOutcome.NeedsManualCheck(
                    url = page.finalUrl.ifBlank { root },
                    reason = reason,
                    resume = state.copy(blockedUrl = root),
                )
            }
            if (page.statusCode >= 400) {
                // 이 검색은 열리지 않았으니 다음 루트로 넘어갑니다.
                state = state.copy(rootIndex = state.rootIndex + 1, blockedUrl = null)
                continue
            }

            onProgress(
                ScrapeProgress(
                    ScrapeProgress.Stage.COLLECTING,
                    if (page.title.isBlank()) "링크를 모으는 중입니다"
                    else "링크를 모으는 중 · ${page.title.take(50)}",
                    page.finalUrl,
                ),
            )

            // 메인(루트) 페이지를 먼저 끝까지 분석합니다 — 링크를 모두 분류(뉴스·동영상·다운로드·사진·기타)해
            // 결과와 건수를 이 단계에서 완성한 뒤에야 상세 페이지로 넘어갑니다.
            val children = collectChildren(
                page = page,
                request = request,
                filterByKeyword = request.targetKind == TargetKind.URL,
                serp = isSearchRoot(request, root),
            )
            val group = extractGroup(
                page = page,
                request = request,
                title = page.title.ifBlank { UrlTools.host(root) },
                url = root,
                remainingBudget = (options.maxDownloadsTotal - state.totalFiles).coerceAtLeast(0),
                excludeFromOther = children.urls,
                serp = isSearchRoot(request, root),
            )

            val visited = state.visited.toMutableSet()
            visited.add(UrlTools.normalize(root))
            val queue = ArrayDeque(state.queue)
            children.links.forEach { child ->
                if (state.done.size + queue.size < MAX_NODES && visited.add(child.url)) {
                    queue.addLast(QueueItem(child.url, child.title, depth = 2))
                }
            }

            state = state.copy(
                queue = queue.toList(),
                done = if (group.links.isEmpty()) state.done else state.done + group,
                visited = visited.toList(),
                totalFiles = state.totalFiles + group.countedLinks.size,
                adSkipped = state.adSkipped + children.adSkipped,
                duplicatesSkipped = state.duplicatesSkipped + children.duplicatesSkipped,
                rootIndex = state.rootIndex + 1,
                blockedUrl = null,
            )
            onPartial(partialResult(request, state, started))
            if (targetCount > 0 && state.totalFiles >= targetCount) break
        }
        state = state.copy(targetReady = true)

        if (state.queue.isEmpty() && state.done.isEmpty()) {
            return ScrapeOutcome.Failed(
                "이 페이지에서 링크를 찾지 못했습니다. 다른 주소나 키워드로 해 보시거나, 동적 처리로 바꿔 보세요.",
            )
        }

        val reachedAtTarget = targetCount > 0 && state.totalFiles >= targetCount
        if (reachedAtTarget || state.queue.isEmpty()) {
            return finish(
                request = request,
                state = state,
                targetReached = reachedAtTarget,
                maxDepth = maxDepth,
                started = started,
                onProgress = onProgress,
            )
        }

        // 2) 너비 우선으로 깊이를 늘려 가며 살펴봅니다.
        val done = state.done.toMutableList()
        val queue = ArrayDeque(state.queue)
        val visited = state.visited.toMutableSet()
        var totalFiles = state.totalFiles
        var adSkipped = state.adSkipped
        var duplicatesSkipped = state.duplicatesSkipped
        var processed = 0
        var targetReached = false

        while (queue.isNotEmpty()) {
            val item = queue.first()
            if (item.depth > maxDepth) break

            onProgress(
                ScrapeProgress(
                    ScrapeProgress.Stage.DOWNLOADS,
                    "탐색 중 · 깊이 ${item.depth}/$maxDepth · 남은 ${queue.size}곳",
                    item.url,
                    totalFiles,
                    done.size + queue.size,
                ),
            )
            if (processed > 0) sleeper(delayPicker())
            processed++

            val preferDynamic = request.manualVerified && state.blockedUrl == item.url
            val page = fetchQuietly(item.url, request, preferDynamic)

            val group: SearchLink = if (page == null) {
                SearchLink(
                    title = item.title.ifBlank { UrlTools.host(item.url) },
                    url = item.url,
                    note = "페이지를 열지 못했습니다",
                )
            } else {
                val reason = PageHeuristics.blockReason(page)
                if (reason != null) {
                    return ScrapeOutcome.NeedsManualCheck(
                        url = item.url,
                        reason = reason,
                        resume = state.copy(
                            queue = queue.toList(),
                            done = done.toList(),
                            visited = visited.toList(),
                            totalFiles = totalFiles,
                            adSkipped = adSkipped,
                            duplicatesSkipped = duplicatesSkipped,
                            targetReady = true,
                            blockedUrl = item.url,
                        ),
                    )
                }
                if (page.statusCode >= 400) {
                    SearchLink(
                        title = item.title.ifBlank { UrlTools.host(item.url) },
                        url = item.url,
                        note = "페이지를 열지 못했습니다 (HTTP ${page.statusCode})",
                    )
                } else {
                    // 이 페이지의 링크를 먼저 모두 분류한 뒤에야 더 깊은 페이지로 넘어갑니다.
                    val children = if (item.depth < maxDepth) {
                        collectChildren(
                            page = page,
                            request = request,
                            filterByKeyword = request.targetKind == TargetKind.URL || item.depth >= 2,
                            serp = isSearchRoot(request, item.url),
                        )
                    } else {
                        null
                    }
                    if (children != null) {
                        adSkipped += children.adSkipped
                        duplicatesSkipped += children.duplicatesSkipped
                    }
                    val extracted = extractGroup(
                        page = page,
                        request = request,
                        title = item.title.ifBlank { page.title }.ifBlank { UrlTools.host(item.url) },
                        url = item.url,
                        remainingBudget = (options.maxDownloadsTotal - totalFiles).coerceAtLeast(0),
                        excludeFromOther = children?.urls ?: emptySet(),
                        serp = isSearchRoot(request, item.url),
                    )
                    totalFiles += extracted.countedLinks.size

                    children?.links?.forEach { child ->
                        if (done.size + queue.size < MAX_NODES && visited.add(child.url)) {
                            queue.addLast(QueueItem(child.url, child.title, item.depth + 1))
                        }
                    }
                    extracted
                }
            }

            queue.removeFirst()
            done += group

            val reached = targetCount > 0 && totalFiles >= targetCount
            val snapshot = state.copy(
                queue = queue.toList(),
                done = done.toList(),
                visited = visited.toList(),
                totalFiles = totalFiles,
                adSkipped = adSkipped,
                duplicatesSkipped = duplicatesSkipped,
                targetReady = true,
            )
            onPartial(partialResult(request, snapshot, started))
            if (reached) {
                targetReached = true
                break
            }
        }

        val finalState = state.copy(
            queue = queue.toList(),
            done = done.toList(),
            visited = visited.toList(),
            totalFiles = totalFiles,
            adSkipped = adSkipped,
            duplicatesSkipped = duplicatesSkipped,
            targetReady = true,
        )
        return finish(
            request = request,
            state = finalState,
            targetReached = targetReached,
            maxDepth = maxDepth,
            started = started,
            onProgress = onProgress,
        )
    }

    /** 요청이 가리키는 페이지들. 쉼표로 나눈 키워드 그룹은 그룹마다 하나씩. */
    fun targetUrlsOf(request: ScrapeRequest): List<String> = when (request.targetKind) {
        TargetKind.URL -> listOf(request.url.trim())
        TargetKind.GOOGLE -> {
            val groups = KeywordMatcher.groupsRaw(request.keyword)
            if (groups.isEmpty()) {
                listOf(GoogleSearch.buildUrl(request.keyword))
            } else {
                groups.map { GoogleSearch.buildUrl(it.joinToString(" ")) }.distinct()
            }
        }

        TargetKind.NAVER -> {
            val groups = KeywordMatcher.groupsRaw(request.keyword)
            if (groups.isEmpty()) {
                listOf(NaverSearch.buildUrl(request.keyword))
            } else {
                groups.map { NaverSearch.buildUrl(it.joinToString(" ")) }.distinct()
            }
        }
    }

    private fun finish(
        request: ScrapeRequest,
        state: ScrapeResume,
        targetReached: Boolean,
        maxDepth: Int,
        started: Long,
        onProgress: (ScrapeProgress) -> Unit,
    ): ScrapeOutcome {
        val pending = state.queue.map { item ->
            SearchLink(
                title = item.title.ifBlank { UrlTools.host(item.url) },
                url = item.url,
                note = when {
                    targetReached -> "목표 건수에 도달해 살펴보지 않았습니다"
                    item.depth > maxDepth -> "탐색 깊이(${maxDepth}단계)까지라 들어가지 않았습니다"
                    else -> null
                },
            )
        }
        val links = state.done + pending
        val result = ScrapeResult(
            targetLabel = state.targetLabel,
            targetUrl = state.targetUrl,
            keyword = request.keyword.trim(),
            mode = request.mode,
            links = links,
            adSkipped = state.adSkipped,
            duplicatesSkipped = state.duplicatesSkipped,
            targetReached = targetReached,
            startedAt = started,
            finishedAt = clock(),
        )
        onProgress(
            ScrapeProgress(
                ScrapeProgress.Stage.DONE,
                (if (targetReached) "목표 건수 도달 · " else "완료 · ") +
                    "검색 링크 ${result.links.size}개 · 다운로드 ${result.downloadCount}개 · " +
                    "동영상 ${result.videoCount}개 · 뉴스 ${result.newsCount}개 · " +
                    "사진 ${result.imageCount}개 · 기타 ${result.otherCount}개 (전체 ${result.fileCount}개)",
                null,
                result.fileCount,
                result.links.size,
            ),
        )
        return ScrapeOutcome.Success(result)
    }

    private fun partialResult(request: ScrapeRequest, state: ScrapeResume, started: Long): ScrapeResult {
        val pending = state.queue.map { SearchLink(title = it.title.ifBlank { UrlTools.host(it.url) }, url = it.url) }
        return ScrapeResult(
            targetLabel = state.targetLabel,
            targetUrl = state.targetUrl,
            keyword = request.keyword.trim(),
            mode = request.mode,
            links = state.done + pending,
            adSkipped = state.adSkipped,
            duplicatesSkipped = state.duplicatesSkipped,
            startedAt = started,
            finishedAt = clock(),
        )
    }

    private fun labelOf(request: ScrapeRequest, target: String): String = when (request.targetKind) {
        TargetKind.GOOGLE -> GoogleSearch.label(request.keyword)
        TargetKind.NAVER -> NaverSearch.label(request.keyword)
        TargetKind.URL -> UrlTools.host(target).ifBlank { target }
    }

    private class ChildLinks(
        val links: List<SearchLink>,
        val adSkipped: Int,
        val duplicatesSkipped: Int,
    ) {
        val urls: Set<String> get() = links.mapTo(LinkedHashSet()) { it.url }
    }

    /** 구글 '검색 결과' 루트인지 — 이때만 SERP 전용 필터를 씁니다. */
    private fun isSearchRoot(request: ScrapeRequest, url: String): Boolean =
        request.targetKind == TargetKind.GOOGLE && SearchWaitSpec.isSearchResultsPage(url)

    /**
     * 다음에 살펴볼 '검색 링크'를 모으는 곳.
     *
     * [serp]가 true면 구글 검색 결과 페이지를 수집하는 중입니다. 이때는 광고·트래킹과
     * 순수 구글 내비게이션/정책/계정 링크만 빼고, SNS·뉴스·유튜브·외부 사이트·유용한 구글 결과
     * 카드(금융·지도·플레이 등)는 모두 모읍니다(첫 페이지 결과 누락 방지).
     */
    private fun collectChildren(
        page: PageContent,
        request: ScrapeRequest,
        filterByKeyword: Boolean,
        serp: Boolean = false,
    ): ChildLinks {
        var adSkipped = 0
        var duplicatesSkipped = 0
        val base = page.finalUrl
        val seen = LinkedHashSet<String>()
        val candidates = ArrayList<RawLink>()
        // 구글 SERP 첫 페이지 결과가 기본 20개 상한에 중간에 잘리지 않도록 넉넉히 둡니다.
        val cap = if (serp) maxOf(options.maxSearchLinks, SERP_MIN_LINKS) else options.maxSearchLinks

        for (link in page.linksOrParse()) {
            val resolved = UrlTools.resolve(base, link.url) ?: link.url
            val unwrapped = UrlTools.unwrap(resolved)
            if (!UrlTools.isHttp(unwrapped)) continue
            val url = UrlTools.normalize(unwrapped)
            if (!seen.add(url)) {
                duplicatesSkipped++
                continue
            }
            if (LinkFilter.shouldSkip(link.copy(url = url))) {
                adSkipped++
                continue
            }
            if (serp) {
                // 결과 카드의 썸네일·끼워 넣은 플레이어는 '페이지'가 아니므로 검색 링크가 아닙니다.
                if (link.image || link.media) continue
                if (GoogleSerpFilter.isSerpNoise(url)) continue
            } else {
                if (NoiseFilter.isNoise(url) || LinkRanker.isExcluded(url)) continue
                if (link.downloadAttr || link.media) continue
                if (DownloadDetector.isDownloadUrl(url) || VideoDetector.isVideoUrl(url) ||
                    NewsDetector.isNewsUrl(url)
                ) {
                    continue
                }
            }
            if (filterByKeyword && request.keyword.isNotBlank() &&
                !LinkRanker.matches(link.text, url, request.keyword) &&
                !LinkRanker.isPagination(link.text, url)
            ) {
                continue
            }
            candidates += link.copy(url = url, text = link.text.trim().ifBlank { UrlTools.host(url) })
            if (candidates.size >= cap) break
        }

        val ranked = LinkRanker.rank(candidates, request.keyword)
        return ChildLinks(
            links = ranked.map { SearchLink(title = it.text.take(200), url = it.url) },
            adSkipped = adSkipped,
            duplicatesSkipped = duplicatesSkipped,
        )
    }

    /**
     * 페이지 하나의 링크를 종류별로 나눕니다.
     *
     * 뉴스·동영상·다운로드·사진을 먼저 뽑고, 어디에도 해당하지 않는 유효한 일반 링크는
     * '기타'로 빠짐없이 남깁니다([excludeFromOther]는 다음 단계에서 따로 보여 줄 링크).
     *
     * [serp]는 구글 SERP 루트입니다. 이때는 구글 내비게이션/검색 탭 링크를 '기타'로 남기지 않습니다.
     * 직접 URL + 키워드 검색이면 '기타'도 키워드에 맞는 링크만 남깁니다(검색 링크와 같은 기준).
     */
    private fun extractGroup(
        page: PageContent,
        request: ScrapeRequest,
        title: String,
        url: String,
        remainingBudget: Int,
        excludeFromOther: Set<String> = emptySet(),
        serp: Boolean = false,
    ): SearchLink {
        val pageLinks = page.linksOrParse()
        val limit = minOf(options.maxDownloadsPerLink, remainingBudget.coerceAtLeast(0))
        val wantAll = request.collectKind == ResultKind.ALL
        val news = if (wantAll || request.collectKind == ResultKind.NEWS) {
            NewsDetector.extract(pageLinks, url, limit)
        } else {
            emptyList()
        }
        val nonNews = pageLinks.filterNot { NewsDetector.isNewsLink(it) }
        val videos = if (wantAll || request.collectKind == ResultKind.VIDEO) {
            VideoDetector.extract(nonNews, url, limit)
        } else {
            emptyList()
        }
        val nonVideo = nonNews.filterNot { VideoDetector.isVideoLink(it) }
        val downloads = if (wantAll || request.collectKind == ResultKind.DOWNLOAD) {
            DownloadDetector.extract(
                nonVideo.filterNot { ImageDetector.isImageLink(it) },
                url,
                limit,
            )
        } else {
            emptyList()
        }
        val images = if (wantAll || request.collectKind == ResultKind.IMAGE) {
            ImageDetector.extract(nonVideo, url, limit)
        } else {
            emptyList()
        }
        val keyword = request.keyword.trim()
        val filterByKeyword = request.targetKind == TargetKind.URL && keyword.isNotBlank()
        val otherCandidates = pageLinks
            .filterNot { it.image || it.media }
            .filterNot { link -> serp && GoogleSerpFilter.isSerpNoise(link.url) }
            .filterNot { link ->
                filterByKeyword &&
                    !LinkRanker.matches(link.text, link.url, keyword) &&
                    !LinkRanker.isPagination(link.text, link.url)
            }
        val others = if (wantAll || request.collectKind == ResultKind.OTHER) {
            OtherDetector.extract(otherCandidates, url, options.maxOtherLinksPerPage, excludeFromOther)
        } else {
            emptyList()
        }
        val found = news + videos + downloads + images + others
        return SearchLink(
            title = title.ifBlank { UrlTools.host(url) }.take(200),
            url = url,
            links = found,
            note = if (found.isEmpty()) "이 페이지에서는 링크를 찾지 못했습니다" else null,
        )
    }

    private suspend fun fetchPage(
        url: String,
        request: ScrapeRequest,
        preferDynamic: Boolean = false,
    ): PageContent = when (request.mode) {
        ProcessMode.DYNAMIC -> dynamicOrThrow(url)
        ProcessMode.STATIC -> source.staticFetch(url)
        ProcessMode.AUTO -> autoFetch(url, request, preferDynamic)
    }

    private suspend fun autoFetch(url: String, request: ScrapeRequest, preferDynamic: Boolean): PageContent {
        // 수동 확인을 마친 뒤에는 그 WebView 의 쿠키로 바로 이어서 받습니다.
        if (preferDynamic && source.hasDynamic) {
            val dynamic = quietDynamic(url)
            if (dynamic != null) return dynamic
        }

        val static = try {
            source.staticFetch(url)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }

        if (static == null) {
            if (source.hasDynamic) return dynamicOrThrow(url)
            throw ScrapeException("페이지를 열지 못했습니다.")
        }

        val blocked = PageHeuristics.blockReason(static)
        val linkCount = static.linksOrParse().size
        val needsRendering = PageHeuristics.isLikelyScriptRendered(static, linkCount)
        // 구글·네이버 검색은 정적 HTML 에 결과 링크가 거의 없습니다(JS 챌린지·리다이렉트).
        // 그대로 읽으면 0건이 되므로 WebView 로 실제 결과가 그려질 때까지 기다립니다.
        val searchNeedsRendering = SearchWaitSpec.needsRendering(static, url)
        if ((blocked != null || needsRendering || searchNeedsRendering) && source.hasDynamic) {
            val dynamic = quietDynamic(url)
            if (dynamic != null) return dynamic
        }
        return static
    }

    private suspend fun dynamicOrThrow(url: String): PageContent {
        if (!source.hasDynamic) {
            throw ScrapeException("동적(WebView) 처리를 이 기기에서 쓸 수 없습니다. 정적 처리로 바꿔 보세요.")
        }
        return source.dynamicFetch(url)
    }

    private suspend fun quietDynamic(url: String): PageContent? = try {
        source.dynamicFetch(url)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private suspend fun fetchQuietly(
        url: String,
        request: ScrapeRequest,
        preferDynamic: Boolean,
    ): PageContent? = try {
        fetchPage(url, request, preferDynamic)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    companion object {
        /** 한 번의 스크랩에서 열어 볼 페이지 수 상한(큐 폭주 방지). */
        const val MAX_NODES = 300

        /** 구글 검색 첫 페이지 결과를 중간에 잘라 버리지 않기 위한 최소 상한. */
        const val SERP_MIN_LINKS = 40
    }
}
