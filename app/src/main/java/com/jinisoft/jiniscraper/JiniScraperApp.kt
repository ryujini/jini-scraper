package com.jinisoft.jiniscraper

import android.app.Application
import android.webkit.CookieManager
import com.jinisoft.jiniscraper.data.CrashLogWriter
import com.jinisoft.jiniscraper.data.ExternalNetwork
import com.jinisoft.jiniscraper.data.FichierStore
import com.jinisoft.jiniscraper.fichier.FichierAndroidSource
import com.jinisoft.jiniscraper.fichier.FichierCenter
import com.jinisoft.jiniscraper.net.OkHttpStaticSource
import com.jinisoft.jiniscraper.service.FichierForegroundService
import com.jinisoft.jiniscraper.service.FichierNotifications
import com.jinisoft.jiniscraper.web.WebViewDynamicSource

/**
 * 앱이 살아 있는 동안 하나뿐인 것들을 준비합니다.
 *
 * 1fichier 주소 추출 실행기([FichierCenter])를 여기서 설치하기 때문에, 화면이 사라진 뒤에도
 * 포그라운드 서비스와 함께 추출 작업이 이어집니다.
 */
class JiniScraperApp : Application() {

    lateinit var dynamicSource: WebViewDynamicSource
        private set

    override fun onCreate() {
        super.onCreate()
        installCrashLogger()
        ExternalNetwork.install(this)
        dynamicSource = WebViewDynamicSource(this)
        FichierNotifications.createChannels(this)
        CookieManager.getInstance().setAcceptCookie(true)

        // 마지막 추출 결과는 기기 안 파일에만 저장하고, 앱을 다시 열면 그대로 보여 줍니다.
        val store = FichierStore(this)
        FichierCenter.install(
            pageSource = FichierAndroidSource(
                staticSource = OkHttpStaticSource(
                    cookieProvider = { url ->
                        runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()
                    },
                ),
                dynamicSource = dynamicSource,
            ),
            onRunStarted = { FichierForegroundService.start(this) },
            onSaved = { state ->
                if (state.phase == com.jinisoft.jiniscraper.fichier.FichierPhase.IDLE) {
                    store.clear()
                } else {
                    store.save(state)
                }
            },
        )
        FichierCenter.restore(store.load())
    }

    /**
     * 지니 앱 공통 규칙 — 예기치 않은 오류가 나면 사용자 조작 없이 바로
     * `지니오류기록_yyyyMMdd-HHmmss.txt` 를 공개 Downloads 폴더에 남깁니다.
     * 기록을 남긴 뒤에는 원래 처리(안드로이드 기본 크래시 다이얼로그·앱 종료)를 그대로 이어 갑니다.
     */
    private fun installCrashLogger() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { CrashLogWriter.write(this, thread, error) }
            if (previous != null) {
                previous.uncaughtException(thread, error)
            } else {
                android.os.Process.killProcess(android.os.Process.myPid())
                kotlin.system.exitProcess(10)
            }
        }
    }
}
