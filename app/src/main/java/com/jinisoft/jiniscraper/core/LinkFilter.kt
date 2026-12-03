package com.jinisoft.jiniscraper.core

import java.net.URI
import java.util.Locale

/**
 * 광고·트래킹 링크 제외 필터.
 *
 * - 알려진 광고/트래킹 도메인(더블클릭, 구글 광고, 탭oola, 아웃브레인, 크리테오 …)
 * - 광고성 경로(`/pagead`, `aclk`, `adclick`, `/ads/`, `adurl=`)
 * - 호스트·경로·파라미터를 **단어 단위**로 나눠 `ad`·`ads`·`advert`·`sponsor` 같은
 *   토큰이 실제로 있을 때만 광고로 봅니다.
 *
 * `download`(다운로드), `adapter`, `shadow`, `gradient`, `roadmap` 처럼 `ad` 글자가
 * 들어 있을 뿐인 주소는 광고가 아닙니다. 예전에는 문자열에 `ad` 가 있으면 무조건 빼 버려
 * 정상 자료 링크가 사라질 수 있었습니다.
 */
object LinkFilter {

    /** 하위 도메인까지 함께 막을 광고·트래킹 도메인. */
    val AD_HOSTS: List<String> = listOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "google-analytics.com",
        "googletagmanager.com",
        "googletagservices.com",
        "adservice.google.com",
        "taboola.com",
        "outbrain.com",
        "criteo.com",
        "criteo.net",
        "adnxs.com",
        "appnexus.com",
        "popads.net",
        "popcash.net",
        "adcash.com",
        "propellerads.com",
        "adsterra.com",
        "exoclick.com",
        "juicyads.com",
        "trafficjunky.net",
        "mgid.com",
        "revcontent.com",
        "zergnet.com",
        "adsrvr.org",
        "pubmatic.com",
        "rubiconproject.com",
        "smartadserver.com",
        "adform.net",
        "quantserve.com",
        "scorecardresearch.com",
        "moatads.com",
        "amazon-adsystem.com",
        "media.net",
        "teads.tv",
        "spotxchange.com",
        "tremorhub.com",
        "sharethrough.com",
        "33across.com",
        "yieldmo.com",
        "adroll.com",
        "bidswitch.net",
        "casalemedia.com",
        "openx.net",
        "gumgum.com",
        "sovrn.com",
        "adcolony.com",
        "applovin.com",
        "inmobi.com",
        "chartboost.com",
        "startapp.com",
        "vungle.com",
        "ironsrc.com",
        "tapjoy.com",
        "adkernel.com",
        "adpushup.com",
        "clickadu.com",
        "hilltopads.net",
        "adspyglass.com",
        // 네이버·다음 광고 서버
        "adcr.naver.com",
        "ad.naver.com",
        "display.ad.daum.net",
        "ad.daum.net",
    )

    /** `adservice.google.co.kr` 같은 나라별 구글 광고 서버. */
    private const val GOOGLE_AD_PREFIX = "adservice.google."

    /** 경로에 이 조각이 있으면 광고 경로입니다(단어가 아닌 경로 표시). */
    private val AD_PATH_MARKERS = listOf(
        "/pagead",
        "aclk",
        "adclick",
        "/ads/",
        "/adserver",
        "/adframe",
        "/adservice",
        "/banners/",
        "/sponsored/",
        "/promoted/",
        "/advert/",
        "/affiliate/",
    )

    /** 호스트·경로·파라미터의 단어 하나가 이 값이면 광고/추적입니다. */
    private val AD_TOKENS = setOf(
        "ad", "ads", "advert", "adverts", "advertising", "advertisement", "advertisements",
        "adserver", "adservice", "adslot", "adframe", "adclick", "adsense", "adsbygoogle",
        "sponsor", "sponsors", "sponsored", "promoted", "promotion",
        "affiliate", "affiliates", "affiliation",
        "tracking", "tracker", "clicktrack", "clicktracking",
    )

    /** 추적·제휴 측정용 쿼리 키(값이 있으면 추적 링크). */
    private val TRACKING_KEYS = setOf(
        "adurl", "ad_type", "adtype", "adid", "ad_id", "adgroup", "adgroupid",
        "gclid", "gclsrc", "dclid", "gbraid", "wbraid", "fbclid", "msclkid",
        "click_id", "clickid", "clicktrack", "tracking_id", "trackid", "track",
        "aff_id", "affid", "affiliate_id", "affiliateid", "aff_sub", "affsub",
    )

    fun isAdOrTracking(url: String): Boolean {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
        val host = uri.host?.lowercase(Locale.ROOT)?.removeSuffix(".").orEmpty()
        if (host.isEmpty()) return false

        if (host == GOOGLE_AD_PREFIX.dropLast(1) || host.startsWith(GOOGLE_AD_PREFIX)) return true
        if (AD_HOSTS.any { blocked -> host == blocked || host.endsWith(".$blocked") }) return true

        // 호스트 이름의 단어(예: ad.example.com, ads.example.com) — adobe.com 같은 단어는 통과.
        if (tokens(host).any { it in AD_TOKENS }) return true

        val path = uri.rawPath.orEmpty().lowercase(Locale.ROOT)
        if (AD_PATH_MARKERS.any { path.contains(it) }) return true
        if (tokens(path).any { it in AD_TOKENS }) return true

        val query = uri.rawQuery.orEmpty().lowercase(Locale.ROOT)
        if (query.isNotBlank()) {
            query.split('&').forEach { part ->
                val idx = part.indexOf('=')
                val key = if (idx < 0) part else part.substring(0, idx)
                if (key in TRACKING_KEYS) return true
                // 값이 URL 인 광고 리다이렉트(adurl=, redirect=...)는 위에서 잡고,
                // 여기서는 키 단어가 광고/추적인 경우만 봅니다.
                if (tokens(key).any { it in AD_TOKENS }) return true
            }
        }

        return false
    }

    /** 광고로 판정해 뺀 링크인지(이미 풀어 둔 URL·DOM 문맥 기준). */
    fun shouldSkip(link: RawLink): Boolean {
        // 광고 슬롯·스폰서 상자 안에서 온 링크는 주소가 멀쩡해 보여도 탐색하지 않습니다.
        if (link.adContext) return true
        val target = UrlTools.unwrap(link.url)
        return isAdOrTracking(target) || isAdOrTracking(link.url)
    }

    /** 주소를 단어 단위로 나눕니다(`a-b_c.d` → a, b, c, d). */
    private fun tokens(value: String): List<String> =
        value.lowercase(Locale.ROOT)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotEmpty() }
}
