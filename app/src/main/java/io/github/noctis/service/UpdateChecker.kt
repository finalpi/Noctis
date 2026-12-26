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
    val hasUpdate: Boolean
)

/**
 * Lightweight GitHub Releases update checker for `finalpi/Noctis`.
 */
object UpdateChecker {

    private const val LATEST_RELEASE_API = "https://api.github.com/repos/finalpi/Noctis/releases/latest"
    const val RELEASES_PAGE_URL = "https://github.com/finalpi/Noctis/releases"

    suspend fun checkLatestRelease(currentVersion: String): Result<AppUpdateInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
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
     * Compares dotted semantic version strings (e.g. "0.1.11" > "0.1.9" > "0.1.2").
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
