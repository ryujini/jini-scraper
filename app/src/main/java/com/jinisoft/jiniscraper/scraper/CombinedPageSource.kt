package com.jinisoft.jiniscraper.scraper

import com.jinisoft.jiniscraper.core.FetchProgress
import com.jinisoft.jiniscraper.core.PageContent
import com.jinisoft.jiniscraper.core.PageSource
import com.jinisoft.jiniscraper.core.ScrapeException
import com.jinisoft.jiniscraper.net.OkHttpStaticSource
import com.jinisoft.jiniscraper.web.WebViewDynamicSource

/** 정적(OkHttp+Jsoup)과 동적(WebView) 엔진을 하나의 페이지 소스로 묶습니다. */
class CombinedPageSource(
    private val static: OkHttpStaticSource,
    private val dynamic: WebViewDynamicSource?,
) : PageSource {

    override val hasDynamic: Boolean
        get() = dynamic?.available == true

    override suspend fun staticFetch(url: String): PageContent = static.fetch(url)

    override suspend fun dynamicFetch(url: String): PageContent = engine().fetch(url)

    override suspend fun dynamicFetch(
        url: String,
        targetLinks: Int,
        onProgress: (FetchProgress) -> Unit,
    ): PageContent = engine().fetch(
        url = url,
        targetLinks = targetLinks,
        onProgress = onProgress,
    )

    override suspend fun probeContentType(url: String): String? = static.probeContentType(url)

    private fun engine(): WebViewDynamicSource = dynamic?.takeIf { it.available }
        ?: throw ScrapeException("동적(WebView) 처리를 이 기기에서 쓸 수 없습니다.")
}
