package com.jinisoft.jiniscraper.update

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.jinisoft.jiniscraper.BuildConfig
import com.jinisoft.jiniscraper.MainActivity
import com.jinisoft.jiniscraper.R
import com.jinisoft.jiniscraper.data.ExternalNetwork
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 앱이 시작될 때 새 버전을 조용히 확인하고 APK 를 미리 받아 두는 포그라운드 서비스(dataSync).
 *
 * - 설정의 '외부 인터넷 연결 허용'이 꺼져 있으면 아무것도 하지 않습니다.
 * - 새 버전이 있으면 `cacheDir/updates/jini-scraper-vX.Y.Z.apk` 로 받아 두고,
 *   다 받으면 누르면 바로 설치 화면이 열리는 알림을 띄웁니다.
 * - 앱 화면에는 [UpdateBus] 로 "새 버전이 준비됐어요" 창을 띄웁니다.
 * - DownloadManager 를 쓰지 않습니다(최신 안드로이드에서 눌러도 반응이 없어서).
 */
class UpdateService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastPercent: Int = -1
    private var lastShownAt: Long = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val force = intent?.getBooleanExtra(EXTRA_FORCE, false) ?: false

        if (!ExternalNetwork.isAllowed()) {
            // 외부 인터넷이 꺼져 있으면 확인도 다운로드도 하지 않습니다.
            UpdateBus.idle()
            stopSelf(startId)
            return START_NOT_STICKY
        }

        UpdateBus.start()
        startForegroundCompat(buildProgressNotification("새 버전 확인 중…", null))
        scope.launch {
            try {
                work(force)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                UpdateBus.fail("새 버전을 준비하지 못했습니다: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                withContext(Dispatchers.Main) {
                    if (UpdateBus.state.value.downloading) UpdateBus.idle()
                    ServiceCompat.stopForeground(this@UpdateService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf(startId)
                }
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun work(force: Boolean) {
        val context = applicationContext
        val local = BuildConfig.VERSION_NAME

        // 지난번에 미리 받아 둔 새 버전이 있으면 다시 받지 않고 바로 알려 줍니다.
        val already = UpdateManager.readyVersion(context)
        if (already != null) {
            if (Version.isNewer(already, local)) {
                notifyReady(already)
                UpdateBus.ready(already, "")
                return
            }
            // 이미 설치한 버전이면 받아 둔 파일 기록을 정리합니다.
            UpdateManager.forgetReady(context)
        }

        val status = UpdateManager(context).check(local)
        val newer = status as? UpdateStatus.Newer
        if (newer == null) {
            if (status is UpdateStatus.Unknown) UpdateBus.fail(status.message) else UpdateBus.idle()
            return
        }
        val release = newer.release
        if (!force && UpdateManager.isDeferred(context, release.versionName)) {
            UpdateBus.idle()
            return
        }
        if (release.apkUrl.isNullOrBlank()) {
            UpdateBus.fail("새 버전 릴리스에 APK 파일이 없습니다.")
            return
        }

        val label = "새 버전 v${release.versionName} 내려받는 중"
        publish(label, 0f)
        val file = UpdateManager(context).download(release) { done, total ->
            val percent = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null
            publish(label, percent)
        }
        if (file.length() <= 0L) throw IllegalStateException("빈 파일을 받았습니다")
        UpdateManager.rememberReady(context, release.versionName)
        notifyReady(release.versionName)
        UpdateBus.ready(release.versionName, release.notes.take(500))
    }

    private fun publish(label: String, percent: Float?) {
        UpdateBus.progress(percent, if (percent != null) "$label ${(percent * 100).toInt()}%" else label)
        val shown = percent?.let { (it * 100).toInt() } ?: -1
        val now = System.currentTimeMillis()
        if (shown == lastPercent && now - lastShownAt < 1_000L) return
        lastPercent = shown
        lastShownAt = now
        notify(NOTIFY_PROGRESS_ID, buildProgressNotification(UpdateBus.state.value.label, percent))
    }

    private fun startForegroundCompat(notification: Notification) {
        ServiceCompat.startForeground(
            this,
            NOTIFY_PROGRESS_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            },
        )
    }

    /** 다 받았을 때: 누르면 바로 설치 화면이 열리는 알림. */
    private fun notifyReady(version: String) {
        val file = UpdateManager.downloadedFile(this, version) ?: return
        val installer = UpdateManager(this)
        val install = PendingIntent.getActivity(
            this,
            READY_REQUEST_CODE,
            installer.installIntent(file),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val text = "새 버전 v$version 을(를) 미리 받아 두었습니다. 눌러서 바로 설치하세요."
        val notification = NotificationCompat.Builder(this, CHANNEL_READY)
            .setSmallIcon(R.drawable.ic_stat_scraper)
            .setContentTitle("지니스크랩 v$version 준비됨")
            .setContentText("눌러서 바로 설치하세요.")
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(install)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        notify(NOTIFY_READY_ID, notification)
    }

    private fun buildProgressNotification(label: String, percent: Float?): Notification {
        val open = PendingIntent.getActivity(
            this,
            OPEN_REQUEST_CODE,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_scraper)
            .setContentTitle("지니스크랩 · 새 버전")
            .setContentText(label)
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
        if (percent == null) {
            builder.setProgress(0, 0, true)
        } else {
            builder.setProgress(100, (percent * 100).toInt().coerceIn(0, 100), false)
        }
        return builder.build()
    }

    @SuppressLint("MissingPermission") // areNotificationsEnabled() 확인 후 권한이 있으면 거부될 수 없음
    private fun notify(id: Int, notification: Notification) {
        val manager = NotificationManagerCompat.from(this)
        if (!manager.areNotificationsEnabled()) return
        runCatching { manager.notify(id, notification) }
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_PROGRESS) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_PROGRESS,
                    "새 버전 내려받기",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "새 버전을 미리 받는 동안 진행률을 조용히 보여 줍니다."
                    setShowBadge(false)
                },
            )
        }
        if (manager.getNotificationChannel(CHANNEL_READY) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_READY,
                    "새 버전 준비됨",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = "새 버전을 다 받으면 눌러서 바로 설치할 수 있게 알려 줍니다."
                },
            )
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_FORCE = "force"
        private const val CHANNEL_PROGRESS = "app_update_download"
        private const val CHANNEL_READY = "app_update_ready"
        private const val NOTIFY_PROGRESS_ID = 4301
        private const val NOTIFY_READY_ID = 4302
        private const val OPEN_REQUEST_CODE = 4311
        private const val READY_REQUEST_CODE = 4312

        /**
         * 새 버전을 확인하고 미리 받습니다.
         * [force] 가 true 면 '나중에'를 눌러 둔 버전이라도 다시 받습니다(설정의 직접 확인).
         */
        fun checkAndDownload(context: Context, force: Boolean = false) {
            if (!ExternalNetwork.isAllowed()) return
            if (UpdateBus.isRunning()) return
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, UpdateService::class.java).putExtra(EXTRA_FORCE, force),
                )
            } catch (e: Exception) {
                UpdateBus.fail(
                    "새 버전 확인을 시작하지 못했습니다: ${e.message ?: e.javaClass.simpleName}",
                )
            }
        }
    }
}
