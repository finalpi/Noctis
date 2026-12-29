package io.github.noctis.model

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.util.Locale

data class GithubUpdateSource(
    val id: String,
    val packageName: String,
    val repo: String,
    val enabled: Boolean = true,
    val autoInstall: Boolean = true,
    val includePrerelease: Boolean = false,
    val assetRegex: String = "",
    val displayName: String = ""
) {
    val isSelfSource: Boolean
        get() = packageName == PolicyEngine.SELF_PACKAGE || id == SELF_SOURCE_ID

    companion object {
        const val SELF_SOURCE_ID = "self_noctis"
        const val SELF_REPO = "finalpi/Noctis"

        fun defaultSelfSource(): GithubUpdateSource = GithubUpdateSource(
            id = SELF_SOURCE_ID,
            packageName = PolicyEngine.SELF_PACKAGE,
            repo = SELF_REPO,
            enabled = true,
            autoInstall = true,
            includePrerelease = false,
            assetRegex = "",
            displayName = "Noctis"
        )
    }
}

data class GithubAutoUpdateConfig(
    val enabled: Boolean = false,
    val wifiOnly: Boolean = true,
    val intervalHours: Int = 12,
    val skipForeground: Boolean = true,
    val preserveFreezeState: Boolean = true,
    val includeSelfUpdate: Boolean = true,
    val sources: List<GithubUpdateSource> = emptyList()
) {
    fun effectiveSources(): List<GithubUpdateSource> {
        val cleaned = sources.filter { it.packageName.isNotBlank() && it.repo.isNotBlank() }
        if (!includeSelfUpdate) {
            return cleaned.filterNot { it.isSelfSource }
        }
        val existingSelf = cleaned.firstOrNull { it.isSelfSource }
        val others = cleaned.filterNot { it.isSelfSource }
        val selfSource = existingSelf ?: GithubUpdateSource.defaultSelfSource()
        return listOf(selfSource) + others
    }

    fun isPackageAuthorizedForSilentUpdate(packageName: String): Boolean {
        if (packageName.isBlank()) return false
        if (packageName == PolicyEngine.SELF_PACKAGE) return true
        if (PolicyEngine.isProtectedCorePackage(packageName)) return false
        return effectiveSources().any { it.enabled && it.packageName == packageName }
    }

    companion object {
        val ALLOWED_INTERVAL_HOURS = listOf(6, 12, 24, 48)
        const val MIN_INTERVAL_HOURS = 3
        const val MAX_INTERVAL_HOURS = 168
    }
}

enum class GithubUpdateStatus {
    IDLE,
    UP_TO_DATE,
    UPDATE_AVAILABLE,
    UPDATED,
    DEFERRED_FOREGROUND,
    BLOCKED_PREVENT_UPDATE,
    SIGNATURE_MISMATCH,
    NOT_INSTALLED,
    ERROR;

    companion object {
        fun fromName(raw: String?): GithubUpdateStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: IDLE
    }
}

data class GithubSourceRuntimeState(
    val sourceId: String,
    val etag: String = "",
    val lastCheckedAtMs: Long = 0L,
    val lastTagName: String = "",
    val lastAssetName: String = "",
    val lastAssetSizeBytes: Long = 0L,
    val lastReleaseUrl: String = "",
    val lastReleaseNotes: String = "",
    val installedVersionAtCheck: String = "",
    val fetchMode: String = "",
    val status: GithubUpdateStatus = GithubUpdateStatus.IDLE,
    val statusMessage: String = ""
)

data class GithubUpdateHistoryEntry(
    val timestampMs: Long,
    val packageName: String,
    val appLabel: String,
    val repo: String,
    val fromVersion: String,
    val toVersion: String,
    val tagName: String,
    val assetName: String,
    val success: Boolean,
    val message: String
)

data class PendingSelfUpdateMarker(
    val fromVersion: String,
    val fromVersionCode: Long,
    val targetTag: String,
    val targetVersion: String,
    val assetName: String,
    val releaseNotes: String,
    val timestampMs: Long
)

