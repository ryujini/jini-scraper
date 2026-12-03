package com.jinisoft.jiniscraper.core

/**
 * 스크랩 엔진의 기본 상한과 대기 규칙.
 *
 * 숫자를 여기 한 곳에 모아 두어, 화면·서비스·단위 테스트가 같은 값을 봅니다.
 * 사용자가 화면에서 고른 깊이·목표 건수는 이 값 안에서 함께 적용됩니다.
 */
object ScrapeLimits {

    /** 탐색 깊이 상한(검색 결과 = 1단계, 그 안의 페이지 = 2단계 …). */
    const val MAX_DEPTH = 5

    /** 한 번의 스크랩에서 열어 볼 URL 수 상한(큐 폭주·무한 반복 방지). */
    const val MAX_URL_COUNT = 500

    /** 검색 결과 '더보기'·'다음'으로 결과를 늘리는 최대 횟수. */
    const val MAX_SEARCH_MORE = 5

    /** 페이지 하나의 최대 대기 시간(로딩 완료 확인 + 지연 로딩 스크롤). */
    const val MAX_PAGE_WAIT_MS = 20_000L

    /** WebView 가 페이지를 열 때 기다리는 최대 시간(예전 45초 → 20초). */
    const val MAX_LOAD_WAIT_MS = 20_000L

    /** 검색 '더보기' 한 번을 누른 뒤 새 결과가 그려지길 기다리는 시간. */
    const val SEARCH_ACTION_WAIT_MS = 4_000L

    /** 검색 결과 화면 전체(더보기 포함)에 쓰는 최대 시간. */
    const val MAX_SEARCH_WAIT_MS = 25_000L

    /** 화면이 안정됐다고 보기까지 같은 상태가 연속으로 보여야 하는 횟수. */
    const val STABLE_POLLS = 2

    /** 콘텐츠가 늘지 않을 때 '지연 로딩이 끝났다'고 보는 연속 횟수. */
    const val SCROLL_STALL_LIMIT = 2

    /** 일반 페이지에서 내려 보는 스크롤 최대 횟수. */
    const val MAX_SCROLL_ROUNDS = 30

    /** 같은 도메인에 연속으로 요청할 때 지키는 최소 간격. */
    const val PER_DOMAIN_DELAY_MS = 1_200L

    /** 확장자가 없는 다운로드 주소의 Content-Type 을 확인해 보는 페이지당 최대 수. */
    const val MAX_CONTENT_TYPE_PROBES_PER_PAGE = 8

    /** 한 번의 스크랩에서 Content-Type 을 확인해 보는 최대 수(과한 요청 방지). */
    const val MAX_CONTENT_TYPE_PROBES_PER_RUN = 40

    /** 사용자가 고른 깊이를 허용 범위(1~5)로 맞춥니다. */
    fun clampDepth(value: Int): Int = value.coerceIn(1, MAX_DEPTH)

    /** 화면의 검색 링크 수·목표 건수와 무관하게 URL 상한을 지킵니다. */
    fun withinUrlBudget(queued: Int, done: Int): Boolean = queued + done < MAX_URL_COUNT
}

/** 검색 결과에서 '더보기' 같은 버튼을 눌렀을 때 할 일. */
enum class MoreAction {
    /** 누르지 않습니다. */
    NONE,

    /** 같은 화면에 결과를 더 그립니다(더보기·결과 더보기·more results …). */
    MORE,

    /** 다음 결과 페이지로 넘어갑니다(다음·next). */
    NEXT,
}

/**
 * '더보기' 버튼 문구 판별(순수 로직).
 *
 * - 화면에 보이는 짧은 버튼 문구만 봅니다.
 * - '다음'은 정확히 그 문구일 때만 다음 페이지로 봅니다("다음 글", "다음 뉴스" 같은 링크를
 *   검색 결과 더보기로 착각하지 않게).
 */
object MoreButtonPolicy {

    private val MORE_TEXTS = setOf(
        "더보기", "더보기", "결과더보기", "결과를더보기", "검색결과더보기", "더많은결과",
        "더많은검색결과", "결과더불러오기", "더불러오기", "펼치기", "더펼치기",
        "moreresults", "showmore", "loadmore", "more", "seemore", "viewmore",
    )

    private val NEXT_TEXTS = setOf("다음", "다음페이지", "next", "nextpage", "olderposts")

    /** 문구를 비교하기 좋게 정리합니다(공백·기호 제거, 소문자). */
    fun normalize(label: String): String =
        label.lowercase().filter { it.isLetterOrDigit() }

    fun decision(label: String): MoreAction {
        val key = normalize(label)
        if (key.isEmpty() || key.length > 24) return MoreAction.NONE
        if (key in MORE_TEXTS) return MoreAction.MORE
        if (key in NEXT_TEXTS) return MoreAction.NEXT
        return MoreAction.NONE
    }

    /** 버튼 후보를 고를 때 더보기를 다음 페이지보다 먼저 고릅니다. */
    fun priority(action: MoreAction): Int = when (action) {
        MoreAction.MORE -> 2
        MoreAction.NEXT -> 1
        MoreAction.NONE -> 0
    }
}

/**
 * 페이지가 '다 그려졌는지' 판단하는 표본(순수 로직).
 *
 * onPageFinished 만으로는 자바스크립트로 나중에 그려지는 목록·사진을 놓칩니다.
 * 그래서 문서 상태·DOM 크기·글자 수·아직 안 받은 사진 수·링크 수를 함께 봅니다.
 */
data class PageSample(
    val complete: Boolean,
    val height: Int,
    val elements: Int,
    val textLength: Int,
    val pendingImages: Int,
    val linkCount: Int,
    val atBottom: Boolean = false,
) {
    val fingerprint: String
        get() = "$height/$elements/$textLength/$linkCount"

    val imagesReady: Boolean get() = pendingImages <= 0
}

/** 페이지 안정화 판정. */
object PageStability {

    /**
     * 같은 화면 상태가 [ScrapeLimits.STABLE_POLLS]번 연속으로 보이면 다 그려진 것으로 봅니다.
     * 문서가 아직 complete 가 아니거나 사진이 남아 있으면 아직 아닙니다.
     */
    fun isStable(previous: PageSample?, current: PageSample, sameRounds: Int): Boolean =
        current.complete && current.imagesReady && previous?.fingerprint == current.fingerprint &&
            sameRounds >= ScrapeLimits.STABLE_POLLS

    /** 스크롤을 더 해 볼 가치가 있는지(아직 바닥이 아니고, 스크롤 상한 안). */
    fun shouldScroll(sample: PageSample, scrolls: Int): Boolean =
        !sample.atBottom && scrolls < ScrapeLimits.MAX_SCROLL_ROUNDS
}
