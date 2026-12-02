package com.jinisoft.jiniscraper.core

import java.net.URI
import java.util.Locale

/**
 * 광고·트래킹 링크 제외 필터.
 *
 * - 알려진 광고/트래킹 도메인(더블클릭, 구글 광고, 탭oola, 아웃브레인, 크리테오 …)
 * - 광고성 경로/파라미터(`/pagead`, `aclk`, `adclick`, `/ads/`, `adurl=`)
 * - 광고주 리다이렉트로 최종 목적지가 광고 도메인이 된 링크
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
        "adcash.com",
        "adspyglass.com",
    )

    /** `adservice.google.co.kr` 같은 나라별 구글 광고 서버. */
    private const val GOOGLE_AD_PREFIX = "adservice.google."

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
    )

    fun isAdOrTracking(url: String): Boolean {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        if (host.isEmpty()) return false

        if (host == GOOGLE_AD_PREFIX.dropLast(1) || host.startsWith(GOOGLE_AD_PREFIX)) return true
        if (AD_HOSTS.any { blocked -> host == blocked || host.endsWith(".$blocked") }) return true

        val path = uri.path.orEmpty().lowercase(Locale.ROOT)
        if (AD_PATH_MARKERS.any { path.contains(it) }) return true

        val query = uri.rawQuery.orEmpty().lowercase(Locale.ROOT)
        if (query.contains("adurl=") || query.contains("ad_type=") || query.contains("gclid=")) return true

        return false
    }

    /** 광고로 판정해 뺀 링크인지(이미 풀어 둔 URL 기준). */
    fun shouldSkip(link: RawLink): Boolean {
        val target = UrlTools.unwrap(link.url)
        return isAdOrTracking(target) || isAdOrTracking(link.url)
    }
}
