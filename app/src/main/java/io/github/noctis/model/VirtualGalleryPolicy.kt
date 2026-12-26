package io.github.noctis.model

/**
 * Pure policy & SQLite strict-grammar filter generator for Global Virtual Gallery
 * (hooked inside Android MediaProvider). Shared across MediaProviderHook, UI, and JVM tests.
 */
object VirtualGalleryPolicy {

    val DEFAULT_ALLOWED_FOLDERS: Set<String> = linkedSetOf(
        "Pictures/Screenshots",
        "DCIM/Screenshots"
    )

    val COMMON_FOLDER_PRESETS: List<Pair<String, String>> = listOf(
        "Pictures/Screenshots" to "截图 (Pictures/Screenshots)",
        "DCIM/Screenshots" to "截图 (DCIM/Screenshots)",
        "Pictures/NoctisShare" to "Noctis 临时目录",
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
            .removePrefix("/storage/emulated/0/")
            .removePrefix("/sdcard/")
            .trim('/')
        return cleaned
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
        if (!lower.startsWith("content://media/")) return MediaUriKind.IGNORE
        if (lower.contains("/picker") || lower.contains("/internal/") || lower.contains("/audio/")) {
            return MediaUriKind.IGNORE
        }
        if (!lower.contains("/external")) return MediaUriKind.IGNORE
        return when {
            lower.contains("/images/") || lower.endsWith("/images") -> MediaUriKind.IMAGES_OR_VIDEO
            lower.contains("/video/") || lower.endsWith("/video") -> MediaUriKind.IMAGES_OR_VIDEO
            lower.contains("/files") -> MediaUriKind.FILES_TABLE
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
