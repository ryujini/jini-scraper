package com.jinisoft.jiniscraper.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.jinisoft.jiniscraper.BuildConfig
import com.jinisoft.jiniscraper.data.ExternalNetwork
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
 *
 * DownloadManager 를 쓰지 않고 앱 전용 폴더(cacheDir/updates)에 받은 뒤
 * FileProvider 로 설치 화면을 엽니다.
 */
class UpdateManager(private val context: Context) {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS)
        .build()

    suspend fun check(currentVersion: String): UpdateStatus = withContext(Dispatchers.IO) {
        if (!ExternalNetwork.isAllowed()) {
            return@withContext UpdateStatus.Unknown(ExternalNetwork.BLOCKED_MESSAGE)
        }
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
        if (!ExternalNetwork.isAllowed()) throw IllegalStateException(ExternalNetwork.BLOCKED_MESSAGE)
        val url = release.apkUrl ?: throw IllegalStateException("릴리스에 APK 파일이 없습니다")
        val dir = updatesDir(context)
        val target = File(dir, apkName(release.versionName))
        val temp = File(dir, apkName(release.versionName) + ".part")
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
        if (temp.length() <= 0L) {
            temp.delete()
            throw IllegalStateException("빈 파일을 받았습니다")
        }
        if (!looksLikeApk(temp)) {
            temp.delete()
            throw IllegalStateException("받은 파일이 앱 설치 파일이 아닙니다")
        }
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
        target
    }

    /** APK(zip)는 `PK` 로 시작합니다. 오류 페이지(HTML)를 받은 경우를 걸러 냅니다. */
    private fun looksLikeApk(file: File): Boolean = try {
        file.inputStream().use { input ->
            val head = ByteArray(2)
            input.read(head) == 2 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()
        }
    } catch (e: Exception) {
        false
    }

    fun install(file: File): InstallOutcome {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            return InstallOutcome.NeedsPermission
        }
        return try {
            context.startActivity(installIntent(file))
            InstallOutcome.Launched
        } catch (e: Exception) {
            InstallOutcome.Failed(e.message ?: "설치 화면을 열지 못했습니다")
        }
    }

    /** 받아 둔 APK 의 설치 화면을 여는 인텐트(알림에서 바로 쓰기). */
    fun installIntent(file: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    fun canInstall(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun openReleasePage(url: String) {
        if (!ExternalNetwork.isAllowed()) return
        val target = url.ifBlank { BuildConfig.RELEASE_PAGE_URL }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(target))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    companion object {
        private const val PREFS = "jini_scraper_update"
        private const val KEY_DEFERRED = "deferred_version"
        private const val KEY_READY = "ready_version"
        private const val DIR = "updates"

        fun downloadUrlFor(release: AppRelease): String? = release.apkUrl

        fun defaultClientUserAgent(): String = OkHttpStaticSource.USER_AGENT

        fun apkName(version: String): String = "jini-scraper-v$version.apk"

        fun updatesDir(context: Context): File = File(context.cacheDir, DIR).apply { mkdirs() }

        fun apkFile(context: Context, version: String): File =
            File(updatesDir(context), apkName(version))

        fun downloadedFile(context: Context, version: String): File? {
            val file = apkFile(context, version)
            return if (file.isFile && file.length() > 0L) file else null
        }

        /** 다 받은 버전을 기억하고, 예전 APK 는 지워 저장 공간을 아낍니다. */
        fun rememberReady(context: Context, version: String) {
            prefs(context).edit().putString(KEY_READY, version).commit()
            runCatching {
                updatesDir(context).listFiles()?.forEach { file ->
                    if (file.name != apkName(version) && file.name.endsWith(".apk")) file.delete()
                }
            }
        }

        /** 지금 바로 설치할 수 있는 새 버전(기록과 파일이 모두 있을 때만). */
        fun readyVersion(context: Context): String? {
            val version = prefs(context).getString(KEY_READY, "").orEmpty()
            if (version.isBlank()) return null
            return if (downloadedFile(context, version) != null) version else null
        }

        fun forgetReady(context: Context) {
            prefs(context).edit().remove(KEY_READY).commit()
        }

        /** '나중에'를 누른 버전은 그 버전을 다시 묻지 않습니다. */
        fun defer(context: Context, version: String) {
            prefs(context).edit().putString(KEY_DEFERRED, version).commit()
        }

        fun isDeferred(context: Context, version: String): Boolean =
            prefs(context).getString(KEY_DEFERRED, "").orEmpty() == version

        private fun prefs(context: Context) =
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }
}
