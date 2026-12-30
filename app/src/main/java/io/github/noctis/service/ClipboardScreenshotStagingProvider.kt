package io.github.noctis.service

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.Process
import android.util.Log
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Privileged helper ContentProvider inside Noctis (`io.github.noctis`) called exclusively by
 * `system_server` (`ClipboardHooks`) to stage newly captured screenshots into Noctis's own
 * FileProvider cache (`content://io.github.noctis.fileprovider/clipboard_screenshots/...`).
 *
 * Why this is required on Android 11-17:
 * - Putting `content://media/external/images/media/<id>` into `ClipboardService` with
 *   `Process.SYSTEM_UID` causes `UriGrantsManagerService` to reject every URI permission grant
 *   ("For security reasons, the system cannot issue a Uri permission grant..."), breaking paste
 *   and cross-device sync apps (e.g. UniClipboard, RustDesk) that lack `READ_MEDIA_IMAGES`.
 * - Staging into Noctis's own `FileProvider` (with `grantUriPermissions="true"`) and recording
 *   Noctis's app UID as the clip owner makes screenshot clips behave identically to Chrome's
 *   "Copy image", allowing native `ClipboardService` URI permission grants for all readers.
 */
class ClipboardScreenshotStagingProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val callingUid = Binder.getCallingUid()
        if (callingUid != Process.SYSTEM_UID &&
            callingUid != Process.myUid() &&
            callingUid != Process.ROOT_UID
        ) {
            throw SecurityException("Caller uid=$callingUid is not allowed to stage clipboard screenshots")
        }
        if (method != METHOD_STAGE || extras == null) return null
        val ctx = context ?: return null

        val mediaId = extras.getLong(EXTRA_MEDIA_ID, 0L)
        val displayName = extras.getString(EXTRA_DISPLAY_NAME)
        val rawMime = extras.getString(EXTRA_MIME_TYPE)
        val mediaUriStr = extras.getString(EXTRA_MEDIA_URI)
        val whitelistPkgs = extras.getStringArrayList(EXTRA_WHITELIST_PKGS).orEmpty()

        @Suppress("DEPRECATION")
        val pfd: ParcelFileDescriptor? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelable(EXTRA_FD, ParcelFileDescriptor::class.java)
        } else {
            extras.getParcelable(EXTRA_FD)
        }

        val effectiveMime = normalizeMimeType(rawMime, displayName)
        val fileName = resolveStagedFileName(mediaId, displayName, effectiveMime)
        val stageDir = File(ctx.cacheDir, CACHE_SUBDIR).apply { mkdirs() }
        val targetFile = File(stageDir, fileName)
        val tempFile = File(stageDir, "$fileName.tmp")

        val copiedBytes = try {
            val copied = if (pfd != null) {
                pfd.use { descriptor ->
                    FileInputStream(descriptor.fileDescriptor).use { input ->
                        copyBoundedToTemp(input, tempFile)
                    }
                }
            } else if (!mediaUriStr.isNullOrBlank()) {
                val uri = Uri.parse(mediaUriStr)
                ctx.contentResolver.openInputStream(uri)?.use { input ->
                    copyBoundedToTemp(input, tempFile)
                } ?: -1L
            } else {
                -1L
            }
            if (copied <= 0L) {
                tempFile.delete()
                return null
            }
            if (targetFile.exists()) {
                targetFile.delete()
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            copied
        } catch (t: Throwable) {
            runCatching { pfd?.close() }
            runCatching { tempFile.delete() }
            Log.w(TAG, "Failed staging clipboard screenshot mediaId=$mediaId", t)
            return null
        }

        pruneOldStagedFiles(stageDir, keepFile = targetFile)

        val fileProviderUri = runCatching {
            FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", targetFile)
        }.onFailure {
            Log.w(TAG, "FileProvider.getUriForFile failed for ${targetFile.name}", it)
        }.getOrNull() ?: return null

        // Pre-grant read permission directly from the URI owner (Noctis) to whitelisted sync/helper
        // packages so background readers always have an active grant without system_server errors.
        for (pkg in whitelistPkgs) {
            if (pkg.isBlank() || pkg == ctx.packageName) continue
            runCatching {
                ctx.grantUriPermission(pkg, fileProviderUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }

        return Bundle(3).apply {
            putString(RESULT_URI, fileProviderUri.toString())
            putString(RESULT_MIME_TYPE, effectiveMime)
            putLong(RESULT_BYTES, copiedBytes)
        }
    }

    private fun copyBoundedToTemp(input: java.io.InputStream, tempFile: File): Long {
        var total = 0L
        FileOutputStream(tempFile).use { output ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                if (n == 0) continue
                total += n
                if (total > MAX_BYTES) {
                    throw IllegalStateException("Screenshot exceeds max staging size ($MAX_BYTES bytes)")
                }
                output.write(buf, 0, n)
            }
            output.fd.sync()
        }
        return total
    }

    private fun pruneOldStagedFiles(stageDir: File, keepFile: File) {
        runCatching {
            val files = stageDir.listFiles() ?: return
            for (f in files) {
                if (f.name.endsWith(".tmp") && f != keepFile) {
                    f.delete()
                }
            }
            val staged = stageDir.listFiles()
                ?.filter { it.isFile && !it.name.endsWith(".tmp") }
                ?.sortedByDescending { it.lastModified() }
                ?: return
            if (staged.size > MAX_CACHED_FILES) {
                for (old in staged.drop(MAX_CACHED_FILES)) {
                    if (old.absolutePath != keepFile.absolutePath) {
                        old.delete()
                    }
                }
            }
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0

    companion object {
        private const val TAG = "NoctisClipStage"

        const val AUTHORITY = "io.github.noctis.clipboard.staging"
        const val METHOD_STAGE = "stage_screenshot"
        const val CACHE_SUBDIR = "clipboard_screenshots"

        const val EXTRA_FD = "fd"
        const val EXTRA_MEDIA_ID = "mediaId"
        const val EXTRA_DISPLAY_NAME = "displayName"
        const val EXTRA_MIME_TYPE = "mimeType"
        const val EXTRA_MEDIA_URI = "mediaUri"
        const val EXTRA_WHITELIST_PKGS = "whitelistPkgs"

        const val RESULT_URI = "uri"
        const val RESULT_MIME_TYPE = "mimeType"
        const val RESULT_BYTES = "bytes"

        private const val MAX_BYTES = 64L * 1024L * 1024L
        private const val MAX_CACHED_FILES = 6

        internal fun normalizeMimeType(mimeType: String?, displayName: String?): String {
            val clean = mimeType?.trim()?.lowercase()?.substringBefore(';').orEmpty()
            if (clean.startsWith("image/") && clean != "image/*") {
                return if (clean == "image/jpg") "image/jpeg" else clean
            }
            val ext = displayName?.substringAfterLast('.', "")?.trim()?.lowercase().orEmpty()
            return when (ext) {
                "jpg", "jpeg" -> "image/jpeg"
                "webp" -> "image/webp"
                "gif" -> "image/gif"
                "heic" -> "image/heic"
                "heif" -> "image/heif"
                "bmp" -> "image/bmp"
                else -> "image/png"
            }
        }

        internal fun resolveStagedFileName(
            mediaId: Long,
            displayName: String?,
            mimeType: String?
        ): String {
            val normalizedMime = normalizeMimeType(mimeType, displayName)
            val ext = when (normalizedMime) {
                "image/jpeg" -> "jpg"
                "image/webp" -> "webp"
                "image/gif" -> "gif"
                "image/heic" -> "heic"
                "image/heif" -> "heif"
                "image/bmp" -> "bmp"
                else -> "png"
            }
            val safeId = if (mediaId > 0L) mediaId else System.currentTimeMillis()
            return "screenshot_$safeId.$ext"
        }
    }
}
