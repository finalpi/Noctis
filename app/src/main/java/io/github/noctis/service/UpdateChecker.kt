package io.github.noctis.service

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class AppUpdateInfo(
    val currentVersion: String,
    val latestVersion: String,
    val tagName: String,
    val releaseNotes: String,
    val releaseUrl: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val hasUpdate: Boolean,
    val errorMessage: String = "",
    val sha256DownloadUrl: String = ""
)

data class DownloadedApkResult(
    val file: File,
    val sha256Hex: String,
    val sha256Verified: Boolean
)

/**
 * Resilient GitHub Releases update checker & in-app downloader for `finalpi/Noctis`:
 * 1. Tries GitHub REST API for full release notes, APK size, and `.sha256` asset URL.
 * 2. On HTTP 403 rate-limit (common on shared proxy/VPN IPs) or API failure, automatically falls back
 *    to `https://github.com/finalpi/Noctis/releases/latest` HTTP 302 redirect (NO API rate limit!).
 * 3. Downloads APK directly inside the app with multi-hop redirect handling, streaming progress,
 *    SHA-256 verification, and signing-certificate preflight check prior to silent self-update.
 */
object UpdateChecker {

    private const val LATEST_RELEASE_API = "https://api.github.com/repos/finalpi/Noctis/releases/latest"
    private const val LATEST_RELEASE_WEB = "https://github.com/finalpi/Noctis/releases/latest"
    private const val FILE_PROVIDER_AUTHORITY = "io.github.noctis.fileprovider"
    private const val UPDATES_CACHE_SUBDIR = "updates"
    private const val MIN_VALID_APK_BYTES = 100_000L
    private const val MAX_VALID_APK_BYTES = 64L * 1024L * 1024L
    private val SHA256_HEX_REGEX = Regex("""\b([0-9a-fA-F]{64})\b""")

    const val RELEASES_PAGE_URL = "https://github.com/finalpi/Noctis/releases"

