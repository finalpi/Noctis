package io.github.noctis.ui

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import io.github.noctis.model.VirtualGalleryPolicy
import io.github.noctis.model.VirtualGalleryTempItem
import io.github.noctis.root.RootShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class VirtualGalleryPreviewItem(
    val key: String,
    val contentUri: Uri,
    val displayName: String,
    val subtitle: String,
    val isVideo: Boolean = false,
    val tempItem: VirtualGalleryTempItem? = null
)

/**
 * Loads thumbnails and folder media items for the Virtual Gallery visual browser.
 * Noctis itself is exempt from its own MediaProvider isolation, so it can display
 * real thumbnails for both allowed folders (e.g. Screenshots) and temporarily shared photos.
 */
object VirtualGalleryMediaHelper {

    private val thumbCache = LruCache<String, ImageBitmap>(120)

    fun resolveBestUriForTemp(item: VirtualGalleryTempItem): Uri? {
        if (item.mirrorUriString.isNotBlank()) {
            runCatching { Uri.parse(item.mirrorUriString) }.getOrNull()?.let { return it }
        }
        if (item.uriString.isNotBlank()) {
            runCatching { Uri.parse(item.uriString) }.getOrNull()?.let { return it }
        }
        if (item.mediaId > 0L) {
            val isVid = isVideoName(item.displayName)
            val base = if (isVid) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            return ContentUris.withAppendedId(base, item.mediaId)
        }
        if (item.path.isNotBlank()) {
            return Uri.fromFile(File(item.path))
        }
        return null
    }

    private fun isVideoName(name: String): Boolean =
        name.endsWith(".mp4", true) ||
            name.endsWith(".mkv", true) ||
            name.endsWith(".mov", true) ||
            name.endsWith(".webm", true) ||
            name.endsWith(".3gp", true)

    /**
     * Exposes a temporary photo/video inside the dedicated real album `Pictures/NoctisShare`
     * so WeChat, Telegram, and EVERY third-party app immediately sees a dedicated "NoctisShare"
     * album containing ONLY the shared items:
     * 1. If Root is available and the real `/storage/emulated/0/...` path is known: creates a true
     *    zero-copy Linux hardlink (`ln`) on `/data/media/0` and scans it into MediaStore.
     * 2. Otherwise (Pure-LSP zero-Root default): writes a clean MediaStore mirror owned by Noctis
     *    inside `Pictures/NoctisShare/` that is silently deleted on revoke/expiry without touching originals.
     */
    suspend fun mirrorToVirtualAlbum(
        context: Context,
        item: VirtualGalleryTempItem,
        tryHardlinkWithRoot: Boolean = false
    ): VirtualGalleryTempItem = withContext(Dispatchers.IO) {
        if (item.mirrorUriString.isNotBlank() || item.mirrorPath.isNotBlank()) return@withContext item

        val rawName = item.displayName.ifBlank {
            item.path.substringAfterLast('/').ifBlank { "photo_${item.mediaId}.jpg" }
        }.replace(Regex("[^a-zA-Z0-9._\\-\\u4e00-\\u9fa5]"), "_")
        val uniqueName = "noctis_${System.currentTimeMillis() % 100000}_$rawName"

        // Resolve real filesystem path for optional Root hardlink `ln`
        val resolvedSrcPath = resolveRealDataPath(context, item)

        if (tryHardlinkWithRoot && !resolvedSrcPath.isNullOrBlank() && resolvedSrcPath.startsWith("/storage/emulated/0/")) {
            val rel = resolvedSrcPath.removePrefix("/storage/emulated/0/")
            val lowerSrc = "/data/media/0/$rel"
            val lowerDir = "/data/media/0/${VirtualGalleryPolicy.VIRTUAL_ALBUM_FOLDER}"
            val lowerDst = "$lowerDir/$uniqueName"
            val publicDst = "/storage/emulated/0/${VirtualGalleryPolicy.VIRTUAL_ALBUM_FOLDER}/$uniqueName"
            val res = RootShell.exec(
                "mkdir -p ${RootShell.quoteArg(lowerDir)} && ln -f ${RootShell.quoteArg(lowerSrc)} ${RootShell.quoteArg(lowerDst)}",
                timeoutSeconds = 8
            )
            if (res.isSuccess) {
                runCatching { MediaScannerConnection.scanFile(context, arrayOf(publicDst), null, null) }
                return@withContext item.copy(
                    path = item.path.ifBlank { resolvedSrcPath },
                    mirrorPath = publicDst,
                    mirrorMode = "ln"
                )
            }
        }

        // Zero-Root MediaStore mirror into Pictures/NoctisShare/
        val srcUri = resolveBestUriForTemp(item) ?: return@withContext item
        val mime = runCatching { context.contentResolver.getType(srcUri) }.getOrNull().orEmpty()
        val isVideo = mime.startsWith("video/") || isVideoName(rawName)
        val collection = if (isVideo) {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, uniqueName)
            if (mime.isNotBlank()) put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${VirtualGalleryPolicy.VIRTUAL_ALBUM_FOLDER}/")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }

        val insertedUri = runCatching { context.contentResolver.insert(collection, values) }.getOrNull()
            ?: return@withContext item

        val copied = runCatching {
            context.contentResolver.openInputStream(srcUri)?.use { input ->
                context.contentResolver.openOutputStream(insertedUri)?.use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                    true
                } ?: false
            } ?: false
        }.getOrDefault(false)

