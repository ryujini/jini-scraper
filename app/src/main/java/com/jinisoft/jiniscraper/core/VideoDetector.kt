package com.jinisoft.jiniscraper.core

import java.net.URI
import java.util.Locale

/**
 * 동영상·스트리밍 링크 판별(엄격 모드).
 *
 * `'영상 보기'` 버튼은 '실제로 내장 플레이어에서 재생되는 링크'에만 떠야 합니다. 그래서 이제는
 * 아래 두 가지만 동영상으로 봅니다.
 *
 * 1. 재생 가능한 직접 영상 파일 — `.mp4` `.m3u8` `.mpd` `.webm` `.mkv` `.mov` `.avi` `.m4v` …
 * 2. 확인된 실제 영상 재생 주소 — `youtube.com/watch?v=…`, `youtu.be/…`, `youtube.com/shorts/…`,
 *    `youtube.com/embed/…`, `vimeo.com/123456789`, `dailymotion.com/video/…`, `tv.naver.com/v/…`
 *
 * 주소나 경로에 `video` 라는 단어만 들어 있거나, 채널·홈·목록·일반 웹페이지·썸네일·이미지처럼
 * 재생기가 없는 링크는 동영상으로 보지 않습니다(일반 `<a>` 링크라면 '기타'로 남아 그대로 열립니다).
 */
object VideoDetector {

    /** 재생 가능한 직접 영상 파일 확장자. */
    val VIDEO_EXTENSIONS: Set<String> = linkedSetOf(
        "mp4", "m3u8", "mpd", "webm", "mkv", "avi", "mov", "m4v", "flv", "wmv",
        "mpg", "mpeg", "ogv", "3gp", "m2ts",
    )

    /** 유튜브 영상 ID 모양(11자 안팎의 문자·숫자·-·_). */
    private val VIDEO_ID = Regex("^[A-Za-z0-9_-]{6,}$")

    /** 비메오 영상 번호(8자리 안팎의 숫자). */
    private val VIMEO_ID = Regex("(^|/)\\d{6,}(/|$)")

    fun isVideoUrl(url: String): Boolean {
        val clean = UrlTools.unwrap(url).trim()
        if (!UrlTools.isHttp(clean)) return false
        if (LinkFilter.isAdOrTracking(clean)) return false

        val uri = runCatching { URI(clean) }.getOrNull() ?: return false
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        if (host.isEmpty()) return false
        val path = uri.path.orEmpty().lowercase(Locale.ROOT).trimEnd('/').ifBlank { "/" }
        val query = uri.rawQuery.orEmpty()

        // 1) 직접 영상 파일
        val file = path.substringAfterLast('/')
        val ext = file.substringAfterLast('.', "")
        if (ext.isNotEmpty() && ext in VIDEO_EXTENSIONS) return true

        // 2) 확인된 영상 사이트의 재생 주소
        if (host == "youtu.be") {
            return VIDEO_ID.matches(path.trim('/').substringBefore('/'))
        }
        if (host == "youtube.com" || host.endsWith(".youtube.com") ||
            host == "youtube-nocookie.com" || host.endsWith(".youtube-nocookie.com")
        ) {
            return isYouTubeVideoPath(path, query)
        }
        if (host == "vimeo.com" || host.endsWith(".vimeo.com")) {
            return VIMEO_ID.containsMatchIn(path) ||
                (path.startsWith("/video/") && VIDEO_ID.matches(path.removePrefix("/video/").substringBefore('/')))
        }
        if (host == "dailymotion.com" || host.endsWith(".dailymotion.com") || host == "dai.ly") {
            if (host == "dai.ly") return path.trim('/').isNotEmpty()
            return path.startsWith("/video/") || path.startsWith("/embed/video/")
        }
        if (host == "tv.naver.com") {
            return path.startsWith("/v/") && path.removePrefix("/v/").trim('/').isNotEmpty()
        }
        if (host == "tv.kakao.com") {
            return path.startsWith("/v/") || path.contains("/cliplink/")
        }
        return false
    }

    private fun isYouTubeVideoPath(path: String, query: String): Boolean {
        return when {
            // /watch?v=영상ID — v 가 없으면 홈/피드일 뿐입니다.
            path == "/watch" || path.startsWith("/watch/") ->
                queryParam(query, "v")?.let { VIDEO_ID.matches(it) } == true
            path.startsWith("/shorts/") -> idAfter(path, "/shorts/")
            path.startsWith("/live/") -> idAfter(path, "/live/")
            path.startsWith("/embed/") -> idAfter(path, "/embed/")
            path.startsWith("/v/") -> idAfter(path, "/v/")
            // 채널·홈·목록·검색·피드·재생목록은 영상 하나가 아닙니다.
            else -> false
        }
    }

    private fun idAfter(path: String, prefix: String): Boolean {
        val rest = path.removePrefix(prefix).trim('/').substringBefore('/')
        return rest.isNotEmpty() && rest != "videoseries" && VIDEO_ID.matches(rest)
    }

    private fun queryParam(rawQuery: String, key: String): String? {
        if (rawQuery.isBlank()) return null
        return rawQuery.split('&').firstNotNullOfOrNull { part ->
            val idx = part.indexOf('=')
            if (idx <= 0) return@firstNotNullOfOrNull null
            if (part.substring(0, idx) != key) return@firstNotNullOfOrNull null
            runCatching { java.net.URLDecoder.decode(part.substring(idx + 1), "UTF-8") }
                .getOrDefault(part.substring(idx + 1))
                .takeIf { it.isNotBlank() }
        }
    }

    /**
     * 동영상 링크인지. `<video>`·`<source>` 처럼 실제 영상 요소에서 온 링크는 확장자가 없어도
     * 영상으로 봅니다. 다만 `<iframe>`(embed)은 남의 화면을 끼워 넣은 것이라, 주소 자체가
     * 영상 재생 주소일 때만 동영상입니다 — 지도·위젯·채널 페이지 오분류를 막습니다.
     */
    fun isVideoLink(link: RawLink): Boolean {
        if (link.media && !link.embed) return true
        return isVideoUrl(link.url)
    }

    /** 결과 화면에서 `'영상 보기'` 버튼을 보여도 되는 링크인지(저장된 옛 결과까지 다시 검사). */
    fun isPlayable(link: DownloadLink): Boolean =
        link.kind == LinkKind.VIDEO && isVideoUrl(link.url)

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
        if (text.isNotEmpty()) return text.take(160)
        val file = DownloadDetector.fileName(url)
        return if (file == "file") hostOf(url).ifBlank { "동영상" } else file
    }

    private fun hostOf(url: String): String = UrlTools.host(url)
}
