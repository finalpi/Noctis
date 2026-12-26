package io.github.noctis.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.noctis.root.RootAppController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object AppIconCache {
    private val cache = LruCache<String, ImageBitmap>(240)

    fun clear() {
        cache.evictAll()
    }

    fun getCached(packageName: String): ImageBitmap? = cache.get(packageName)

    suspend fun getOrLoad(context: Context, packageName: String): ImageBitmap? {
        cache.get(packageName)?.let { return it }
        return withContext(Dispatchers.IO) {
            cache.get(packageName)?.let { return@withContext it }
            val drawable = IconPackManager.loadThemedDrawable(context, packageName)
                ?: RootAppController.loadAppIcon(context, packageName)
                ?: return@withContext null
            val bmp = drawableToBitmap(drawable, 128).asImageBitmap()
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
    size: Dp = 44.dp
) {
    val context = LocalContext.current
    val packVersion by IconPackManager.version.collectAsState()
    var icon by remember(packageName, packVersion) { mutableStateOf(AppIconCache.getCached(packageName)) }

    LaunchedEffect(packageName, packVersion) {
        if (icon == null) {
            icon = AppIconCache.getOrLoad(context, packageName)
        }
    }

    val targetAlpha by animateFloatAsState(
        targetValue = if (isFrozen) 0.56f else 1f,
        animationSpec = tween(220),
        label = "icon_frozen_alpha"
    )
    val saturation by animateFloatAsState(
        targetValue = if (isFrozen) 0.22f else 1f,
        animationSpec = tween(260),
        label = "icon_frozen_sat"
    )
    val colorFilter = remember(saturation) {
        if (saturation >= 0.99f) null
        else ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(saturation) })
    }

    if (icon != null) {
        // Render icon cleanly with its native / icon-pack silhouette — no forced outer border or clip frame
        Image(
            bitmap = icon!!,
            contentDescription = label,
            colorFilter = colorFilter,
            modifier = Modifier
                .size(size)
                .alpha(targetAlpha)
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(size * 0.25f))
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .alpha(targetAlpha),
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
