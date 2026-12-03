package com.jinisoft.jiniscraper.core

/** 결과 화면에서 고를 수 있는 링크 종류(콤보박스 항목). */
enum class ResultKind(val label: String, val shortLabel: String) {
    ALL("전체", "전체"),
    DOWNLOAD("다운로드 링크", "다운로드"),
    VIDEO("동영상 링크", "동영상"),
    NEWS("뉴스 링크", "뉴스"),
    IMAGE("사진 링크", "사진"),
    OTHER("기타 링크", "기타"),
}

/**
 * 결과 목록을 종류별로 걸러 줍니다(화면과 단위 테스트가 함께 쓰는 순수 로직).
 *
 * 검색 링크(제목·주소)는 그대로 두고, 그 안의 링크만 고른 종류로 남깁니다.
 * 고른 종류의 링크가 하나도 없는 검색 링크는 목록에서 뺍니다.
 */
object ResultFilter {

    fun apply(result: ScrapeResult, kind: ResultKind): List<SearchLink> {
        val wanted = when (kind) {
            ResultKind.ALL -> return result.links
            ResultKind.DOWNLOAD -> LinkKind.DOWNLOAD
            ResultKind.VIDEO -> LinkKind.VIDEO
            ResultKind.NEWS -> LinkKind.NEWS
            ResultKind.IMAGE -> LinkKind.IMAGE
            ResultKind.OTHER -> LinkKind.OTHER
        }
        return result.links.mapNotNull { link ->
            val kept = link.links.filter { it.kind == wanted }
            if (kept.isEmpty()) null else link.copy(links = kept, note = null)
        }
    }

    fun count(result: ScrapeResult, kind: ResultKind): Int = when (kind) {
        ResultKind.ALL -> result.fileCount
        ResultKind.DOWNLOAD -> result.downloadCount
        ResultKind.VIDEO -> result.videoCount
        ResultKind.NEWS -> result.newsCount
        ResultKind.IMAGE -> result.imageCount
        ResultKind.OTHER -> result.otherCount
    }

    fun isEmpty(result: ScrapeResult, kind: ResultKind): Boolean = count(result, kind) == 0

    /** 검색 조건에서 고른 종류를 결과 콤보의 초기 선택으로 씁니다. */
    fun initialKind(chosen: ResultKind): ResultKind = chosen
}
