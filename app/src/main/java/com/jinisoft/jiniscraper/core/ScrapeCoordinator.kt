package com.jinisoft.jiniscraper.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** 페이지를 가져오는 두 엔진(정적·동적)의 공통 창구. */
interface PageSource {
    val hasDynamic: Boolean
    suspend fun staticFetch(url: String): PageContent
    suspend fun dynamicFetch(url: String): PageContent

    /**
     * 동적(WebView) 엔진의 진행 상황을 받으면서 페이지를 엽니다.
     *
     * [targetLinks] 가 0 보다 크면 그만큼 찾았을 때 검색 '더보기'를 즉시 그만둡니다.
     * 진행 상황을 지원하지 않는 구현은 기본 구현(그냥 [dynamicFetch])을 쓰면 됩니다.
     */
    suspend fun dynamicFetch(
        url: String,
        targetLinks: Int,
        onProgress: (FetchProgress) -> Unit,
    ): PageContent = dynamicFetch(url)

    /**
     * 주소의 응답 Content-Type 만 가볍게 확인합니다(확장자가 없는 다운로드 주소 판별용).
     * 확인할 수 없으면 null — 이때는 주소 모양만으로 판단합니다.
     */
    suspend fun probeContentType(url: String): String? = null
}

/**
 * 너비 우선(BFS) 스크랩 진행자.
 *
 * - 검색 프리셋에서 쉼표로 나뉜 키워드 그룹은 그룹마다 검색 주소를 만들어 차례로 모읍니다.
 * - 대상 페이지(깊이 1)에서 링크를 모으고, 지정한 깊이까지 한 단계씩 들어가며
 *   다운로드·동영상·뉴스·사진 링크를 찾습니다. `visited`로 중복 방문·무한 반복을 막습니다.
 * - 페이지 사이에는 사람처럼 랜덤 대기(기본 0.8~2.0초)를 두고, 같은 도메인에는 최소 간격을 지킵니다.
 * - 캡차·Cloudflare·403/429 같은 '사람 확인' 화면을 만나면 그 자리에서 멈추고
 *   [ScrapeResume]을 들려 돌려줍니다. 확인이 끝나면 멈춘 지점부터 이어집니다.
 * - 페이지를 하나 살펴볼 때마다 [ScrapeResult]를 조각조각 내보내([onPartial])
 *   화면에서 진행 중에도 결과를 볼 수 있게 합니다.
 * - 살펴본 페이지는 [PageRecord]로 넘겨([onPage]) 페이지 단위 DB에 중복 없이 쌓습니다.
 */