data class GithubReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long = 0L
)

data class GithubReleaseInfo(
    val repo: String,
    val tagName: String,
    val title: String,
    val releaseUrl: String,
    val releaseNotes: String,
    val publishedAt: String = "",
    val prerelease: Boolean = false,
    val assets: List<GithubReleaseAsset> = emptyList(),
    val fetchMode: String = "web"
)

data class GithubAtomReleaseEntry(
    val tagName: String,
    val title: String,
    val releaseUrl: String,
    val updated: String,
    val notes: String
)

data class GithubAssetMatchResult(
    val matchedApk: GithubReleaseAsset? = null,
    val companionSha256: GithubReleaseAsset? = null,
    val candidateApks: List<GithubReleaseAsset> = emptyList(),
    val reason: String = "",
    val error: String = ""
)

object GithubRepoParser {
    private val SEGMENT_REGEX = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,99}$")
    private val RESERVED_OWNERS = setOf(
        "settings", "issues", "pulls", "explore", "marketplace", "topics",
        "trending", "notifications", "login", "join", "orgs", "sponsors", "about"
    )

    /**
     * Normalizes user input such as:
     * - `finalpi/Noctis`
     * - `https://github.com/finalpi/Noctis`
     * - `https://github.com/finalpi/Noctis/releases/latest`
     * - `github.com/finalpi/Noctis.git`
     * into canonical `owner/repo`, or returns null if invalid.
     */
    fun normalize(raw: String): String? {
        var s = raw.trim()
        if (s.isBlank()) return null
        s = s.substringBefore('?').substringBefore('#').trim()
        s = s.removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
        if (s.startsWith("github.com/", ignoreCase = true)) {
            s = s.substring("github.com/".length)
        }
        s = s.trim('/')
        val parts = s.split('/').filter { it.isNotBlank() }
        if (parts.size < 2) return null
        val owner = parts[0].trim()
        val repo = parts[1].trim().removeSuffix(".git")
        if (owner.lowercase(Locale.ROOT) in RESERVED_OWNERS) return null
        if (!SEGMENT_REGEX.matches(owner) || !SEGMENT_REGEX.matches(repo)) return null
        return "$owner/$repo"
    }
}

/**
 * Pure web-first parser for GitHub Releases pages (zero GitHub API quota needed):
 * 1. `HEAD https://github.com/{repo}/releases/latest` -> 302 Location tag extraction
 * 2. `GET https://github.com/{repo}/releases/expanded_assets/{tag}` -> HTML asset & size parsing
 * 3. `GET https://github.com/{repo}/releases.atom` -> Atom XML feed for pre-releases & release notes
 * 4. Optional JSON API parser only as secondary fallback.
 */
object GithubWebReleaseParser {

