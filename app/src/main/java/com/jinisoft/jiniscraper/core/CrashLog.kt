package com.jinisoft.jiniscraper.core

import java.io.PrintWriter
import java.io.StringWriter
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 지니 앱 공통 규칙 — 예기치 않은 오류가 나면 사용자 조작 없이 바로 남기는 오류 기록.
 *
 * 파일 이름은 `지니오류기록_yyyyMMdd-HHmmss.txt` 이고, 내용에는 발생 시각·앱 버전·기기·스레드와
 * 오류의 스택(원인 포함)이 들어갑니다. 개인 정보나 검색어는 담지 않습니다.
 */
object CrashLog {

    const val PREFIX = "지니오류기록_"

    private val FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
    private val READABLE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    /** `지니오류기록_20261204-082011.txt` */
    fun fileName(time: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val stamp = FILE_TIME.format(Instant.ofEpochMilli(time).atZone(zone))
        return "$PREFIX$stamp.txt"
    }

    /** 기록 본문. [error] 의 원인(cause) 사슬까지 모두 적습니다. */
    fun report(
        time: Long,
        appLabel: String,
        versionName: String,
        versionCode: Int,
        device: String,
        androidVersion: String,
        threadName: String,
        error: Throwable,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val zoned = Instant.ofEpochMilli(time).atZone(zone)
        val stack = StringWriter().also { writer ->
            PrintWriter(writer).use { error.printStackTrace(it) }
        }.toString()

        return buildString {
            appendLine("$appLabel 오류 기록")
            appendLine("발생 시각: ${READABLE_TIME.format(zoned)} (${zoned.offset})")
            appendLine("앱 버전: $versionName ($versionCode)")
            appendLine("기기: $device")
            appendLine("안드로이드: $androidVersion")
            appendLine("스레드: $threadName")
            appendLine("오류: ${error.javaClass.name}: ${error.message ?: "(메시지 없음)"}")
            appendLine()
            appendLine("----- 스택 -----")
            append(stack.trimEnd())
            appendLine()
        }
    }
}
