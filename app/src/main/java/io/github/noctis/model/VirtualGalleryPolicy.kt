package io.github.noctis.model

/**
 * Pure policy & SQLite strict-grammar filter generator for Global Virtual Gallery
 * (hooked inside Android MediaProvider). Shared across MediaProviderHook, UI, and JVM tests.
 */
object VirtualGalleryPolicy {

    const val VIRTUAL_ALBUM_FOLDER = "Pictures/NoctisShare"

    val DEFAULT_ALLOWED_FOLDERS: Set<String> = linkedSetOf(
        VIRTUAL_ALBUM_FOLDER,
        "Pictures/Screenshots",
        "DCIM/Screenshots"
    )

    val COMMON_FOLDER_PRESETS: List<Pair<String, String>> = listOf(
        VIRTUAL_ALBUM_FOLDER to "Noctis 虚拟相册 (Pictures/NoctisShare)",
        "Pictures/Screenshots" to "截图 (Pictures/Screenshots)",
        "DCIM/Screenshots" to "截图 (DCIM/Screenshots)",
        "Pictures/WeiXin" to "微信保存 (Pictures/WeiXin)",
        "Pictures/WeChat" to "微信保存 (Pictures/WeChat)",
        "Pictures/QQ" to "QQ 保存 (Pictures/QQ)",
        "DCIM/Camera" to "相机原图 (DCIM/Camera)",
        "Download" to "下载目录 (Download)"
    )

    /** System gallery, camera, document picker, and media infrastructure packages always exempt. */
    val BUILTIN_EXEMPT_PACKAGES: Set<String> = setOf(
        "android",
        "com.android.systemui",
        "com.android.shell",
        "com.android.providers.media",
        "com.android.providers.media.module",
        "com.google.android.providers.media.module",
        "com.android.documentsui",
        "com.google.android.documentsui",
        "com.android.gallery3d",
        "com.google.android.apps.photos",
        "com.miui.gallery",
        "com.coloros.gallery3d",
        "com.oneplus.gallery",
        "com.vivo.gallery",
        "com.sec.android.gallery3d",
        "com.huawei.photos",
        "com.hihonor.photos",
        "com.meizu.media.gallery",
        "com.nothing.gallery",
        "com.android.camera",
        "com.android.camera2",
        "com.google.android.GoogleCamera",
        "com.oplus.camera",
        "com.oneplus.camera",
        "com.miui.camera",
        "com.sec.android.app.camera",
        "com.android.fileexplorer",
        "com.mi.android.globalFileexplorer",
        "com.google.android.apps.nbu.files",
        PolicyEngine.SELF_PACKAGE
    )

    data class SqlFilterClause(
        val selection: String,
        val selectionArgs: List<String>
    )

    fun normalizeFolderPath(raw: String): String {
        val cleaned = raw.trim()
            .replace('\\', '/')
            .replace(Regex("^/storage/emulated/\\d+/"), "")
            .removePrefix("/sdcard/")
            .trim('/')
        return cleaned
    }

    /**
     * Checks whether [relDir] (relative to /storage/emulated/<user>/) is inside an allowed folder
     * OR is a parent directory of an allowed folder (so directory traversal to reach Pictures/Screenshots works).
     */
    fun isAllowedOrAncestorFolder(config: NoctisConfig, relDir: String): Boolean {
        val norm = normalizeFolderPath(relDir).lowercase()
        if (norm.isEmpty()) return true // root /storage/emulated/0
        for (rawAllowed in config.virtualGalleryAllowedFolders) {
            val allowed = normalizeFolderPath(rawAllowed).lowercase()
            if (allowed.isEmpty()) continue
            if (norm == allowed || norm.startsWith("$allowed/") || allowed.startsWith("$norm/")) {
                return true
            }
        }
        return false
    }

    /**
     * Checks whether [relDir] is a photo/video album directory that should be hidden in FUSE
     * when not in [NoctisConfig.virtualGalleryAllowedFolders]. Never touches Android/data or root.
     */
    fun isRestrictedMediaAlbumForFuse(config: NoctisConfig, relDir: String): Boolean {
        val norm = normalizeFolderPath(relDir).lowercase()
        if (norm.isEmpty()) return false
        if (norm.startsWith("android/")) return false
        val inMediaRoot = norm.startsWith("dcim/") || norm.startsWith("pictures/") || norm.startsWith("movies/")
        if (!inMediaRoot) return false
        return !isAllowedOrAncestorFolder(config, norm)
    }

    fun tempFilenamesInFolder(
        config: NoctisConfig,
        callingPkg: String,
        relDir: String,
        nowMs: Long = System.currentTimeMillis()
    ): List<String> {
        val normDir = normalizeFolderPath(relDir).lowercase()
        if (normDir.isEmpty()) return emptyList()
        return config.virtualGalleryTempItems
            .asSequence()
            .filter { it.isActive(nowMs) && (it.targetPackage.isBlank() || it.targetPackage == callingPkg) }
            .mapNotNull { item ->
                val p = normalizeFolderPath(item.path)
                val parent = p.substringBeforeLast('/', "").lowercase()
                val name = item.displayName.ifBlank { p.substringAfterLast('/') }
                if (parent == normDir && name.isNotBlank()) name else null
            }
            .distinct()
            .toList()
    }

