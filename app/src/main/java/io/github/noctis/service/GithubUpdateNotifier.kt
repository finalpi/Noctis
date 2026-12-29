package io.github.noctis.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import io.github.noctis.R
import io.github.noctis.model.PolicyEngine
import io.github.noctis.ui.FeatureRoute
import io.github.noctis.ui.MainActivity
import java.io.File

object GithubUpdateNotifier {

    const val CHANNEL_UPDATED = "noctis_github_updated"
    const val CHANNEL_ALERTS = "noctis_github_alerts"

    private const val NOTIF_BASE_UPDATED = 34_000
    private const val NOTIF_BASE_ALERT = 35_000

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_UPDATED) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_UPDATED,
                    "GitHub 静默更新完成",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "后台静默更新应用完成后的通知提醒"
                }
            )
        }
        if (nm.getNotificationChannel(CHANNEL_ALERTS) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ALERTS,
                    "GitHub 更新发现与异常",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "仅通知模式发现新版本，或签名冲突/安装失败时的提醒"
                }
            )
        }
    }

    fun notifySilentUpdateSuccess(
        context: Context,
        appLabel: String,
        packageName: String,
        fromVersion: String,
        toVersion: String,
        tagName: String,
        releaseNotes: String
    ) {
        ensureChannels(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val verSummary = buildString {
            if (fromVersion.isNotBlank() && toVersion.isNotBlank() && fromVersion != toVersion) {
                append("$fromVersion → $toVersion")
            } else if (toVersion.isNotBlank()) {
                append(toVersion)
            } else {
                append(tagName)
            }
            if (tagName.isNotBlank() && !toString().contains(tagName, ignoreCase = true)) {
                append(" ($tagName)")
            }
        }
        val cleanNotes = releaseNotes.trim().take(280)
        val expandedText = if (cleanNotes.isNotBlank()) "$verSummary\n$cleanNotes" else verSummary

        val openUpdaterPi = buildOpenUpdaterPendingIntent(context, packageName.hashCode())
        val builder = NotificationCompat.Builder(context, CHANNEL_UPDATED)
            .setSmallIcon(R.drawable.ic_tile_freeze)
            .setContentTitle("已静默更新 $appLabel")
            .setContentText(verSummary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(expandedText))
            .setAutoCancel(true)
            .setContentIntent(openUpdaterPi)
            .setCategory(NotificationCompat.CATEGORY_STATUS)

        if (packageName != PolicyEngine.SELF_PACKAGE) {
            runCatching { context.packageManager.getLaunchIntentForPackage(packageName) }.getOrNull()?.let { launch ->
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val launchPi = PendingIntent.getActivity(
                    context,
                    (packageName.hashCode() and 0x7FFFFFFF) + 700,
                    launch,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder.addAction(0, "打开应用", launchPi)
            }
        }

        val notifId = NOTIF_BASE_UPDATED + (packageName.hashCode() and 0x3FFF)
        runCatching { nm.notify(notifId, builder.build()) }
    }

    fun notifyUpdateAvailable(
        context: Context,
        appLabel: String,
        packageName: String,
        fromVersion: String,
        tagName: String,
        releaseUrl: String,
        releaseNotes: String
    ) {
        ensureChannels(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val summary = if (fromVersion.isNotBlank()) "当前 $fromVersion → 最新 $tagName" else "发现最新 $tagName"
        val expanded = if (releaseNotes.isNotBlank()) "$summary\n${releaseNotes.take(260)}" else summary

        val openUpdaterPi = buildOpenUpdaterPendingIntent(context, packageName.hashCode() + 17)
        val builder = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_tile_freeze)
            .setContentTitle("$appLabel 有新版本")
            .setContentText(summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(expanded))
            .setAutoCancel(true)
            .setContentIntent(openUpdaterPi)

        if (releaseUrl.startsWith("http")) {
            val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(releaseUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val viewPi = PendingIntent.getActivity(
                context,
                (packageName.hashCode() and 0x7FFFFFFF) + 900,
                viewIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "查看 Release", viewPi)
        }

        val notifId = NOTIF_BASE_ALERT + (packageName.hashCode() and 0x3FFF)
        runCatching { nm.notify(notifId, builder.build()) }
    }

    fun notifyManualInstallFallback(
        context: Context,
        appLabel: String,
        packageName: String,
        tagName: String,
        apkFile: File
    ) {
        ensureChannels(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val installIntent = runCatching { UpdateChecker.buildFileProviderInstallIntent(context, apkFile) }.getOrNull()
        val pi = if (installIntent != null) {
            PendingIntent.getActivity(
                context,
                (packageName.hashCode() and 0x7FFFFFFF) + 1200,
                installIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        } else {
            buildOpenUpdaterPendingIntent(context, packageName.hashCode() + 23)
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_tile_freeze)
            .setContentTitle("$appLabel 更新已下载，点击安装")
            .setContentText("已下载 $tagName 并通过校验（当前未连接系统静默安装通道）")
            .setAutoCancel(true)
            .setContentIntent(pi)
        val notifId = NOTIF_BASE_ALERT + (packageName.hashCode() and 0x3FFF)
        runCatching { nm.notify(notifId, builder.build()) }
    }

    fun notifyWarning(
        context: Context,
        appLabel: String,
        packageName: String,
        title: String,
        detail: String
    ) {
        ensureChannels(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val pi = buildOpenUpdaterPendingIntent(context, packageName.hashCode() + 31)
        val builder = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_tile_freeze)
            .setContentTitle(title)
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$appLabel：$detail"))
            .setAutoCancel(true)
            .setContentIntent(pi)
        val notifId = NOTIF_BASE_ALERT + (packageName.hashCode() and 0x3FFF)
        runCatching { nm.notify(notifId, builder.build()) }
    }

    private fun buildOpenUpdaterPendingIntent(context: Context, reqCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(MainActivity.EXTRA_ROUTE, FeatureRoute.GITHUB_AUTO_UPDATE.name)
        }
        return PendingIntent.getActivity(
            context,
            reqCode and 0x7FFFFFFF,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
