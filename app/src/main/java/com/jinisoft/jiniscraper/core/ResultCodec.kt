package com.jinisoft.jiniscraper.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * 마지막 검색 결과를 기기에 저장했다가 다시 읽기 위한 JSON 변환기.
 *
 * 서버로는 보내지 않고 앱 안(파일)에만 둡니다. 앱을 껐다 켜도 홈 화면에
 * 직전 결과가 그대로 보이게 하는 데 씁니다.
 */
object ResultCodec {

    private const val VERSION = 1
    private const val MAX_LINKS = 400

    fun encode(result: ScrapeResult): String {
        val root = JSONObject()
        root.put("v", VERSION)
        root.put("targetLabel", result.targetLabel)
        root.put("targetUrl", result.targetUrl)
        root.put("keyword", result.keyword)
        root.put("mode", result.mode.name)
        root.put("adSkipped", result.adSkipped)
        root.put("duplicatesSkipped", result.duplicatesSkipped)
        root.put("targetReached", result.targetReached)
        root.put("startedAt", result.startedAt)
        root.put("finishedAt", result.finishedAt)
        root.put("stats", encodeStats(result.stats))

        val links = JSONArray()
        result.links.take(MAX_LINKS).forEach { link ->
            val item = JSONObject()
            item.put("title", link.title)
            item.put("url", link.url)
            if (link.note != null) item.put("note", link.note)
            if (!link.snippet.isNullOrBlank()) item.put("snippet", link.snippet)
            if (!link.source.isNullOrBlank()) item.put("source", link.source)
            item.put("parentUrl", link.parentUrl)
            item.put("depth", link.depth)
            val found = JSONArray()
            link.links.forEach { foundLink ->
                val child = JSONObject()
                child.put("url", foundLink.url)
                child.put("label", foundLink.label)
                child.put("fromUrl", foundLink.fromUrl)
                child.put("kind", foundLink.kind.name)
                found.put(child)
            }
            item.put("links", found)
            links.put(item)
        }
        root.put("links", links)
        return root.toString()
    }

    fun decode(text: String): ScrapeResult? {
        if (text.isBlank()) return null
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return null
        if (root.optInt("v", 0) != VERSION) return null

        val array = root.optJSONArray("links") ?: JSONArray()
        val links = ArrayList<SearchLink>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val url = item.optString("url")
            if (url.isBlank()) continue
            val found = ArrayList<DownloadLink>()
            val children = item.optJSONArray("links")
            if (children != null) {
                for (j in 0 until children.length()) {
                    val child = children.optJSONObject(j) ?: continue
                    val childUrl = child.optString("url")
                    if (childUrl.isBlank()) continue
                    found += DownloadLink(
                        url = childUrl,
                        label = child.optString("label"),
                        fromUrl = child.optString("fromUrl", url),
                        kind = runCatching { LinkKind.valueOf(child.optString("kind")) }
                            .getOrDefault(LinkKind.OTHER),
                    )
                }
            }
            links += SearchLink(
                title = item.optString("title").ifBlank { url },
                url = url,
                links = found,
                note = item.optString("note").ifBlank { null },
                snippet = item.optString("snippet").ifBlank { null },
                source = item.optString("source").ifBlank { null },
                parentUrl = item.optString("parentUrl"),
                depth = item.optInt("depth", 1),
            )
        }
        if (links.isEmpty()) return null

        return ScrapeResult(
            targetLabel = root.optString("targetLabel"),
            targetUrl = root.optString("targetUrl"),
            keyword = root.optString("keyword"),
            mode = runCatching { ProcessMode.valueOf(root.optString("mode")) }
                .getOrDefault(ProcessMode.AUTO),
            links = links,
            adSkipped = root.optInt("adSkipped", 0),
            duplicatesSkipped = root.optInt("duplicatesSkipped", 0),
            targetReached = root.optBoolean("targetReached", false),
            startedAt = root.optLong("startedAt", 0L),
            finishedAt = root.optLong("finishedAt", 0L),
            stats = decodeStats(root.optJSONObject("stats")),
        )
    }

    private fun encodeStats(stats: ScrapeStats): JSONObject = JSONObject().apply {
        put("searchResults", stats.searchResults)
        put("pagesVisited", stats.pagesVisited)
        put("contentsCollected", stats.contentsCollected)
        put("linksFound", stats.linksFound)
        put("duplicatesRemoved", stats.duplicatesRemoved)
        put("failedPages", stats.failedPages)
        put("adsRemoved", stats.adsRemoved)
    }

    private fun decodeStats(json: JSONObject?): ScrapeStats {
        if (json == null) return ScrapeStats()
        return ScrapeStats(
            searchResults = json.optInt("searchResults", 0),
            pagesVisited = json.optInt("pagesVisited", 0),
            contentsCollected = json.optInt("contentsCollected", 0),
            linksFound = json.optInt("linksFound", 0),
            duplicatesRemoved = json.optInt("duplicatesRemoved", 0),
            failedPages = json.optInt("failedPages", 0),
            adsRemoved = json.optInt("adsRemoved", 0),
        )
    }
}
