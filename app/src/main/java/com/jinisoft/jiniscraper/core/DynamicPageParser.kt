package com.jinisoft.jiniscraper.core

import org.json.JSONObject

/**
 * 동적(WebView) 엔진이 돌려준 JSON을 [PageContent]로 바꿉니다.
 *
 * WebView 안에서 실행한 스크립트 결과 모양:
 * `{"url": "...", "title": "...", "text": "...", "links": [{"u": "...", "t": "...", "d": true}]}`
 * (`m`=영상 요소, `e`=iframe/embed, `i`=사진)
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
                )
            }
        }
        return PageContent(
            finalUrl = url,
            title = title,
            html = null,
            links = links,
            textSample = text,
        )
    }
}
