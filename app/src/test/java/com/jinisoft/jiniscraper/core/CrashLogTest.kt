package com.jinisoft.jiniscraper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/** 예기치 않은 오류를 `지니오류기록_…txt` 로 남기는 규칙. */
class CrashLogTest {

    private val seoul = ZoneId.of("Asia/Seoul")

    /** 2026-12-04 08:20:11 (Asia/Seoul) */
    private val time = 1796340011000L

    @Test
    fun `파일 이름은 지니오류기록_yyyyMMdd-HHmmss_txt`() {
        assertEquals("지니오류기록_20261204-082011.txt", CrashLog.fileName(time, seoul))
        assertTrue(CrashLog.fileName(time, seoul).startsWith("지니오류기록_"))
        assertTrue(CrashLog.fileName(time, seoul).endsWith(".txt"))
    }

    @Test
    fun `기록에 시각 버전 기기 스레드 스택과 원인이 들어간다`() {
        val error = IllegalStateException("목록을 읽지 못했습니다", RuntimeException("원인 오류"))
        val report = CrashLog.report(
            time = time,
            appLabel = "지니스크랩",
            versionName = "1.3.1",
            versionCode = 7,
            device = "Google Pixel 8",
            androidVersion = "Android 14 (SDK 34)",
            threadName = "main",
            error = error,
            zone = seoul,
        )

        assertTrue(report.contains("지니스크랩 오류 기록"))
        assertTrue(report.contains("2026-12-04 08:20:11"))
        assertTrue(report.contains("1.3.1 (7)"))
        assertTrue(report.contains("Google Pixel 8"))
        assertTrue(report.contains("Android 14 (SDK 34)"))
        assertTrue(report.contains("스레드: main"))
        assertTrue(report.contains("java.lang.IllegalStateException: 목록을 읽지 못했습니다"))
        assertTrue(report.contains("Caused by: java.lang.RuntimeException: 원인 오류"))
        assertTrue(report.contains("CrashLogTest"))
    }

    @Test
    fun `메시지가 없는 오류도 기록한다`() {
        val report = CrashLog.report(
            time = time,
            appLabel = "지니스크랩",
            versionName = "1.3.1",
            versionCode = 7,
            device = "기기",
            androidVersion = "Android 14",
            threadName = "DefaultDispatcher-worker-1",
            error = NullPointerException(),
            zone = seoul,
        )
        assertTrue(report.contains("NullPointerException"))
        assertTrue(report.contains("(메시지 없음)"))
        assertFalse(report.contains("android.permission"))
    }
}
