package io.github.noctis.service

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import io.github.noctis.BuildConfig
import io.github.noctis.model.GithubAssetMatchResult
import io.github.noctis.model.GithubAssetMatcher
import io.github.noctis.model.GithubAutoUpdateConfig
import io.github.noctis.model.GithubReleaseAsset
import io.github.noctis.model.GithubReleaseInfo
import io.github.noctis.model.GithubRepoParser
import io.github.noctis.model.GithubSourceRuntimeState
import io.github.noctis.model.GithubUpdateHistoryEntry
import io.github.noctis.model.GithubUpdateSource
import io.github.noctis.model.GithubUpdateStatus
import io.github.noctis.model.GithubWebReleaseParser
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.PendingSelfUpdateMarker
import io.github.noctis.model.PolicyEngine
import io.github.noctis.model.UserPkg
import io.github.noctis.root.RootShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

data class GithubScanProgress(
    val running: Boolean = false,
    val total: Int = 0,
    val completed: Int = 0,
    val currentLabel: String = "",
    val stageText: String = "",
    val downloadFraction: Float? = null
)

data class GithubSourcePreview(
    val repo: String,
    val tagName: String = "",
    val releaseUrl: String = "",
    val releaseNotes: String = "",
    val fetchMode: String = "",
    val allAssets: List<GithubReleaseAsset> = emptyList(),
    val match: GithubAssetMatchResult = GithubAssetMatchResult(),
    val error: String = ""
)

data class GithubBatchScanSummary(
    val checkedCount: Int = 0,
    val updatedCount: Int = 0,
    val availableCount: Int = 0,
    val deferredCount: Int = 0,
    val errorCount: Int = 0,
    val skippedReason: String = ""
)

/**
 * Web-first (zero GitHub API rate-limit) GitHub Releases scanner, APK preflight verifier,
 * and silent system_server updater engine.
 */
object GithubAutoUpdateEngine {

    private const val CACHE_SUBDIR = "github_updates"
    private const val MAX_TRACKED_APK_BYTES = 512L * 1024L * 1024L
    private const val MIN_VALID_APK_BYTES = 100_000L

    private val _progress = MutableStateFlow(GithubScanProgress())
    val progress: StateFlow<GithubScanProgress> = _progress.asStateFlow()

    @Volatile
    private var scanLock = Any()

    @Volatile
    private var scanningNow = false

