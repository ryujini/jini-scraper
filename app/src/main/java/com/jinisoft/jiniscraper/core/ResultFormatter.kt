package com.jinisoft.jiniscraper.core

/** 결과를 복사·공유할 때 쓰는 글 모양. */
object ResultFormatter {

    fun toPlainText(result: ScrapeResult): String {
        val builder = StringBuilder()
        val keyword = result.keyword.trim().ifBlank { "(키워드 없음)" }
        builder.append("지니스크랩 결과\n")
        builder.append("대상: ").append(result.targetLabel).append('\n')
        builder.append("키워드: ").append(keyword).append('\n')
        builder.append("검색 링크 ").append(result.links.size).append("개 · ")
            .append("다운로드 링크 ").append(result.downloadCount).append("개 · ")
            .append("동영상 링크 ").append(result.videoCount).append("개 · ")
            .append("뉴스 링크 ").append(result.newsCount).append("개 · ")
            .append("사진 링크 ").append(result.imageCount).append("개 · ")
            .append("기타 링크 ").append(result.otherCount).append("개")
            .append(" (전체 ").append(result.fileCount).append("개)")
        if (result.adSkipped > 0) builder.append(" · 광고 ").append(result.adSkipped).append("건 제외")
        builder.append('\n')

        result.links.forEachIndexed { index, link ->
            builder.append('\n').append(index + 1).append(". ").append(link.title).append('\n')
            builder.append(link.url).append('\n')
            link.links.forEach { item ->
                val tag = when (item.kind) {
                    LinkKind.VIDEO -> "동영상"
                    LinkKind.NEWS -> "뉴스"
                    LinkKind.IMAGE -> "사진"
                    LinkKind.DOWNLOAD -> "다운로드"
                    LinkKind.OTHER -> "기타"
                }
                builder.append("   - [").append(tag).append("] ").append(item.url)
                if (item.label.isNotBlank() && item.label != DownloadDetector.fileName(item.url)) {
                    builder.append(" (").append(item.label).append(')')
                }
                builder.append('\n')
            }
            if (link.links.isEmpty() && link.note != null) {
                builder.append("   - ").append(link.note).append('\n')
            }
        }
        return builder.toString().trimEnd()
    }
}