class ScrapeCoordinator(
    private val source: PageSource,
    private val options: ScrapeOptions,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val sleeper: suspend (Long) -> Unit = { delay(it) },
    private val delayPicker: () -> Long = { Politeness.nextDelay() },
    private val onPage: ((PageRecord) -> Unit)? = null,
) {

    /** 같은 도메인에 마지막으로 요청한 시각(간격 제한용). */
    private val lastHitByHost = HashMap<String, Long>()

    /** Content-Type 확인 결과 캐시(같은 주소를 두 번 확인하지 않음). */
    private val contentTypeCache = HashMap<String, String?>()
    private var contentTypeProbes = 0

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

        val maxDepth = if (!options.followSearchLinks) 1 else ScrapeLimits.clampDepth(request.maxDepth)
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
                fetchPage(
                    url = root,
                    request = request,
                    preferDynamic = request.manualVerified && state.blockedUrl == root,
                    targetLinks = targetCount,
                    onLiveProgress = liveProgress(root, onProgress),
                )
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
                recordFailed(root, parentUrl = "", depth = 1, title = "")
                state = state.copy(
                    rootIndex = state.rootIndex + 1,
                    blockedUrl = null,
                    pagesVisited = state.pagesVisited + 1,
                    failedCount = state.failedCount + 1,
                )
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
            val serp = isSearchRoot(request, root)
            val naverSerp = isNaverSearchRoot(request, root)
            val pageLinks = enrichFiles(page.linksOrParse())
            val children = collectChildren(
                page = page,
                request = request,
                filterByKeyword = request.targetKind == TargetKind.URL,
                serp = serp,
                naverSerp = naverSerp,
                parentUrl = page.finalUrl.ifBlank { root },
                childDepth = 2,
                pageLinks = pageLinks,
            )
            val extracted = extractGroup(
                page = page,
                request = request,
                title = page.title.ifBlank { UrlTools.host(root) },
                url = root,
                remainingBudget = (options.maxDownloadsTotal - state.totalFiles).coerceAtLeast(0),
                excludeFromOther = children.urls,
                serp = serp,
                naverSerp = naverSerp,
                pageLinks = pageLinks,
            )
            // 1단계(검색 링크 내부까지 들어가지 않기)에서는 검색 결과 링크를 대기열에 넣지 않고
            // 루트 그룹의 '기타' 결과로 바로 담습니다. 예전에는 이 링크들을 대기열에만 넣고 '기타'에서
            // 빼 버려, 다음 단계에서 깊이 초과로 건너뛰면서 결과가 0건으로 끝났습니다.
            val depthOne = maxDepth <= 1
            val group = if (depthOne) mergeShallowResults(extracted, children.links, request) else extracted

            val visited = state.visited.toMutableSet()
            visited.add(UrlTools.normalize(root))
            val queue = ArrayDeque(state.queue)
            if (!depthOne) {
                children.links.forEach { child ->
                    if (ScrapeLimits.withinUrlBudget(queue.size, state.done.size) && visited.add(child.url)) {
                        queue.addLast(
                            QueueItem(
                                url = child.url,
                                title = child.title,
                                depth = 2,
                                parentUrl = page.finalUrl.ifBlank { root },
                                discoveredFrom = page.finalUrl.ifBlank { root },
                                snippet = child.snippet,
                                source = child.source,
                            ),
                        )
                    }
                }
            }

            recordPage(page, parentUrl = "", depth = 1, group = group)
            state = state.copy(
                queue = queue.toList(),
                done = if (group.links.isEmpty()) state.done else state.done + group,
                visited = visited.toList(),
                totalFiles = state.totalFiles + group.countedLinks.size,
                adSkipped = state.adSkipped + children.adSkipped,
                duplicatesSkipped = state.duplicatesSkipped + children.duplicatesSkipped,
                rootIndex = state.rootIndex + 1,
                blockedUrl = null,
                pagesVisited = state.pagesVisited + 1,
                contentCount = state.contentCount + contentIncrement(page),
                searchResults = state.searchResults + if (serp) children.links.size else 0,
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
        var pagesVisited = state.pagesVisited
        var contentCount = state.contentCount
        var failedCount = state.failedCount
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
            if (processed > 0) sleeper(nextDelayFor(item.url))
            processed++
            pagesVisited++

            val preferDynamic = request.manualVerified && state.blockedUrl == item.url
            val page = fetchQuietly(
                url = item.url,
                request = request,
                preferDynamic = preferDynamic,
                targetLinks = targetCount,
                onLiveProgress = liveProgress(item.url, onProgress, depth = item.depth, maxDepth = maxDepth),
            )

            val group: SearchLink = if (page == null) {
                failedCount++
                recordFailed(item.url, item.parentUrl, item.depth, item.title)
                SearchLink(
                    title = item.title.ifBlank { UrlTools.host(item.url) },
                    url = item.url,
                    note = "페이지를 열지 못했습니다",
                    parentUrl = item.parentUrl,
                    depth = item.depth,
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
                            pagesVisited = pagesVisited,
                            contentCount = contentCount,
                            failedCount = failedCount,
                        ),
                    )
                }
                if (page.statusCode >= 400) {
                    failedCount++
                    recordFailed(item.url, item.parentUrl, item.depth, item.title)
                    SearchLink(
                        title = item.title.ifBlank { UrlTools.host(item.url) },
                        url = item.url,
                        note = "페이지를 열지 못했습니다 (HTTP ${page.statusCode})",
                        parentUrl = item.parentUrl,
                        depth = item.depth,
                    )
                } else {
                    // 이 페이지의 링크를 먼저 모두 분류한 뒤에야 더 깊은 페이지로 넘어갑니다.
                    val pageLinks = enrichFiles(page.linksOrParse())
                    val children = if (item.depth < maxDepth) {
                        collectChildren(
                            page = page,
                            request = request,
                            filterByKeyword = request.targetKind == TargetKind.URL || item.depth >= 2,
                            serp = isSearchRoot(request, item.url),
                            naverSerp = isNaverSearchRoot(request, item.url),
                            parentUrl = page.finalUrl.ifBlank { item.url },
                            childDepth = item.depth + 1,
                            pageLinks = pageLinks,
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
                        naverSerp = isNaverSearchRoot(request, item.url),
                        pageLinks = pageLinks,
                        parentUrl = item.parentUrl,
                        depth = item.depth,
                    )
                    totalFiles += extracted.countedLinks.size
                    contentCount += contentIncrement(page)
                    recordPage(page, parentUrl = item.parentUrl, depth = item.depth, group = extracted)

                    children?.links?.forEach { child ->
                        if (ScrapeLimits.withinUrlBudget(queue.size, done.size) && visited.add(child.url)) {
                            queue.addLast(
                                QueueItem(
                                    url = child.url,
                                    title = child.title,
                                    depth = item.depth + 1,
                                    parentUrl = page.finalUrl.ifBlank { item.url },
                                    discoveredFrom = page.finalUrl.ifBlank { item.url },
                                    snippet = child.snippet,
                                    source = child.source,
                                ),
                            )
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
                pagesVisited = pagesVisited,
                contentCount = contentCount,
                failedCount = failedCount,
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
            pagesVisited = pagesVisited,
            contentCount = contentCount,
            failedCount = failedCount,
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
                parentUrl = item.parentUrl,
                depth = item.depth,
                snippet = item.snippet,
                source = item.source,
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
            stats = statsOf(state, links),
        )
        onProgress(
            ScrapeProgress(
                ScrapeProgress.Stage.DONE,
                (if (targetReached) "목표 건수 도달 · " else "완료 · ") +
                    "검색 링크 ${result.links.size}개 · 다운로드 ${result.downloadCount}개 · " +
                    "동영상 ${result.videoCount}개 · 뉴스 ${result.newsCount}개 · " +
                    "사진 ${result.imageCount}개 · 기타 ${result.otherCount}개 (전체 ${result.fileCount}개)" +
                    " · " + result.stats.summary(),
                null,
                result.fileCount,
                result.links.size,
            ),
        )
        return ScrapeOutcome.Success(result)
    }

    private fun partialResult(request: ScrapeRequest, state: ScrapeResume, started: Long): ScrapeResult {
        val pending = state.queue.map {
            SearchLink(
                title = it.title.ifBlank { UrlTools.host(it.url) },
                url = it.url,
                parentUrl = it.parentUrl,
                depth = it.depth,
                snippet = it.snippet,
                source = it.source,
            )
        }
        val links = state.done + pending
        return ScrapeResult(
            targetLabel = state.targetLabel,
            targetUrl = state.targetUrl,
            keyword = request.keyword.trim(),
            mode = request.mode,
            links = links,
            adSkipped = state.adSkipped,
            duplicatesSkipped = state.duplicatesSkipped,
            startedAt = started,
            finishedAt = clock(),
            stats = statsOf(state, links),
        )
    }

    private fun statsOf(state: ScrapeResume, links: List<SearchLink>): ScrapeStats {
        val linksFound = links.sumOf { it.links.size }
        return ScrapeStats(
            searchResults = state.searchResults,
            pagesVisited = state.pagesVisited,
            contentsCollected = state.contentCount,
            linksFound = linksFound,
            duplicatesRemoved = state.duplicatesSkipped,
            failedPages = state.failedCount,
            adsRemoved = state.adSkipped,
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
     * 네이버 '검색 결과' 루트인지 — 이때는 네이버 검색 메뉴·도움말 같은 검색 화면 링크만 빼고
     * 기사(`n.news.naver.com`)·언론사·결과 링크는 모두 남깁니다.
     */
    private fun isNaverSearchRoot(request: ScrapeRequest, url: String): Boolean =
        request.targetKind == TargetKind.NAVER && SearchWaitSpec.isSearchResultsPage(url)

    /**
     * 네이버 검색 화면의 '검색 결과가 아닌' 링크인지.
     *
     * 검색 탭·쇼핑·사전·지도·홈(`www.naver.com`) 같은 네이버 자체 서비스 링크입니다.
     * 다만 네이버 뉴스 기사(`n.news.naver.com`, `news.naver.com`)는 결과이므로 남깁니다.
     * (예전에는 `.naver.com` 을 통째로 빼서 기사까지 잃었습니다.)
     */
    private fun isNaverNoise(url: String): Boolean {
        if (NoiseFilter.isNoise(url)) return true
        val host = UrlTools.host(url)
        return host.endsWith(".naver.com") && !NewsDetector.isNewsHost(host)
    }

    /**
     * 다음에 살펴볼 '검색 링크'를 모으는 곳.
     *
     * [serp]가 true면 구글 검색 결과 페이지를 수집하는 중입니다. 이때는 광고·트래킹과
     * 순수 구글 내비게이션/정책/계정 링크만 빼고, SNS·뉴스·유튜브·외부 사이트·유용한 구글 결과
     * 카드(금융·지도·플레이 등)는 모두 모읍니다(첫 페이지 결과 누락 방지).
     *
     * 검색 결과 카드에서 설명·출처를 함께 얻을 수 있으면 [SearchLink.snippet]·[SearchLink.source]에
     * 담아 결과 화면에 보여 줍니다.
     */
    private fun collectChildren(
        page: PageContent,
        request: ScrapeRequest,
        filterByKeyword: Boolean,
        serp: Boolean = false,
        naverSerp: Boolean = false,
        parentUrl: String = "",
        childDepth: Int = 2,
        pageLinks: List<RawLink>? = null,
    ): ChildLinks {
        var adSkipped = 0
        var duplicatesSkipped = 0
        val base = page.finalUrl
        val seen = LinkedHashSet<String>()
        val candidates = ArrayList<RawLink>()
        // 구글 SERP 첫 페이지 결과가 기본 20개 상한에 중간에 잘리지 않도록 넉넉히 둡니다.
        val cap = if (serp) maxOf(options.maxSearchLinks, SERP_MIN_LINKS) else options.maxSearchLinks
        val snippets = page.serpSnippets.entries.associate { UrlTools.normalize(it.key) to it.value }
        val sources = page.serpSources.entries.associate { UrlTools.normalize(it.key) to it.value }

        for (link in pageLinks ?: page.linksOrParse()) {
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
                if (naverSerp && isNaverNoise(url)) continue
                if (NoiseFilter.isNoise(url) || LinkRanker.isExcluded(url)) continue
                if (link.downloadAttr || link.media) continue
                // 네이버 검색 결과에서는 기사·파일 링크도 다음 단계에서 들어가 볼 '검색 링크'입니다.
                if (!naverSerp && (DownloadDetector.isDownloadUrl(url) || VideoDetector.isVideoUrl(url) ||
                        NewsDetector.isNewsUrl(url))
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
            links = ranked.map {
                SearchLink(
                    title = it.text.take(200),
                    url = it.url,
                    snippet = snippets[it.url],
                    source = sources[it.url],
                    parentUrl = parentUrl.ifBlank { page.finalUrl },
                    depth = childDepth,
                )
            },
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
        naverSerp: Boolean = false,
        pageLinks: List<RawLink>? = null,
        parentUrl: String = "",
        depth: Int = 1,
    ): SearchLink {
        val linksForGroup = pageLinks ?: page.linksOrParse()
        val limit = minOf(options.maxDownloadsPerLink, remainingBudget.coerceAtLeast(0))
        val wantAll = request.collectKind == ResultKind.ALL
        val news = if (wantAll || request.collectKind == ResultKind.NEWS) {
            NewsDetector.extract(linksForGroup, url, limit)
        } else {
            emptyList()
        }
        val nonNews = linksForGroup.filterNot { NewsDetector.isNewsLink(it) }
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
        val otherCandidates = linksForGroup
            .filterNot { it.image || it.media }
            .filterNot { link -> serp && GoogleSerpFilter.isSerpNoise(link.url) }
            .filterNot { link -> naverSerp && isNaverNoise(link.url) }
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
            parentUrl = parentUrl,
            depth = depth,
        )
    }

    /**
     * 확장자가 없는 '다운로드 모양' 주소 몇 개만 Content-Type 을 확인해,
     * 서버가 PDF·문서로 내려주면 파일 링크로 승격합니다(페이지당 최대 8개, 실행 전체 40개).
     */
    private suspend fun enrichFiles(links: List<RawLink>): List<RawLink> {
        var perPage = 0
        return links.map { link ->
            if (perPage >= ScrapeLimits.MAX_CONTENT_TYPE_PROBES_PER_PAGE ||
                contentTypeProbes >= ScrapeLimits.MAX_CONTENT_TYPE_PROBES_PER_RUN ||
                link.image || link.media || link.downloadAttr ||
                DownloadDetector.isDownloadUrl(link.url) ||
                !FileTypes.looksLikeDownload(link.url)
            ) {
                return@map link
            }
            val key = UrlTools.normalize(link.url)
            val type = if (contentTypeCache.containsKey(key)) {
                contentTypeCache[key]
            } else {
                perPage++
                contentTypeProbes++
                val fetched = runCatching { source.probeContentType(link.url) }.getOrNull()
                contentTypeCache[key] = fetched
                fetched
            }
            if (FileTypes.isFileContentType(type, link.url)) {
                link.copy(downloadAttr = true)
            } else {
                link
            }
        }
    }

    private fun contentIncrement(page: PageContent): Int =
        if (page.content.isNotBlank() || page.description.isNotBlank() ||
            page.images.isNotEmpty() || page.headings.isNotEmpty()
        ) {
            1
        } else {
            0
        }

    /** 살펴본 페이지를 페이지 단위 DB 로 넘깁니다. */
    private fun recordPage(page: PageContent, parentUrl: String, depth: Int, group: SearchLink?) {
        val sink = onPage ?: return
        val extraFiles = group?.downloads.orEmpty().map { it.url }
        val extraVideos = group?.videos.orEmpty().map { it.url }
        val extraImages = group?.images.orEmpty().map { it.url }
        runCatching {
            sink(
                PageRecord.fromPage(
                    page = page,
                    parentUrl = parentUrl,
                    depth = depth,
                    status = PageRecord.STATUS_OK,
                    extraImages = extraImages,
                    extraVideos = extraVideos,
                    extraFiles = extraFiles,
                ),
            )
        }
    }

    /** 열지 못한 페이지도 '실패'로 남겨, 어디가 막혔는지 로그에서 볼 수 있게 합니다. */
    private fun recordFailed(url: String, parentUrl: String, depth: Int, title: String) {
        val sink = onPage ?: return
        runCatching {
            val normalized = UrlTools.normalize(url)
            sink(
                PageRecord(
                    url = normalized,
                    title = title,
                    parentUrl = if (parentUrl.isBlank()) "" else UrlTools.normalize(parentUrl),
                    depth = depth,
                    domain = UrlTools.host(normalized),
                    status = PageRecord.STATUS_FAILED,
                ),
            )
        }
    }

    /**
     * 같은 도메인에 너무 자주 요청하지 않도록, 마지막 요청 시각과 견줘
     * 최소 간격([ScrapeLimits.PER_DOMAIN_DELAY_MS])을 지키는 대기 시간을 정합니다.
     */
    private fun nextDelayFor(url: String): Long {
        val base = delayPicker()
        val host = UrlTools.host(url)
        if (host.isBlank()) return base
        val now = clock()
        val last = lastHitByHost[host]
        lastHitByHost[host] = now
        if (last == null) return base
        val remaining = ScrapeLimits.PER_DOMAIN_DELAY_MS - (now - last)
        return if (remaining > 0) maxOf(base, remaining) else base
    }

    private suspend fun fetchPage(
        url: String,
        request: ScrapeRequest,
        preferDynamic: Boolean = false,
        targetLinks: Int = 0,
        onLiveProgress: ((FetchProgress) -> Unit)? = null,
    ): PageContent = when (request.mode) {
        ProcessMode.DYNAMIC -> dynamicOrThrow(url, targetLinks, onLiveProgress)
        ProcessMode.STATIC -> source.staticFetch(url)
        ProcessMode.AUTO -> autoFetch(url, request, preferDynamic, targetLinks, onLiveProgress)
    }

    private suspend fun autoFetch(
        url: String,
        request: ScrapeRequest,
        preferDynamic: Boolean,
        targetLinks: Int,
        onLiveProgress: ((FetchProgress) -> Unit)?,
    ): PageContent {
        // 수동 확인을 마친 뒤에는 그 WebView 의 쿠키로 바로 이어서 받습니다.
        if (preferDynamic && source.hasDynamic) {
            val dynamic = quietDynamic(url, targetLinks, onLiveProgress)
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
            if (source.hasDynamic) return dynamicOrThrow(url, targetLinks, onLiveProgress)
            throw ScrapeException("페이지를 열지 못했습니다.")
        }

        val blocked = PageHeuristics.blockReason(static)
        val linkCount = static.linksOrParse().size
        val needsRendering = PageHeuristics.isLikelyScriptRendered(static, linkCount)
        // 구글·네이버 검색은 정적 HTML 에 결과 링크가 거의 없습니다(JS 챌린지·리다이렉트).
        // 그대로 읽으면 0건이 되므로 WebView 로 실제 결과가 그려질 때까지 기다립니다.
        val searchNeedsRendering = SearchWaitSpec.needsRendering(static, url)
        if ((blocked != null || needsRendering || searchNeedsRendering) && source.hasDynamic) {
            val dynamic = quietDynamic(url, targetLinks, onLiveProgress)
            if (dynamic != null) return dynamic
        }
        return static
    }

    private suspend fun dynamicOrThrow(
        url: String,
        targetLinks: Int = 0,
        onLiveProgress: ((FetchProgress) -> Unit)? = null,
    ): PageContent {
        if (!source.hasDynamic) {
            throw ScrapeException("동적(WebView) 처리를 이 기기에서 쓸 수 없습니다. 정적 처리로 바꿔 보세요.")
        }
        return source.dynamicFetch(url, targetLinks, onLiveProgress ?: {})
    }

    private suspend fun quietDynamic(
        url: String,
        targetLinks: Int = 0,
        onLiveProgress: ((FetchProgress) -> Unit)? = null,
    ): PageContent? = try {
        source.dynamicFetch(url, targetLinks, onLiveProgress ?: {})
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private suspend fun fetchQuietly(
        url: String,
        request: ScrapeRequest,
        preferDynamic: Boolean,
        targetLinks: Int = 0,
        onLiveProgress: ((FetchProgress) -> Unit)? = null,
    ): PageContent? = try {
        fetchPage(url, request, preferDynamic, targetLinks, onLiveProgress)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    /**
     * 동적 엔진이 보내는 실시간 진행 상황을 화면 문구로 바꿔 넘깁니다.
     *
     * [depth] 가 있으면 어떤 단계에서 열고 있는지까지 함께 보여 주어, 얼마나 남았는지 알 수 있게 합니다.
     */
    private fun liveProgress(
        url: String,
        onProgress: (ScrapeProgress) -> Unit,
        depth: Int = 0,
        maxDepth: Int = 0,
    ): (FetchProgress) -> Unit = { live ->
        onProgress(
            ScrapeProgress(
                stage = ScrapeProgress.Stage.LOADING,
                message = if (depth > 0 && maxDepth > 0) {
                    "깊이 ${depth}/$maxDepth · ${live.message()}"
                } else {
                    live.message()
                },
                currentUrl = url,
                collected = live.foundLinks,
                total = 0,
            ),
        )
    }

    /**
     * 1단계('검색 링크 내부까지 들어가기' 끄기) 결과 만들기.
     *
     * 검색 결과 링크를 버리지 않고 루트 그룹의 '기타' 링크로 담습니다(키워드·추출 종류 필터는
     * [collectChildren]·[extractGroup] 단계에서 이미 적용됨). 직접 URL 키워드 검색처럼 이미
     * 다른 종류로 분류된 링크는 중복으로 넣지 않습니다.
     */
    private fun mergeShallowResults(
        group: SearchLink,
        children: List<SearchLink>,
        request: ScrapeRequest,
    ): SearchLink {
        if (children.isEmpty()) return group
        // '기타'를 모으지 않는 요청(다운로드만·뉴스만 등)에는 일반 페이지 링크를 끼워 넣지 않습니다.
        if (request.collectKind != ResultKind.ALL && request.collectKind != ResultKind.OTHER) return group
        val existing = group.links.mapTo(HashSet()) { UrlTools.normalize(it.url) }
        val merged = children.mapNotNull { child ->
            if (!existing.add(UrlTools.normalize(child.url))) return@mapNotNull null
            DownloadLink(
                url = child.url,
                label = child.title.ifBlank { UrlTools.host(child.url) }.take(160),
                fromUrl = group.url,
                kind = LinkKind.OTHER,
            )
        }
        if (merged.isEmpty()) return group
        return group.copy(
            links = group.links.filter { it.kind != LinkKind.OTHER } + group.others + merged,
            note = null,
        )
    }

    companion object {
        /** 구글 검색 첫 페이지 결과를 중간에 잘라 버리지 않기 위한 최소 상한. */
        const val SERP_MIN_LINKS = 40

        /** 예전 이름 호환 — URL 상한은 [ScrapeLimits.MAX_URL_COUNT] 를 씁니다. */
        const val MAX_NODES = ScrapeLimits.MAX_URL_COUNT
    }
}
