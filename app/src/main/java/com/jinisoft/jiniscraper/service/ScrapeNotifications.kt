package com.jinisoft.jiniscraper.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.jinisoft.jiniscraper.MainActivity
import com.jinisoft.jiniscraper.R
import com.jinisoft.jiniscraper.scraper.ScrapePhase
import com.jinisoft.jiniscraper.scraper.ScrapeState

/** 스크랩 진행·완료·사람 확인 알림. */
object ScrapeNotifications {

    const val PROGRESS_ID = 4101
    const val RESULT_ID = 4102
    const val MANUAL_ID = 4103

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                ScrapeNotificationText.CHANNEL_PROGRESS,
                "스크랩 진행 상황",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "스크랩이 도는 동안 진행 단계와 수집 개수를 보여 줍니다."
                setShowBadge(false)
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                ScrapeNotificationText.CHANNEL_RESULT,
                "스크랩 결과",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "스크랩이 끝났을 때 결과 요약을 알려 줍니다."
            },
        )
    }

    fun progress(context: Context, state: ScrapeState): Notification {
        val builder = NotificationCompat.Builder(context, ScrapeNotificationText.CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_scraper)
            .setContentTitle(ScrapeNotificationText.title(state))
            .setContentText(ScrapeNotificationText.text(state))
            .setStyle(NotificationCompat.BigTextStyle().bigText(ScrapeNotificationText.text(state)))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openApp(context))

        if (state.phase == ScrapePhase.RUNNING) {
            builder.setProgress(0, 0, true)
        }

        if (state.phase == ScrapePhase.NEEDS_MANUAL) {
            builder.addAction(0, "확인하기", openApp(context))
        }

        if (ScrapeNotificationText.showsStopAction(state.phase)) {
            builder.addAction(0, "중지", serviceIntent(context, ScraperForegroundService.ACTION_STOP, 11))
            if (state.phase == ScrapePhase.NEEDS_MANUAL) {
                builder.addAction(
                    0,
                    "건너뛰기",
                    serviceIntent(context, ScraperForegroundService.ACTION_SKIP, 13),
                )
            }
        }
        return builder.build()
    }

    /** 사람 확인이 필요할 때 따로 띄우는 알림(눌러서 바로 WebView 확인 화면으로). */
    fun manual(context: Context, state: ScrapeState): Notification {
        return NotificationCompat.Builder(context, ScrapeNotificationText.CHANNEL_RESULT)
            .setSmallIcon(R.drawable.ic_stat_scraper)
            .setContentTitle("지니스크랩 · 사람 확인 필요")
            .setContentText(ScrapeNotificationText.text(state))
            .setStyle(NotificationCompat.BigTextStyle().bigText(ScrapeNotificationText.text(state)))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .addAction(0, "확인하러 가기", openApp(context))
            .addAction(0, "건너뛰기", serviceIntent(context, ScraperForegroundService.ACTION_SKIP, 14))
            .build()
    }

    fun finished(context: Context, state: ScrapeState): Notification {
        return NotificationCompat.Builder(context, ScrapeNotificationText.CHANNEL_RESULT)
            .setSmallIcon(R.drawable.ic_stat_scraper)
            .setContentTitle("지니스크랩 완료")
            .setContentText(ScrapeNotificationText.text(state))
            .setStyle(NotificationCompat.BigTextStyle().bigText(ScrapeNotificationText.text(state)))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .build()
    }

    @SuppressLint("MissingPermission")
    fun notifyProgress(context: Context, state: ScrapeState) {
        if (!canNotify(context)) return
        runCatching {
            NotificationManagerCompat.from(context).notify(PROGRESS_ID, progress(context, state))
        }
    }

    @SuppressLint("MissingPermission")
    fun notifyManual(context: Context, state: ScrapeState) {
        if (!canNotify(context)) return
        runCatching {
            NotificationManagerCompat.from(context).notify(MANUAL_ID, manual(context, state))
        }
    }

    @SuppressLint("MissingPermission")
    fun notifyFinished(context: Context, state: ScrapeState) {
        if (!canNotify(context)) return
        runCatching {
            NotificationManagerCompat.from(context).notify(RESULT_ID, finished(context, state))
        }
    }

    fun cancelProgress(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(PROGRESS_ID) }
    }

    fun cancelManual(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(MANUAL_ID) }
    }

    /** Android 13 부터는 알림 권한이 있어야 상태바에 보입니다(없어도 스크랩은 그대로 돕니다). */
    private fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun openApp(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_OPEN_RESULTS, true)
        return PendingIntent.getActivity(
            context,
            12,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun serviceIntent(context: Context, action: String, requestCode: Int): PendingIntent =
        PendingIntent.getService(
            context,
            requestCode,
            Intent(context, ScraperForegroundService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}