    private val HREF_DOWNLOAD_REGEX = Regex(
        """href=["'](/[^"']+/releases/download/[^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val HUMAN_SIZE_REGEX = Regex(
        """(\d+(?:\.\d+)?)\s*(Bytes|B|KB|KiB|MB|MiB|GB|GiB)\b""",
        RegexOption.IGNORE_CASE
    )
    private val ENTRY_REGEX = Regex("""<entry\b[^>]*>(.*?)</entry>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val TAG_LINK_REGEX = Regex("""<link[^>]+href=["']([^"']*/releases/tag/([^"'?#]+))["']""", RegexOption.IGNORE_CASE)
    private val TITLE_REGEX = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val UPDATED_REGEX = Regex("""<updated[^>]*>(.*?)</updated>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val CONTENT_REGEX = Regex("""<content[^>]*>(.*?)</content>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
    private val MULTI_NEWLINE_REGEX = Regex("""\n{3,}""")

    fun parseRedirectTag(locationUrl: String): String? {
        val trimmed = locationUrl.trim()
        val after = trimmed.substringAfter("/releases/tag/", "")
            .substringBefore('?')
            .substringBefore('#')
            .trim()
        if (after.isBlank()) return null
        return runCatching { URLDecoder.decode(after, "UTF-8") }.getOrDefault(after)
    }

    fun parseExpandedAssetsHtml(html: String, repo: String): List<GithubReleaseAsset> {
        if (html.isBlank()) return emptyList()
        val expectedPrefix = "/${repo.trim('/')}/releases/download/"
        val seen = linkedSetOf<String>()
        val out = mutableListOf<GithubReleaseAsset>()
        val matches = HREF_DOWNLOAD_REGEX.findAll(html).toList()
        for (idx in matches.indices) {
            val m = matches[idx]
            val relPath = m.groupValues[1].trim()
            if (!relPath.startsWith(expectedPrefix, ignoreCase = true)) continue
            val fullUrl = "https://github.com$relPath"
            if (!seen.add(fullUrl)) continue

            val rawName = relPath.substringAfterLast('/').substringBefore('?').substringBefore('#')
            val decodedName = runCatching { URLDecoder.decode(rawName, "UTF-8") }.getOrDefault(rawName)
            if (decodedName.isBlank()) continue

            // Extract nearby size text between this anchor and the next download anchor (or 600 chars)
            val sliceStart = m.range.last + 1
            val nextStart = matches.getOrNull(idx + 1)?.range?.first ?: html.length
            val sliceEnd = minOf(nextStart, sliceStart + 800, html.length)
            val tail = if (sliceStart < sliceEnd) html.substring(sliceStart, sliceEnd) else ""
            val sizeBytes = parseHumanSizeToBytes(tail)

            out += GithubReleaseAsset(
                name = decodedName,
                downloadUrl = fullUrl,
                sizeBytes = sizeBytes
            )
        }
        return out
    }

    fun parseHumanSizeToBytes(snippet: String): Long {
        val m = HUMAN_SIZE_REGEX.find(snippet) ?: return 0L
        val num = m.groupValues[1].toDoubleOrNull() ?: return 0L
        val unit = m.groupValues[2].lowercase(Locale.ROOT)
        val factor = when (unit) {
            "b", "bytes" -> 1.0
            "kb", "kib" -> 1024.0
            "mb", "mib" -> 1024.0 * 1024.0
            "gb", "gib" -> 1024.0 * 1024.0 * 1024.0
            else -> 1.0
        }
        return (num * factor).toLong().coerceAtLeast(0L)
    }

    fun parseReleasesAtomXml(xml: String): List<GithubAtomReleaseEntry> {
        if (xml.isBlank()) return emptyList()
        val out = mutableListOf<GithubAtomReleaseEntry>()
        for (m in ENTRY_REGEX.findAll(xml)) {
            val block = m.groupValues[1]
            val linkMatch = TAG_LINK_REGEX.find(block) ?: continue
            val releaseUrl = decodeXmlEntities(linkMatch.groupValues[1].trim())
            val rawTag = linkMatch.groupValues[2].trim()
            val tagName = runCatching { URLDecoder.decode(rawTag, "UTF-8") }.getOrDefault(rawTag)
            if (tagName.isBlank()) continue

            val title = TITLE_REGEX.find(block)?.groupValues?.getOrNull(1)?.let(::stripHtmlAndDecode).orEmpty()
            val updated = UPDATED_REGEX.find(block)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            val rawContent = CONTENT_REGEX.find(block)?.groupValues?.getOrNull(1).orEmpty()
            val notes = stripHtmlAndDecode(rawContent).take(1200)

            out += GithubAtomReleaseEntry(
                tagName = tagName,
                title = title.ifBlank { tagName },
                releaseUrl = releaseUrl,
                updated = updated,
                notes = notes
            )
        }
        return out
    }

    fun parseApiReleaseJson(rawJson: String, repo: String): GithubReleaseInfo? {
        val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        return parseApiReleaseObject(obj, repo)
    }

    fun parseApiReleaseListJson(rawJson: String, repo: String, includePrerelease: Boolean): GithubReleaseInfo? {
        val arr = runCatching { JSONArray(rawJson) }.getOrNull() ?: return null
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (obj.optBoolean("draft", false)) continue
            if (!includePrerelease && obj.optBoolean("prerelease", false)) continue
            val parsed = parseApiReleaseObject(obj, repo) ?: continue
            if (parsed.assets.any { it.name.endsWith(".apk", ignoreCase = true) }) {
                return parsed
            }
        }
        // Fallback: return newest non-draft even if no APK asset so caller sees exact reason
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (obj.optBoolean("draft", false)) continue
            if (!includePrerelease && obj.optBoolean("prerelease", false)) continue
            parseApiReleaseObject(obj, repo)?.let { return it }
        }
        return null
    }