    fun isOnWifiOrUnmetered(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    fun hasNetworkConnection(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun cleanupCache(context: Context) {
        runCatching {
            val dir = File(context.applicationContext.cacheDir, CACHE_SUBDIR)
            if (dir.isDirectory) {
                dir.listFiles()?.forEach { runCatching { it.delete() } }
            }
        }
    }

    /**
     * Web-first release fetcher (avoids `api.github.com` 60 req/hr limit):
     * - Stable: `HEAD github.com/{repo}/releases/latest` (302 tag) -> `GET /releases/expanded_assets/{tag}` (+ Atom notes)
     * - Pre-release (or no "latest" badge): `GET github.com/{repo}/releases.atom` -> `GET /releases/expanded_assets/{tag}`
     * - Secondary fallback: `api.github.com` ONLY if web parsing fails completely.
     */
    suspend fun fetchLatestReleaseWebFirst(
        repo: String,
        includePrerelease: Boolean,
        knownTagForFastSkip: String? = null
    ): Result<GithubReleaseInfo> = withContext(Dispatchers.IO) {
        val canonical = GithubRepoParser.normalize(repo)
            ?: return@withContext Result.failure(IllegalArgumentException("无效的 GitHub 仓库格式：$repo"))
        val ua = "Noctis/${BuildConfig.VERSION_NAME}"

        // 1. Primary path: GitHub Web pages (ZERO API quota!)
        val webResult = runCatching {
            if (!includePrerelease) {
                val latestTag = fetchLatestTagViaRedirect(canonical, ua)
                if (!latestTag.isNullOrBlank()) {
                    // Ultra-fast skip when caller already verified/installed this exact tag
                    if (!knownTagForFastSkip.isNullOrBlank() && latestTag == knownTagForFastSkip) {
                        return@runCatching GithubReleaseInfo(
                            repo = canonical,
                            tagName = latestTag,
                            title = latestTag,
                            releaseUrl = "https://github.com/$canonical/releases/tag/${encodePathSegment(latestTag)}",
                            releaseNotes = "",
                            prerelease = false,
                            assets = emptyList(),
                            fetchMode = "web-head"
                        )
                    }
                    val assets = fetchExpandedAssets(canonical, latestTag, ua)
                    if (assets.isNotEmpty()) {
                        val atomMatch = runCatching {
                            fetchAtomEntries(canonical, ua).firstOrNull { it.tagName == latestTag }
                        }.getOrNull()
                        return@runCatching GithubReleaseInfo(
                            repo = canonical,
                            tagName = latestTag,
                            title = atomMatch?.title?.ifBlank { latestTag } ?: latestTag,
                            releaseUrl = atomMatch?.releaseUrl?.ifBlank {
                                "https://github.com/$canonical/releases/tag/${encodePathSegment(latestTag)}"
                            } ?: "https://github.com/$canonical/releases/tag/${encodePathSegment(latestTag)}",
                            releaseNotes = atomMatch?.notes.orEmpty(),
                            publishedAt = atomMatch?.updated.orEmpty(),
                            prerelease = false,
                            assets = assets,
                            fetchMode = "web"
                        )
                    }
                }
            }

            // Pre-release enabled OR repo has no "Latest" stable badge: use Atom XML feed + expanded_assets (still ZERO API!)
            val entries = fetchAtomEntries(canonical, ua)
            if (entries.isEmpty()) error("网页端未找到任何 Release 条目")
            val candidates = entries.take(3)
            var fallbackNoApk: GithubReleaseInfo? = null
            for (entry in candidates) {
                if (!knownTagForFastSkip.isNullOrBlank() && entry.tagName == knownTagForFastSkip) {
                    return@runCatching GithubReleaseInfo(
                        repo = canonical,
                        tagName = entry.tagName,
                        title = entry.title,
                        releaseUrl = entry.releaseUrl,
                        releaseNotes = entry.notes,
                        publishedAt = entry.updated,
                        prerelease = includePrerelease,
                        assets = emptyList(),
                        fetchMode = "web-atom"
                    )
                }
                val assets = runCatching { fetchExpandedAssets(canonical, entry.tagName, ua) }.getOrDefault(emptyList())
                val info = GithubReleaseInfo(
                    repo = canonical,
                    tagName = entry.tagName,
                    title = entry.title,
                    releaseUrl = entry.releaseUrl,
                    releaseNotes = entry.notes,
                    publishedAt = entry.updated,
                    prerelease = includePrerelease,
                    assets = assets,
                    fetchMode = "web-atom"
                )
                if (assets.any { it.name.endsWith(".apk", ignoreCase = true) }) {
                    return@runCatching info
                }
                if (fallbackNoApk == null) fallbackNoApk = info
            }
            fallbackNoApk ?: error("网页端未解析到 Release 附件")
        }
        if (webResult.isSuccess) return@withContext webResult

        // 2. Emergency fallback ONLY if web endpoint failed (e.g. HTML layout anomaly)
        val apiResult = runCatching {
            val apiUrl = if (includePrerelease) {
                "https://api.github.com/repos/$canonical/releases?per_page=8"
            } else {
                "https://api.github.com/repos/$canonical/releases/latest"
            }
            val conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", ua)
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) error("GitHub API HTTP $code")
                val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val parsed = if (includePrerelease) {
                    GithubWebReleaseParser.parseApiReleaseListJson(raw, canonical, includePrerelease = true)
                } else {
                    GithubWebReleaseParser.parseApiReleaseJson(raw, canonical)
                }
                parsed ?: error("API 响应中无有效 Release")
            } finally {
                conn.disconnect()
            }
        }
        if (apiResult.isSuccess) return@withContext apiResult

        val webErr = webResult.exceptionOrNull()?.message
        val apiErr = apiResult.exceptionOrNull()?.message
        Result.failure(IllegalStateException(webErr ?: apiErr ?: "无法访问 GitHub Release 页面"))
    }

    suspend fun previewSource(
        repoInput: String,
        includePrerelease: Boolean,
        assetRegex: String
    ): GithubSourcePreview = withContext(Dispatchers.IO) {
        val canonical = GithubRepoParser.normalize(repoInput)
            ?: return@withContext GithubSourcePreview(
                repo = repoInput.trim(),
                error = "仓库格式无效，请输入 owner/repo 或 GitHub 链接"
            )
        val res = fetchLatestReleaseWebFirst(canonical, includePrerelease, knownTagForFastSkip = null)
        res.fold(
            onSuccess = { release ->
                val match = GithubAssetMatcher.selectBestApk(
                    assets = release.assets,
                    deviceAbis = Build.SUPPORTED_ABIS.toList(),
                    customRegex = assetRegex
                )
                GithubSourcePreview(
                    repo = canonical,
                    tagName = release.tagName,
                    releaseUrl = release.releaseUrl,
                    releaseNotes = release.releaseNotes,
                    fetchMode = release.fetchMode,
                    allAssets = release.assets,
                    match = match,
                    error = match.error
                )
            },
            onFailure = { err ->
                GithubSourcePreview(
                    repo = canonical,
                    error = err.message ?: "获取 Release 失败"
                )
            }
        )
    }

