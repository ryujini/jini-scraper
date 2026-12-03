package com.jinisoft.jiniscraper.core

/**
 * 페이지 하나를 DB(SQLite)에 남길 때 쓰는 모양.
 *
 * 사양서의 항목 이름을 그대로 씁니다:
 * `url, title, description, content, images, videos, files, links, parentUrl, depth, domain, status, collectedAt`
 */
data class PageRecord(
    val url: String,
    val title: String = "",
    val description: String = "",
    val content: String = "",
    val images: List<String> = emptyList(),
    val videos: List<String> = emptyList(),
    val files: List<String> = emptyList(),
    val links: List<String> = emptyList(),
    val parentUrl: String = "",
    val depth: Int = 0,
    val domain: String = "",
    val status: String = STATUS_OK,
    val collectedAt: String = "",
) {
    companion object {
        const val STATUS_OK = "ok"
        const val STATUS_FAILED = "failed"

        /** 분석한 [PageContent] 로 저장할 레코드를 만듭니다. */
        fun fromPage(
            page: PageContent,
            parentUrl: String,
            depth: Int,
            status: String = STATUS_OK,
            collectedAt: String = "",
            extraImages: List<String> = emptyList(),
            extraVideos: List<String> = emptyList(),
            extraFiles: List<String> = emptyList(),
        ): PageRecord {
            val normalizedUrl = UrlTools.normalize(page.finalUrl)
            val normalizedParent = if (parentUrl.isBlank()) "" else UrlTools.normalize(parentUrl)
            return PageRecord(
                url = normalizedUrl,
                title = page.title,
                description = page.description,
                content = page.content,
                images = (page.images + extraImages).distinct(),
                videos = (page.videos + extraVideos).distinct(),
                files = (page.files + extraFiles).distinct(),
                links = page.linksOrParse().map { UrlTools.normalize(it.url) }.distinct(),
                parentUrl = normalizedParent,
                depth = depth,
                domain = UrlTools.host(normalizedUrl),
                status = status,
                collectedAt = collectedAt,
            )
        }
    }
}

/**
 * 같은 URL(정규화 기준)이 다시 발견됐을 때 중복 행을 만들지 않고
 * 새로 찾은 사진·동영상·파일·링크만 기존 레코드에 합칩니다.
 */
object PageRecordMerger {

    fun merge(existing: PageRecord?, incoming: PageRecord): PageRecord {
        if (existing == null) return incoming
        return existing.copy(
            title = incoming.title.ifBlank { existing.title },
            description = incoming.description.ifBlank { existing.description },
            content = incoming.content.ifBlank { existing.content },
            images = mergeList(existing.images, incoming.images),
            videos = mergeList(existing.videos, incoming.videos),
            files = mergeList(existing.files, incoming.files),
            links = mergeList(existing.links, incoming.links),
            parentUrl = existing.parentUrl.ifBlank { incoming.parentUrl },
            depth = minOf(existing.depth, incoming.depth),
            domain = incoming.domain.ifBlank { existing.domain },
            // 실패였다가 다시 열려 성공하면 성공으로, 성공 기록은 실패로 덮어쓰지 않습니다.
            status = if (existing.status == PageRecord.STATUS_OK) PageRecord.STATUS_OK else incoming.status,
            collectedAt = incoming.collectedAt.ifBlank { existing.collectedAt },
        )
    }

    private fun mergeList(first: List<String>, second: List<String>): List<String> =
        (first + second).distinct()
}
