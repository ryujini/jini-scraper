package com.jinisoft.jiniscraper.data

import android.content.Context
import com.jinisoft.jiniscraper.core.ScrapeOptions

/** 설정 값의 허용 범위(순수 로직 — 단위 테스트로 검증). */
object ScrapeSettingsSpec {
    val MAX_LINK_OPTIONS: List<Int> = listOf(10, 20, 30, 50)
    const val DEFAULT_MAX_LINKS = 20

    fun normalizeMaxLinks(value: Int): Int =
        if (value in MAX_LINK_OPTIONS) value else DEFAULT_MAX_LINKS
}

/** 화면 테마. 기본(라이트)과 다크 두 가지입니다. */
enum class ThemeMode {
    LIGHT,
    DARK,
    ;

    companion object {
        fun from(raw: String?): ThemeMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DARK
    }
}

/** 기기에 저장하는 스크랩 설정. */
class SettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun maxSearchLinks(): Int =
        ScrapeSettingsSpec.normalizeMaxLinks(prefs.getInt(KEY_MAX_LINKS, ScrapeSettingsSpec.DEFAULT_MAX_LINKS))

    fun setMaxSearchLinks(value: Int) {
        prefs.edit().putInt(KEY_MAX_LINKS, ScrapeSettingsSpec.normalizeMaxLinks(value)).apply()
    }

    fun followLinks(): Boolean = prefs.getBoolean(KEY_FOLLOW_LINKS, true)

    fun setFollowLinks(value: Boolean) {
        prefs.edit().putBoolean(KEY_FOLLOW_LINKS, value).apply()
    }

    /** 외부 인터넷 연결 허용(기본값 켜짐). */
    fun externalNetworkAllowed(): Boolean = prefs.getBoolean(KEY_EXTERNAL_NETWORK, true)

    fun setExternalNetworkAllowed(value: Boolean) {
        prefs.edit().putBoolean(KEY_EXTERNAL_NETWORK, value).apply()
    }

    /** 화면 테마(기본값 다크 — 지금까지의 화면 그대로). */
    fun themeMode(): ThemeMode = ThemeMode.from(prefs.getString(KEY_THEME, null))

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME, mode.name).apply()
    }

    /** 마지막 조회 조건(주소·검색어·건수·결과 필터) — 앱을 다시 열어도 그대로 채워 둡니다. */
    fun lastQuery(): QueryMemory = QueryMemory(
        address = prefs.getString(KEY_ADDRESS, null).orEmpty(),
        keyword = prefs.getString(KEY_KEYWORD, null).orEmpty(),
        count = prefs.getString(KEY_COUNT, null).orEmpty(),
        filter = prefs.getString(KEY_FILTER, null).orEmpty(),
    )

    fun setLastQuery(query: QueryMemory) {
        prefs.edit()
            .putString(KEY_ADDRESS, query.address)
            .putString(KEY_KEYWORD, query.keyword)
            .putString(KEY_COUNT, query.count)
            .putString(KEY_FILTER, query.filter)
            .apply()
    }

    fun scrapeOptions(): ScrapeOptions = ScrapeOptions(
        followSearchLinks = followLinks(),
        maxSearchLinks = maxSearchLinks(),
    )

    companion object {
        private const val PREFS = "jini_scraper_settings"
        private const val KEY_MAX_LINKS = "max_search_links"
        private const val KEY_FOLLOW_LINKS = "follow_search_links"
        private const val KEY_EXTERNAL_NETWORK = "external_network_allowed"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_ADDRESS = "last_address"
        private const val KEY_KEYWORD = "last_keyword"
        private const val KEY_COUNT = "last_count"
        private const val KEY_FILTER = "last_filter"
    }
}

/** 마지막으로 쓰던 조회 조건. */
data class QueryMemory(
    val address: String = "",
    val keyword: String = "",
    val count: String = "",
    val filter: String = "",
)