    private fun parseApiReleaseObject(obj: JSONObject, repo: String): GithubReleaseInfo? {
        val tagName = obj.optString("tag_name", "").trim()
        if (tagName.isBlank()) return null
        val assetsArr = obj.optJSONArray("assets")
        val assets = mutableListOf<GithubReleaseAsset>()
        if (assetsArr != null) {
            for (i in 0 until assetsArr.length()) {
                val a = assetsArr.optJSONObject(i) ?: continue
                val name = a.optString("name", "").trim()
                val url = a.optString("browser_download_url", "").trim()
                if (name.isNotBlank() && url.isNotBlank()) {
                    assets += GithubReleaseAsset(name = name, downloadUrl = url, sizeBytes = a.optLong("size", 0L))
                }
            }
        }
        return GithubReleaseInfo(
            repo = repo,
            tagName = tagName,
            title = obj.optString("name", "").trim().ifBlank { tagName },
            releaseUrl = obj.optString("html_url", "").trim()
                .ifBlank { "https://github.com/$repo/releases/tag/$tagName" },
            releaseNotes = obj.optString("body", "").trim().take(1200),
            publishedAt = obj.optString("published_at", "").trim(),
            prerelease = obj.optBoolean("prerelease", false),
            assets = assets,
            fetchMode = "api"
        )
    }

    fun stripHtmlAndDecode(raw: String): String {
        if (raw.isBlank()) return ""
        // First decode XML-escaped HTML (Atom content wraps HTML entities like &lt;li&gt;)
        val unescaped = decodeXmlEntities(raw)
        val withNewlines = unescaped
            .replace(Regex("""<\s*br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""</\s*(p|div|li|h[1-6]|tr)\s*>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""<\s*li[^>]*>""", RegexOption.IGNORE_CASE), "• ")
        val stripped = HTML_TAG_REGEX.replace(withNewlines, "")
        val decoded = decodeXmlEntities(stripped)
        return MULTI_NEWLINE_REGEX.replace(
            decoded.lines().joinToString("\n") { it.trim() },
            "\n\n"
        ).trim()
    }

    private fun decodeXmlEntities(s: String): String = s
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
}

/**
 * Intelligent APK asset selector supporting both:
 * 1. User-supplied custom regex (`assetRegex`, case-insensitive, with ABI tie-breaker when multiple match)
 * 2. Smart default matcher covering all mainstream Android GitHub naming conventions:
 *    - ABI tags (`arm64-v8a` / `aarch64` / `arm64` / `v8a` / `64bit`, `armeabi-v7a` / `armv7` / `v7a` / `32bit`,
 *      `x86_64` / `amd64` / `x64`, `x86` / `i686`, `universal` / `fat` / `all-abi` / no-ABI)
 *    - Form factor filtering (deprioritizes `tv` / `androidtv` / `wear` / `watch` / `car` / `vr`)
 *    - Build type preference (`release` / `signed` > `debug` / `nightly`, heavily penalizes `unsigned`)
 *    - Companion `.sha256` / `.sha256sum` automatic pairing.
 */
object GithubAssetMatcher {

