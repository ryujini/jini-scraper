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

    fun scrapeOptions(): ScrapeOptions = ScrapeOptions(
        followSearchLinks = followLinks(),
        maxSearchLinks = maxSearchLinks(),
    )

    companion object {
        private const val PREFS = "jini_scraper_settings"
        private const val KEY_MAX_LINKS = "max_search_links"
        private const val KEY_FOLLOW_LINKS = "follow_search_links"
    }
}
