package com.jinisoft.jiniscraper.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.jinisoft.jiniscraper.scraper.ScrapeCenter
import com.jinisoft.jiniscraper.scraper.ScrapePhase
import com.jinisoft.jiniscraper.scraper.ScrapeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * 스크랩이 도는 동안 앱이 백그라운드로 내려가거나 화면이 꺼져도 작업이 멈추지 않도록
 * 포그라운드 서비스(dataSync)로 프로세스를 붙잡아 두고, 상태바에 진행 상황을 실시간으로 보여 줍니다.
 *
 * - 진행 알림은 [ScrapeCenter] 상태가 바뀔 때마다 갱신됩니다(중간 결과 포함).
 * - 사람 확인이 필요하면 별도 알림을 띄우고, 알림에서 바로 확인 화면으로 들어갈 수 있습니다.
 * - 끝나면 진행 알림을 지우고 '지니스크랩 완료' 알림을 새 ID로 남깁니다.
 */
class ScraperForegroundService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wakeLock: PowerManager.WakeLock? = null
    private var watching: Job? = null
    private var finished = false
    private var manualNotified = false

    override fun onCreate() {
        super.onCreate()
        ScrapeNotifications.createChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                ScrapeCenter.stop()
                if (!ScrapeCenter.state.value.isActive) stopSelf()
                return START_NOT_STICKY
            }

            ACTION_SKIP -> {
                ScrapeCenter.skipBlockedPage()
                if (!ScrapeCenter.state.value.isActive) stopSelf()
                return START_NOT_STICKY
            }
        }

        val state = ScrapeCenter.state.value
        if (ScrapeNotificationText.isTerminal(state.phase)) {
            finishWith(state)
            return START_NOT_STICKY
        }

        goForeground(state)
        acquireWakeLock()
        watch()
        return START_NOT_STICKY
    }

    private fun goForeground(state: ScrapeState) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    ScrapeNotifications.PROGRESS_ID,
                    ScrapeNotifications.progress(this, state),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                startForeground(ScrapeNotifications.PROGRESS_ID, ScrapeNotifications.progress(this, state))
            }
        }
    }

    private fun watch() {
        if (watching?.isActive == true) return
        watching = scope.launch {
            ScrapeCenter.state.collectLatest { state ->
                if (ScrapeNotificationText.isTerminal(state.phase)) {
                    finishWith(state)
                } else {
                    ScrapeNotifications.notifyProgress(this@ScraperForegroundService, state)
                    if (state.phase == ScrapePhase.NEEDS_MANUAL && !manualNotified) {
                        manualNotified = true
                        ScrapeNotifications.notifyManual(this@ScraperForegroundService, state)
                    } else if (state.phase != ScrapePhase.NEEDS_MANUAL) {
                        manualNotified = false
                        ScrapeNotifications.cancelManual(this@ScraperForegroundService)
                    }
                }
            }
        }
    }

    private fun finishWith(state: ScrapeState) {
        if (finished) return
        finished = true
        releaseWakeLock()
        watching?.cancel()
        ScrapeNotifications.cancelProgress(this)
        ScrapeNotifications.cancelManual(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        // 진행 알림을 거둔 뒤, 별도 ID 의 완료 알림을 남깁니다.
        ScrapeNotifications.notifyFinished(this, state)
        stopSelf()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        runCatching {
            val power = getSystemService(PowerManager::class.java)
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "jini:scraper").apply {
                setReferenceCounted(false)
                acquire(WAKELOCK_TIMEOUT_MS)
            }
        }
    }

    private fun releaseWakeLock() {
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        wakeLock = null
    }

    override fun onDestroy() {
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.jinisoft.jiniscraper.action.START_SCRAPE"
        const val ACTION_STOP = "com.jinisoft.jiniscraper.action.STOP_SCRAPE"
        const val ACTION_SKIP = "com.jinisoft.jiniscraper.action.SKIP_PAGE"
        private const val WAKELOCK_TIMEOUT_MS = 30 * 60 * 1000L

        /** 스크랩 시작 직후 호출해 서비스를 포그라운드로 올립니다. */
        fun start(context: Context) {
            val intent = Intent(context, ScraperForegroundService::class.java)
                .setAction(ACTION_START)
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }
    }
}