    private val ARM64_REGEX = Regex("""(arm64[-_.]?v8a|aarch64|(?<![a-z0-9])arm64(?![a-z0-9])|(?<![a-z0-9])v8a(?![a-z0-9])|(?<![a-z0-9])arm64v8(?![a-z0-9])|(?<![a-z0-9])64bit(?![a-z0-9]))""", RegexOption.IGNORE_CASE)
    private val ARMEABI_V7A_REGEX = Regex("""(armeabi[-_.]?v7a|(?<![a-z0-9])armv7a?(?![a-z0-9])|(?<![a-z0-9])v7a(?![a-z0-9])|(?<![a-z0-9])32bit(?![a-z0-9])|(?<![a-z0-9])armeabi(?![a-z0-9]))""", RegexOption.IGNORE_CASE)
    private val X86_64_REGEX = Regex("""(x86[-_.]?64|(?<![a-z0-9])amd64(?![a-z0-9])|(?<![a-z0-9])x64(?![a-z0-9]))""", RegexOption.IGNORE_CASE)
    private val X86_REGEX = Regex("""((?<![a-z0-9])x86(?![-_.]?64)(?![a-z0-9])|(?<![a-z0-9])i[36]86(?![a-z0-9]))""", RegexOption.IGNORE_CASE)
    private val UNIVERSAL_REGEX = Regex("""(?<![a-z0-9])(universal|fat|all[-_.]?abi|multi[-_.]?abi|noarch|all)(?![a-z0-9])""", RegexOption.IGNORE_CASE)

    private val NON_PHONE_REGEX = Regex("""(android[-_.]?tv|(?<![a-z0-9])tv(?![a-z0-9])|(?<![a-z0-9])wear(?![a-z0-9])|wearos|(?<![a-z0-9])watch(?![a-z0-9])|automotive|(?<![a-z0-9])car(?![a-z0-9])|(?<![a-z0-9])vr(?![a-z0-9])|quest|fireos)""", RegexOption.IGNORE_CASE)
    private val UNSIGNED_REGEX = Regex("""(?<![a-z0-9])unsigned(?![a-z0-9])""", RegexOption.IGNORE_CASE)
    private val DEBUG_REGEX = Regex("""(?<![a-z0-9])(debug|dbg|test|alpha|canary|nightly|snapshot)(?![a-z0-9])""", RegexOption.IGNORE_CASE)
    private val RELEASE_REGEX = Regex("""(?<![a-z0-9])(release|stable|signed|prod|github|default|standard|official)(?![a-z0-9])""", RegexOption.IGNORE_CASE)
    private val ALT_FLAVOR_REGEX = Regex("""(?<![a-z0-9])(foss|libre|fdroid|gms|hms|lite|mini|beta|rc\d*)(?![a-z0-9])""", RegexOption.IGNORE_CASE)

    fun detectAbiTag(filename: String): String? {
        if (UNIVERSAL_REGEX.containsMatchIn(filename)) return "universal"
        val hasArm64 = ARM64_REGEX.containsMatchIn(filename)
        val hasArm32 = ARMEABI_V7A_REGEX.containsMatchIn(filename)
        val hasX8664 = X86_64_REGEX.containsMatchIn(filename)
        val hasX86 = X86_REGEX.containsMatchIn(filename)
        val count = listOf(hasArm64, hasArm32, hasX8664, hasX86).count { it }
        if (count > 1) return "universal"
        return when {
            hasArm64 -> "arm64-v8a"
            hasArm32 -> "armeabi-v7a"
            hasX8664 -> "x86_64"
            hasX86 -> "x86"
            else -> null
        }
    }

