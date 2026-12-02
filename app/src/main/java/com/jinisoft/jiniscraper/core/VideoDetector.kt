package com.jinisoft.jiniscraper.core

import java.net.URI
import java.util.Locale

/**
 * 동영상·스트리밍 링크 판별.
 *
 * `<video>`·`<source>`·`<iframe>` 처럼 영상 요소에서 온 링크(media 표시)와
 * `.mp4`·`.m3u8`·`.webm` 같은 영상 확장자, 대표 영상 사이트의 재생 주소를 동영상으로 봅니다.
 */
object VideoDetector {

    val VIDEO_EXTENSIONS: Set<String> = linkedSetOf(
        "mp4", "m3u8", "mpd", "webm", "mkv", "avi", "mov", "m4v", "flv", "wmv",
        "mpg", "mpeg", "ogv", "3gp", "ts",
    )

    fun isVideoUrl(url: String): Boolean {
        val clean = UrlTools.unwrap(url)
        if (!UrlTools.isHttp(clean)) return false
        if (LinkFilter.isAdOrTracking(clean)) return false

        val uri = runCatching { URI(clean) }.getOrNull() ?: return false
        val path = uri.path.orEmpty().lowercase(Locale.ROOT)
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()

        if (VIDEO_EXTENSIONS.any { path.endsWith(".$it") }) return true
        if (path.contains("/hls/") || path.contains("/dash/") || path.contains("manifest.mpd")) return true

        if (host.endsWith("youtube.com") || host == "youtu.be") {
            return path.startsWith("/watch") || path.startsWith("/embed/") ||
                path.startsWith("/shorts/") || host == "youtu.be"
        }
        if (host.endsWith("vimeo.com")) return path.contains("/video/") || Regex("/\\d{4,}").containsMatchIn(path)
        if (host.endsWith("dailymotion.com")) return path.startsWith("/video/") || path.startsWith("/embed/")
        return false
    }

    fun isVideoLink(link: RawLink): Boolean =
        link.media || isVideoUrl(link.url) || isVideoUrl(UrlTools.unwrap(link.url))

    /** 페이지의 링크들 중 동영상 링크만 뽑아 중복을 제거합니다. */
    fun extract(links: List<RawLink>, fromUrl: String, limit: Int = Int.MAX_VALUE): List<DownloadLink> {
        if (limit <= 0) return emptyList()
        val seen = LinkedHashSet<String>()
        val out = ArrayList<DownloadLink>()
        for (link in links) {
            if (!isVideoLink(link)) continue
            val url = UrlTools.normalize(UrlTools.unwrap(link.url))
            if (!UrlTools.isHttp(url)) continue
            if (LinkFilter.isAdOrTracking(url)) continue
            if (!seen.add(url)) continue
            out += DownloadLink(
                url = url,
                label = labelFor(link, url),
                fromUrl = fromUrl,
                kind = LinkKind.VIDEO,
            )
            if (out.size >= limit) break
        }
        return out
    }

    private fun labelFor(link: RawLink, url: String): String {
        val text = link.text.trim()
        val generic = text.isEmpty() || text.lowercase(Locale.ROOT) in setOf(
            "video", "동영상", "영상", "play", "재생", "player",
        )
        if (!generic) return text.take(160)
        val file = DownloadDetector.fileName(url)
        return if (file == "file") hostOf(url).ifBlank { "동영상" } else file
    }

    private fun hostOf(url: String): String = UrlTools.host(url)
}
