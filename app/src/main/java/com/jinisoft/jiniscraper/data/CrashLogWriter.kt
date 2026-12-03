package com.jinisoft.jiniscraper.data

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import com.jinisoft.jiniscraper.BuildConfig
import com.jinisoft.jiniscraper.core.CrashLog
import java.io.File

/**
 * 오류 기록을 공개 Downloads 폴더(`Download/JiniScraper`)에 저장합니다.
 *
 * - 안드로이드 10(API 29) 이상: `MediaStore.Downloads` 로 저장(권한 필요 없음).
 * - 그 아래: 공개 Downloads 폴더에 직접 쓰고, 안 되면 앱 전용 폴더에 남깁니다.
 *
 * 크래시 처리 중에 불리므로 어떤 경우에도 예외를 밖으로 던지지 않습니다.
 */
object CrashLogWriter {

    const val FOLDER = "JiniScraper"

    fun write(context: Context, thread: Thread, error: Throwable): String? = runCatching {
        val now = System.currentTimeMillis()
        val name = CrashLog.fileName(now)
        val body = CrashLog.report(
            time = now,
            appLabel = "지니스크랩",
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            device = "${Build.MANUFACTURER} ${Build.MODEL}",
            androidVersion = "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
            threadName = thread.name,
            error = error,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) writeToMediaStore(context, name, body)
        else writeToLegacyDownloads(context, name, body)
    }.getOrNull()

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun writeToMediaStore(context: Context, name: String, body: String): String? {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER)
        }
        val uri: Uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: return null
        context.contentResolver.openOutputStream(uri)?.use { stream ->
            stream.write(body.toByteArray(Charsets.UTF_8))
        } ?: return null
        return uri.toString()
    }

    @Suppress("DEPRECATION")
    private fun writeToLegacyDownloads(context: Context, name: String, body: String): String? {
        val folder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), FOLDER)
        val target = runCatching {
            folder.mkdirs()
            File(folder, name).also { it.writeText(body) }
        }.getOrNull() ?: return writeToAppFolder(context, name, body)

        MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf("text/plain"), null)
        return target.absolutePath
    }

    private fun writeToAppFolder(context: Context, name: String, body: String): String? {
        val folder = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), FOLDER)
        val target = runCatching {
            folder.mkdirs()
            File(folder, name).also { it.writeText(body) }
        }.getOrNull() ?: return null
        return target.absolutePath
    }
}
