package io.github.noctis.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.noctis.root.RootAppController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object AppIconCache {
    private val cache = LruCache<String, ImageBitmap>(220)

    fun getCached(packageName: String): ImageBitmap? = cache.get(packageName)

    suspend fun getOrLoad(context: Context, packageName: String): ImageBitmap? {
        cache.get(packageName)?.let { return it }
        return withContext(Dispatchers.IO) {
            cache.get(packageName)?.let { return@withContext it }
            val drawable = RootAppController.loadAppIcon(context, packageName) ?: return@withContext null
            val bmp = drawableToBitmap(drawable, 96).asImageBitmap()
            cache.put(packageName, bmp)
            bmp
        }
    }

    private fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return drawable.bitmap
        }
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }
}

@Composable
fun AppIconImage(
    packageName: String,
    label: String,
    isFrozen: Boolean,
    size: Dp = 42.dp
) {
    val context = LocalContext.current
    var icon by remember(packageName) { mutableStateOf(AppIconCache.getCached(packageName)) }

    LaunchedEffect(packageName) {
        if (icon == null) {
            icon = AppIconCache.getOrLoad(context, packageName)
        }
    }

    val mod = Modifier
        .size(size)
        .clip(RoundedCornerShape(12.dp))
        .alpha(if (isFrozen) 0.62f else 1f)

    if (icon != null) {
        Image(
            bitmap = icon!!,
            contentDescription = label,
            modifier = mod
        )
    } else {
        Box(
            modifier = mod.background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label.take(1).uppercase(),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}
