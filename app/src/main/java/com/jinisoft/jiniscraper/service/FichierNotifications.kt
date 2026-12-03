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
import com.jinisoft.jiniscraper.fichier.FichierPhase
import com.jinisoft.jiniscraper.fichier.FichierState

/** 1fichier 주소 추출 진행·완료 알림. */
object FichierNotifications {

    const val PROGRESS_ID = 4201
    const val RESULT_ID = 4202

    private const val CHANNEL_PROGRESS = "fichier_progress"
    private const val CHANNEL_RESULT = "fichier_result"

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_PROGRESS,
                "1fichier 주소 추출 진행",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "추출이 도는 동안 확인한 항목과 찾은 주소 개수를 보여 줍니다."
                setShowBadge(false)
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_RESULT,
                "1fichier 주소 추출 결과",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "추출이 끝났을 때 결과 요약을 알려 줍니다."
            },
        )
    }

    fun progress(context: Context, state: FichierState): Notification {
        val builder = NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_scraper)
            .setContentTitle("지니스크랩 · 1fichier 추출 중")
            .setContentText(state.progress.text())
            .setStyle(NotificationCompat.BigTextStyle().bigText(state.progress.text()))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openApp(context))

        val total = state.progress.itemsTotal
        if (total > 0) {
            builder.setProgress(total, state.progress.itemsDone.coerceIn(0, total), false)
        } else {
            builder.setProgress(0, 0, true)
        }
        builder.addAction(0, "중지", serviceIntent(context, FichierForegroundService.ACTION_STOP))
        return builder.build()
    }

    fun finished(context: Context, state: FichierState): Notification {
        val body = state.summary()
        return NotificationCompat.Builder(context, CHANNEL_RESULT)
            .setSmallIcon(R.drawable.ic_stat_scraper)
            .setContentTitle(
                if (state.phase == FichierPhase.FAILED) "지니스크랩 · 추출 실패" else "지니스크랩 완료",
            )
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .build()
    }

    @SuppressLint("MissingPermission")
    fun notifyProgress(context: Context, state: FichierState) {
        if (!canNotify(context)) return
        runCatching {
            NotificationManagerCompat.from(context).notify(PROGRESS_ID, progress(context, state))
        }
    }

    @SuppressLint("MissingPermission")
    fun notifyFinished(context: Context, state: FichierState) {
        if (!canNotify(context)) return
        runCatching {
            NotificationManagerCompat.from(context).notify(RESULT_ID, finished(context, state))
        }
    }

    fun cancelProgress(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(PROGRESS_ID) }
    }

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
            22,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun serviceIntent(context: Context, action: String): PendingIntent =
        PendingIntent.getService(
            context,
            23,
            Intent(context, FichierForegroundService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}
