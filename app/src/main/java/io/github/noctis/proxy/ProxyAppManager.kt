package io.github.noctis.proxy

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.Drawable
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import io.github.noctis.R
import io.github.noctis.model.UserPkg
import io.github.noctis.root.RootAppController
import io.github.noctis.root.RootShell
import io.github.noctis.service.SystemRpcClient
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.roundToInt

enum class ProxyBadgePosition(val label: String) {
    TOP_LEFT("左上"),
    TOP_RIGHT("右上"),
    BOTTOM_LEFT("左下"),
    BOTTOM_RIGHT("右下"),
    NONE("无角标")
}

data class InstalledProxyApp(
    val proxyPackageName: String,
    val target: UserPkg,
    val label: String
)

data class ProxyInstallResult(
    val installedSilently: Boolean,
    val proxyPackageName: String,
    val fallbackInstallIntent: Intent? = null,
    val error: String = ""
)

/**
 * High-level on-device manager for creating, listing, silently installing,
 * and uninstalling standalone Noctis Proxy Apps (io.github.noctis.proxy.*).
 */
object ProxyAppManager {

    private const val FILE_PROVIDER_AUTHORITY = "io.github.noctis.fileprovider"

    /** Lists all currently installed Noctis Proxy Apps and resolves their target UserPkg from manifest meta-data. */
    fun listInstalledProxyApps(context: Context): List<InstalledProxyApp> {
        val pm = context.packageManager
        val flags = PackageManager.GET_ACTIVITIES or PackageManager.GET_META_DATA
        val installed = runCatching { pm.getInstalledPackages(flags) }.getOrDefault(emptyList())
        val out = mutableListOf<InstalledProxyApp>()
        for (pi in installed) {
            val pkg = pi.packageName
            if (!ProxyApkBuilder.isProxyPackage(pkg)) continue
            val act = pi.activities?.firstOrNull()
            val meta = act?.metaData
            val targetPkg = meta?.getString("noctis.target_pkg") ?: continue
            val targetUser = meta.getString("noctis.target_user")?.toIntOrNull() ?: 0
            val label = runCatching {
                pi.applicationInfo?.let { pm.getApplicationLabel(it).toString() }
            }.getOrNull().orEmpty().ifBlank { targetPkg.substringAfterLast('.') }
            out += InstalledProxyApp(
                proxyPackageName = pkg,
                target = UserPkg(targetUser, targetPkg),
                label = label
            )
        }
        return out.sortedBy { it.label.lowercase() }
    }

    /** Generates, signs (APK v2), and installs a standalone Proxy App for [target]. */
    fun createAndInstallProxyApp(
        context: Context,
        target: UserPkg,
        displayLabel: String,
        badgePosition: ProxyBadgePosition = ProxyBadgePosition.BOTTOM_RIGHT,
        rootFallback: Boolean = false
    ): ProxyInstallResult {
        val templateBytes = runCatching {
            context.assets.open(ProxyApkBuilder.TEMPLATE_ASSET_NAME).use { it.readBytes() }
        }.getOrElse {
            return ProxyInstallResult(false, "", error = "缺少代理模板资源: ${it.message}")
        }

        val iconPng = renderProxyIconPng(context, target.packageName, badgePosition)
        val signingDir = File(context.filesDir, "proxy_signing")
        val signingMaterial = ApkV2Signer.loadOrCreateSigningMaterial(signingDir)

        val (proxyPkg, signedApk) = runCatching {
            ProxyApkBuilder.buildSignedProxyApk(
                templateApkBytes = templateBytes,
                target = target,
                displayLabel = displayLabel,
                iconPngBytes = iconPng,
                signingMaterial = signingMaterial
            )
        }.getOrElse {
            return ProxyInstallResult(false, "", error = "构建代理 APK 失败: ${it.message}")
        }

        // 1. Primary path: silent install via system_server PackageInstaller IPC
        val lspRes = SystemRpcClient.installProxyApk(context, signedApk)
        if (lspRes != null && lspRes.first) {
            return ProxyInstallResult(installedSilently = true, proxyPackageName = proxyPkg)
        }

        // Persist APK into cache for fallback installers
        val cacheDir = File(context.cacheDir, "proxy_apks").apply { mkdirs() }
        val apkFile = File(cacheDir, "$proxyPkg.apk").apply { writeBytes(signedApk) }

        // 2. Secondary fallback: Root pm install -r (only if Root fallback is active)
        if (rootFallback && RootShell.isRootAvailable()) {
            val res = RootShell.exec("pm install -r '${apkFile.absolutePath}'", timeoutSeconds = 20)
            if (res.isSuccess && res.stdout.contains("Success", ignoreCase = true)) {
                runCatching { apkFile.delete() }
                return ProxyInstallResult(installedSilently = true, proxyPackageName = proxyPkg)
            }
        }

        // 3. Universal fallback: standard Android system installer via FileProvider
        val uri = FileProvider.getUriForFile(context, FILE_PROVIDER_AUTHORITY, apkFile)
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return ProxyInstallResult(
            installedSilently = false,
            proxyPackageName = proxyPkg,
            fallbackInstallIntent = installIntent,
            error = lspRes?.second.orEmpty()
        )
    }

