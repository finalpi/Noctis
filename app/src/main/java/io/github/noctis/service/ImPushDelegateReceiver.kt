package io.github.noctis.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import io.github.noctis.R
import io.github.noctis.model.DomesticImPresets
import io.github.noctis.ui.ShortcutLaunchActivity
import java.util.concurrent.ConcurrentHashMap

/**
 * Thanox-style Push Delegate Notification Receiver:
 * Receives parsed FCM / vendor push payloads forwarded from system_server (AMS.broadcastIntentLocked)
 * and posts native Android notifications WITHOUT waking up the frozen/stopped IM app.
 * Tapping the notification launches ShortcutLaunchActivity which unfreezes + opens the IM app.
 */
class ImPushDelegateReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val pkg = intent.getStringExtra(EXTRA_TARGET_PKG).orEmpty()
        val userId = intent.getIntExtra(EXTRA_USER_ID, 0)
        if (pkg.isBlank()) return

        when (action) {
            ACTION_DELEGATE_PUSH -> {
                val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
                val content = intent.getStringExtra(EXTRA_CONTENT).orEmpty()
                val showContent = intent.getBooleanExtra(EXTRA_SHOW_CONTENT, true)
                val badgeInc = intent.getIntExtra(EXTRA_BADGE_COUNT, 1).coerceAtLeast(1)
                postDelegatedNotification(context, pkg, userId, title, content, showContent, badgeInc)
            }
            ACTION_CLEAR_DELEGATE_PUSH -> {
                clearDelegatedNotification(context, pkg, userId)
            }
        }
    }

    companion object {
        const val ACTION_DELEGATE_PUSH = "io.github.noctis.ACTION_DELEGATE_PUSH"
        const val ACTION_CLEAR_DELEGATE_PUSH = "io.github.noctis.ACTION_CLEAR_DELEGATE_PUSH"

        const val EXTRA_TARGET_PKG = "target_pkg"
        const val EXTRA_USER_ID = "user_id"
        const val EXTRA_TITLE = "title"
        const val EXTRA_CONTENT = "content"
        const val EXTRA_SHOW_CONTENT = "show_content"
        const val EXTRA_BADGE_COUNT = "badge_count"

        private const val CHANNEL_ID = "noctis_im_push_delegate"
        private const val CHANNEL_NAME = "推送代收（实验性）"
        private const val MAX_INBOX_LINES = 6

        private data class UnreadBucket(
            var count: Int = 0,
            val lines: ArrayDeque<String> = ArrayDeque()
        )

        private val unreadBuckets = ConcurrentHashMap<String, UnreadBucket>()

        private fun notifIdFor(pkg: String, userId: Int): Int =
            70000 + ("$userId:$pkg".hashCode() and 0x3FFF)

        fun ensureChannel(context: Context): NotificationManager? {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    val ch = NotificationChannel(
                        CHANNEL_ID,
                        CHANNEL_NAME,
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = "实验性免唤醒推送代收通知（可能存在漏推或丢消息），点击直接解冻并打开对应应用"
                        enableVibration(true)
                        setShowBadge(true)
                    }
                    nm.createNotificationChannel(ch)
                }
            }
            return nm
        }

        fun postDelegatedNotification(
            context: Context,
            targetPkg: String,
            userId: Int,
            rawTitle: String,
            rawContent: String,
            showContent: Boolean,
            badgeIncrement: Int = 1
        ) {
            val nm = ensureChannel(context) ?: return
            val key = "$userId:$targetPkg"
            val appLabel = resolveAppLabel(context, targetPkg)
            val dualSuffix = if (userId != 0) " (双开$userId)" else ""

            val bucket = unreadBuckets.computeIfAbsent(key) { UnreadBucket() }
            val totalUnread: Int
            val linesSnapshot: List<String>
            synchronized(bucket) {
                bucket.count += badgeIncrement
                totalUnread = bucket.count
                val line = if (showContent && rawContent.isNotBlank()) {
                    if (rawTitle.isNotBlank() && rawTitle != appLabel) "$rawTitle: $rawContent" else rawContent
                } else {
                    "收到新消息"
                }
                if (bucket.lines.size >= MAX_INBOX_LINES) bucket.lines.removeFirst()
                bucket.lines.addLast(line)
                linesSnapshot = bucket.lines.toList()
            }

            val displayTitle = if (showContent && rawTitle.isNotBlank() && totalUnread == 1) {
                "$rawTitle$dualSuffix"
            } else if (totalUnread > 1) {
                "$appLabel$dualSuffix（$totalUnread 条新消息）"
            } else {
                "$appLabel$dualSuffix"
            }

            val displayText = if (showContent && rawContent.isNotBlank()) {
                rawContent
            } else {
                "收到 $totalUnread 条新消息，点击唤醒查看"
            }

            val launchIntent = Intent(context, ShortcutLaunchActivity::class.java).apply {
                action = ShortcutLaunchActivity.ACTION_LAUNCH_FROZEN
                putExtra(ShortcutLaunchActivity.EXTRA_PACKAGE_NAME, targetPkg)
                putExtra(ShortcutLaunchActivity.EXTRA_USER_ID, userId)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val notifId = notifIdFor(targetPkg, userId)
            val pi = PendingIntent.getActivity(
                context,
                notifId,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val builder = Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(displayTitle)
                .setContentText(displayText)
                .setSubText("Noctis 推送代收 · 实验性")
                .setWhen(System.currentTimeMillis())
                .setShowWhen(true)
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setContentIntent(pi)
                .setNumber(totalUnread)

            loadAppLargeIcon(context, targetPkg)?.let { builder.setLargeIcon(it) }

            if (showContent && linesSnapshot.size > 1) {
                val style = Notification.InboxStyle()
                    .setBigContentTitle("$appLabel$dualSuffix（$totalUnread 条未读）")
                linesSnapshot.forEach { style.addLine(it) }
                builder.setStyle(style)
            } else if (showContent && displayText.length > 26) {
                builder.setStyle(Notification.BigTextStyle().bigText(displayText))
            }

            runCatching { nm.notify(notifId, builder.build()) }
        }

        fun clearDelegatedNotification(context: Context, targetPkg: String, userId: Int) {
            unreadBuckets.remove("$userId:$targetPkg")
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            runCatching { nm.cancel(notifIdFor(targetPkg, userId)) }
        }

        fun postMockTestNotification(
            context: Context,
            targetPkg: String,
            userId: Int,
            showContent: Boolean
        ) {
            val label = resolveAppLabel(context, targetPkg)
            postDelegatedNotification(
                context = context,
                targetPkg = targetPkg,
                userId = userId,
                rawTitle = "$label · 测试联系人",
                rawContent = "这是一条 Noctis 实验性免唤醒推送代收测试消息（实际使用可能漏推或丢消息），点击将直接解冻并打开 $label",
                showContent = showContent,
                badgeIncrement = 1
            )
        }

        private fun resolveAppLabel(context: Context, pkg: String): String {
            return runCatching {
                val pm = context.packageManager
                val ai = pm.getApplicationInfo(
                    pkg,
                    PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES
                )
                pm.getApplicationLabel(ai).toString()
            }.getOrElse { DomesticImPresets.IM_PACKAGES[pkg] ?: pkg.substringAfterLast('.') }
        }

        private fun loadAppLargeIcon(context: Context, pkg: String): Bitmap? {
            return runCatching {
                val pm = context.packageManager
                val ai = pm.getApplicationInfo(
                    pkg,
                    PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES
                )
                val drawable = pm.getApplicationIcon(ai)
                if (drawable is BitmapDrawable && drawable.bitmap != null) {
                    return@runCatching drawable.bitmap
                }
                val size = 128
                val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                drawable.setBounds(0, 0, size, size)
                drawable.draw(canvas)
                bmp
            }.getOrNull()
        }
    }
}
