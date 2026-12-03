package com.jinisoft.jiniscraper.core

/**
 * '기타' 링크 판별 — 뉴스·동영상·다운로드·사진 어디에도 해당하지 않는 유효한 일반 링크.
 *
 * 예전에는 이런 링크를 그냥 버려서 한 페이지에 링크가 몇 개였는지 셀 수 없었습니다.
 * 지금은 버리지 않고 기타로 남겨 결과 목록과 요약 건수에 그대로 반영합니다.
 *
 * 다만 페이지를 그리기만 하는 자원(css·js·아이콘), 광고·트래킹, 이미지/영상 요소,
 * 이미 다른 종류로 분류된 링크는 기타에서 뺍니다.
 */
object OtherDetector {

    /** 페이지의 링크들 중 '기타'만 뽑아 중복을 제거합니다. */
    fun extract(
        links: List<RawLink>,
        fromUrl: String,
        limit: Int = Int.MAX_VALUE,
        exclude: Set<String> = emptySet(),
    ): List<DownloadLink> {
        if (limit <= 0) return emptyList()
        val base = UrlTools.normalize(fromUrl)
        val skip = exclude.mapTo(HashSet()) { UrlTools.normalize(it) }
        val seen = LinkedHashSet<String>()
        val out = ArrayList<DownloadLink>()

        for (link in links) {
            if (link.image || link.media) continue
            val url = UrlTools.normalize(UrlTools.unwrap(link.url))
            if (!UrlTools.isHttp(url)) continue
            if (url == base) continue
            if (url in skip) continue
            if (LinkFilter.isAdOrTracking(url)) continue
            if (NoiseFilter.isAssetFile(url)) continue
            if (isClassifiedElsewhere(link)) continue
            if (!seen.add(url)) continue
            out += DownloadLink(
                url = url,
                label = labelFor(link, url),
                fromUrl = fromUrl,
                kind = LinkKind.OTHER,
            )
            if (out.size >= limit) break
        }
        return out
    }

    /** 뉴스·동영상·다운로드·사진으로 이미 분류되는 링크인지. */
    fun isClassifiedElsewhere(link: RawLink): Boolean =
        NewsDetector.isNewsLink(link) ||
            VideoDetector.isVideoLink(link) ||
            DownloadDetector.isDownloadLink(link) ||
            ImageDetector.isImageLink(link)

    private fun labelFor(link: RawLink, url: String): String {
        val text = link.text.replace(Regex("\\s+"), " ").trim()
        if (text.length > 1) return text.take(160)
        val host = UrlTools.host(url)
        if (host.isEmpty()) return "링크"
        val path = url.substringAfter("://").substringAfter('/', "").substringBefore('?')
        return if (path.isBlank()) host else host + "/" + path.take(60)
    }
}
