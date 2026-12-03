package com.jinisoft.jiniscraper.core

/** 스크랩 대상: 구글 검색·네이버 검색 프리셋 또는 직접 입력한 URL. */
enum class TargetKind { GOOGLE, NAVER, URL }

/** 페이지 처리 방식. */
enum class ProcessMode { AUTO, STATIC, DYNAMIC }

/**
 * 한 번의 스크랩 요청.
 *
 * @param manualVerified 수동 확인(캡차) 뒤 사용자가 '계속'을 눌러 다시 시작한 요청인지.
 */
data class ScrapeRequest(
    val targetKind: TargetKind,
    val url: String,
    val keyword: String,
    val mode: ProcessMode = ProcessMode.AUTO,
    val followSearchLinks: Boolean = true,
    val maxSearchLinks: Int = DEFAULT_MAX_LINKS,
    /** 목표 추출 건수(다운로드+동영상). 0 이면 제한 없음. */
    val targetCount: Int = 0,
    /** 수집할 종류 — 전체 / 다운로드만 / 동영상만 / 뉴스만. */
    val collectKind: ResultKind = ResultKind.ALL,
    /** 탐색 깊이(1 = 현재 페이지만, 5까지). */
    val maxDepth: Int = 2,
    val manualVerified: Boolean = false,
) {
    companion object {
        const val DEFAULT_MAX_LINKS = 20
    }
}

/** 실행 옵션(요청과 별개로 앱 설정에서 오는 값). */
data class ScrapeOptions(
    val followSearchLinks: Boolean = true,
    val maxSearchLinks: Int = 20,
    val maxDownloadsPerLink: Int = 30,
    val maxDownloadsTotal: Int = 250,
    /** 한 페이지에서 '기타'로 남길 일반 링크 수 상한(페이지가 아주 클 때를 대비). */
    val maxOtherLinksPerPage: Int = 40,
    /** 페이지 사이 랜덤 대기(너무 빠른 연속 요청은 차단을 부르므로) */
    val minDelayMs: Long = Politeness.MIN_DELAY_MS,
    val maxDelayMs: Long = Politeness.MAX_DELAY_MS,
    /** 목표 추출 건수. 0 이면 제한 없음. */
    val targetCount: Int = 0,
)

/** 사람처럼 천천히 요청하기 위한 대기 시간 계산. */
object Politeness {
    const val MIN_DELAY_MS = 800L
    const val MAX_DELAY_MS = 2000L

    fun nextDelay(
        random: java.util.Random = java.util.Random(),
        min: Long = MIN_DELAY_MS,
        max: Long = MAX_DELAY_MS,
    ): Long {
        val low = minOf(min, max).coerceAtLeast(0)
        val high = maxOf(min, max).coerceAtLeast(low)
        if (high == low) return low
        return low + random.nextInt((high - low).toInt() + 1)
    }
}

/**
 * HTML에서 뽑아낸 링크 하나.
 *
 * [downloadAttr]는 `a[download]` 처럼 다운로드 표시가 붙은 링크, [media]는 video/source/iframe 처럼
 * 영상 요소에서 온 링크입니다. [embed]는 그중에서도 iframe/embed 처럼 '남의 화면을 끼워 넣은' 요소로,
 * 확장자·주소가 영상임을 확인해 주지 않으면 동영상으로 보지 않습니다(지도·위젯·채널 페이지 오분류 방지).
 */
data class RawLink(
    val url: String,
    val text: String = "",
    val downloadAttr: Boolean = false,
    val media: Boolean = false,
    val image: Boolean = false,
    val embed: Boolean = false,
)

/**
 * 페이지 하나의 내용.
 *
 * 정적 엔진은 [html]을 채우고, 동적 엔진은 렌더링된 [links]와 [textSample]을 채웁니다.
 */
data class PageContent(
    val finalUrl: String,
    val title: String = "",
    val html: String? = null,
    val links: List<RawLink>? = null,
    val textSample: String = "",
    val statusCode: Int = 200,
) {
    fun linksOrParse(): List<RawLink> = links ?: HtmlLinkParser.parse(html.orEmpty(), finalUrl)
}

/** 화면·알림에 보여 줄 진행 상황. */
data class ScrapeProgress(
    val stage: Stage,
    val message: String,
    val currentUrl: String? = null,
    val collected: Int = 0,
    val total: Int = 0,
) {
    enum class Stage { LOADING, COLLECTING, DOWNLOADS, DONE }
}

