package com.jinisoft.jiniscraper.core

import java.net.URI
import java.util.Locale

/**
 * 뉴스 기사 링크 판별.
 *
 * 네이버 뉴스(뉴스 탭)와 주요 언론사·경제지의 기사 주소를 NEWS 로 분류합니다.
 * 광고·스펨 리다이렉트는 뉴스로 보지 않습니다.
 */
object NewsDetector {

    /** 기사 서비스를 운영하는 언론사·포털 도메인. */
    val NEWS_HOSTS: List<String> = listOf(
        "n.news.naver.com",
        "news.naver.com",
        "news.daum.net",
        "v.daum.net",
        "news.kakao.com",
        "yna.co.kr",
        "yonhapnews.co.kr",
        "chosun.com",
        "joongang.joins.com",
        "donga.com",
        "hani.co.kr",
        "khan.co.kr",
        "mk.co.kr",
        "hankyung.com",
        "sedaily.com",
        "etnews.com",
        "dt.co.kr",
        "zdnet.co.kr",
        "bloter.net",
        "itworld.co.kr",
        "boannews.com",
        "news1.kr",
        "anewsa.com",
        "ohmynews.com",
        "pressian.com",
        "nocutnews.co.kr",
        "mt.co.kr",
        "seoul.co.kr",
        "kmib.co.kr",
        "newsis.com",
        "edaily.co.kr",
        "asiae.co.kr",
        "heraldcorp.com",
        "khan.co.kr",
        "hankookilbo.com",
        "munhwa.com",
        "sbs.co.kr",
        "kbs.co.kr",
        "mbc.co.kr",
        "imbc.com",
        "jtbc.co.kr",
        "mbn.co.kr",
        "tvchosun.com",
        "ytn.co.kr",
        "news.sbs.co.kr",
        "news.kbs.co.kr",
        "imnews.imbc.com",
    )

    /** 기사 주소에서 자주 보이는 경로 조각. */
    private val ARTICLE_PATH_MARKERS = listOf(
        "/mnews/article/",
        "/news/read",
        "/news/article",
        "/article/",
        "/articles/",
        "/news/",
        "/read.nhn",
        "/view/",
        "/view.php",
        "/articleView",
        "/newsview",
        "/read?",
    )

    /** 광고·스펨 리다이렉트로 쓰이는 호스트. */
    private val SPAM_HOSTS = listOf(
        "adcr.naver.com",
        "ad.naver.com",
        "click.naver.com",
        "ad.daum.net",
        "bit.ly",
        "tinyurl.com",
        "t.co",
        "linkbucks.com",
        "adf.ly",
    )

    fun isNewsUrl(url: String): Boolean {
        val clean = UrlTools.unwrap(url)
        if (!UrlTools.isHttp(clean)) return false
        if (LinkFilter.isAdOrTracking(clean)) return false

        val uri = runCatching { URI(clean) }.getOrNull() ?: return false
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        if (host.isEmpty()) return false
        if (SPAM_HOSTS.any { host == it || host.endsWith(".$it") }) return false

        val path = uri.path.orEmpty()
        val lower = path.lowercase(Locale.ROOT)
        val query = uri.rawQuery.orEmpty().lowercase(Locale.ROOT)
        val onNewsHost = isNewsHost(host)

        if (onNewsHost) {
            if (ARTICLE_PATH_MARKERS.any { lower.contains(it) }) return true
            // /2026/12/02/기사 처럼 날짜가 들어간 기사 주소
            if (Regex("/(19|20)\\d{2}/\\d{1,2}/\\d{1,2}/").containsMatchIn(path)) return true
            // /20261202000123 처럼 기사 번호만 있는 주소
            if (Regex("/\\d{6,}").containsMatchIn(path)) return true
            // news/...?no=123 처럼 쿼리로 기사 번호를 주는 경우
            if (query.isNotEmpty() && Regex("(&|^)(no|idx|aid|articleId|oid)=").containsMatchIn(query)) return true
            return false
        }

        // 뉴스 도메인이 아니어도 기사 모양이면 (예: 새 언론사 사이트)
        if (ARTICLE_PATH_MARKERS.any { lower.contains(it) }) {
            return Regex("[0-9]{6,}|[0-9]{4}[-/.][0-9]{2}[-/.][0-9]{2}").containsMatchIn(path)
        }
        return false
    }

    fun isNewsLink(link: RawLink): Boolean = isNewsUrl(link.url) || isNewsUrl(UrlTools.unwrap(link.url))

    /**
     * 기사 서비스를 운영하는 언론사·포털 호스트인지(예: `n.news.naver.com`).
     *
     * 네이버 검색 결과에서 기사 링크를 "네이버 주소라서" 빼지 않도록 호스트 판별을 따로 둡니다.
     */
    fun isNewsHost(host: String): Boolean {
        val h = host.lowercase(Locale.ROOT)
        if (h.isEmpty()) return false
        return NEWS_HOSTS.any { h == it || h.endsWith(".$it") }
    }

    fun extract(links: List<RawLink>, fromUrl: String, limit: Int = Int.MAX_VALUE): List<DownloadLink> {
        if (limit <= 0) return emptyList()
        val seen = LinkedHashSet<String>()
        val out = ArrayList<DownloadLink>()
        for (link in links) {
            if (!isNewsLink(link)) continue
            val url = UrlTools.normalize(UrlTools.unwrap(link.url))
            if (!UrlTools.isHttp(url)) continue
            if (LinkFilter.isAdOrTracking(url)) continue
            if (!seen.add(url)) continue
            out += DownloadLink(
                url = url,
                label = labelFor(link, url),
                fromUrl = fromUrl,
                kind = LinkKind.NEWS,
            )
            if (out.size >= limit) break
        }
        return out
    }

    private fun labelFor(link: RawLink, url: String): String {
        val text = link.text.trim()
        if (text.isNotEmpty() && text.length > 3) return text.take(160)
        return UrlTools.host(url).ifBlank { "뉴스 기사" }
    }
}
