package com.jinisoft.jiniscraper.update

/** 버전 문자열 비교(1.0.0 / v1.2 / 2.0.0-beta). */
object Version {

    fun clean(value: String): String {
        val trimmed = value.trim()
        val withoutPrefix = if (trimmed.startsWith("v", true)) trimmed.substring(1) else trimmed
        return withoutPrefix.substringBefore('-').substringBefore('+').trim()
    }

    fun parts(value: String): List<Int> {
        val core = clean(value)
        if (core.isEmpty()) return emptyList()
        val numbers = core.split('.')
        if (numbers.none { it.any(Char::isDigit) }) return emptyList()
        return numbers.map { part -> part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
    }

    /** a 가 b 보다 새 버전이면 양수, 같으면 0, 예전이면 음수. */
    fun compare(a: String, b: String): Int {
        val left = parts(a)
        val right = parts(b)
        if (left.isEmpty() || right.isEmpty()) return 0
        val size = maxOf(left.size, right.size)
        for (i in 0 until size) {
            val l = left.getOrElse(i) { 0 }
            val r = right.getOrElse(i) { 0 }
            if (l != r) return if (l > r) 1 else -1
        }
        return 0
    }

    fun isNewer(remote: String, current: String): Boolean =
        parts(remote).isNotEmpty() && compare(remote, current) > 0
}