    /** Silently uninstalls a Noctis Proxy App via system_server IPC, with Root / ACTION_DELETE fallback. */
    fun uninstallProxyApp(
        context: Context,
        proxyPackageName: String,
        rootFallback: Boolean = false
    ): Pair<Boolean, Intent?> {
        if (!ProxyApkBuilder.isProxyPackage(proxyPackageName)) return false to null

        if (SystemRpcClient.uninstallProxyApk(context, proxyPackageName) == true) {
            return true to null
        }
        if (rootFallback && RootShell.isRootAvailable()) {
            val res = RootShell.exec("pm uninstall '$proxyPackageName'", timeoutSeconds = 12)
            if (res.isSuccess) return true to null
        }
        val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$proxyPackageName")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return false to intent
    }

    private fun renderProxyIconPng(
        context: Context,
        targetPkg: String,
        badgePosition: ProxyBadgePosition
    ): ByteArray? {
        val drawable: Drawable = RootAppController.loadAppIcon(context, targetPkg) ?: return null
        val size = 192
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)

        if (badgePosition != ProxyBadgePosition.NONE) {
            drawNoctisLogoBadge(context, canvas, size, badgePosition)
        }
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
    }

    private fun drawNoctisLogoBadge(
        context: Context,
        canvas: Canvas,
        size: Int,
        position: ProxyBadgePosition
    ) {
        val r = size * 0.195f
        val margin = size * 0.235f
        val (cx, cy) = when (position) {
            ProxyBadgePosition.TOP_LEFT -> margin to margin
            ProxyBadgePosition.TOP_RIGHT -> (size - margin) to margin
            ProxyBadgePosition.BOTTOM_LEFT -> margin to (size - margin)
            ProxyBadgePosition.BOTTOM_RIGHT -> (size - margin) to (size - margin)
            ProxyBadgePosition.NONE -> return
        }

        // Subtle dark outer halo so the logo badge stays crisp on white or dark icons
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(150, 8, 12, 20)
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy + size * 0.008f, r + size * 0.016f, shadowPaint)

        // Base fill behind Noctis launcher icon
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(11, 16, 28)
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy, r, bgPaint)

        // Draw Noctis app logo clipped inside the circular badge
        val logoDrawable = runCatching {
            ContextCompat.getDrawable(context, R.mipmap.ic_launcher)
                ?: context.packageManager.getApplicationIcon(context.packageName)
        }.getOrNull()

        if (logoDrawable != null) {
            val saveCount = canvas.save()
            val clipPath = Path().apply { addCircle(cx, cy, r - size * 0.008f, Path.Direction.CW) }
            canvas.clipPath(clipPath)
            // 1.48x zoom matches Android adaptive 72dp visible viewport so the N fills the circular badge crisply
            val drawR = (r * 1.48f).roundToInt()
            logoDrawable.setBounds(
                (cx - drawR).roundToInt(),
                (cy - drawR).roundToInt(),
                (cx + drawR).roundToInt(),
                (cy + drawR).roundToInt()
            )
            logoDrawable.draw(canvas)
            canvas.restoreToCount(saveCount)
        }

        // Subtle dark titanium rim bezel (no glaring white ring edge!)
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(215, 45, 58, 82)
            style = Paint.Style.STROKE
            strokeWidth = size * 0.014f
        }
        canvas.drawCircle(cx, cy, r - ringPaint.strokeWidth / 2f, ringPaint)
    }
}