/**
 * 링크 종류 — 결과 화면의 콤보(다운로드/동영상/뉴스/사진/기타)가 이 값을 씁니다.
 *
 * 뉴스·동영상·다운로드·사진 어디에도 해당하지 않는 유효한 일반 링크는 버리지 않고 [OTHER]로 남겨,
 * 한 페이지에서 찾은 링크를 빠짐없이 세어 볼 수 있게 합니다.
 */
enum class LinkKind { DOWNLOAD, VIDEO, NEWS, IMAGE, OTHER }

/** 검색 링크 안에서 찾은 링크(파일 다운로드 또는 동영상). */
data class DownloadLink(
    val url: String,
    val label: String,
    val fromUrl: String,
    val kind: LinkKind = LinkKind.DOWNLOAD,
)

/** 1단계에서 모은 검색 링크와, 그 안에서 찾은 다운로드·동영상 링크들. */
data class SearchLink(
    val title: String,
    val url: String,
    val links: List<DownloadLink> = emptyList(),
    val note: String? = null,
) {
    val downloads: List<DownloadLink> get() = links.filter { it.kind == LinkKind.DOWNLOAD }
    val videos: List<DownloadLink> get() = links.filter { it.kind == LinkKind.VIDEO }
    val news: List<DownloadLink> get() = links.filter { it.kind == LinkKind.NEWS }
    val images: List<DownloadLink> get() = links.filter { it.kind == LinkKind.IMAGE }
    val others: List<DownloadLink> get() = links.filter { it.kind == LinkKind.OTHER }

    /** 목표 건수·다운로드 예산에 세는 링크(일반 '기타'는 세지 않습니다). */
    val countedLinks: List<DownloadLink> get() = links.filter { it.kind != LinkKind.OTHER }
}

/** 스크랩 최종 결과. */
data class ScrapeResult(
    val targetLabel: String,
    val targetUrl: String,
    val keyword: String,
    val mode: ProcessMode,
    val links: List<SearchLink>,
    val adSkipped: Int = 0,
    val duplicatesSkipped: Int = 0,
    /** 목표 추출 건수에 도달해 일찍 끝났는지. */
    val targetReached: Boolean = false,
    val startedAt: Long = 0L,
    val finishedAt: Long = 0L,
) {
    val downloadCount: Int get() = links.sumOf { link -> link.downloads.size }
    val videoCount: Int get() = links.sumOf { link -> link.videos.size }
    val newsCount: Int get() = links.sumOf { link -> link.news.size }
    val imageCount: Int get() = links.sumOf { link -> link.images.size }
    val otherCount: Int get() = links.sumOf { link -> link.others.size }

    /** 분류된 모든 링크(기타 포함)의 합계 — 화면의 '전체' 건수. */
    val fileCount: Int get() = downloadCount + videoCount + newsCount + imageCount + otherCount
}

/** 스크랩 실행 결과. */
sealed interface ScrapeOutcome {
    data class Success(val result: ScrapeResult) : ScrapeOutcome

    /** 봇 확인·캡차가 떠서 사용자가 WebView에서 직접 통과해야 하는 상태. */
    data class NeedsManualCheck(
        val url: String,
        val reason: String,
        val resume: ScrapeResume,
    ) : ScrapeOutcome

    data class Failed(val message: String) : ScrapeOutcome
}

/**
 * 탐색 대기열의 한 칸(너비 우선 탐색).
 */
data class QueueItem(
    val url: String,
    val title: String,
    val depth: Int,
)

/**
 * 중단 지점부터 이어서 하기 위한 진행 상태.
 *
 * [queue]의 맨 앞이 다음에 열어 볼 페이지이고, [done]은 이미 살펴본 페이지들의 결과입니다.
 * [visited]로 중복 방문·무한 반복을 막습니다.
 */
data class ScrapeResume(
    val targetLabel: String,
    val targetUrl: String,
    /** 프리셋 검색에서 쉼표로 나뉜 그룹별 검색 주소들. */
    val roots: List<String> = emptyList(),
    val rootIndex: Int = 0,
    val queue: List<QueueItem> = emptyList(),
    val done: List<SearchLink> = emptyList(),
    val visited: List<String> = emptyList(),
    val totalFiles: Int = 0,
    val adSkipped: Int = 0,
    val duplicatesSkipped: Int = 0,
    val targetReady: Boolean = false,
    val blockedUrl: String? = null,
)

/** 스크랩 중 예상한 실패(안내 문구를 그대로 보여 줍니다). */
class ScrapeException(message: String) : Exception(message)
