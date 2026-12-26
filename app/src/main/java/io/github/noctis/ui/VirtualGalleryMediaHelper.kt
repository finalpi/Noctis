package io.github.noctis.ui

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import io.github.noctis.model.VirtualGalleryPolicy
import io.github.noctis.model.VirtualGalleryTempItem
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
        if (item.uriString.isNotBlank()) {
            runCatching { Uri.parse(item.uriString) }.getOrNull()?.let { return it }
        }
        if (item.mediaId > 0L) {
            val isVid = item.displayName.endsWith(".mp4", true) ||
                item.displayName.endsWith(".mkv", true) ||
                item.displayName.endsWith(".mov", true) ||
                item.displayName.endsWith(".webm", true)
            val base = if (isVid) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            return ContentUris.withAppendedId(base, item.mediaId)
        }
        if (item.path.isNotBlank()) {
            return Uri.fromFile(File(item.path))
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
