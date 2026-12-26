package io.github.noctis.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.noctis.config.ConfigRepository
import io.github.noctis.model.VirtualGalleryPolicy
import io.github.noctis.model.VirtualGalleryTempItem
import io.github.noctis.root.RootShell
import io.github.noctis.service.XposedBridgeClient
import io.github.noctis.ui.theme.NoctisInlineOptionRow
import io.github.noctis.ui.theme.NoctisTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Zero-copy Share Target Activity:
 * Select one or more photos/videos in your system Gallery -> Share -> "放行到 Noctis 虚拟相册"
 * to temporarily expose ONLY those items inside Virtual Gallery without copying any files.
 */
class VirtualGalleryShareActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        XposedBridgeClient.init()

        val uris = extractSharedUris(intent)
        if (uris.isEmpty()) {
            Toast.makeText(this, "未识别到可放行的图片或视频", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val resolvedItems = uris.mapNotNull { resolveUriToTempItem(this, it) }
        if (resolvedItems.isEmpty()) {
            Toast.makeText(this, "无法解析该照片的媒体 ID / 路径", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        setContent {
            NoctisTheme {
                val ttlOptions = listOf(
                    "5 分钟" to 5 * 60_000L,
                    "30 分钟" to 30 * 60_000L,
                    "2 小时" to 120 * 60_000L,
                    "手动撤销" to 0L
                )
                var ttlIdx by remember { mutableIntStateOf(1) } // default 30 min

                AlertDialog(
                    onDismissRequest = { finish() },
                    title = { Text("放行到 Noctis 虚拟相册", fontWeight = FontWeight.Bold) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            val names = resolvedItems.take(5).joinToString("、") {
                                it.displayName.ifBlank { "媒体 #${it.mediaId}" }
                            } + if (resolvedItems.size > 5) " 等 ${resolvedItems.size} 项" else ""
                            Text(
                                "将零拷贝临时放行 ${resolvedItems.size} 项媒体：$names",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                "放行有效期",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            NoctisInlineOptionRow(
                                options = ttlOptions.map { it.first },
                                selectedIndex = ttlIdx,
                                onSelect = { ttlIdx = it }
                            )
                            Text(
                                "到期后自动从虚拟相册收回，不影响原相册文件。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                val ttlMs = ttlOptions[ttlIdx].second
                                val ttlLabel = ttlOptions[ttlIdx].first
                                val now = System.currentTimeMillis()
                                val stamped = resolvedItems.map {
                                    it.copy(
                                        addedAtMs = now,
                                        expiresAtMs = if (ttlMs > 0L) now + ttlMs else 0L
                                    )
                                }
                                CoroutineScope(Dispatchers.IO).launch {
                                    val repo = ConfigRepository(applicationContext)
                                    val cur = repo.load(rootFallback = false)
                                    val rootAvail = RootShell.isRootAvailable()
                                    val expiredOld = cur.virtualGalleryTempItems.filterNot { it.isActive(now) }
                                    expiredOld.forEach {
                                        VirtualGalleryMediaHelper.deleteMirrorFromVirtualAlbum(applicationContext, it, rootAvail)
                                    }
                                    val activeOld = cur.virtualGalleryTempItems.filter { it.isActive(now) }
                                    val mirrored = stamped.map {
                                        VirtualGalleryMediaHelper.mirrorToVirtualAlbum(applicationContext, it, tryHardlinkWithRoot = rootAvail)
                                    }
                                    val merged = mergeTempItems(activeOld, mirrored)
                                    val next = cur.copy(
                                        virtualGalleryEnabled = true,
                                        virtualGalleryAllowedFolders = cur.virtualGalleryAllowedFolders + VirtualGalleryPolicy.VIRTUAL_ALBUM_FOLDER,
                                        virtualGalleryTempItems = merged,
                                        updatedAtMs = maxOf(now, cur.updatedAtMs + 1L)
                                    )
                                    repo.saveLocalImmediate(next)
                                    repo.save(next, mirrorToSystemViaRoot = false)
                                    withContext(Dispatchers.Main) {
                                        Toast.makeText(
                                            applicationContext,
                                            "已映射到 NoctisShare 虚拟相册：${mirrored.size} 项（$ttlLabel）",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        finish()
                                    }
                                }
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) { Text("立即放行") }
                    },
                    dismissButton = {
                        TextButton(onClick = { finish() }) { Text("取消") }
                    }
                )
            }
        }
    }

    private fun extractSharedUris(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        return when (intent.action) {
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                val u = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                listOfNotNull(u)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                @Suppress("DEPRECATION")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                } else {
                    intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
                }
            }
            else -> emptyList()
        }
    }

    companion object {
        fun mergeTempItems(
            existing: List<VirtualGalleryTempItem>,
            incoming: List<VirtualGalleryTempItem>
        ): List<VirtualGalleryTempItem> {
            val map = linkedMapOf<String, VirtualGalleryTempItem>()
            fun keyOf(item: VirtualGalleryTempItem): String =
                if (item.mediaId > 0L) "id:${item.mediaId}" else "p:${item.path}"
            existing.forEach { map[keyOf(it)] = it }
            incoming.forEach { map[keyOf(it)] = it }
            return map.values.toList()
        }

        fun resolveUriToTempItem(context: Context, uri: Uri): VirtualGalleryTempItem? {
            var mediaId = -1L
            var dataPath = ""
            var displayName = ""

            // 1. Parse real MediaStore _id from DocumentsProvider (image:12345) or MediaStore URI (.../12345)
            val decodedSeg = Uri.decode(uri.lastPathSegment.orEmpty())
            decodedSeg.toLongOrNull()?.let { if (it > 0L) mediaId = it }
            if (mediaId <= 0L && decodedSeg.contains(':')) {
                decodedSeg.substringAfterLast(':').toLongOrNull()?.let { if (it > 0L) mediaId = it }
            }

            // 2. Query ContentResolver for _id, _data, _display_name
            runCatching {
                val projection = arrayOf(
                    MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DATA,
                    OpenableColumns.DISPLAY_NAME
                )
                context.contentResolver.query(uri, projection, null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val idIdx = c.getColumnIndex(MediaStore.MediaColumns._ID)
                        if (idIdx >= 0 && !c.isNull(idIdx) && mediaId <= 0L) {
                            val qId = c.getLong(idIdx)
                            if (qId > 0L) mediaId = qId
                        }
                        val dataIdx = c.getColumnIndex(MediaStore.MediaColumns.DATA)
                        if (dataIdx >= 0 && !c.isNull(dataIdx)) {
                            val p = c.getString(dataIdx).orEmpty()
                            if (!p.contains("/.transforms/synthetic/picker/")) {
                                dataPath = p
                            }
                        }
                        val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0 && !c.isNull(nameIdx)) {
                            displayName = c.getString(nameIdx).orEmpty()
                        }
                    }
                }
            }

            if (displayName.isBlank() && dataPath.isNotBlank()) {
                displayName = dataPath.substringAfterLast('/')
            }
            if (mediaId <= 0L && dataPath.isBlank() && displayName.isBlank()) return null
            return VirtualGalleryTempItem(
                mediaId = mediaId,
                path = dataPath,
                displayName = displayName.ifBlank { "媒体 #$mediaId" },
                uriString = uri.toString()
            )
        }
    }
}