    fun selectBestApk(
        assets: List<GithubReleaseAsset>,
        deviceAbis: List<String> = listOf("arm64-v8a", "armeabi-v7a"),
        customRegex: String = ""
    ): GithubAssetMatchResult {
        val apkAssets = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
        if (apkAssets.isEmpty()) {
            return GithubAssetMatchResult(
                candidateApks = emptyList(),
                error = "该 Release 中未找到 .apk 文件（共 ${assets.size} 个附件）"
            )
        }

        val trimmedRegex = customRegex.trim()
        val pool: List<GithubReleaseAsset> = if (trimmedRegex.isNotBlank()) {
            val regex = try {
                Regex(trimmedRegex, RegexOption.IGNORE_CASE)
            } catch (e: Throwable) {
                return GithubAssetMatchResult(
                    candidateApks = apkAssets,
                    error = "自定义正则语法错误：${e.message ?: "无效表达式"}"
                )
            }
            val matched = apkAssets.filter { regex.containsMatchIn(it.name) }
            if (matched.isEmpty()) {
                return GithubAssetMatchResult(
                    candidateApks = apkAssets,
                    error = "自定义正则「$trimmedRegex」未匹配到任何 APK（共 ${apkAssets.size} 个 APK）"
                )
            }
            matched
        } else {
            apkAssets
        }

        val normalizedDeviceAbis = deviceAbis.map { it.lowercase(Locale.ROOT) }
        val scored = mutableListOf<Pair<GithubReleaseAsset, Int>>()

        for (asset in pool) {
            val name = asset.name
            val detectedAbi = detectAbiTag(name)
            val abiScore = when {
                detectedAbi == null -> 70
                detectedAbi == "universal" -> 72
                else -> {
                    val idx = normalizedDeviceAbis.indexOf(detectedAbi)
                    if (idx < 0) {
                        // Incompatible ABI: disqualify unless custom regex explicitly targeted ONLY incompatible assets
                        if (trimmedRegex.isBlank()) continue
                        -200
                    } else {
                        when (idx) {
                            0 -> 110
                            1 -> 45
                            else -> 25
                        }
                    }
                }
            }

            var score = abiScore
            if (UNSIGNED_REGEX.containsMatchIn(name)) score -= 120
            if (NON_PHONE_REGEX.containsMatchIn(name)) score -= 85
            if (DEBUG_REGEX.containsMatchIn(name)) score -= 30
            if (RELEASE_REGEX.containsMatchIn(name)) score += 10
            if (trimmedRegex.isBlank() && ALT_FLAVOR_REGEX.containsMatchIn(name)) score -= 4
            // Mild deterministic tie-breaker: prefer shorter, cleaner standard filenames
            score -= (name.length / 40)

            scored += asset to score
        }

        if (scored.isEmpty()) {
            return GithubAssetMatchResult(
                candidateApks = apkAssets,
                error = "没有适配当前设备架构（${deviceAbis.joinToString("/")}）的 APK，可在规则中配置自定义正则"
            )
        }

        val best = scored.maxBy { it.second }.first
        val sha256 = findCompanionSha256(best, assets, apkAssets.size)
        val reason = if (trimmedRegex.isNotBlank()) {
            "匹配自定义正则「$trimmedRegex」"
        } else {
            val abi = detectAbiTag(best.name)
            when {
                abi == null || abi == "universal" -> "智能匹配通用包"
                else -> "智能匹配本机架构 ($abi)"
            }
        }
        return GithubAssetMatchResult(
            matchedApk = best,
            companionSha256 = sha256,
            candidateApks = apkAssets,
            reason = reason
        )
    }

    fun findCompanionSha256(
        apk: GithubReleaseAsset,
        allAssets: List<GithubReleaseAsset>,
        apkCount: Int
    ): GithubReleaseAsset? {
        val exact1 = "${apk.name}.sha256"
        val exact2 = "${apk.name}.sha256sum"
        val base = apk.name.removeSuffix(".apk").removeSuffix(".APK")
        val exact3 = "$base.sha256"
        allAssets.firstOrNull {
            it.name.equals(exact1, ignoreCase = true) ||
                it.name.equals(exact2, ignoreCase = true) ||
                it.name.equals(exact3, ignoreCase = true)
        }?.let { return it }

        if (apkCount == 1) {
            return allAssets.firstOrNull {
                it.name.endsWith(".sha256", ignoreCase = true) ||
                    it.name.endsWith(".sha256sum", ignoreCase = true)
            }
        }
        return null
    }
}
