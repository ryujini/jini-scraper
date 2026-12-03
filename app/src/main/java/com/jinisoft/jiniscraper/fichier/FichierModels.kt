package com.jinisoft.jiniscraper.fichier

/**
 * 1fichier 주소 추출 요청.
 *
 * - [address] 목록/검색 페이지 주소. 비어 있으면 기본값(dlpsgame.com)을 씁니다.
 * - [keyword] 검색어. 비어 있지 않으면 주소의 사이트 검색(`?s=검색어`)으로 목록을 받습니다.
 * - [maxItems] 확인할 항목(글) 수. **비어 있으면(null) 다음 페이지가 없을 때까지 끝까지** 확인합니다.
 *   값이 있으면 정확히 그 수만큼만 상세 페이지를 열고, 모자라면 다음 페이지로 자동으로 넘어갑니다.
 */
data class FichierRequest(
    val address: String = DEFAULT_ADDRESS,
    val keyword: String = DEFAULT_KEYWORD,
    val maxItems: Int? = null,
) {
    companion object {
        /** 테스트용 기본 주소 — 입력란에 미리 채워 둡니다. */
        const val DEFAULT_ADDRESS = "https://dlpsgame.com/"

        /** 테스트용 기본 검색어 — 입력란에 미리 채워 둡니다. */
        const val DEFAULT_KEYWORD = "God of war"

        /** 건수를 입력했을 때 받아 주는 최대값(오타로 너무 큰 수를 넣는 것을 막습니다). */
        const val MAX_ITEMS_LIMIT = 500

        /** 한 목록 페이지에서 읽어 둘 항목 수 상한(끝까지 받을 때도 한 페이지 이상은 넉넉히). */
        const val PAGE_ITEM_LIMIT = 200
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

/**
 * 추출한 1fichier 주소 하나.
 *
 * - [label] 링크 앞에 적힌 버전 설명(예: `Game + Update 1.01 (7.00+)`).
 * - [group] 그 링크가 속한 코드·지역 묶음 제목(예: `CUSA57767 – USA`, `PPSA16817 – USA`).
 * - [languages] 그 묶음에서 사이트가 알려 준 지원 언어(`Voice: …`, `Screen Languages: …`).
 * - [via] 이 주소를 찾은 페이지의 호스트(예: downloadgameps3.net).
 */
data class FichierLink(
    val url: String,
    val label: String = "",
    val via: String = "",
    val group: String = "",
    val languages: String = "",
)

/** 한 글에서 찾은 링크를 코드·지역 제목 묶음 단위로 묶은 것. */
data class FichierGroup(
    val title: String,
    val languages: String = "",
    val links: List<FichierLink> = emptyList(),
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
    /** 묶음에 속하지 않는 글 전체의 지원 언어(본문 표의 LANGUAGE 등). */
    val languages: String = "",
    val checkedAt: Long = 0L,
) {
    val id: String get() = detailUrl

    /**
     * 결과 화면에 보여 줄 묶음 목록.
     *
     * 코드·지역 제목이 있는 링크는 그 제목끼리 모으고, 제목이 없는 링크는 글 제목 아래
     * '기타' 묶음 하나로 모읍니다. 들어온 순서를 그대로 지킵니다.
     */
    fun groups(): List<FichierGroup> {
        val out = LinkedHashMap<String, MutableList<FichierLink>>()
        links.forEach { link -> out.getOrPut(link.group.trim()) { ArrayList() } += link }
        return out.map { (title, groupLinks) ->
            FichierGroup(
                title = title,
                languages = groupLinks.firstOrNull { it.languages.isNotBlank() }?.languages ?: languages,
                links = groupLinks,
            )
        }
    }
}

/** 화면·알림에 보여 줄 진행 상황. */
data class FichierProgress(
    val stage: String = "",
    val currentTitle: String = "",
    val currentUrl: String = "",
    val itemsDone: Int = 0,
    val itemsTotal: Int = 0,
    val linksFound: Int = 0,
    /** 지금까지 넘겨본 목록 페이지 번호(1부터). */
    val page: Int = 0,
) {
    /** 알림 본문 한 줄. */
    fun text(): String {
        val head = if (itemsTotal > 0) "확인 $itemsDone/$itemsTotal" else "준비 중"
        val linkPart = if (linksFound > 0) " · 1fichier ${linksFound}개" else ""
        val pagePart = if (page > 1) " · ${page}페이지" else ""
        val tail = when {
            currentTitle.isNotBlank() -> " · ${currentTitle.take(30)}"
            stage.isNotBlank() -> " · $stage"
            else -> ""
        }
        return head + linkPart + pagePart + tail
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
    fun allLines(): List<String> = items.flatMap { item ->
        item.groups().flatMap { group ->
            val head = listOfNotNull(
                group.title.takeIf { it.isNotBlank() },
                group.languages.takeIf { it.isNotBlank() },
            )
            head + group.links.map { if (it.label.isBlank()) it.url else "${it.label} : ${it.url}" }
        }
    }

    fun allLinks(): List<String> = items.flatMap { item -> item.links.map { it.url } }.distinct()
}

/**
 * 결과 필터 — 제목·묶음 제목·링크 라벨·지원 언어에 입력한 **모든** 단어가 들어 있는 항목만 남깁니다.
 *
 * - 공백이나 쉼표로 나눈 단어를 모두 만족해야 합니다(AND).
 * - 대소문자를 가리지 않고, 단어가 더 긴 낱말 안에 들어 있어도 맞는 것으로 봅니다(`Korea` → `Korean`).
 * - 글 전체(제목·글 언어)가 맞으면 그대로, 묶음 하나만 맞으면 **그 묶음의 링크만** 남깁니다.
 */
object FichierFilter {

    fun tokens(query: String): List<String> =
        query.split(' ', ',', '\t', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { it.lowercase() }

    fun matches(item: FichierItem, query: String): Boolean = apply(listOf(item), query).isNotEmpty()

    /** 글 하나에서 검색에 쓰는 글자 전부(글 제목 + 묶음 제목 + 라벨 + 언어). */
    fun haystack(item: FichierItem): String = buildString {
        append(item.title)
        append('\n')
        append(item.languages)
        item.links.forEach { link ->
            append('\n').append(link.group)
            append('\n').append(link.label)
            append('\n').append(link.languages)
        }
    }.lowercase()

    /** 필터를 적용한 항목 목록. 묶음 단위로 일부만 맞으면 그 묶음만 남깁니다. */
    fun apply(items: List<FichierItem>, query: String): List<FichierItem> {
        val words = tokens(query)
        if (words.isEmpty()) return items
        return items.mapNotNull { item ->
            val itemText = (item.title + "\n" + item.languages).lowercase()
            val wholeItemMatches = words.all { itemText.contains(it) }
            if (wholeItemMatches) return@mapNotNull item
            val kept = item.groups().filter { group -> words.all { groupText(group).contains(it) } }
            if (kept.isEmpty()) null else item.copy(links = kept.flatMap { it.links })
        }
    }

    private fun groupText(group: FichierGroup): String = buildString {
        append(group.title)
        append('\n')
        append(group.languages)
        group.links.forEach { link ->
            append('\n').append(link.label)
            append('\n').append(link.languages)
        }
    }.lowercase()
}
