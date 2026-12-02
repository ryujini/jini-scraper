package com.jinisoft.jiniscraper.update

import org.json.JSONObject

/** GitHub 최신 릴리스에서 뽑은 정보. */
data class AppRelease(
    val versionName: String,
    val title: String,
    val notes: String,
    val pageUrl: String,
    val apkUrl: String?,
    val apkSize: Long,
)

/** 업데이트 확인 결과. */
sealed interface UpdateStatus {
    data class Newer(val current: String, val release: AppRelease) : UpdateStatus
    data class Latest(val current: String) : UpdateStatus
    data class Unknown(val message: String) : UpdateStatus
}

/**
 * GitHub Releases API 응답 해석(순수 함수 — 단위 테스트로 검증).
 */
object UpdateChecker {

    fun parse(json: String, currentVersion: String): UpdateStatus {
        if (json.isBlank()) return UpdateStatus.Unknown("릴리스 정보가 비어 있습니다")
        val root = runCatching { JSONObject(json) }.getOrNull()
            ?: return UpdateStatus.Unknown("릴리스 정보를 읽지 못했습니다")

        val tag = root.optString("tag_name").ifBlank { root.optString("name") }
        val version = Version.clean(tag)
        if (version.isBlank() || Version.parts(version).isEmpty()) {
            return UpdateStatus.Unknown("릴리스에서 버전을 찾지 못했습니다")
        }

        var apkUrl: String? = null
        var apkSize = 0L
        val assets = root.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name")
                if (name.endsWith(".apk", ignoreCase = true)) {
                    apkUrl = asset.optString("browser_download_url").ifBlank { null }
                    apkSize = asset.optLong("size", 0L)
                    if (name.contains("universal", ignoreCase = true)) break
                }
            }
        }

        val release = AppRelease(
            versionName = version,
            title = root.optString("name").ifBlank { "v$version" },
            notes = root.optString("body").take(4000),
            pageUrl = root.optString("html_url"),
            apkUrl = apkUrl,
            apkSize = apkSize,
        )

        return if (Version.isNewer(version, currentVersion)) {
            UpdateStatus.Newer(current = Version.clean(currentVersion), release = release)
        } else {
            UpdateStatus.Latest(current = Version.clean(currentVersion))
        }
    }
}
