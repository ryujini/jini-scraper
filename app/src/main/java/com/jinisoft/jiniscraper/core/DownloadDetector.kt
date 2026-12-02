package com.jinisoft.jiniscraper.core

import java.net.URI
import java.util.Locale

/**
 * 다운로드 링크 판별.
 *
 * 파일 확장자, `a[download]` 표시, 다운로드 경로/파라미터를 모두 봅니다.
 */
object DownloadDetector {

    /** 파일로 취급하는 확장자(압축·문서·설치·영상·음원·전자책). */
    val FILE_EXTENSIONS: Set<String> = linkedSetOf(
        // 압축
        "zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "zst",
        // 설치/이미지 파일
        "apk", "exe", "msi", "dmg", "pkg", "iso", "bin", "img",
        // 문서
        "pdf", "hwp", "hwpx", "doc", "docx", "xls", "xlsx", "ppt", "pptx",
        "odt", "ods", "odp", "epub", "csv", "tsv", "txt", "rtf",
        // 영상/음원
        "mp4", "mkv", "avi", "mov", "wmv", "flv", "webm", "m4v",
        "mp3", "m4a", "wav", "flac", "ogg", "aac", "opus",
        // 기타
        "psd", "ai", "torrent", "srt", "smi", "ass", "vtt",
    )

    private val COMPOUND_EXTENSIONS = listOf("tar.gz", "tar.bz2", "tar.xz", "tar.zst")

    private val DOWNLOAD_SEGMENTS = listOf(
        "download", "downloads", "getfile", "filedown", "file_download",
        "attachment", "attachments", "attach", "dataroom",
    )

    private val DOWNLOAD_QUERY_KEYS = listOf(
        "download", "dl", "down", "file", "attach", "attachment", "filedown", "file_download", "filename",
    )

    fun isDownloadUrl(url: String): Boolean {
        val clean = UrlTools.unwrap(url)
        if (!UrlTools.isHttp(clean)) return false
        if (LinkFilter.isAdOrTracking(clean)) return false

        val uri = runCatching { URI(clean) }.getOrNull() ?: return false
        val path = uri.path.orEmpty().lowercase(Locale.ROOT)
        if (path.isBlank()) return hasDownloadQuery(uri.rawQuery)

        if (COMPOUND_EXTENSIONS.any { path.endsWith(".$it") }) return true

        val file = path.substringAfterLast('/')
        if (file.startsWith("download") || file.startsWith("getfile") || file.startsWith("filedown")) {
            return true
        }
        val ext = file.substringAfterLast('.', "")
        if (ext.isNotEmpty() && ext.length <= 5 && ext in FILE_EXTENSIONS) return true

        val segments = path.split('/').filter { it.isNotBlank() }
        if (segments.any { it in DOWNLOAD_SEGMENTS }) return true

        return hasDownloadQuery(uri.rawQuery)
    }

    fun isDownloadLink(link: RawLink): Boolean = link.downloadAttr || isDownloadUrl(link.url)

    /** 페이지의 링크들 중 다운로드 링크만 뽑아 중복을 제거합니다. */
    fun extract(links: List<RawLink>, fromUrl: String, limit: Int = Int.MAX_VALUE): List<DownloadLink> {
        if (limit <= 0) return emptyList()
        val seen = LinkedHashSet<String>()
        val out = ArrayList<DownloadLink>()
        for (link in links) {
            if (!isDownloadLink(link)) continue
            val url = UrlTools.normalize(UrlTools.unwrap(link.url))
            if (!UrlTools.isHttp(url)) continue
            if (LinkFilter.isAdOrTracking(url)) continue
            if (!seen.add(url)) continue
            out += DownloadLink(url = url, label = labelFor(link, url), fromUrl = fromUrl)
            if (out.size >= limit) break
        }
        return out
    }

    fun fileName(url: String): String {
        val path = runCatching { URI(url).path.orEmpty() }.getOrDefault("")
        val raw = path.substringAfterLast('/', "").ifBlank { "file" }
        return runCatching { java.net.URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
    }

    private fun labelFor(link: RawLink, url: String): String {
        val text = link.text.trim()
        val generic = text.isEmpty() || text.lowercase(Locale.ROOT) in setOf(
            "download", "다운로드", "다운", "내려받기", "받기", "click", "here", "여기",
        )
        return if (generic) fileName(url) else text.take(160)
    }

    private fun hasDownloadQuery(rawQuery: String?): Boolean {
        val query = rawQuery.orEmpty().lowercase(Locale.ROOT)
        if (query.isBlank()) return false
        return query.split('&').any { part ->
            val idx = part.indexOf('=')
            if (idx <= 0) return@any false
            val key = part.substring(0, idx)
            val value = part.substring(idx + 1)
            key in DOWNLOAD_QUERY_KEYS && value.isNotBlank() && value != "0" && value != "false"
        }
    }
}
