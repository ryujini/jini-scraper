package com.jinisoft.jiniscraper

import android.app.Application
import android.webkit.CookieManager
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
}