    fun shouldIsolateCaller(
        config: NoctisConfig,
        callingUid: Int,
        callingPkg: String?,
        isSystemApp: Boolean
    ): Boolean {
        if (!config.virtualGalleryEnabled) return false
        if (callingUid < 10000) return false
        if (callingPkg.isNullOrBlank()) return false
        if (callingPkg in BUILTIN_EXEMPT_PACKAGES || PolicyEngine.isProtectedCorePackage(callingPkg)) return false

        val userId = callingUid / 100000
        val target = UserPkg(userId, callingPkg)
        return if (config.virtualGalleryGlobalMode) {
            if (isSystemApp) false else target !in config.virtualGalleryWhitelistPkgs
        } else {
            target in config.virtualGalleryTargetPkgs
        }
    }

    /**
     * Identifies MediaStore collection URIs whose photo/video rows should be scoped to the Virtual Gallery.
     * Deliberately skips internal, audio, downloads, and Android's own Photo Picker URIs.
     */
    fun classifyMediaUri(uriString: String?): MediaUriKind {
        if (uriString.isNullOrBlank()) return MediaUriKind.IGNORE
        val lower = uriString.lowercase()
        if (!lower.startsWith("content://")) return MediaUriKind.IGNORE
        val withoutScheme = lower.removePrefix("content://")
        val authority = withoutScheme.substringBefore('/')
        val isMediaAuthority = authority == "media" || authority.endsWith("@media")
        if (!isMediaAuthority) return MediaUriKind.IGNORE
        val path = "/" + withoutScheme.substringAfter('/', "")
        if (path.contains("/picker") || path.contains("/internal/") || path.contains("/audio/")) {
            return MediaUriKind.IGNORE
        }
        if (!path.contains("/external")) return MediaUriKind.IGNORE
        return when {
            path.contains("/images/") || path.endsWith("/images") -> MediaUriKind.IMAGES_OR_VIDEO
            path.contains("/video/") || path.endsWith("/video") -> MediaUriKind.IMAGES_OR_VIDEO
            path.contains("/files") -> MediaUriKind.FILES_TABLE
            else -> MediaUriKind.IGNORE
        }
    }

    enum class MediaUriKind {
        IGNORE,
        IMAGES_OR_VIDEO,
        FILES_TABLE
    }

    /**
     * Generates a strict-grammar-safe parameterized SQL WHERE predicate for MediaProvider.
     * When [strictSafeOnly] is true, avoids `_data` and `owner_package_name` columns as an
     * automatic fallback for strict-column OEM MediaProvider builds.
     */
    fun buildSqlFilter(
        config: NoctisConfig,
        callingPkg: String,
        uriKind: MediaUriKind,
        nowMs: Long = System.currentTimeMillis(),
        strictSafeOnly: Boolean = false
    ): SqlFilterClause {
        val clauses = mutableListOf<String>()
        val args = mutableListOf<String>()

        // 1. Globally allowed folders (e.g. Pictures/Screenshots, DCIM/Screenshots)
        for (rawFolder in config.virtualGalleryAllowedFolders) {
            val folder = normalizeFolderPath(rawFolder)
            if (folder.isEmpty()) continue
            clauses += "relative_path LIKE ?"
            args += "$folder/%"
            if (!strictSafeOnly) {
                clauses += "_data LIKE ?"
                args += "%/$folder/%"
            }
        }

        // 2. Active temporary shared single/multi photos (zero-copy by _id or _data)
        val activeTemps = config.virtualGalleryTempItems.filter { item ->
            item.isActive(nowMs) && (item.targetPackage.isBlank() || item.targetPackage == callingPkg)
        }
        for (item in activeTemps) {
            if (item.mediaId > 0L) {
                clauses += "_id = ?"
                args += item.mediaId.toString()
            }
            if (!strictSafeOnly && item.path.isNotBlank()) {
                clauses += "_data = ?"
                args += item.path
            }
        }

        // 3. Optionally allow app to see photos it created/saved itself
        if (!strictSafeOnly && config.virtualGalleryAllowSelfOwned && callingPkg.isNotBlank()) {
            clauses += "owner_package_name = ?"
            args += callingPkg
        }

        val allowedPredicate = if (clauses.isEmpty()) {
            // Strict-grammar-safe always-false predicate (column on LHS, bound arg on RHS)
            args += "-1"
            "_id = ?"
        } else {
            clauses.joinToString(" OR ")
        }

        // For MediaStore.Files, only restrict images (media_type=1) and videos (media_type=3)
        // so documents/APKs/audio files are unaffected.
        val finalSelection = if (uriKind == MediaUriKind.FILES_TABLE) {
            "(media_type != 1 AND media_type != 3) OR ($allowedPredicate)"
        } else {
            allowedPredicate
        }

        return SqlFilterClause(finalSelection, args)
    }

