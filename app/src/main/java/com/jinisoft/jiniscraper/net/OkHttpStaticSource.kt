package com.jinisoft.jiniscraper.net

import com.jinisoft.jiniscraper.core.DownloadDetector
import com.jinisoft.jiniscraper.core.FileTypes
import com.jinisoft.jiniscraper.core.HtmlLinkParser
import com.jinisoft.jiniscraper.core.PageContent
import com.jinisoft.jiniscraper.core.PageContentExtractor
import com.jinisoft.jiniscraper.core.PageHeuristics
import com.jinisoft.jiniscraper.core.ScrapeException
import com.jinisoft.jiniscraper.data.ExternalNetwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit

/**
 * 정적 엔진: OkHttp 로 HTML 을 받아 옵니다(자바스크립트는 실행하지 않음).
 *
 * WebView 와 같은 User-Agent·쿠키를 넘겨받아, 같은 사이트가 같은 사람으로 보이게 합니다.
 * 403/429 같은 차단 응답도 예외로 던지지 않고 [PageContent.statusCode] 로 돌려주어
 * 스크랩 진행자가 '사람 확인'으로 넘길 수 있게 합니다.
 *
 * 주소에 확장자가 없어도 응답이 PDF·문서·압축 파일이면 글을 파싱하지 않고 파일로 돌려줍니다.
 */
class OkHttpStaticSource(
    private val client: OkHttpClient = defaultClient(),
    private val cookieProvider: (String) -> String? = { null },
) {

    /** Content-Type 만 확인하는 짧은 요청용(긴 페이지 요청에 끌려 오래 기다리지 않게). */
    private val probeClient: OkHttpClient = client.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .callTimeout(6, TimeUnit.SECONDS)
        .build()

    suspend fun fetch(url: String, referer: String? = null): PageContent = withContext(Dispatchers.IO) {
        // 설정에서 외부 인터넷을 끄면 정적 엔진도 아무 데도 접속하지 않습니다.
        if (!ExternalNetwork.isAllowed()) throw ScrapeException(ExternalNetwork.BLOCKED_MESSAGE)
        var lastError: IOException? = null
        repeat(2) { attempt ->
            try {
                return@withContext retryNaverWithDesktop(url, request(url, referer = referer))
            } catch (e: IOException) {
                lastError = e
                if (attempt == 0) Thread.sleep(400)
            }
        }
        throw ScrapeException("페이지를 열지 못했습니다: " + (lastError?.message ?: "네트워크 오류"))
    }

    /**
     * 네이버 검색을 모바일 브라우저(User-Agent)로 요청하면 '검색 서비스 이용이 제한되었습니다'
     * 차단 화면(HTTP 403)을 내려줄 때가 있습니다. 그때만 데스크톱 Chrome 으로 한 번 더 받아 보고,
     * 실제 검색 결과가 있으면 그 페이지를 씁니다(같은 주소).
     */
    private fun retryNaverWithDesktop(url: String, page: PageContent): PageContent {
        if (!isNaverSearchUrl(url)) return page
        if (!PageHeuristics.isNaverDenied(page) && page.statusCode != 403) return page
        val desktop = runCatching { request(url, DESKTOP_USER_AGENT) }.getOrNull() ?: return page
        if (PageHeuristics.isNaverDenied(desktop) || desktop.statusCode >= 400) return page
        return if (desktop.linksOrParse().isNotEmpty()) desktop else page
    }

    private fun isNaverSearchUrl(url: String): Boolean =
        url.contains("naver.com") && url.contains("search.naver")

    /**
     * 확장자가 없는 다운로드 주소의 Content-Type 만 확인합니다.
     *
     * 파일 본문은 받지 않습니다(HEAD, 안 되면 `Range: bytes=0-0` GET).
     */
    suspend fun probeContentType(url: String): String? = withContext(Dispatchers.IO) {
        if (!ExternalNetwork.isAllowed()) return@withContext null
        val head = runCatching { head(url) }.getOrNull()
        if (head != null) return@withContext head
        runCatching { rangedGetType(url) }.getOrNull()
    }

    private fun head(url: String): String? {
        val builder = Request.Builder().url(url).head()
            .header("User-Agent", USER_AGENT)
            .header("Accept", "*/*")
        cookie(url)?.let { builder.header("Cookie", it) }
        probeClient.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) return null
            return response.header("Content-Type")
        }
    }

    private fun rangedGetType(url: String): String? {
        val builder = Request.Builder().url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "*/*")
            .header("Range", "bytes=0-0")
        cookie(url)?.let { builder.header("Cookie", it) }
        probeClient.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) return null
            return response.header("Content-Type")
        }
    }

    private fun request(url: String, userAgent: String = USER_AGENT, referer: String? = null): PageContent {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "ko-KR,ko;q=0.9,en-US;q=0.8,en;q=0.7")
            .header("Cache-Control", "no-cache")

        if (!referer.isNullOrBlank()) builder.header("Referer", referer)
        cookie(url)?.let { builder.header("Cookie", it) }

        client.newCall(builder.build()).execute().use { response ->
            val body = response.body ?: throw IOException("응답 본문이 비어 있습니다(HTTP ${response.code})")
            val contentType = response.header("Content-Type").orEmpty()
            val finalUrl = response.request.url.toString()

            // PDF·문서·압축 파일은 HTML 이 아닙니다 — 글 파싱 없이 파일 정보만 남깁니다.
            if (FileTypes.isFileContentType(contentType, finalUrl)) {
                val name = FileTypes.suggestedName(contentType, finalUrl)
                return PageContent(
                    finalUrl = finalUrl,
                    title = name,
                    html = null,
                    textSample = "",
                    statusCode = response.code,
                    files = listOf(finalUrl),
                    contentType = contentType,
                )
            }

            val bytes = body.bytes()
            val text = decode(bytes, body.contentType())
            val page = PageContent(
                finalUrl = finalUrl,
                title = HtmlLinkParser.title(text),
                html = text,
                textSample = HtmlLinkParser.textSample(text),
                statusCode = response.code,
                contentType = contentType,
            )
            return PageContentExtractor.enrich(page)
        }
    }

    private fun cookie(url: String): String? = runCatching { cookieProvider(url) }
        .getOrNull()
        ?.takeIf { it.isNotBlank() }

    private fun decode(bytes: ByteArray, contentType: MediaType?): String {
        contentType?.charset()?.let { charset -> return String(bytes, charset) }
        val head = String(bytes, 0, minOf(bytes.size, 2048), Charsets.ISO_8859_1)
        Regex("charset=[\"']?([A-Za-z0-9_\\-]+)", RegexOption.IGNORE_CASE)
            .find(head)?.groupValues?.getOrNull(1)?.let { name ->
                runCatching { Charset.forName(name) }.getOrNull()?.let { return String(bytes, it) }
            }
        return String(bytes, Charsets.UTF_8)
    }

    companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; SM-S918N) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

        /** 네이버 검색이 모바일 User-Agent 를 막을 때 한 번 써 보는 데스크톱 Chrome UA. */
        const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .callTimeout(35, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()

        /** 파일명(확장자 포함) — 오류 메시지·라벨용. */
        fun fileNameOf(url: String): String = DownloadDetector.fileName(url)
    }
}
