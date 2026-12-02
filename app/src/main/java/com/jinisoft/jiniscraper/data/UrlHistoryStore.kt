package com.jinisoft.jiniscraper.data

import android.content.Context
import org.json.JSONArray

/** 직접 URL 로 조회한 주소 목록의 규칙(순수 로직 — 단위 테스트로 검증). */
object UrlHistorySpec {

    const val MAX = 30

    /** 새 주소를 맨 앞에 두고, 같은 주소는 한 번만 남깁니다. */
    fun add(existing: List<String>, url: String): List<String> {
        val clean = url.trim()
        if (!isUsable(clean)) return existing
        return (listOf(clean) + existing.filterNot { it.equals(clean, ignoreCase = true) })
            .take(MAX)
    }

    fun remove(existing: List<String>, url: String): List<String> =
        existing.filterNot { it.equals(url.trim(), ignoreCase = true) }

    fun isUsable(url: String): Boolean =
        url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)
}

/**
 * 직접 입력해 조회한 주소를 기기에 기억해 두는 곳(주소 콤보).
 * 서버로 보내지 않고 앱 안 설정에만 둡니다.
 */
class UrlHistoryStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun list(): List<String> {
        val raw = prefs.getString(KEY_URLS, null) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = ArrayList<String>()
        for (i in 0 until array.length()) {
            val value = array.optString(i).trim()
            if (value.isNotEmpty()) out += value
        }
        return out
    }

    fun add(url: String): List<String> {
        val next = UrlHistorySpec.add(list(), url)
        save(next)
        return next
    }

    fun remove(url: String): List<String> {
        val next = UrlHistorySpec.remove(list(), url)
        save(next)
        return next
    }

    fun clear(): List<String> {
        prefs.edit().remove(KEY_URLS).apply()
        return emptyList()
    }

    private fun save(urls: List<String>) {
        prefs.edit().putString(KEY_URLS, JSONArray(urls).toString()).apply()
    }

    companion object {
        private const val PREFS = "jini_scraper_history"
        private const val KEY_URLS = "url_history"
    }
}