    suspend fun runAllSources(
        context: Context,
        noctisConfig: NoctisConfig,
        manualTrigger: Boolean
    ): GithubBatchScanSummary = withContext(Dispatchers.IO) {
        val ghCfg = noctisConfig.githubAutoUpdate
        if (!hasNetworkConnection(context)) {
            return@withContext GithubBatchScanSummary(skippedReason = "当前无网络连接")
        }
        if (!manualTrigger && ghCfg.wifiOnly && !isOnWifiOrUnmetered(context)) {
            return@withContext GithubBatchScanSummary(skippedReason = "当前非 Wi-Fi / 计费网络，已按策略跳过")
        }
        val enabledSources = ghCfg.effectiveSources().filter { it.enabled }
        if (enabledSources.isEmpty()) {
            return@withContext GithubBatchScanSummary(skippedReason = "未启用任何 GitHub 更新源")
        }

        val acquired = synchronized(scanLock) {
            if (scanningNow) false else {
                scanningNow = true
                true
            }
        }
        if (!acquired) {
            return@withContext GithubBatchScanSummary(skippedReason = "已有扫描任务正在进行中")
        }

        // CRITICAL: Always run third-party apps FIRST and Noctis self-update LAST,
        // because updating Noctis itself restarts the process!
        val orderedSources = enabledSources.filterNot { it.isSelfSource } +
            enabledSources.filter { it.isSelfSource }

        var checked = 0
        var updated = 0
        var available = 0
        var deferred = 0
        var errors = 0

        try {
            _progress.value = GithubScanProgress(
                running = true,
                total = orderedSources.size,
                completed = 0,
                stageText = "正在扫描 ${orderedSources.size} 个 GitHub 源..."
            )

            orderedSources.forEachIndexed { idx, source ->
                val label = resolveAppLabel(context, source)
                _progress.value = GithubScanProgress(
                    running = true,
                    total = orderedSources.size,
                    completed = idx,
                    currentLabel = label,
                    stageText = "正在检查 $label (${source.repo})..."
                )
                val outcome = checkAndUpdateSingleInternal(
                    context = context,
                    source = source,
                    noctisConfig = noctisConfig,
                    manualTrigger = manualTrigger,
                    forceInstall = false
                ) { stage, fraction ->
                    _progress.value = GithubScanProgress(
                        running = true,
                        total = orderedSources.size,
                        completed = idx,
                        currentLabel = label,
                        stageText = stage,
                        downloadFraction = fraction
                    )
                }
                checked++
                when (outcome.status) {
                    GithubUpdateStatus.UPDATED -> updated++
                    GithubUpdateStatus.UPDATE_AVAILABLE -> available++
                    GithubUpdateStatus.DEFERRED_FOREGROUND -> deferred++
                    GithubUpdateStatus.ERROR, GithubUpdateStatus.SIGNATURE_MISMATCH -> errors++
                    else -> Unit
                }
            }

            GithubUpdaterStateStore.update(context) { it.copy(lastFullScanAtMs = System.currentTimeMillis()) }
            GithubBatchScanSummary(
                checkedCount = checked,
                updatedCount = updated,
                availableCount = available,
                deferredCount = deferred,
                errorCount = errors
            )
        } finally {
            synchronized(scanLock) { scanningNow = false }
            _progress.value = GithubScanProgress(running = false)
        }
    }

    suspend fun checkAndUpdateSingle(
        context: Context,
        source: GithubUpdateSource,
        noctisConfig: NoctisConfig,
        forceInstall: Boolean = false
    ): GithubSourceRuntimeState = withContext(Dispatchers.IO) {
        val label = resolveAppLabel(context, source)
        val acquired = synchronized(scanLock) {
            if (scanningNow) false else {
                scanningNow = true
                true
            }
        }
        if (!acquired) {
            return@withContext GithubSourceRuntimeState(
                sourceId = source.id,
                status = GithubUpdateStatus.ERROR,
                statusMessage = "已有扫描任务正在进行中"
            )
        }
        try {
            _progress.value = GithubScanProgress(
                running = true,
                total = 1,
                completed = 0,
                currentLabel = label,
                stageText = "正在检查 $label (${source.repo})..."
            )
            checkAndUpdateSingleInternal(
                context = context,
                source = source,
                noctisConfig = noctisConfig,
                manualTrigger = true,
                forceInstall = forceInstall
            ) { stage, fraction ->
                _progress.value = GithubScanProgress(
                    running = true,
                    total = 1,
                    completed = 0,
                    currentLabel = label,
                    stageText = stage,
                    downloadFraction = fraction
                )
            }
        } finally {
            synchronized(scanLock) { scanningNow = false }
            _progress.value = GithubScanProgress(running = false)
        }
    }

