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
import com.jinisoft.jiniscraper.fichier.FichierCenter
import com.jinisoft.jiniscraper.fichier.FichierPhase
import com.jinisoft.jiniscraper.fichier.FichierState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * 추출이 도는 동안 앱을 나가거나 화면이 꺼져도 멈추지 않도록 포그라운드 서비스(dataSync)로
 * 프로세스를 붙잡아 두고, 상태바에 진행 상황(확인 항목 수·찾은 1fichier 주소 수)을 실시간으로 보여 줍니다.
 */
class FichierForegroundService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wakeLock: PowerManager.WakeLock? = null
    private var watching: Job? = null
    private var finished = false

    override fun onCreate() {
        super.onCreate()
        FichierNotifications.createChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            FichierCenter.stop()
            if (!FichierCenter.state.value.isActive) stopSelf()
            return START_NOT_STICKY
        }

        val state = FichierCenter.state.value
        if (isTerminal(state.phase)) {
            finishWith(state)
            return START_NOT_STICKY
        }

        goForeground(state)
        acquireWakeLock()
        watch()
        return START_NOT_STICKY
    }

    private fun goForeground(state: FichierState) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    FichierNotifications.PROGRESS_ID,
                    FichierNotifications.progress(this, state),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                startForeground(FichierNotifications.PROGRESS_ID, FichierNotifications.progress(this, state))
            }
        }
    }

    private fun watch() {
        if (watching?.isActive == true) return
        watching = scope.launch {
            FichierCenter.state.collectLatest { state ->
                if (isTerminal(state.phase)) {
                    finishWith(state)
                } else {
                    FichierNotifications.notifyProgress(this@FichierForegroundService, state)
                }
            }
        }
    }

    private fun finishWith(state: FichierState) {
        if (finished) return
        finished = true
        releaseWakeLock()
        watching?.cancel()
        FichierNotifications.cancelProgress(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        FichierNotifications.notifyFinished(this, state)
        stopSelf()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        runCatching {
            val power = getSystemService(PowerManager::class.java)
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "jini:fichier").apply {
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
        const val ACTION_START = "com.jinisoft.jiniscraper.action.START_FICHIER"
        const val ACTION_STOP = "com.jinisoft.jiniscraper.action.STOP_FICHIER"
        private const val WAKELOCK_TIMEOUT_MS = 60 * 60 * 1000L

        fun isTerminal(phase: FichierPhase): Boolean =
            phase == FichierPhase.DONE || phase == FichierPhase.STOPPED || phase == FichierPhase.FAILED

        /** 추출 시작 직후 호출해 서비스를 포그라운드로 올립니다. */
        fun start(context: Context) {
            val intent = Intent(context, FichierForegroundService::class.java)
                .setAction(ACTION_START)
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }
    }
}
