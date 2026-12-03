package com.jinisoft.jiniscraper.core

import java.net.URI
import java.util.Locale

/**
 * 구글 검색 결과 페이지(SERP)에서 '검색 결과가 아닌' 링크를 골라내는 규칙.
 *
 * 구글 첫 페이지에는 실제 검색 결과 말고도 구글 계정·정책·검색 탭·설정·캡차 같은
 * 구글 자체 내비게이션 링크가 수십 개 섞여 있습니다. 예전에는 이것까지 '검색 링크'로
 * 세거나, 반대로 필터가 너무 세서 인스타·X·유튜브·뉴스·구글 금융/지도/플레이 결과 카드처럼
 * 진짜 결과가 통째로 빠졌습니다.
 *
 * 그래서 SERP 루트에서는 이 규칙 하나만 적용합니다.
 * - 광고·트래킹은 [LinkFilter]가 따로 뺍니다.
 * - 여기서는 순수 구글 내비게이션/정책/계정/도구 링크만 뺍니다.
 * - 외부 사이트(SNS·뉴스·유튜브 포함)와 구글의 유용한 결과 카드(금융·지도·플레이·뉴스 등)는 남깁니다.
 */
object GoogleSerpFilter {

    /** 구글 검색 화면의 머리말·계정·정책·도구·광고 서버가 사는 호스트(구글 소유가 아닌 것 포함). */
    private val NAV_HOSTS = listOf(
        "accounts.google.com",
        "policies.google.com",
        "support.google.com",
        "myaccount.google.com",
        "business.google.com",
        "ads.google.com",
        "marketingplatform.google.com",
        "developers.google.com",
        "search.google.com",
        "recaptcha.net",
        "gstatic.com",
        "googleusercontent.com",
        "googleadservices.com",
        "googlesyndication.com",
        "doubleclick.net",
        "clients6.google.com",
        "apis.google.com",
        "ogs.google.com",
        "schema.org",
        "w3.org",
    )

    /** 구글 검색 첫 화면 링크 중 실제 검색 결과가 아닌 경로(검색 탭·설정·정책·캡차·리다이렉트). */
    private val NAV_PATHS = listOf(
        "/search",
        "/preferences",
        "/setprefs",
        "/advanced_search",
        "/imgres",
        "/url",
        "/webhp",
        "/sorry",
        "/consent",
        "/notifications",
        "/messages",
        "/accounts",
        "/history",
        "/alerts",
        "/doodles",
        "/settings",
        "/complete",
        "/intl/",
        "/about",
        "/howsearchworks",
        "/terms",
        "/policies",
    )

    /** 검색 결과로 볼 만한 구글 서비스 호스트(지도·플레이·뉴스·금융·번역·쇼핑·학술 …). */
    private val USEFUL_HOST_PREFIXES = listOf(
        "maps.google.",
        "play.google.",
        "news.google.",
        "translate.google.",
        "finance.google.",
        "shopping.google.",
        "books.google.",
        "trends.google.",
        "scholar.google.",
        "flights.google.",
        "earth.google.",
        "photos.google.",
        "sites.google.",
        "docs.google.",
        "drive.google.",
        "groups.google.",
        "artsandculture.google.",
        "keep.google.",
        "calendar.google.",
        "lens.google.",
    )

    /** `www.google.com/...` 아래에 있는 구글 서비스 경로(지도·금융·여행·쇼핑·번역·AMP 결과). */
    private val USEFUL_PATHS = listOf(
        "/maps",
        "/finance",
        "/travel",
        "/flights",
        "/shopping",
        "/books",
        "/trends",
        "/translate",
        "/amp/s/",
        "/local/",
        "/hotels",
    )

    /** `google.com`, `www.google.co.kr`, `maps.google.com` 처럼 구글이 운영하는 호스트인지. */
    fun isGoogleFamily(host: String): Boolean {
        val h = host.lowercase(Locale.ROOT)
        if (h.isEmpty()) return false
        return h == "google.com" || Regex("(^|\\.)google\\.[a-z.]{2,}$").containsMatchIn(h)
    }

    /** 구글 검색 결과로 남겨야 하는 '유용한 구글 서비스' 링크인지(지도·금융·플레이 등). */
    fun isUsefulGoogleResult(host: String, path: String): Boolean {
        val h = host.lowercase(Locale.ROOT)
        val p = path.lowercase(Locale.ROOT)
        if (USEFUL_HOST_PREFIXES.any { h.startsWith(it) }) return true
        return USEFUL_PATHS.any { p == it || p.startsWith("$it/") || p.startsWith("$it?") }
    }

    /**
     * 구글 검색 결과 페이지에서 뺄 링크인지.
     *
     * `true`면 순수 구글 내비게이션/정책/계정/도구/광고 서버 링크라 검색 링크로 세지 않습니다.
     * 외부 사이트와 구글의 유용한 결과 카드는 `false`(수집 대상)입니다.
     */
    fun isSerpNoise(url: String): Boolean {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return true
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        if (host.isEmpty()) return true
        val path = uri.path.orEmpty().lowercase(Locale.ROOT)

        if (NAV_HOSTS.any { host == it || host.endsWith(".$it") }) return true
        if (!isGoogleFamily(host)) {
            // 외부 사이트 — SNS·뉴스·유튜브·일반 사이트 모두 진짜 검색 결과입니다.
            return false
        }
        if (isUsefulGoogleResult(host, path)) return false
        // 남은 구글 링크는 검색 탭·설정·정책·계정·캡차·리다이렉트·검색 결과 묶음(/url?q=…) 중 하나입니다.
        return true
    }

    /** 위 NAV_PATHS 에 들어 있는 '결과가 아닌' 경로인지(읽기 쉽게 남겨 둔 확인용). */
    fun isNavigationPath(path: String): Boolean {
        val p = path.lowercase(Locale.ROOT)
        return NAV_PATHS.any { p == it || p.startsWith("$it/") || p.startsWith("$it?") }
    }
}