    private suspend fun checkAndUpdateSingleInternal(
        context: Context,
        source: GithubUpdateSource,
        noctisConfig: NoctisConfig,
        manualTrigger: Boolean,
        forceInstall: Boolean,
        onStage: (stage: String, downloadFraction: Float?) -> Unit
    ): GithubSourceRuntimeState {
        val now = System.currentTimeMillis()
        val appLabel = resolveAppLabel(context, source)
        val ghCfg = noctisConfig.githubAutoUpdate
        val prevState = GithubUpdaterStateStore.read(context).sourceStates[source.id]

        // 1. Verify target package is installed (including disabled/frozen packages!)
        val installedInfo = getInstalledPackageInfoWithSigners(context.packageManager, source.packageName)
        if (installedInfo == null) {
            val st = GithubSourceRuntimeState(
                sourceId = source.id,
                lastCheckedAtMs = now,
                status = GithubUpdateStatus.NOT_INSTALLED,
                statusMessage = "设备未安装 ${source.packageName}"
            )
            GithubUpdaterStateStore.updateSourceState(context, st)
            return st
        }
        val installedVer = installedInfo.versionName.orEmpty().ifBlank { installedInfo.longVersionCode.toString() }

        // 2. Respect Noctis Prevent Update list
        if (UserPkg(0, source.packageName) in noctisConfig.preventUpdatePkgs) {
            val st = (prevState ?: GithubSourceRuntimeState(sourceId = source.id)).copy(
                lastCheckedAtMs = now,
                installedVersionAtCheck = installedVer,
                status = GithubUpdateStatus.BLOCKED_PREVENT_UPDATE,
                statusMessage = "已跳过：该应用在「阻止更新」保护名单中"
            )
            GithubUpdaterStateStore.updateSourceState(context, st)
            return st
        }

        // 3. Fast-skip tag hint only if previously verified UP_TO_DATE / UPDATED on same installed version & not forced
        val canFastSkip = !forceInstall &&
            prevState != null &&
            prevState.lastTagName.isNotBlank() &&
            prevState.installedVersionAtCheck == installedVer &&
            (prevState.status == GithubUpdateStatus.UP_TO_DATE || prevState.status == GithubUpdateStatus.UPDATED)

        val releaseRes = fetchLatestReleaseWebFirst(
            repo = source.repo,
            includePrerelease = source.includePrerelease,
            knownTagForFastSkip = if (canFastSkip) prevState.lastTagName else null
        )
        val release = releaseRes.getOrElse { err ->
            val st = (prevState ?: GithubSourceRuntimeState(sourceId = source.id)).copy(
                lastCheckedAtMs = now,
                installedVersionAtCheck = installedVer,
                status = GithubUpdateStatus.ERROR,
                statusMessage = "检查失败：${err.message ?: "网络异常"}"
            )
            GithubUpdaterStateStore.updateSourceState(context, st)
            return st
        }

        // Fast-skip path hit (1 tiny HEAD request confirmed same tag!)
        if (canFastSkip && release.assets.isEmpty() && release.tagName == prevState.lastTagName) {
            val st = prevState.copy(
                lastCheckedAtMs = now,
                installedVersionAtCheck = installedVer,
                fetchMode = release.fetchMode,
                status = GithubUpdateStatus.UP_TO_DATE,
                statusMessage = "已是最新 (${release.tagName})"
            )
            GithubUpdaterStateStore.updateSourceState(context, st)
            return st
        }

        // 4. Match APK asset
        val match = GithubAssetMatcher.selectBestApk(
            assets = release.assets,
            deviceAbis = Build.SUPPORTED_ABIS.toList(),
            customRegex = source.assetRegex
        )
        val apkAsset = match.matchedApk
        if (apkAsset == null) {
            val st = GithubSourceRuntimeState(
                sourceId = source.id,
                lastCheckedAtMs = now,
                lastTagName = release.tagName,
                lastReleaseUrl = release.releaseUrl,
                lastReleaseNotes = release.releaseNotes,
                installedVersionAtCheck = installedVer,
                fetchMode = release.fetchMode,
                status = GithubUpdateStatus.ERROR,
                statusMessage = match.error.ifBlank { "未匹配到可用 APK" }
            )
            GithubUpdaterStateStore.updateSourceState(context, st)
            return st
        }

        // 5. Semantic version pre-check (avoid downloading when tag is obviously <= installed version)
        if (!forceInstall && isSemverLike(release.tagName) && isSemverLike(installedVer)) {
            if (UpdateChecker.compareVersions(release.tagName, installedVer) <= 0) {
                val st = GithubSourceRuntimeState(
                    sourceId = source.id,
                    lastCheckedAtMs = now,
                    lastTagName = release.tagName,
                    lastAssetName = apkAsset.name,
                    lastAssetSizeBytes = apkAsset.sizeBytes,
                    lastReleaseUrl = release.releaseUrl,
                    lastReleaseNotes = release.releaseNotes,
                    installedVersionAtCheck = installedVer,
                    fetchMode = release.fetchMode,
                    status = GithubUpdateStatus.UP_TO_DATE,
                    statusMessage = "已是最新 ($installedVer)"
                )
                GithubUpdaterStateStore.updateSourceState(context, st)
                return st
            }
        }

        // 6. Notify-only mode (unless user explicitly tapped install now)
        if (!source.autoInstall && !forceInstall) {
            val alreadyNotified = prevState?.lastTagName == release.tagName &&
                prevState.status == GithubUpdateStatus.UPDATE_AVAILABLE
            val st = GithubSourceRuntimeState(
                sourceId = source.id,
                lastCheckedAtMs = now,
                lastTagName = release.tagName,
                lastAssetName = apkAsset.name,
                lastAssetSizeBytes = apkAsset.sizeBytes,
                lastReleaseUrl = release.releaseUrl,
                lastReleaseNotes = release.releaseNotes,
                installedVersionAtCheck = installedVer,
                fetchMode = release.fetchMode,
                status = GithubUpdateStatus.UPDATE_AVAILABLE,
                statusMessage = "发现新版本 ${release.tagName}（仅通知模式）"
            )
            GithubUpdaterStateStore.updateSourceState(context, st)
            if (!alreadyNotified) {
                GithubUpdateNotifier.notifyUpdateAvailable(
                    context = context,
                    appLabel = appLabel,
                    packageName = source.packageName,
                    fromVersion = installedVer,
                    tagName = release.tagName,
                    releaseUrl = release.releaseUrl,
                    releaseNotes = release.releaseNotes
                )
            }
            return st
        }

        // 7. Foreground pre-check BEFORE downloading large APK
        if (ghCfg.skipForeground && !source.isSelfSource && !forceInstall) {
            val fgPkg = SystemRpcClient.getForegroundPackage(context)
            if (fgPkg == source.packageName) {
                val st = GithubSourceRuntimeState(
                    sourceId = source.id,
                    lastCheckedAtMs = now,
                    lastTagName = release.tagName,
                    lastAssetName = apkAsset.name,
                    lastAssetSizeBytes = apkAsset.sizeBytes,
                    lastReleaseUrl = release.releaseUrl,
                    lastReleaseNotes = release.releaseNotes,
                    installedVersionAtCheck = installedVer,
                    fetchMode = release.fetchMode,
                    status = GithubUpdateStatus.DEFERRED_FOREGROUND,
                    statusMessage = "发现 ${release.tagName}，应用正在前台使用，已延后静默更新"
                )
                GithubUpdaterStateStore.updateSourceState(context, st)
                return st
            }
        }

        // 8. Download APK + optional .sha256 verification
        val cacheDir = File(context.applicationContext.cacheDir, CACHE_SUBDIR).apply { mkdirs() }
        val safePkg = source.packageName.replace(Regex("[^0-9A-Za-z._-]"), "_")
        val safeTag = release.tagName.replace(Regex("[^0-9A-Za-z._-]"), "_").take(32)
        val apkFile = File(cacheDir, "${safePkg}_${safeTag}.apk")

        onStage("正在下载 $appLabel ${release.tagName}...", 0f)
        val dlRes = UpdateChecker.downloadApkWithVerification(
            apkUrl = apkAsset.downloadUrl,
            sha256Url = match.companionSha256?.downloadUrl.orEmpty(),
            targetFile = apkFile,
            expectedSizeBytes = apkAsset.sizeBytes,
            userAgentVersion = BuildConfig.VERSION_NAME,
            maxValidBytes = MAX_TRACKED_APK_BYTES
        ) { done, total ->
            val frac = if (total > 0L) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null
            val mbDone = String.format("%.1f MB", done / (1024f * 1024f))
            val mbTotal = if (total > 0L) String.format(" / %.1f MB", total / (1024f * 1024f)) else ""
            onStage("正在下载 $appLabel ($mbDone$mbTotal)...", frac)
        }
        val downloaded = dlRes.getOrElse { err ->
            runCatching { apkFile.delete() }
            val st = GithubSourceRuntimeState(
                sourceId = source.id,
                lastCheckedAtMs = now,
                lastTagName = release.tagName,
                lastAssetName = apkAsset.name,
                lastAssetSizeBytes = apkAsset.sizeBytes,
                lastReleaseUrl = release.releaseUrl,
                lastReleaseNotes = release.releaseNotes,
                installedVersionAtCheck = installedVer,
                fetchMode = release.fetchMode,
                status = GithubUpdateStatus.ERROR,
                statusMessage = "下载失败：${err.message ?: "网络中断"}"
            )
            GithubUpdaterStateStore.updateSourceState(context, st)
            return st
        }

        // 9. Preflight APK verification: exact packageName, versionCode monotonicity, signing cert match
        onStage("正在校验 $appLabel 安装包签名与版本...", null)
        val preflight = preflightVerifyTrackedApk(context, downloaded.file, source.packageName, installedInfo)
        when (preflight.outcome) {
            PreflightOutcome.ALREADY_SAME_VERSION -> {
                runCatching { downloaded.file.delete() }
                val st = GithubSourceRuntimeState(
                    sourceId = source.id,
                    lastCheckedAtMs = now,
                    lastTagName = release.tagName,
                    lastAssetName = apkAsset.name,
                    lastAssetSizeBytes = downloaded.file.length(),
                    lastReleaseUrl = release.releaseUrl,
                    lastReleaseNotes = release.releaseNotes,
                    installedVersionAtCheck = installedVer,
                    fetchMode = release.fetchMode,
                    status = GithubUpdateStatus.UP_TO_DATE,
                    statusMessage = "已是最新 (${installedVer} / code ${installedInfo.longVersionCode})"
                )
                GithubUpdaterStateStore.updateSourceState(context, st)
                return st
            }
            PreflightOutcome.SIGNATURE_MISMATCH -> {
                runCatching { downloaded.file.delete() }
                val st = GithubSourceRuntimeState(
                    sourceId = source.id,
                    lastCheckedAtMs = now,
                    lastTagName = release.tagName,
                    lastAssetName = apkAsset.name,
                    lastAssetSizeBytes = apkAsset.sizeBytes,
                    lastReleaseUrl = release.releaseUrl,
                    lastReleaseNotes = release.releaseNotes,
                    installedVersionAtCheck = installedVer,
                    fetchMode = release.fetchMode,
                    status = GithubUpdateStatus.SIGNATURE_MISMATCH,
                    statusMessage = preflight.message
                )
                GithubUpdaterStateStore.updateSourceState(context, st)
                GithubUpdaterStateStore.appendHistory(
                    context,
                    GithubUpdateHistoryEntry(
                        timestampMs = now,
                        packageName = source.packageName,
                        appLabel = appLabel,
                        repo = source.repo,
                        fromVersion = installedVer,
                        toVersion = preflight.archiveVersionName.ifBlank { release.tagName },
                        tagName = release.tagName,
                        assetName = apkAsset.name,
                        success = false,
                        message = preflight.message
                    )
                )
                GithubUpdateNotifier.notifyWarning(
                    context = context,
                    appLabel = appLabel,
                    packageName = source.packageName,
                    title = "$appLabel 更新已中止（签名不一致）",
                    detail = preflight.message
                )
                return st
            }
            PreflightOutcome.ERROR -> {
                runCatching { downloaded.file.delete() }
                val st = GithubSourceRuntimeState(
                    sourceId = source.id,
                    lastCheckedAtMs = now,
                    lastTagName = release.tagName,
                    lastAssetName = apkAsset.name,
                    lastAssetSizeBytes = apkAsset.sizeBytes,
                    lastReleaseUrl = release.releaseUrl,
                    lastReleaseNotes = release.releaseNotes,
                    installedVersionAtCheck = installedVer,
                    fetchMode = release.fetchMode,
                    status = GithubUpdateStatus.ERROR,
                    statusMessage = preflight.message
                )
                GithubUpdaterStateStore.updateSourceState(context, st)
                return st
            }
            PreflightOutcome.OK -> Unit
        }

        val targetVerLabel = preflight.archiveVersionName.ifBlank { UpdateChecker.normalizeVersion(release.tagName) }

        // 10. Silent install via system_server IPC (with self-update MY_PACKAGE_REPLACED marker!)
        onStage("正在静默更新 $appLabel ($installedVer → $targetVerLabel)...", null)
        if (source.isSelfSource) {
            GithubUpdaterStateStore.setPendingSelfUpdate(
                context,
                PendingSelfUpdateMarker(
                    fromVersion = installedVer,
                    fromVersionCode = installedInfo.longVersionCode,
                    targetTag = release.tagName,
                    targetVersion = targetVerLabel,
                    assetName = apkAsset.name,
                    releaseNotes = release.releaseNotes,
                    timestampMs = now
                )
            )
            // Persist state BEFORE commit kills our process
            GithubUpdaterStateStore.updateSourceState(
                context,
                GithubSourceRuntimeState(
                    sourceId = source.id,
                    lastCheckedAtMs = now,
                    lastTagName = release.tagName,
                    lastAssetName = apkAsset.name,
                    lastAssetSizeBytes = downloaded.file.length(),
                    lastReleaseUrl = release.releaseUrl,
                    lastReleaseNotes = release.releaseNotes,
                    installedVersionAtCheck = targetVerLabel,
                    fetchMode = release.fetchMode,
                    status = GithubUpdateStatus.UPDATED,
                    statusMessage = "已静默更新：$installedVer → $targetVerLabel"
                )
            )
        }

        val ipcResult = SystemRpcClient.installTrackedUpdateSilently(
            context = context,
            apkFile = downloaded.file,
            targetPackageName = source.packageName,
            relaunch = source.isSelfSource && manualTrigger,
            skipIfForeground = ghCfg.skipForeground && !forceInstall,
            preserveFreeze = ghCfg.preserveFreezeState
        )

        val installOutcome: Pair<Boolean, String> = when {
            ipcResult != null -> ipcResult
            RootShell.isRootAvailable() -> installViaRootFallback(downloaded.file, source.packageName)
            else -> {
                if (source.isSelfSource) GithubUpdaterStateStore.setPendingSelfUpdate(context, null)
                GithubUpdateNotifier.notifyManualInstallFallback(
                    context = context,
                    appLabel = appLabel,
                    packageName = source.packageName,
                    tagName = release.tagName,
                    apkFile = downloaded.file
                )
                val st = GithubSourceRuntimeState(
                    sourceId = source.id,
                    lastCheckedAtMs = now,
                    lastTagName = release.tagName,
                    lastAssetName = apkAsset.name,
                    lastAssetSizeBytes = downloaded.file.length(),
                    lastReleaseUrl = release.releaseUrl,
                    lastReleaseNotes = release.releaseNotes,
                    installedVersionAtCheck = installedVer,
                    fetchMode = release.fetchMode,
                    status = GithubUpdateStatus.UPDATE_AVAILABLE,
                    statusMessage = "已下载 ${release.tagName}（未连接静默通道，请点击通知安装）"
                )
                GithubUpdaterStateStore.updateSourceState(context, st)
                return st
            }
        }

        // Clean cached APK after install attempt
        runCatching { downloaded.file.delete() }

        val (ok, detail) = installOutcome
        if (ok) {
            val st = GithubSourceRuntimeState(
                sourceId = source.id,
                lastCheckedAtMs = now,
                lastTagName = release.tagName,
                lastAssetName = apkAsset.name,
                lastAssetSizeBytes = apkAsset.sizeBytes,
                lastReleaseUrl = release.releaseUrl,
                lastReleaseNotes = release.releaseNotes,
                installedVersionAtCheck = targetVerLabel,
                fetchMode = release.fetchMode,
                status = GithubUpdateStatus.UPDATED,
                statusMessage = "已静默更新：$installedVer → $targetVerLabel"
            )
            GithubUpdaterStateStore.updateSourceState(context, st)
            if (!source.isSelfSource) {
                GithubUpdaterStateStore.appendHistory(
                    context,
                    GithubUpdateHistoryEntry(
                        timestampMs = now,
                        packageName = source.packageName,
                        appLabel = appLabel,
                        repo = source.repo,
                        fromVersion = installedVer,
                        toVersion = targetVerLabel,
                        tagName = release.tagName,
                        assetName = apkAsset.name,
                        success = true,
                        message = if (downloaded.sha256Verified) "SHA-256 已校验 · 静默安装成功" else "签名校验通过 · 静默安装成功"
                    )
                )
                GithubUpdateNotifier.notifySilentUpdateSuccess(
                    context = context,
                    appLabel = appLabel,
                    packageName = source.packageName,
                    fromVersion = installedVer,
                    toVersion = targetVerLabel,
                    tagName = release.tagName,
                    releaseNotes = release.releaseNotes
                )
            }
            return st
        }

        // Install did not succeed
        if (source.isSelfSource) {
            GithubUpdaterStateStore.setPendingSelfUpdate(context, null)
        }
        val mappedStatus = when {
            detail.contains("DEFERRED_FOREGROUND") -> GithubUpdateStatus.DEFERRED_FOREGROUND
            detail.contains("BLOCKED_PREVENT_UPDATE") -> GithubUpdateStatus.BLOCKED_PREVENT_UPDATE
            detail.contains("UPDATE_INCOMPATIBLE", ignoreCase = true) -> GithubUpdateStatus.SIGNATURE_MISMATCH
            else -> GithubUpdateStatus.ERROR
        }
        val friendlyMsg = when (mappedStatus) {
            GithubUpdateStatus.DEFERRED_FOREGROUND -> "应用正在前台运行，已延后静默更新"
            GithubUpdateStatus.BLOCKED_PREVENT_UPDATE -> "应用在「阻止更新」保护名单中，已跳过"
            GithubUpdateStatus.SIGNATURE_MISMATCH -> "签名与已安装版本不一致，无法覆盖更新"
            else -> "静默更新失败：$detail"
        }
        val st = GithubSourceRuntimeState(
            sourceId = source.id,
            lastCheckedAtMs = now,
            lastTagName = release.tagName,
            lastAssetName = apkAsset.name,
            lastAssetSizeBytes = apkAsset.sizeBytes,
            lastReleaseUrl = release.releaseUrl,
            lastReleaseNotes = release.releaseNotes,
            installedVersionAtCheck = installedVer,
            fetchMode = release.fetchMode,
            status = mappedStatus,
            statusMessage = friendlyMsg
        )
        GithubUpdaterStateStore.updateSourceState(context, st)
        if (mappedStatus == GithubUpdateStatus.ERROR || mappedStatus == GithubUpdateStatus.SIGNATURE_MISMATCH) {
            GithubUpdaterStateStore.appendHistory(
                context,
                GithubUpdateHistoryEntry(
                    timestampMs = now,
                    packageName = source.packageName,
                    appLabel = appLabel,
                    repo = source.repo,
                    fromVersion = installedVer,
                    toVersion = targetVerLabel,
                    tagName = release.tagName,
                    assetName = apkAsset.name,
                    success = false,
                    message = friendlyMsg
                )
            )
            GithubUpdateNotifier.notifyWarning(
                context = context,
                appLabel = appLabel,
                packageName = source.packageName,
                title = "$appLabel 自动更新失败",
                detail = friendlyMsg
            )
        }
        return st
    }

