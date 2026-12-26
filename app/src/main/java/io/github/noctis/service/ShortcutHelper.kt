package io.github.noctis.service

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import io.github.noctis.R
import io.github.noctis.model.UserPkg
import io.github.noctis.root.RootAppController
import io.github.noctis.ui.FeatureRoute
import io.github.noctis.ui.FreezeDrawerActivity
import io.github.noctis.ui.MainActivity
import io.github.noctis.ui.ShortcutLaunchActivity

object ShortcutHelper {

    fun pinFrozenAppShortcut(context: Context, target: UserPkg, label: String): Boolean {
        val sm = context.getSystemService(ShortcutManager::class.java) ?: return false
        if (!sm.isRequestPinShortcutSupported) return false

        val displayLabel = if (target.userId != 0) "$label (双开${target.userId})" else label
        val launchIntent = Intent(context, ShortcutLaunchActivity::class.java).apply {
            action = ShortcutLaunchActivity.ACTION_LAUNCH_FROZEN
            putExtra(ShortcutLaunchActivity.EXTRA_PACKAGE_NAME, target.packageName)
            putExtra(ShortcutLaunchActivity.EXTRA_USER_ID, target.userId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }

        val drawable = RootAppController.loadAppIcon(context, target.packageName)
        val icon = if (drawable != null) {
            Icon.createWithAdaptiveBitmap(drawableToBitmap(drawable))
        } else {
            Icon.createWithResource(context, R.mipmap.ic_launcher)
        }

        val shortcut = ShortcutInfo.Builder(context, "noctis_app_${target.userId}_${target.packageName}")
            .setShortLabel(displayLabel)
            .setLongLabel(displayLabel)
            .setIcon(icon)
            .setIntent(launchIntent)
            .build()

        return sm.requestPinShortcut(shortcut, null)
    }

    fun pinFreezeDrawerShortcut(context: Context): Boolean {
        val sm = context.getSystemService(ShortcutManager::class.java) ?: return false
        if (!sm.isRequestPinShortcutSupported) return false

        val intent = Intent(context, FreezeDrawerActivity::class.java).apply {
            action = "io.github.noctis.ACTION_OPEN_DRAWER"
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val shortcut = ShortcutInfo.Builder(context, "noctis_drawer")
            .setShortLabel("冻结抽屉")
            .setLongLabel("Noctis 冻结应用抽屉")
            .setIcon(Icon.createWithResource(context, R.mipmap.ic_launcher))
            .setIntent(intent)
            .build()
        return sm.requestPinShortcut(shortcut, null)
    }

    fun pinFreezeAllShortcut(context: Context): Boolean {
        val sm = context.getSystemService(ShortcutManager::class.java) ?: return false
        if (!sm.isRequestPinShortcutSupported) return false

        val intent = Intent(context, ShortcutLaunchActivity::class.java).apply {
            action = ShortcutLaunchActivity.ACTION_FREEZE_ALL
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val shortcut = ShortcutInfo.Builder(context, "noctis_freeze_all")
            .setShortLabel("一键冻结")
            .setLongLabel("Noctis 一键冻结已激活应用")
            .setIcon(Icon.createWithResource(context, R.drawable.ic_tile_freeze))
            .setIntent(intent)
            .build()
        return sm.requestPinShortcut(shortcut, null)
    }

    fun pinOneKeyBoostShortcut(context: Context): Boolean {
        val sm = context.getSystemService(ShortcutManager::class.java) ?: return false
        if (!sm.isRequestPinShortcutSupported) return false

        val intent = Intent(context, ShortcutLaunchActivity::class.java).apply {
            action = ShortcutLaunchActivity.ACTION_ONE_KEY_BOOST
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val shortcut = ShortcutInfo.Builder(context, "noctis_one_key_boost")
            .setShortLabel("一键加速")
            .setLongLabel("Noctis 一键安全加速")
            .setIcon(Icon.createWithResource(context, R.mipmap.ic_launcher))
            .setIntent(intent)
            .build()
        return sm.requestPinShortcut(shortcut, null)
    }

    fun pinVirtualGalleryShortcut(context: Context): Boolean {
        val sm = context.getSystemService(ShortcutManager::class.java) ?: return false
        if (!sm.isRequestPinShortcutSupported) return false

        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra(MainActivity.EXTRA_ROUTE, FeatureRoute.VIRTUAL_GALLERY.name)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val shortcut = ShortcutInfo.Builder(context, "noctis_virtual_gallery")
            .setShortLabel("虚拟相册")
            .setLongLabel("Noctis 虚拟相册")
            .setIcon(Icon.createWithResource(context, R.drawable.ic_shortcut_virtual_gallery))
            .setIntent(intent)
            .build()
        return sm.requestPinShortcut(shortcut, null)
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return drawable.bitmap
        }
        val size = 192
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }
}
