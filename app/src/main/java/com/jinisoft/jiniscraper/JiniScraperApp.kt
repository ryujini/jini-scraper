package com.jinisoft.jiniscraper

import android.app.Application
import android.webkit.CookieManager
import com.jinisoft.jiniscraper.data.ExternalNetwork
import com.jinisoft.jiniscraper.data.PageDatabase
import com.jinisoft.jiniscraper.data.ResultStore
import com.jinisoft.jiniscraper.data.SettingsStore
import com.jinisoft.jiniscraper.net.OkHttpStaticSource
import com.jinisoft.jiniscraper.scraper.ScrapeCenter
import com.jinisoft.jiniscraper.service.ScrapeNotifications
import com.jinisoft.jiniscraper.service.ScraperForegroundService
import com.jinisoft.jiniscraper.web.WebViewDynamicSource

/**
 * 앱이 살아 있는 동안 하나뿐인 것들을 준비합니다.
 *
 * 스크랩 실행기([ScrapeCenter])를 여기서 설치하기 때문에, 화면이 사라진 뒤에도
 * 포그라운드 서비스와 함께 스크랩 작업이 이어집니다.
 */
class JiniScraperApp : Application() {

    lateinit var dynamicSource: WebViewDynamicSource
        private set

    override fun onCreate() {
        super.onCreate()
        ExternalNetwork.install(this)
        dynamicSource = WebViewDynamicSource(this)
        ScrapeNotifications.createChannels(this)
        CookieManager.getInstance().setAcceptCookie(true)

        // 마지막 검색 결과는 기기 안 파일에만 저장하고, 앱을 다시 열면 그대로 보여 줍니다.
        val resultStore = ResultStore(this)
        ScrapeCenter.install(
            static = OkHttpStaticSource(
                cookieProvider = { url -> runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull() },
            ),
            dynamic = dynamicSource,
            scrapeOptions = SettingsStore(this).scrapeOptions(),
            onRunStarted = { ScraperForegroundService.start(this) },
            onResultSaved = { result -> resultStore.save(result) },
            onResultCleared = { resultStore.clear() },
            // 페이지 단위 수집 기록(URL 별 중복 병합)은 SQLite 에 따로 쌓습니다.
            pages = PageDatabase(this),
        )
        ScrapeCenter.restoreSaved(resultStore.load())
    }
}