    private enum class PreflightOutcome { OK, ALREADY_SAME_VERSION, SIGNATURE_MISMATCH, ERROR }
    private data class PreflightResult(
        val outcome: PreflightOutcome,
        val message: String = "",
        val archiveVersionName: String = ""
    )

    private fun preflightVerifyTrackedApk(
        context: Context,
        apkFile: File,
        expectedPkg: String,
        installedInfo: PackageInfo
    ): PreflightResult {
        if (!apkFile.isFile || apkFile.length() < MIN_VALID_APK_BYTES) {
            return PreflightResult(PreflightOutcome.ERROR, "安装包体积异常或文件缺失")
        }
        val pm = context.packageManager
        val archiveInfo = getArchivePackageInfoWithSigners(pm, apkFile.absolutePath)
            ?: return PreflightResult(PreflightOutcome.ERROR, "无法解析 APK 文件，安装包可能已损坏")

        if (archiveInfo.packageName != expectedPkg) {
            return PreflightResult(
                PreflightOutcome.ERROR,
                "安装包包名不匹配（APK 为 ${archiveInfo.packageName}，预期 $expectedPkg），已拒绝安装"
            )
        }
        val archVerName = archiveInfo.versionName.orEmpty()
        if (archiveInfo.longVersionCode == installedInfo.longVersionCode) {
            return PreflightResult(PreflightOutcome.ALREADY_SAME_VERSION, "已是相同版本", archVerName)
        }
        if (archiveInfo.longVersionCode < installedInfo.longVersionCode) {
            return PreflightResult(
                PreflightOutcome.ERROR,
                "Release 安装包版本码（${archiveInfo.longVersionCode}）低于已安装版本（${installedInfo.longVersionCode}），已拒绝降级",
                archVerName
            )
        }
        val installedDigests = extractSignerSha256Digests(installedInfo)
        val archiveDigests = extractSignerSha256Digests(archiveInfo)
        if (installedDigests.isNotEmpty() && archiveDigests.isNotEmpty() &&
            installedDigests.none { it in archiveDigests }
        ) {
            return PreflightResult(
                PreflightOutcome.SIGNATURE_MISMATCH,
                "APK 签名证书与当前已安装版本不一致（例如商店版与 GitHub 版签名不同），无法静默覆盖",
                archVerName
            )
        }
        return PreflightResult(PreflightOutcome.OK, "OK", archVerName)
    }

