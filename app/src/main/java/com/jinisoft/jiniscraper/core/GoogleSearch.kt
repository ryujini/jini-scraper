package com.jinisoft.jiniscraper.core

/** 구글 검색 주소 만들기. */
object GoogleSearch {

    fun buildUrl(query: String, page: Int = 0, perPage: Int = 20): String {
        val q = UrlTools.encode(query.trim()).replace("+", "%20")
        val start = if (page > 0) "&start=${page * 10}" else ""
        return "https://www.google.com/search?q=$q&num=$perPage&hl=ko&gl=kr&pws=0$start"
    }

    fun label(query: String): String = "Google 검색 · ${query.trim()}"
}
