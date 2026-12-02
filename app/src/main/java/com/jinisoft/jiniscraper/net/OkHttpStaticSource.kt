package com.jinisoft.jiniscraper.net

import com.jinisoft.jiniscraper.core.HtmlLinkParser
import com.jinisoft.jiniscraper.core.PageContent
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
 */
class OkHttpStaticSource(
    private val client: OkHttpClient = defaultClient(),
    private val cookieProvider: (String) -> String? = { null },
) {

    suspend fun fetch(url: String): PageContent = withContext(Dispatchers.IO) {
        // 설정에서 외부 인터넷을 끄면 정적 엔진도 아무 데도 접속하지 않습니다.
        if (!ExternalNetwork.isAllowed()) throw ScrapeException(ExternalNetwork.BLOCKED_MESSAGE)
        var lastError: IOException? = null
        repeat(2) { attempt ->
            try {
                return@withContext request(url)
            } catch (e: IOException) {
                lastError = e
                if (attempt == 0) Thread.sleep(400)
            }
        }
        throw ScrapeException("페이지를 열지 못했습니다: " + (lastError?.message ?: "네트워크 오류"))
    }

    private fun request(url: String): PageContent {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "ko-KR,ko;q=0.9,en-US;q=0.8,en;q=0.7")
            .header("Cache-Control", "no-cache")

        runCatching { cookieProvider(url) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { builder.header("Cookie", it) }

        client.newCall(builder.build()).execute().use { response ->
            val body = response.body ?: throw IOException("응답 본문이 비어 있습니다(HTTP ${response.code})")
            val bytes = body.bytes()
            val text = decode(bytes, body.contentType())
            return PageContent(
                finalUrl = response.request.url.toString(),
                title = HtmlLinkParser.title(text),
                html = text,
                textSample = HtmlLinkParser.textSample(text),
                statusCode = response.code,
            )
        }
    }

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

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .callTimeout(35, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }
}