    private fun installViaRootFallback(apkFile: File, expectedPkg: String): Pair<Boolean, String> {
        val escaped = apkFile.absolutePath.replace("'", "'\\''")
        val res = RootShell.exec("pm install -r --user 0 '$escaped'")
        val out = (res.stdout + " " + res.stderr).trim()
        return if (res.exitCode == 0 && out.contains("Success", ignoreCase = true)) {
            true to "OK"
        } else {
            false to out.ifBlank { "root pm install failed ($expectedPkg)" }
        }
    }

    private fun fetchLatestTagViaRedirect(repo: String, userAgent: String): String? {
        val conn = (URL("https://github.com/$repo/releases/latest").openConnection() as HttpURLConnection).apply {
            requestMethod = "HEAD"
            instanceFollowRedirects = false
            connectTimeout = 7000
            readTimeout = 7000
            setRequestProperty("User-Agent", userAgent)
        }
        return try {
            val code = conn.responseCode
            val loc = conn.getHeaderField("Location").orEmpty()
            if (code in 300..399 && loc.contains("/releases/tag/")) {
                GithubWebReleaseParser.parseRedirectTag(loc)
            } else null
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchExpandedAssets(repo: String, tagName: String, userAgent: String): List<GithubReleaseAsset> {
        val encodedTag = encodePathSegment(tagName)
        val url = "https://github.com/$repo/releases/expanded_assets/$encodedTag"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = 9000
            readTimeout = 10000
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Accept", "text/html,application/xhtml+xml")
            setRequestProperty("X-Requested-With", "XMLHttpRequest")
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) error("expanded_assets HTTP $code")
            val html = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            GithubWebReleaseParser.parseExpandedAssetsHtml(html, repo)
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchAtomEntries(repo: String, userAgent: String) = run {
        val url = "https://github.com/$repo/releases.atom"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = 9000
            readTimeout = 10000
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Accept", "application/atom+xml,application/xml,text/xml")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) error("releases.atom HTTP $code")
            val xml = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            GithubWebReleaseParser.parseReleasesAtomXml(xml)
        } finally {
            conn.disconnect()
        }
    }

    private fun encodePathSegment(raw: String): String =
        URLEncoder.encode(raw, "UTF-8").replace("+", "%20")

    private fun isSemverLike(raw: String): Boolean {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+')
        return Regex("""^\d+(\.\d+){1,3}$""").matches(cleaned)
    }

    fun resolveAppLabel(context: Context, source: GithubUpdateSource): String {
        if (source.displayName.isNotBlank()) return source.displayName
        val pm = context.packageManager
        val flags = PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES
        return runCatching {
            val ai = pm.getApplicationInfo(source.packageName, flags)
            pm.getApplicationLabel(ai).toString()
        }.getOrDefault(source.packageName.substringAfterLast('.'))
    }

    fun getInstalledVersionLabel(context: Context, packageName: String): String? {
        val info = getInstalledPackageInfoWithSigners(context.packageManager, packageName) ?: return null
        return info.versionName?.takeIf { it.isNotBlank() } ?: info.longVersionCode.toString()
    }

    private fun getInstalledPackageInfoWithSigners(pm: PackageManager, pkg: String): PackageInfo? = runCatching {
        val flags = PackageManager.GET_SIGNING_CERTIFICATES.toLong() or
            PackageManager.MATCH_DISABLED_COMPONENTS.toLong()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(flags))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(pkg, flags.toInt())
        }
    }.getOrNull()

    private fun getArchivePackageInfoWithSigners(pm: PackageManager, apkPath: String): PackageInfo? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(
                apkPath,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNING_CERTIFICATES)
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
            out += md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }
        return out
    }
}
