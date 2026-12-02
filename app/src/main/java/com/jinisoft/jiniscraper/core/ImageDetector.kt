package com.jinisoft.jiniscraper.core

import java.net.URI
import java.util.Locale

/**
 * 사진(이미지) 링크 판별.
 *
 * `<img>`·`<picture>`·`srcset` 처럼 이미지 요소에서 온 링크(image 표시)와 이미지 확장자,
 * 이미지 CDN 주소를 IMAGE 로 분류합니다. 1x1 트래킹 픽셀·아이콘·배지·배너는 뺍니다.
 */
object ImageDetector {

    val IMAGE_EXTENSIONS: Set<String> = linkedSetOf(
        "jpg", "jpeg", "png", "webp", "gif", "bmp", "svg", "avif", "tif", "tiff", "heic", "jfif",
    )

    /** 이미지를 전문으로 내보내는 CDN/호스팅. */
    private val IMAGE_HOSTS = listOf(
        "i.imgur.com",
        "imgur.com",
        "pstatic.net",
        "postfiles.pstatic.net",
        "blogfiles.naver.net",
        "t1.daumcdn.net",
        "tistory.com",
        "cloudinary.com",
        "res.cloudinary.com",
        "googleusercontent.com",
        "fbcdn.net",
        "twimg.com",
        "pinimg.com",
        "cdninstagram.com",
        "images.unsplash.com",
        "images.pexels.com",
        "media.gettyimages.com",
    )

    /** 명백한 잡음(아이콘·배지·광고 배너·추적 픽셀) 경로 조각. */
    private val NOISE_MARKERS = listOf(
        "1x1",
        "spacer",
        "pixel",
        "beacon",
        "tracking",
        "transparent.png",
        "blank.gif",
        "clear.gif",
        "favicon",
        "/icon",
        "/icons/",
        "sprite",
        "logo",
        "badge",
        "banner",
        "/btn_",
        "button_",
        "avatar",
        "/profile/",
        "thumb_",
    )

    fun isImageUrl(url: String): Boolean {
        val clean = UrlTools.unwrap(url)
        if (!UrlTools.isHttp(clean)) return false
        if (LinkFilter.isAdOrTracking(clean)) return false
        if (isNoise(clean)) return false

        val uri = runCatching { URI(clean) }.getOrNull() ?: return false
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        val path = uri.path.orEmpty().lowercase(Locale.ROOT)

        val file = path.substringAfterLast('/')
        val ext = file.substringAfterLast('.', "")
        if (ext.isNotEmpty() && ext in IMAGE_EXTENSIONS) return true

        // 확장자가 없어도 이미지 CDN 이면 사진으로 봅니다.
        return IMAGE_HOSTS.any { host == it || host.endsWith(".$it") }
    }

    /** 1x1 픽셀·아이콘·배지·배너 같은 잡음 주소인지. */
    fun isNoise(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val path = uri.path.orEmpty().lowercase(Locale.ROOT)
        val query = uri.rawQuery.orEmpty().lowercase(Locale.ROOT)
        return NOISE_MARKERS.any { path.contains(it) || query.contains(it) }
    }

    fun isImageLink(link: RawLink): Boolean = link.image || isImageUrl(link.url)

    fun extract(links: List<RawLink>, fromUrl: String, limit: Int = Int.MAX_VALUE): List<DownloadLink> {
        if (limit <= 0) return emptyList()
        val seen = LinkedHashSet<String>()
        val out = ArrayList<DownloadLink>()
        for (link in links) {
            if (!isImageLink(link)) continue
            val url = UrlTools.normalize(UrlTools.unwrap(link.url))
            if (!UrlTools.isHttp(url)) continue
            if (LinkFilter.isAdOrTracking(url)) continue
            if (isNoise(url)) continue
            if (!isImageUrl(url) && !link.image) continue
            if (!seen.add(url)) continue
            out += DownloadLink(
                url = url,
                label = labelFor(link, url),
                fromUrl = fromUrl,
                kind = LinkKind.IMAGE,
            )
            if (out.size >= limit) break
        }
        return out
    }

    private fun labelFor(link: RawLink, url: String): String {
        val text = link.text.trim()
        if (text.isNotEmpty() && text.length > 2) return text.take(160)
        return DownloadDetector.fileName(url).ifBlank { "사진" }
    }

    /** `srcset="a.jpg 1x, b.jpg 2x"` 에서 가장 큰 후보를 고릅니다. */
    fun largestFromSrcset(srcset: String): String? {
        if (srcset.isBlank()) return null
        val candidates = srcset.split(',')
            .mapNotNull { entry ->
                val parts = entry.trim().split(Regex("\\s+"))
                val url = parts.firstOrNull()?.trim().orEmpty()
                if (url.isEmpty()) return@mapNotNull null
                val weight = parts.getOrNull(1)?.removeSuffix("w")?.removeSuffix("x")?.toFloatOrNull() ?: 0f
                url to weight
            }
        return candidates.maxByOrNull { it.second }?.first
    }
}
