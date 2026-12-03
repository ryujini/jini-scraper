package com.jinisoft.jiniscraper.fichier

/**
 * 1fichier 주소 추출 요청.
 *
 * - [address] 목록/검색 페이지 주소. 비어 있으면 기본값(dlpsgame.com)을 씁니다.
 * - [keyword] 검색어. 비어 있지 않으면 주소의 사이트 검색(`?s=검색어`)으로 목록을 받습니다.
 * - [maxItems] 한 번에 확인할 항목(글) 수.
 */
data class FichierRequest(
    val address: String = DEFAULT_ADDRESS,
    val keyword: String = DEFAULT_KEYWORD,
    val maxItems: Int = DEFAULT_MAX_ITEMS,
) {
    companion object {
        /** 테스트용 기본 주소 — 입력란에 미리 채워 둡니다. */
        const val DEFAULT_ADDRESS = "https://dlpsgame.com/"

        /** 테스트용 기본 검색어 — 입력란에 미리 채워 둡니다. */
        const val DEFAULT_KEYWORD = "God of war"

        const val DEFAULT_MAX_ITEMS = 30
    }
}

/** 한 번의 추출 실행 단계. */
enum class FichierPhase { IDLE, RUNNING, DONE, STOPPED, FAILED }

/** 항목(게시글) 하나의 상태. */
enum class ItemStatus {
    /** 목록에서 찾았고 아직 확인 전. */
    PENDING,

    /** 상세 페이지·경유 페이지를 확인하는 중. */
    RUNNING,

    /** 1fichier 주소를 찾았습니다. */
    DONE,

    /** 끝까지 확인했지만 1fichier 주소가 없습니다. */
    NO_LINK,

    /** 사람 확인(캡차·Cloudflare)이 필요해 멈춘 항목. '다시 추출'로 이어갈 수 있습니다. */
    MANUAL,

    /** 페이지를 열지 못하는 등 오류. */
    FAILED,
}

/** 추출한 1fichier 주소 하나. */
data class FichierLink(
    val url: String,
    val label: String = "",
    /** 이 주소를 찾은 페이지의 호스트(예: downloadgameps3.net). */
    val via: String = "",
)

/** 목록에서 찾은 항목 하나와 그 안에서 찾은 1fichier 주소들. */
data class FichierItem(
    val title: String,
    val detailUrl: String,
    val status: ItemStatus = ItemStatus.PENDING,
    val links: List<FichierLink> = emptyList(),
    val note: String? = null,
    /** 사람 확인이 필요할 때 열어 줄 주소. */
    val manualUrl: String? = null,
    val checkedAt: Long = 0L,
) {
    val id: String get() = detailUrl
}

/** 화면·알림에 보여 줄 진행 상황. */
data class FichierProgress(
    val stage: String = "",
    val currentTitle: String = "",
    val currentUrl: String = "",
    val itemsDone: Int = 0,
    val itemsTotal: Int = 0,
    val linksFound: Int = 0,
) {
    /** 알림 본문 한 줄. */
    fun text(): String {
        val head = if (itemsTotal > 0) "확인 $itemsDone/$itemsTotal" else "준비 중"
        val linkPart = if (linksFound > 0) " · 1fichier ${linksFound}개" else ""
        val tail = when {
            currentTitle.isNotBlank() -> " · ${currentTitle.take(30)}"
            stage.isNotBlank() -> " · $stage"
            else -> ""
        }
        return head + linkPart + tail
    }
}

/** 앱 전체가 공유하는 추출 상태(화면과 포그라운드 알림이 같은 값을 봅니다). */
data class FichierState(
    val phase: FichierPhase = FichierPhase.IDLE,
    val request: FichierRequest? = null,
    val searchUrl: String = "",
    val items: List<FichierItem> = emptyList(),
    val progress: FichierProgress = FichierProgress(),
    val message: String? = null,
    val startedAt: Long = 0L,
    val finishedAt: Long = 0L,
) {
    val isActive: Boolean get() = phase == FichierPhase.RUNNING

    val linkCount: Int get() = items.sumOf { it.links.size }

    val foundCount: Int get() = items.count { it.status == ItemStatus.DONE }

    val manualCount: Int get() = items.count { it.status == ItemStatus.MANUAL }

    val checkedCount: Int
        get() = items.count {
            it.status == ItemStatus.DONE || it.status == ItemStatus.NO_LINK ||
                it.status == ItemStatus.MANUAL || it.status == ItemStatus.FAILED
        }

    /** 결과 요약 한 줄 — 완료 알림·화면 머리에 씁니다. */
    fun summary(): String {
        if (items.isEmpty()) return "아직 확인한 항목이 없습니다"
        val manual = if (manualCount > 0) " · 확인 필요 ${manualCount}곳" else ""
        return "항목 ${items.size}개 중 ${checkedCount}개 확인 · 1fichier ${linkCount}개$manual"
    }

    /** 모든 1fichier 주소(중복 제거) — 전체 복사·공유에 씁니다. */
    fun allLinks(): List<String> = items.flatMap { item -> item.links.map { it.url } }.distinct()
}
