package com.jinisoft.jiniscraper.core

import java.util.Locale

/**
 * 키워드 문법.
 *
 * - 공백으로 나눈 단어는 **모두** 들어 있어야 합니다(교집합 AND).
 * - 쉼표(,)로 나눈 묶음은 **하나라도** 맞으면 됩니다(합집합 OR).
 *
 * 예) `에임드바이오 보호예수` → 두 단어 모두 / `에임드바이오, 현대무벡스` → 둘 중 하나
 */
object KeywordMatcher {

    /** 소문자로 바꾼 단어 목록(비교용). */
    fun tokens(keyword: String): List<String> =
        keyword.trim().lowercase(Locale.ROOT)
            .replace(',', ' ')
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }

    /** 쉼표로 나눈 그룹들. 각 그룹 안의 단어는 모두 만족해야 합니다. */
    fun groups(keyword: String): List<List<String>> =
        keyword.split(',')
            .map { part ->
                part.trim().lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotBlank() }
            }
            .filter { it.isNotEmpty() }

    /** 화면에 보이는 그대로의 그룹(검색 주소를 만들 때 씁니다). */
    fun groupsRaw(keyword: String): List<List<String>> =
        keyword.split(',')
            .map { part -> part.trim().split(Regex("\\s+")).filter { it.isNotBlank() } }
            .filter { it.isNotEmpty() }

    fun matches(title: String, url: String, keyword: String): Boolean {
        val parsed = groups(keyword)
        if (parsed.isEmpty()) return true
        val haystack = (title + " " + url).lowercase(Locale.ROOT)
        return parsed.any { group -> group.all { haystack.contains(it) } }
    }
}
