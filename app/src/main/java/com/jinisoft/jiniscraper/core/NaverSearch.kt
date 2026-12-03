package com.jinisoft.jiniscraper.core

/** 네이버 검색·뉴스 주소 만들기. */
object NaverSearch {

    /**
     * 네이버 검색 주소.
     *
     * 예전에는 뉴스 검색에 쓰지도 않는 빈 값(`pd=3&ds=&de=&docid=&related=0&mynews=0…`)을
     * 잔뜩 붙여, 주소가 길고 모바일 검색으로 자주 넘겨졌습니다. 필요한 값(검색어·정렬·시작 위치)만
     * 남긴 짧은 주소를 씁니다.
     */
    fun buildUrl(query: String, news: Boolean = true, page: Int = 1): String {
        val q = UrlTools.encode(query.trim()).replace("+", "%20")
        val start = (page - 1) * 10 + 1
        return if (news) {
            "https://search.naver.com/search.naver?where=news&query=$q&sort=1&start=$start"
        } else {
            "https://search.naver.com/search.naver?where=web&query=$q&start=$start"
        }
    }

    fun label(query: String, news: Boolean = true): String =
        (if (news) "네이버 뉴스 검색 · " else "네이버 검색 · ") + query.trim()
}
