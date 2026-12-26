package io.github.noctis.service

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class AppUpdateInfo(
    val currentVersion: String,
    val latestVersion: String,
    val tagName: String,
    val releaseNotes: String,
    val releaseUrl: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val hasUpdate: Boolean,
    val errorMessage: String = ""
)

/**
 * Resilient GitHub Releases update checker for `finalpi/Noctis`:
 * 1. Tries GitHub REST API for full release notes + asset size.
 * 2. On HTTP 403 rate-limit (common on shared proxy/VPN IPs) or API failure, automatically falls back
 *    to `https://github.com/finalpi/Noctis/releases/latest` HTTP 302 redirect (NO API rate limit!).
 * 3. Always provides direct APK download URL + Releases page URL.
 */
object UpdateChecker {

    private const val LATEST_RELEASE_API = "https://api.github.com/repos/finalpi/Noctis/releases/latest"
    private const val LATEST_RELEASE_WEB = "https://github.com/finalpi/Noctis/releases/latest"
    const val RELEASES_PAGE_URL = "https://github.com/finalpi/Noctis/releases"

    suspend fun checkLatestRelease(currentVersion: String): Result<AppUpdateInfo> = withContext(Dispatchers.IO) {
        // 1. Try API first (gives rich changelog & exact file size)
        val apiResult = runCatching {
            val conn = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 7000
                readTimeout = 7000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Noctis/$currentVersion")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    error("GitHub API HTTP $code")
                }
                val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                parseReleaseJson(raw, currentVersion)
            } finally {
                conn.disconnect()
            }
        }
        if (apiResult.isSuccess) return@withContext apiResult

        // 2. Fallback: HTTP 302 redirect on github.com/releases/latest (zero API rate limit!)
        val webResult = runCatching {
            val conn = (URL(LATEST_RELEASE_WEB).openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                instanceFollowRedirects = false
                connectTimeout = 7000
                readTimeout = 7000
                setRequestProperty("User-Agent", "Noctis/$currentVersion")
            }
            try {
                val code = conn.responseCode
                val location = conn.getHeaderField("Location").orEmpty()
                if (code in 300..399 && location.isNotBlank()) {
                    parseRedirectLocation(location, currentVersion)
                } else {
                    error("GitHub Web HTTP $code")
                }
            } finally {
                conn.disconnect()
            }
        }
        if (webResult.isSuccess) return@withContext webResult

        // Return combined failure so UI still offers direct Releases page jump
        Result.failure(apiResult.exceptionOrNull() ?: webResult.exceptionOrNull() ?: IllegalStateException("网络请求失败"))
    }

    fun parseRedirectLocation(locationUrl: String, currentVersion: String): AppUpdateInfo {
        val trimmed = locationUrl.trim()
        val tagName = trimmed.substringAfter("/releases/tag/", "").substringBefore('?').substringBefore('#').trim()
        if (tagName.isBlank()) error("无法从重定向解析版本号")
        val latestVer = normalizeVersion(tagName)
        val hasUpdate = latestVer.isNotBlank() && compareVersions(latestVer, normalizeVersion(currentVersion)) > 0
        val releaseUrl = if (trimmed.startsWith("http")) trimmed else "https://github.com/finalpi/Noctis/releases/tag/$tagName"
        val apkUrl = "https://github.com/finalpi/Noctis/releases/download/$tagName/Noctis-$latestVer.apk"
        return AppUpdateInfo(
            currentVersion = normalizeVersion(currentVersion),
            latestVersion = latestVer,
            tagName = tagName,
            releaseNotes = "通过 GitHub 页面直连检测到版本 $tagName（API 限流自动回退），点击下方按钮可直接下载 APK 或打开 GitHub 查看完整更新日志。",
            releaseUrl = releaseUrl,
            apkDownloadUrl = apkUrl,
            apkSizeBytes = 0L,
            hasUpdate = hasUpdate
        )
    }

    fun parseReleaseJson(rawJson: String, currentVersion: String): AppUpdateInfo {
        val obj = JSONObject(rawJson)
        val tagName = obj.optString("tag_name", "").trim()
        val latestVer = normalizeVersion(tagName)
        val htmlUrl = obj.optString("html_url", RELEASES_PAGE_URL).ifBlank { RELEASES_PAGE_URL }
        val body = obj.optString("body", "").trim()

        var apkUrl = ""
        var apkSize = 0L
        val assets = obj.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                if (name.endsWith(".apk", ignoreCase = true)) {
                    apkUrl = asset.optString("browser_download_url", "")
                    apkSize = asset.optLong("size", 0L)
                    break
                }
            }
        }
        if (apkUrl.isBlank() && tagName.isNotBlank() && latestVer.isNotBlank()) {
            apkUrl = "https://github.com/finalpi/Noctis/releases/download/$tagName/Noctis-$latestVer.apk"
        }

        val hasUpdate = latestVer.isNotBlank() && compareVersions(latestVer, normalizeVersion(currentVersion)) > 0
        return AppUpdateInfo(
            currentVersion = normalizeVersion(currentVersion),
            latestVersion = latestVer.ifBlank { normalizeVersion(currentVersion) },
            tagName = tagName.ifBlank { "v$currentVersion" },
            releaseNotes = body,
            releaseUrl = htmlUrl,
            apkDownloadUrl = apkUrl,
            apkSizeBytes = apkSize,
            hasUpdate = hasUpdate
        )
    }

    fun normalizeVersion(raw: String): String =
        raw.trim().removePrefix("v").removePrefix("V").substringBefore('-')

    /**
     * Compares dotted semantic version strings (e.g. "0.1.13" > "0.1.9" > "0.1.2").
     */
    fun compareVersions(a: String, b: String): Int {
        val pa = normalizeVersion(a).split('.').map { it.toIntOrNull() ?: 0 }
        val pb = normalizeVersion(b).split('.').map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(pa.size, pb.size)
        for (i in 0 until maxLen) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }
}
