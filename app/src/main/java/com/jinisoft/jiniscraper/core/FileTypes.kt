package com.jinisoft.jiniscraper.core

import java.util.Locale

/**
 * 응답의 `Content-Type` 으로 '파일'인지 확인합니다.
 *
 * 주소에 확장자가 없어도(`/file?no=12`, `/attach/99`) 서버가 PDF·문서·압축 파일로
 * 내려주면 다운로드 링크로 분류합니다. 반대로 주소만 보고 문서로 단정하지 않습니다.
 */
object FileTypes {

    /** 문서·압축·설치 파일로 보는 Content-Type. */
    private val FILE_TYPES = setOf(
        "application/pdf",
        "application/msword",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.ms-excel",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/vnd.ms-powerpoint",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "application/hwp",
        "application/x-hwp",
        "application/haansofthwp",
        "application/vnd.hancom.hwp",
        "application/hwpx",
        "application/vnd.hancom.hwpx",
        "application/zip",
        "application/x-zip-compressed",
        "application/x-rar-compressed",
        "application/vnd.rar",
        "application/x-7z-compressed",
        "application/x-tar",
        "application/gzip",
        "application/x-gzip",
        "text/csv",
        "text/tab-separated-values",
        "text/plain",
        "application/rtf",
        "application/epub+zip",
        "application/vnd.android.package-archive",
        "application/x-msdownload",
        "application/octet-stream",
    )

    /** `application/pdf; charset=utf-8` → `application/pdf`. */
    fun baseType(contentType: String?): String =
        contentType.orEmpty().substringBefore(';').trim().lowercase(Locale.ROOT)

    /**
     * 파일로 내려온 응답인지.
     *
     * `text/plain`·`application/octet-stream` 은 페이지 본문일 수도 있어서, 주소에
     * 파일 확장자나 다운로드 표시가 있을 때만 파일로 확정합니다([looksLikeDownload]).
     */
    fun isFileContentType(contentType: String?, url: String = ""): Boolean {
        val type = baseType(contentType)
        if (type.isEmpty()) return false
        if (type !in FILE_TYPES) return false
        if (type == "text/plain" || type == "application/octet-stream") {
            return looksLikeDownload(url) || DownloadDetector.isDownloadUrl(url)
        }
        return true
    }

    /**
     * 파일일 수 있는 주소 모양인지(확장자가 없어도 파일 경로·파일 파라미터가 보이는 경우).
     *
     * 여기서 true 가 나온 주소만 Content-Type 을 확인해 봅니다 — 모든 글 주소를 확인하지 않습니다.
     */
    fun looksLikeDownload(url: String): Boolean {
        val path = url.substringAfter("://", "").substringAfter('/', "").substringBefore('?').substringBefore('#')
            .lowercase(Locale.ROOT)
        val file = path.substringAfterLast('/')
        val ext = file.substringAfterLast('.', "")
        if (ext.isNotEmpty() && ext.length <= 5 && ext in DownloadDetector.FILE_EXTENSIONS) return true
        if (file.startsWith("download") || file.startsWith("getfile") || file.startsWith("filedown")) return true
        val segments = path.split('/').filter { it.isNotBlank() }
        if (segments.any { it in FILE_HINTS }) return true

        val query = url.substringAfter('?', "").lowercase(Locale.ROOT)
        return Regex("(^|[&;])(file|filename|file_name|atch|atchfile|attachment|download|down|fno|fileno)[^=]*=")
            .containsMatchIn(query)
    }

    private val FILE_HINTS = setOf(
        "download", "downloads", "getfile", "filedown", "attach", "attachment",
        "atchfile", "pdf", "hwp",
    )

    /** Content-Type 으로 파일을 분류할 때 붙일 이름(비어 있으면 주소의 파일명). */
    fun suggestedName(contentType: String?, url: String): String {
        val ext = when (baseType(contentType)) {
            "application/pdf" -> "pdf"
            "application/msword" -> "doc"
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
            "application/vnd.ms-excel" -> "xls"
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "xlsx"
            "application/vnd.ms-powerpoint" -> "ppt"
            "application/vnd.openxmlformats-officedocument.presentationml.presentation" -> "pptx"
            "application/hwp", "application/x-hwp", "application/haansofthwp",
            "application/vnd.hancom.hwp" -> "hwp"
            "application/hwpx", "application/vnd.hancom.hwpx" -> "hwpx"
            "application/zip", "application/x-zip-compressed" -> "zip"
            "application/x-rar-compressed", "application/vnd.rar" -> "rar"
            "application/x-7z-compressed" -> "7z"
            "text/csv" -> "csv"
            else -> ""
        }
        val name = DownloadDetector.fileName(url)
        if (ext.isEmpty()) return name
        if (!name.contains('.')) return "$name.$ext"
        return name
    }
}
