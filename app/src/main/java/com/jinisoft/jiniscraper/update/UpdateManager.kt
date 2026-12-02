package com.jinisoft.jiniscraper.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.jinisoft.jiniscraper.BuildConfig
import com.jinisoft.jiniscraper.net.OkHttpStaticSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/** 설치 시도 결과. */
sealed interface InstallOutcome {
    data object Launched : InstallOutcome

    /** '알 수 없는 앱 설치' 허용이 필요합니다. */
    data object NeedsPermission : InstallOutcome

    data class Failed(val message: String) : InstallOutcome
}

/**
 * 앱 안에서 최신 버전을 확인하고, 새 APK 를 받아 설치 화면으로 넘깁니다.
 */
class UpdateManager(private val context: Context) {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS)
        .build()

    suspend fun check(currentVersion: String): UpdateStatus = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(BuildConfig.UPDATE_CHECK_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "jini-scraper-android/${BuildConfig.VERSION_NAME}")
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext UpdateStatus.Unknown(
                        "최신 버전을 확인하지 못했습니다 (HTTP ${response.code})",
                    )
                }
                UpdateChecker.parse(body, currentVersion)
            }
        } catch (e: Exception) {
            UpdateStatus.Unknown("인터넷에 연결하지 못했습니다: " + (e.message ?: "알 수 없는 오류"))
        }
    }

    suspend fun download(
        release: AppRelease,
        onProgress: (downloaded: Long, total: Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val url = release.apkUrl ?: throw IllegalStateException("릴리스에 APK 파일이 없습니다")
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, "jini-scraper-${release.versionName}.apk")
        val temp = File(dir, "jini-scraper-${release.versionName}.apk.part")
        temp.delete()
        target.delete()

        val request = Request.Builder().url(url)
            .header("User-Agent", "jini-scraper-android/${BuildConfig.VERSION_NAME}")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("다운로드 실패 (HTTP ${response.code})")
            val body = response.body ?: throw IllegalStateException("응답 본문이 비어 있습니다")
            val total = if (body.contentLength() > 0) body.contentLength() else release.apkSize
            body.byteStream().use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var read: Int
                    var sum = 0L
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                        sum += read
                        onProgress(sum, total)
                    }
                }
            }
        }
        temp.renameTo(target)
        if (!target.exists()) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
        target
    }

    fun install(file: File): InstallOutcome {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            return InstallOutcome.NeedsPermission
        }
        return try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(intent)
            InstallOutcome.Launched
        } catch (e: Exception) {
            InstallOutcome.Failed(e.message ?: "설치 화면을 열지 못했습니다")
        }
    }

    fun openInstallPermissionSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun openReleasePage(url: String) {
        val target = url.ifBlank { BuildConfig.RELEASE_PAGE_URL }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(target))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    companion object {
        fun downloadUrlFor(release: AppRelease): String? = release.apkUrl

        fun defaultClientUserAgent(): String = OkHttpStaticSource.USER_AGENT
    }
}
