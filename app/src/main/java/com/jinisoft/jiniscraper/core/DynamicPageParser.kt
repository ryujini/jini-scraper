package com.jinisoft.jiniscraper.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * 동적(WebView) 엔진이 돌려준 JSON을 [PageContent]로 바꿉니다.
 *
 * WebView 안에서 실행한 스크립트 결과 모양:
 * `{"url":"...","title":"...","description":"...","content":"...",
 *   "author":"...","publishedAt":"...","headings":["..."],
 *   "images":["..."],"videos":["..."],"files":["..."],"canonical":"...",
 *   "links":[{"u":"...","t":"...","d":true,"m":false,"i":false,"e":false,"a":false}],
 *   "snippets":{"결과주소":"설명"},"sources":{"결과주소":"출처"}}`
 * (`m`=영상 요소, `e`=iframe/embed, `i`=사진, `a`=광고 상자 안)
 */
object DynamicPageParser {

    fun parse(json: String): PageContent {
        if (json.isBlank()) return PageContent(finalUrl = "", textSample = "")
        val root = runCatching { JSONObject(json) }.getOrNull()
            ?: return PageContent(finalUrl = "", textSample = json.take(500))

        val url = root.optString("url", "")
        val title = root.optString("title", "")
        val text = root.optString("text", "").take(4000)
        val array = root.optJSONArray("links")
        val links = ArrayList<RawLink>()
        if (array != null) {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val href = item.optString("u", "")
                if (href.isBlank()) continue
                links += RawLink(
                    url = href,
                    text = item.optString("t", "").take(300),
                    downloadAttr = item.optBoolean("d", false),
                    media = item.optBoolean("m", false),
                    image = item.optBoolean("i", false),
                    embed = item.optBoolean("e", false),
                    adContext = item.optBoolean("a", false),
                )
            }
        }
        return PageContent(
            finalUrl = url,
            title = title,
            html = null,
            links = links,
            textSample = text,
            description = root.optString("description", "").take(1000),
            content = root.optString("content", "").take(60_000),
            author = root.optString("author", "").take(200),
            publishedAt = root.optString("publishedAt", "").take(100),
            headings = strings(root.optJSONArray("headings")),
            images = strings(root.optJSONArray("images")),
            videos = strings(root.optJSONArray("videos")),
            files = strings(root.optJSONArray("files")),
            canonicalUrl = root.optString("canonical", ""),
            serpSnippets = stringMap(root.optJSONObject("snippets")),
            serpSources = stringMap(root.optJSONObject("sources")),
        )
    }

    private fun strings(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val out = ArrayList<String>()
        for (i in 0 until array.length()) {
            val value = array.optString(i, "").trim()
            if (value.isNotEmpty()) out += value
        }
        return out
    }

    private fun stringMap(json: JSONObject?): Map<String, String> {
        if (json == null) return emptyMap()
        val out = LinkedHashMap<String, String>()
        json.keys().forEach { key ->
            val value = json.optString(key, "").trim()
            if (key.isNotBlank() && value.isNotEmpty()) out[key] = value
        }
        return out
    }
}
