package com.jinisoft.jiniscraper.fichier

import com.jinisoft.jiniscraper.core.PageContent
import com.jinisoft.jiniscraper.core.PageHeuristics
import com.jinisoft.jiniscraper.core.ScrapeException
import com.jinisoft.jiniscraper.net.OkHttpStaticSource
import com.jinisoft.jiniscraper.web.WebViewDynamicSource
import kotlinx.coroutines.CancellationException

/**
 * 실제 앱에서 쓰는 페이지 소스.
 *
 * 먼저 정적(OkHttp)으로 빠르게 받고, 차단(403·Cloudflare)·빈 페이지일 때만 WebView 로 렌더링합니다.
 * WebView 는 앱이 화면 뒤에 붙여 둔 것과 같은 인스턴스라, 사용자가 내장 브라우저에서
 * 사람 확인을 한 번 통과하면 그 쿠키로 이어서 추출됩니다.
 */
class FichierAndroidSource(
    private val staticSource: OkHttpStaticSource,
    private val dynamicSource: WebViewDynamicSource,
) : FichierPageSource {

    override val hasDynamic: Boolean get() = dynamicSource.available

    override suspend fun fetch(
        url: String,
        prefer: FichierFetch,
        referer: String?,
    ): PageContent = when (prefer) {
        FichierFetch.STATIC -> staticSource.fetch(url, referer)
        FichierFetch.DYNAMIC -> dynamic(url, referer)
        FichierFetch.AUTO -> auto(url, referer)
    }

    private suspend fun auto(url: String, referer: String?): PageContent {
        val static = try {
            staticSource.fetch(url, referer)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            null
        }

        val usable = static != null &&
            static.statusCode < 400 &&
            !static.html.isNullOrBlank() &&
            PageHeuristics.blockReason(static) == null
        if (usable) return static!!

        if (hasDynamic) {
            val rendered = try {
                dynamic(url, referer)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                null
            }
            if (rendered != null) return rendered
        }

        return static ?: throw ScrapeException(
            "페이지를 열지 못했습니다: " + FichierLinks.hostOf(url),
        )
    }

    private suspend fun dynamic(url: String, referer: String?): PageContent {
        if (!hasDynamic) {
            throw ScrapeException("동적(WebView) 처리를 쓸 수 없습니다")
        }
        return dynamicSource.fetch(url, referer = referer)
    }
}
