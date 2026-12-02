package com.jinisoft.jiniscraper.web

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.DownloadListener
import com.jinisoft.jiniscraper.net.OkHttpStaticSource
import java.net.URLDecoder
import java.net.URLEncoder

/** WebView 안에서 파일을 누르면 안드로이드 다운로드 관리자로 넘깁니다. */
object Downloads {

    fun enqueue(
        context: Context,
        url: String,
        mimeType: String?,
        contentDisposition: String?,
    ): Boolean = runCatching {
        val name = fileName(url, contentDisposition)
        val request = android.app.DownloadManager.Request(Uri.parse(url))
            .setTitle(name)
            .setNotificationVisibility(
                android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED,
            )
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            .addRequestHeader("User-Agent", OkHttpStaticSource.USER_AGENT)
            .addRequestHeader("Accept-Language", "ko-KR,ko;q=0.9,en;q=0.8")

        CookieManager.getInstance().getCookie(url)
            ?.takeIf { it.isNotBlank() }
            ?.let { request.addRequestHeader("Cookie", it) }

        val manager = context.getSystemService(android.app.DownloadManager::class.java) ?: return false
        manager.enqueue(request)
        true
    }.getOrDefault(false)

    fun fileName(url: String, contentDisposition: String?): String {
        contentDisposition?.let { header ->
            Regex("filename\\*?=(UTF-8''|\")?([^\";]+)", RegexOption.IGNORE_CASE)
                .find(header)?.groupValues?.getOrNull(2)
                ?.trim()?.let { raw ->
                    val decoded = runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
                    if (decoded.isNotBlank()) return sanitize(decoded)
                }
        }
        val path = runCatching { Uri.parse(url).lastPathSegment }.getOrNull().orEmpty()
        val decoded = runCatching { URLDecoder.decode(path, "UTF-8") }.getOrDefault(path)
        return sanitize(decoded.ifBlank { "jini-download" })
    }

    private fun sanitize(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|\\r\\n]"), "_").take(120).ifBlank { "jini-download" }

    fun downloadListener(context: Context, onQueued: (String) -> Unit): DownloadListener =
        DownloadListener { url, _, contentDisposition, mimeType, _ ->
            val ok = enqueue(context, url, mimeType, contentDisposition)
            onQueued(if (ok) fileName(url, contentDisposition) else "")
        }
}