    suspend fun checkLatestRelease(currentVersion: String): Result<AppUpdateInfo> = withContext(Dispatchers.IO) {
        // 1. Web-first (ZERO GitHub API quota!): HEAD /releases/latest + expanded_assets + releases.atom
        val webPrimary = GithubAutoUpdateEngine.fetchLatestReleaseWebFirst(
            repo = io.github.noctis.model.GithubUpdateSource.SELF_REPO,
            includePrerelease = false,
            knownTagForFastSkip = null
        ).mapCatching { release ->
            val match = io.github.noctis.model.GithubAssetMatcher.selectBestApk(
                assets = release.assets,
                deviceAbis = Build.SUPPORTED_ABIS.toList()
            )
            val latestVer = normalizeVersion(release.tagName)
            val curNorm = normalizeVersion(currentVersion)
            val hasUpdate = latestVer.isNotBlank() && compareVersions(latestVer, curNorm) > 0
            val apkUrl = match.matchedApk?.downloadUrl
                ?: "https://github.com/finalpi/Noctis/releases/download/${release.tagName}/Noctis-$latestVer.apk"
            val shaUrl = match.companionSha256?.downloadUrl ?: "$apkUrl.sha256"
            AppUpdateInfo(
                currentVersion = curNorm,
                latestVersion = latestVer.ifBlank { curNorm },
                tagName = release.tagName,
                releaseNotes = release.releaseNotes.ifBlank {
                    "通过 GitHub 网页直连检测到版本 ${release.tagName}（免 API 限流），点击下方按钮可直接静默更新。"
                },
                releaseUrl = release.releaseUrl,
                apkDownloadUrl = apkUrl,
                apkSizeBytes = match.matchedApk?.sizeBytes ?: 0L,
                hasUpdate = hasUpdate,
                sha256DownloadUrl = shaUrl
            )
        }
        if (webPrimary.isSuccess) return@withContext webPrimary

        // 2. Fallback: lightweight HTTP 302 redirect on github.com/releases/latest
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

        // 3. Last-resort fallback: GitHub REST API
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

        Result.failure(webPrimary.exceptionOrNull() ?: webResult.exceptionOrNull() ?: apiResult.exceptionOrNull() ?: IllegalStateException("网络请求失败"))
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
            releaseNotes = "通过 GitHub 页面直连检测到版本 $tagName（API 限流自动回退），点击下方按钮可直接应用内下载并静默更新。",
            releaseUrl = releaseUrl,
            apkDownloadUrl = apkUrl,
            apkSizeBytes = 0L,
            hasUpdate = hasUpdate,
            sha256DownloadUrl = "$apkUrl.sha256"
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
        var sha256Url = ""
        val assets = obj.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                val dlUrl = asset.optString("browser_download_url", "")
                when {
                    apkUrl.isBlank() && name.endsWith(".apk", ignoreCase = true) -> {
                        apkUrl = dlUrl
                        apkSize = asset.optLong("size", 0L)
                    }
                    sha256Url.isBlank() && (name.endsWith(".apk.sha256", ignoreCase = true) || name.endsWith(".sha256", ignoreCase = true)) -> {
                        sha256Url = dlUrl
                    }
                }
            }
        }
        if (apkUrl.isBlank() && tagName.isNotBlank() && latestVer.isNotBlank()) {
            apkUrl = "https://github.com/finalpi/Noctis/releases/download/$tagName/Noctis-$latestVer.apk"
        }
        if (sha256Url.isBlank() && apkUrl.isNotBlank()) {
            sha256Url = "$apkUrl.sha256"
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
            hasUpdate = hasUpdate,
            sha256DownloadUrl = sha256Url
        )
    }

    fun updateApkFile(context: Context, versionName: String): File {
        val dir = File(context.cacheDir, UPDATES_CACHE_SUBDIR).apply { mkdirs() }
        val safeVer = normalizeVersion(versionName).replace(Regex("[^0-9A-Za-z._-]"), "_").ifBlank { "latest" }
        return File(dir, "Noctis-$safeVer.apk")
    }

    fun cleanupStaleUpdateApks(context: Context) {
        runCatching {
            val dir = File(context.cacheDir, UPDATES_CACHE_SUBDIR)
            if (dir.isDirectory) {
                dir.listFiles()?.forEach { runCatching { it.delete() } }
            }
        }
    }

    /**
     * Downloads the release APK in-app (handling GitHub 302 redirects to CDN), reports live byte progress,
     * verifies ZIP/APK header & size bounds, and validates against the companion `.apk.sha256` when reachable.
     */
    suspend fun downloadApkWithVerification(
        apkUrl: String,
        sha256Url: String,
        targetFile: File,
        expectedSizeBytes: Long,
        userAgentVersion: String,
        maxValidBytes: Long = MAX_VALID_APK_BYTES,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<DownloadedApkResult> = withContext(Dispatchers.IO) {
        val tmpFile = File(targetFile.parentFile ?: error("无效缓存目录"), "${targetFile.name}.tmp")
        try {
            targetFile.parentFile?.mkdirs()
            if (tmpFile.exists()) tmpFile.delete()

            val ua = "Noctis/$userAgentVersion"
            val conn = openFollowingRedirects(apkUrl, ua, connectTimeoutMs = 12_000, readTimeoutMs = 25_000)
            val totalWritten: Long
            try {
                val contentLength = conn.contentLengthLong.takeIf { it > 0L } ?: expectedSizeBytes
                onProgress(0L, contentLength)

                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                var lastEmitAt = 0L
                val buf = ByteArray(32 * 1024)
                var headerChecked = false

                conn.inputStream.use { input ->
                    FileOutputStream(tmpFile).use { out ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            if (n == 0) continue

                            if (!headerChecked && downloaded == 0L && n >= 4) {
                                headerChecked = true
                                val isZip = buf[0] == 0x50.toByte() && buf[1] == 0x4B.toByte() &&
                                    buf[2] == 0x03.toByte() && buf[3] == 0x04.toByte()
                                if (!isZip) {
                                    error("下载内容不是有效的 APK 安装包（可能触发了网络拦截或代理错误页）")
                                }
                            }

                            downloaded += n
                            if (downloaded > maxValidBytes) {
                                error("安装包体积超过安全上限（${maxValidBytes / (1024L * 1024L)} MB），已中止下载")
                            }
                            out.write(buf, 0, n)
                            digest.update(buf, 0, n)

                            val now = SystemClock.elapsedRealtime()
                            if (now - lastEmitAt >= 90L) {
                                lastEmitAt = now
                                onProgress(downloaded, contentLength)
                            }
                        }
                        out.flush()
                    }
                }
                totalWritten = downloaded
                onProgress(downloaded, if (contentLength > 0L) contentLength else downloaded)

                if (totalWritten < MIN_VALID_APK_BYTES) {
                    error("下载的安装包不完整（仅 $totalWritten 字节），请重试")
                }

                val actualSha256 = digest.digest().toHexLower()

                // Atomically commit downloaded file into target path
                if (targetFile.exists()) targetFile.delete()
                if (!tmpFile.renameTo(targetFile)) {
                    tmpFile.copyTo(targetFile, overwrite = true)
                    tmpFile.delete()
                }

                // Best-effort companion .sha256 verification (hard-fails if hash is reachable and mismatches!)
                var shaVerified = false
                if (sha256Url.isNotBlank()) {
                    val expectedHex = fetchExpectedSha256(sha256Url, ua)
                    if (expectedHex != null) {
                        if (!actualSha256.equals(expectedHex, ignoreCase = true)) {
                            runCatching { targetFile.delete() }
                            error("安装包 SHA-256 校验失败，文件可能已损坏，请重新下载")
                        }
                        shaVerified = true
                    }
                }

                Result.success(
                    DownloadedApkResult(
                        file = targetFile,
                        sha256Hex = actualSha256,
                        sha256Verified = shaVerified
                    )
                )
            } finally {
                conn.disconnect()
            }
        } catch (ce: CancellationException) {
            runCatching { tmpFile.delete() }
            throw ce
        } catch (t: Throwable) {
            runCatching { tmpFile.delete() }
            Result.failure(t)
        }
    }

    /**
     * Preflight verification BEFORE invoking PackageInstaller:
     * validates APK structure, exact packageName match (`io.github.noctis`), version monotonicity,
     * and signing-certificate compatibility against the currently installed Noctis.
     */
    fun preflightVerifySelfUpdateApk(context: Context, apkFile: File): Pair<Boolean, String> {
        if (!apkFile.isFile || apkFile.length() < MIN_VALID_APK_BYTES) {
            return false to "安装包文件缺失或体积异常"
        }
        val pm = context.packageManager
        val archiveInfo = getArchivePackageInfoWithSigners(pm, apkFile.absolutePath)
            ?: return false to "无法解析 APK 信息，安装包可能损坏"

        if (archiveInfo.packageName != context.packageName) {
            return false to "安装包包名不匹配（${archiveInfo.packageName}），已拒绝安装"
        }

        val installedInfo = getInstalledPackageInfoWithSigners(pm, context.packageName)
        if (installedInfo != null) {
            if (archiveInfo.longVersionCode < installedInfo.longVersionCode) {
                return false to "下载的 APK 版本号（${archiveInfo.longVersionCode}）低于当前已安装版本（${installedInfo.longVersionCode}），无法降级覆盖"
            }

            val installedDigests = extractSignerSha256Digests(installedInfo)
            val archiveDigests = extractSignerSha256Digests(archiveInfo)
            if (installedDigests.isNotEmpty() && archiveDigests.isNotEmpty() &&
                installedDigests.none { it in archiveDigests }
            ) {
                return false to "签名不一致：当前安装版本与 GitHub 正式版签名不同（例如本地调试版），无法覆盖静默更新。请先导出配置，卸载当前版本后重新安装一次正式版，后续即可全自动静默更新。"
            }
        }

        return true to "OK"
    }

    fun buildFileProviderInstallIntent(context: Context, apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(context, FILE_PROVIDER_AUTHORITY, apkFile)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun parseSha256File(raw: String): String? =
        SHA256_HEX_REGEX.find(raw)?.groupValues?.getOrNull(1)?.lowercase()

    fun computeFileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(32 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                if (n > 0) digest.update(buf, 0, n)
            }
        }
        return digest.digest().toHexLower()
    }

    fun verifyFileSha256(file: File, expectedHex: String): Boolean {
        val normalized = parseSha256File(expectedHex) ?: return false
        if (!file.isFile) return false
        return computeFileSha256(file).equals(normalized, ignoreCase = true)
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

    private fun fetchExpectedSha256(sha256Url: String, userAgent: String): String? = runCatching {
        val conn = openFollowingRedirects(sha256Url, userAgent, connectTimeoutMs = 6_000, readTimeoutMs = 7_000)
        try {
            val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseSha256File(raw)
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun openFollowingRedirects(
        initialUrl: String,
        userAgent: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        maxRedirects: Int = 8
    ): HttpURLConnection {
        var current = URL(initialUrl)
        repeat(maxRedirects + 1) {
            val conn = (current.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", "*/*")
            }
            val code = conn.responseCode
            if (code in 200..299) {
                return conn
            }
            if (code in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location").orEmpty()
                conn.disconnect()
                if (location.isBlank()) error("下载重定向缺少目标地址（HTTP $code）")
                current = URL(current, location)
                return@repeat
            }
            conn.disconnect()
            error("下载失败：HTTP $code")
        }
        error("下载重定向次数过多")
    }

    private fun getArchivePackageInfoWithSigners(pm: PackageManager, apkPath: String): PackageInfo? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(
                apkPath,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNING_CERTIFICATES)
        }
    }

    private fun getInstalledPackageInfoWithSigners(pm: PackageManager, pkg: String): PackageInfo? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(
                pkg,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
        }
    }.getOrNull()

    private fun extractSignerSha256Digests(info: PackageInfo): Set<String> {
        val signingInfo = info.signingInfo ?: return emptySet()
        val sigs = buildList {
            signingInfo.apkContentsSigners?.let { addAll(it) }
            signingInfo.signingCertificateHistory?.let { addAll(it) }
        }
        if (sigs.isEmpty()) return emptySet()
        val out = linkedSetOf<String>()
        for (sig in sigs) {
            val md = MessageDigest.getInstance("SHA-256")
            out += md.digest(sig.toByteArray()).toHexLower()
        }
        return out
    }

    private fun ByteArray.toHexLower(): String {
        val chars = CharArray(size * 2)
        val hex = "0123456789abcdef"
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            chars[i * 2] = hex[v ushr 4]
            chars[i * 2 + 1] = hex[v and 0x0F]
        }
        return String(chars)
    }
}
