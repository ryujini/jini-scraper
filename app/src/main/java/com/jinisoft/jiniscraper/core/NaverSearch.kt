package com.jinisoft.jiniscraper.core

/** 네이버 검색·뉴스 주소 만들기. */
object NaverSearch {

    fun buildUrl(query: String, news: Boolean = true, page: Int = 1): String {
        val q = UrlTools.encode(query.trim()).replace("+", "%20")
        return if (news) {
            "https://search.naver.com/search.naver?where=news&query=$q&sort=1&pd=3&ds=&de=&docid=&related=0&mynews=0&office_type=0&office_section_code=0&news_office_checked=&nso=so%3Ar%2Cp%3Aall&is_sug_officeid=0&start=${(page - 1) * 10 + 1}"
        } else {
            "https://search.naver.com/search.naver?where=web&query=$q&start=${(page - 1) * 10 + 1}"
        }
    }

    fun label(query: String, news: Boolean = true): String =
        (if (news) "네이버 뉴스 검색 · " else "네이버 검색 · ") + query.trim()
}