        if (!copied) {
            runCatching { context.contentResolver.delete(insertedUri, null, null) }
            return@withContext item
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                context.contentResolver.update(insertedUri, done, null, null)
            }
        }

        val mirrorDataPath = runCatching {
            context.contentResolver.query(
                insertedUri,
                arrayOf(MediaStore.MediaColumns.DATA),
                null,
                null,
                null
            )?.use { c ->
                if (c.moveToFirst()) c.getString(0).orEmpty() else ""
            }.orEmpty()
        }.getOrDefault("")

        item.copy(
            mirrorUriString = insertedUri.toString(),
            mirrorPath = mirrorDataPath.ifBlank { "/storage/emulated/0/${VirtualGalleryPolicy.VIRTUAL_ALBUM_FOLDER}/$uniqueName" },
            mirrorMode = "mirror"
        )
    }

    /**
     * Safely deletes ONLY the mirrored/hardlinked entry inside `Pictures/NoctisShare/`.
     * NEVER touches the original photo in DCIM/Camera or elsewhere.
     */
    suspend fun deleteMirrorFromVirtualAlbum(
        context: Context,
        item: VirtualGalleryTempItem,
        rootAvailable: Boolean = false
    ) = withContext(Dispatchers.IO) {
        if (item.mirrorUriString.isNotBlank()) {
            runCatching {
                context.contentResolver.delete(Uri.parse(item.mirrorUriString), null, null)
            }
        }
        val mp = item.mirrorPath
        if (mp.isNotBlank() && mp.contains("/${VirtualGalleryPolicy.VIRTUAL_ALBUM_FOLDER}/")) {
            val f = File(mp)
            runCatching { if (f.exists()) f.delete() }
            if (rootAvailable) {
                val lowerPath = mp.replaceFirst("/storage/emulated/0/", "/data/media/0/")
                RootShell.exec("rm -f ${RootShell.quoteArg(lowerPath)}", timeoutSeconds = 6)
            }
            runCatching {
                context.contentResolver.delete(
                    MediaStore.Files.getContentUri("external"),
                    "${MediaStore.MediaColumns.DATA} = ?",
                    arrayOf(mp)
                )
            }
        }
    }

    /**
     * Purges any remaining mirrored files created by Noctis inside `Pictures/NoctisShare/`.
     */
    suspend fun purgeAllOwnedMirrorsInVirtualAlbum(context: Context) = withContext(Dispatchers.IO) {
        val rel = "${VirtualGalleryPolicy.VIRTUAL_ALBUM_FOLDER}/"
        for (col in listOf(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)) {
            runCatching {
                context.contentResolver.delete(
                    col,
                    "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND (${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ? OR ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?)",
                    arrayOf(rel, "noctis_%", "ss_%")
                )
            }
        }
    }

    /**
     * Syncs recent screenshots from `Pictures/Screenshots` and `DCIM/Screenshots` into the
     * dedicated `Pictures/NoctisShare` album (hardlink `ln` when Root is available, zero-Root
     * MediaStore mirror otherwise), skipping already-synced filenames to prevent duplicates.
     */
    suspend fun syncScreenshotsToVirtualAlbum(
        context: Context,
        tryHardlinkWithRoot: Boolean = false,
        limit: Int = 60
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val existingNames = hashSetOf<String>()
        val relVirtual = "${VirtualGalleryPolicy.VIRTUAL_ALBUM_FOLDER}/"
        runCatching {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                "${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
                arrayOf(relVirtual),
                null
            )?.use { c ->
                while (c.moveToNext()) {
                    c.getString(0)?.takeIf { it.isNotBlank() }?.let { existingNames += it }
                }
            }
        }

        val screenshotFolders = listOf("Pictures/Screenshots", "DCIM/Screenshots")
        val sel = screenshotFolders.joinToString(" OR ") {
            "${MediaStore.MediaColumns.RELATIVE_PATH} = ? OR ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
        }
        val args = screenshotFolders.flatMap { listOf("$it/", "$it/%") }.toTypedArray()

        var added = 0
        var skipped = 0
        runCatching {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf(
                    MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.DATA,
                    MediaStore.MediaColumns.MIME_TYPE
                ),
                sel,
                args,
                "${MediaStore.MediaColumns.DATE_ADDED} DESC"
            )?.use { c ->
                val idIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameIdx = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val dataIdx = c.getColumnIndex(MediaStore.MediaColumns.DATA)
                val mimeIdx = c.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                var count = 0
                while (c.moveToNext() && count < limit) {
                    count++
                    val id = c.getLong(idIdx)
                    val origName = if (nameIdx >= 0) c.getString(nameIdx).orEmpty() else "shot_$id.png"
                    val cleanName = origName.replace(Regex("[^a-zA-Z0-9._\\-\\u4e00-\\u9fa5]"), "_")
                    val targetName = "ss_$cleanName"
                    if (targetName in existingNames) {
                        skipped++
                        continue
                    }
                    val srcPath = if (dataIdx >= 0) c.getString(dataIdx).orEmpty() else ""
                    val mime = if (mimeIdx >= 0) c.getString(mimeIdx).orEmpty() else "image/png"

                    var synced = false
                    if (tryHardlinkWithRoot && srcPath.startsWith("/storage/emulated/0/")) {
                        val rel = srcPath.removePrefix("/storage/emulated/0/")
                        val lowerSrc = "/data/media/0/$rel"
                        val lowerDir = "/data/media/0/${VirtualGalleryPolicy.VIRTUAL_ALBUM_FOLDER}"
                        val lowerDst = "$lowerDir/$targetName"
                        val publicDst = "/storage/emulated/0/${VirtualGalleryPolicy.VIRTUAL_ALBUM_FOLDER}/$targetName"
                        val res = RootShell.exec(
                            "mkdir -p ${RootShell.quoteArg(lowerDir)} && ln -f ${RootShell.quoteArg(lowerSrc)} ${RootShell.quoteArg(lowerDst)}",
                            timeoutSeconds = 6
                        )
                        if (res.isSuccess) {
                            runCatching { MediaScannerConnection.scanFile(context, arrayOf(publicDst), null, null) }
                            synced = true
                        }
                    }

                    if (!synced) {
                        val srcUri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                        val values = ContentValues().apply {
                            put(MediaStore.MediaColumns.DISPLAY_NAME, targetName)
                            if (mime.isNotBlank()) put(MediaStore.MediaColumns.MIME_TYPE, mime)
                            put(MediaStore.MediaColumns.RELATIVE_PATH, relVirtual)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                put(MediaStore.MediaColumns.IS_PENDING, 1)
                            }
                        }
                        val dstUri = runCatching {
                            context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        }.getOrNull()
                        if (dstUri != null) {
                            val copied = runCatching {
                                context.contentResolver.openInputStream(srcUri)?.use { input ->
                                    context.contentResolver.openOutputStream(dstUri)?.use { output ->
                                        input.copyTo(output, bufferSize = 64 * 1024)
                                        true
                                    } ?: false
                                } ?: false
                            }.getOrDefault(false)
                            if (copied) {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                    runCatching {
                                        val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                                        context.contentResolver.update(dstUri, done, null, null)
                                    }
                                }
                                synced = true
                            } else {
                                runCatching { context.contentResolver.delete(dstUri, null, null) }
                            }
                        }
                    }
                    if (synced) {
                        existingNames += targetName
                        added++
                    }
                }
            }
        }
        added to skipped
    }

    private fun resolveRealDataPath(context: Context, item: VirtualGalleryTempItem): String? {
        if (item.path.startsWith("/storage/emulated/0/") && !item.path.contains("/.transforms/synthetic/picker/")) {
            return item.path
        }
        if (item.mediaId > 0L) {
            for (col in listOf(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)) {
                val found = runCatching {
                    context.contentResolver.query(
                        ContentUris.withAppendedId(col, item.mediaId),
                        arrayOf(MediaStore.MediaColumns.DATA),
                        null,
                        null,
                        null
                    )?.use { c ->
                        if (c.moveToFirst()) c.getString(0)?.takeIf { it.startsWith("/storage/emulated/0/") } else null
                    }
                }.getOrNull()
                if (found != null) return found
            }
        }
        return null
    }

    suspend fun loadThumbnail(context: Context, uri: Uri, mediaIdFallback: Long = -1L, sizePx: Int = 280): ImageBitmap? {
        val cacheKey = "${uri}_$sizePx"
        thumbCache.get(cacheKey)?.let { return it }
        return withContext(Dispatchers.IO) {
            thumbCache.get(cacheKey)?.let { return@withContext it }
            val bmp = decodeThumbBitmap(context, uri, sizePx)
                ?: if (mediaIdFallback > 0L) {
                    val imgUri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, mediaIdFallback)
                    decodeThumbBitmap(context, imgUri, sizePx)
                        ?: decodeThumbBitmap(
                            context,
                            ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, mediaIdFallback),
                            sizePx
                        )
                } else null
            val imageBmp = bmp?.asImageBitmap()
            if (imageBmp != null) thumbCache.put(cacheKey, imageBmp)
            imageBmp
        }
    }

    suspend fun loadFullPreview(context: Context, uri: Uri, mediaIdFallback: Long = -1L): ImageBitmap? =
        withContext(Dispatchers.IO) {
            val bmp = decodeScaledBitmap(context, uri, 1280)
                ?: decodeThumbBitmap(context, uri, 960)
                ?: if (mediaIdFallback > 0L) {
                    decodeScaledBitmap(
                        context,
                        ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, mediaIdFallback),
                        1280
                    )
                } else null
            bmp?.asImageBitmap()
        }

    private fun decodeThumbBitmap(context: Context, uri: Uri, sizePx: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uri.scheme == "content") {
            runCatching {
                context.contentResolver.loadThumbnail(uri, Size(sizePx, sizePx), null)
            }.getOrNull()?.let { return it }
        }
        return decodeScaledBitmap(context, uri, sizePx)
    }

    private fun decodeScaledBitmap(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            }
        }.getOrNull()
    }

    /**
     * Queries photos & videos currently inside the user's allowed Virtual Gallery folders
     * (e.g. Pictures/Screenshots, DCIM/Screenshots), newest first.
     */
    suspend fun queryAllowedFolderMedia(
        context: Context,
        allowedFolders: Set<String>,
        limit: Int = 90
    ): List<VirtualGalleryPreviewItem> = withContext(Dispatchers.IO) {
        val normalized = allowedFolders
            .map { VirtualGalleryPolicy.normalizeFolderPath(it) }
            .filter { it.isNotBlank() }
        if (normalized.isEmpty()) return@withContext emptyList()

        val clauses = mutableListOf<String>()
        val args = mutableListOf<String>()
        for (folder in normalized) {
            clauses += "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
            args += "$folder/%"
            clauses += "${MediaStore.MediaColumns.RELATIVE_PATH} = ?"
            args += "$folder/"
        }
        val selection = clauses.joinToString(" OR ")
        val selectionArgs = args.toTypedArray()

        val collected = mutableListOf<Pair<Long, VirtualGalleryPreviewItem>>()

        fun queryCollection(collectionUri: Uri, isVideo: Boolean) {
            val projection = arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.RELATIVE_PATH,
                MediaStore.MediaColumns.DATE_ADDED
            )
            runCatching {
                context.contentResolver.query(
                    collectionUri,
                    projection,
                    selection,
                    selectionArgs,
                    "${MediaStore.MediaColumns.DATE_ADDED} DESC"
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                    val relIdx = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                    val dateIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
                    var count = 0
                    while (cursor.moveToNext() && count < limit) {
                        val id = cursor.getLong(idIdx)
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else "#$id"
                        val rel = if (relIdx >= 0) cursor.getString(relIdx).orEmpty().trimEnd('/') else ""
                        val dateAdded = if (dateIdx >= 0) cursor.getLong(dateIdx) else 0L
                        val itemUri = ContentUris.withAppendedId(collectionUri, id)
                        collected += dateAdded to VirtualGalleryPreviewItem(
                            key = "${if (isVideo) "v" else "i"}_$id",
                            contentUri = itemUri,
                            displayName = name.ifBlank { "#$id" },
                            subtitle = rel,
                            isVideo = isVideo
                        )
                        count++
                    }
                }
            }
        }

        queryCollection(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, isVideo = false)
        queryCollection(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, isVideo = true)

        collected.sortedByDescending { it.first }.take(limit).map { it.second }
    }
}