    /**
     * Escapes a string literal safely for SQLite single-quoted string constants.
     */
    fun escapeSqlLiteral(value: String): String = "'${value.replace("'", "''")}'"

    /**
     * When MediaProvider queries a JOIN (e.g. `files LEFT OUTER JOIN ...`), unqualified `_id` or `_data`
     * would throw `ambiguous column name`. Returns `"<firstTable>."` for JOINs, or `""` for single tables.
     */
    fun extractPrimaryTablePrefix(tables: String): String {
        val lower = tables.trim().lowercase()
        if (!lower.contains(" join ")) return ""
        val first = lower.substringBefore(' ').substringBefore(',').trim()
        return if (first.isNotEmpty() && first.all { it.isLetterOrDigit() || it == '_' }) "$first." else ""
    }

    /**
     * Builds a trusted internal SQL WHERE clause for `SQLiteQueryBuilder.appendWhereStandalone(...)`.
     * Runs inside MediaProvider's trusted `mWhereClause`, completely bypassing user-selection
     * `SecurityException` / `strictGrammar` rejections and preserving app `GROUP BY` / `LIMIT` clauses.
     */
    fun buildStandaloneWhereClause(
        config: NoctisConfig,
        callingPkg: String,
        uriKind: MediaUriKind,
        nowMs: Long = System.currentTimeMillis(),
        tablePrefix: String = ""
    ): String {
        val p = tablePrefix
        val clauses = mutableListOf<String>()

        // 1. Globally allowed folders (plus always allow Pictures/NoctisShare when any mirrored temp item is active)
        val activeTemps = config.virtualGalleryTempItems.filter { item ->
            item.isActive(nowMs) && (item.targetPackage.isBlank() || item.targetPackage == callingPkg)
        }
        val effectiveFolders = linkedSetOf<String>().apply {
            addAll(config.virtualGalleryAllowedFolders)
            if (activeTemps.any { it.mirrorPath.isNotBlank() || it.mirrorUriString.isNotBlank() }) {
                add(VIRTUAL_ALBUM_FOLDER)
            }
        }
        for (rawFolder in effectiveFolders) {
            val folder = normalizeFolderPath(rawFolder)
            if (folder.isEmpty()) continue
            clauses += "${p}relative_path = ${escapeSqlLiteral("$folder/")}"
            clauses += "${p}relative_path = ${escapeSqlLiteral(folder)}"
            clauses += "${p}relative_path LIKE ${escapeSqlLiteral("$folder/%")}"
            clauses += "${p}_data LIKE ${escapeSqlLiteral("%/$folder/%")}"
        }

        // 2. Active temporary shared single/multi photos (matches real _id, normalized picker _id, _data, mirrorPath, and real _display_name)
        val idSet = linkedSetOf<Long>()
        for (item in activeTemps) {
            if (item.mediaId > 0L) {
                idSet += item.mediaId
                if (item.mediaId >= 1_000_000_000L) {
                    val localId = item.mediaId % 1_000_000_000L
                    if (localId > 0L) idSet += localId
                }
            }
            if (item.path.isNotBlank() && !item.path.contains("/.transforms/synthetic/picker/")) {
                clauses += "${p}_data = ${escapeSqlLiteral(item.path)}"
            }
            if (item.mirrorPath.isNotBlank()) {
                clauses += "${p}_data = ${escapeSqlLiteral(item.mirrorPath)}"
            }
            val name = item.displayName.trim()
            if (name.isNotBlank() && !isSyntheticPickerName(name)) {
                clauses += "${p}_display_name = ${escapeSqlLiteral(name)}"
            }
        }
        if (idSet.isNotEmpty()) {
            clauses += "${p}_id IN (${idSet.joinToString(",")})"
        }

        // 3. Optionally allow app to see photos it created/saved itself
        if (config.virtualGalleryAllowSelfOwned && callingPkg.isNotBlank()) {
            clauses += "${p}owner_package_name = ${escapeSqlLiteral(callingPkg)}"
        }

        val allowedPredicate = if (clauses.isEmpty()) {
            "${p}_id = -1"
        } else {
            clauses.joinToString(" OR ")
        }

        return if (uriKind == MediaUriKind.FILES_TABLE) {
            "(${p}media_type != 1 AND ${p}media_type != 3) OR ($allowedPredicate)"
        } else {
            allowedPredicate
        }
    }

    private fun isSyntheticPickerName(name: String): Boolean {
        val base = name.substringBeforeLast('.')
        return base.isNotEmpty() && base.all { it.isDigit() }
    }

    fun mergeSelection(
        existingSelection: String?,
        existingArgs: Array<String>?,
        filter: SqlFilterClause
    ): Pair<String, Array<String>> {
        val mergedSelection = if (existingSelection.isNullOrBlank()) {
            "(${filter.selection})"
        } else {
            "($existingSelection) AND (${filter.selection})"
        }
        val mergedArgs = ArrayList<String>((existingArgs?.size ?: 0) + filter.selectionArgs.size).apply {
            existingArgs?.let { addAll(it) }
            addAll(filter.selectionArgs)
        }
        return mergedSelection to mergedArgs.toTypedArray()
    }
}
