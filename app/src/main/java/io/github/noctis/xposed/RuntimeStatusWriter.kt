package io.github.noctis.xposed

import android.os.Handler
import io.github.noctis.config.ConfigCodec
import io.github.noctis.model.AudioFocusRecord
import io.github.noctis.model.ClipboardAuditRecord
import io.github.noctis.model.NotificationRecord
import io.github.noctis.model.PrivacyCheatRecord
import io.github.noctis.model.PrivacyOpEvent
import io.github.noctis.model.RuntimeEvent
import io.github.noctis.model.RuntimeStatus
import io.github.noctis.model.StartBlockRecord
import java.io.File
import java.util.ArrayDeque

class RuntimeStatusWriter(
    private val frameworkName: String,
    private val frameworkVersion: String,
    private val apiVersion: Int,
    private val sdkInt: Int,
    private val logWarn: (String, Throwable?) -> Unit = { _, _ -> }
) {
    private val lock = Any()
    private val bootTimeMs = System.currentTimeMillis()
    private val hooks = linkedMapOf<String, String>()
    private val events = ArrayDeque<RuntimeEvent>(MAX_EVENTS)
    private val startRecords = ArrayDeque<StartBlockRecord>(MAX_SUB_RECORDS)
    private val privacyEvents = ArrayDeque<PrivacyOpEvent>(MAX_SUB_RECORDS)
    private val cheatRecords = ArrayDeque<PrivacyCheatRecord>(MAX_SUB_RECORDS)
    private val clipboardRecords = ArrayDeque<ClipboardAuditRecord>(MAX_SUB_RECORDS)
    private val notifications = ArrayDeque<NotificationRecord>(MAX_SUB_RECORDS)
    private val audioHistory = ArrayDeque<AudioFocusRecord>(MAX_SUB_RECORDS)
    private val heldWakeLocks = LinkedHashSet<String>()
    private val seenWakelocks = LinkedHashSet<String>()
    private val seenAlarms = LinkedHashSet<String>()
    private val seenShortcuts = LinkedHashSet<String>()

    private var configSource: String = "init"
    private var unfreezeCount = 0
    private var freezeCount = 0
    private var forceStopCount = 0
    private var startBlockedCount = 0
    private var wakelockBlockedCount = 0
    private var alarmBlockedCount = 0
    private var launchOtherBlockedCount = 0
    private var appLockInterceptCount = 0
    private var trampolineCount = 0
    private var preventProtectCount = 0
    private var privacyRemindCount = 0
    private var shortcutFilterCount = 0
    private var profileTriggerCount = 0
    private var standbyCount = 0
    private var clipboardBlockedCount = 0
    private var clipboardWhitelistPassCount = 0

    @Volatile
    private var flushHandler: Handler? = null

    @Volatile
    private var flushScheduled = false

    @Volatile
    var onTelemetryEvent: ((type: String, pkg: String) -> Unit)? = null

    fun attachHandler(handler: Handler) {
        flushHandler = handler
        scheduleFlush()
    }

    fun recordHook(name: String, status: String) {
        synchronized(lock) { hooks[name] = status }
        scheduleFlush()
    }

    fun setConfigSource(source: String) {
        synchronized(lock) { configSource = source }
        scheduleFlush()
    }

    fun recordSeenWakeLock(pkg: String, tag: String) {
        val key = "$pkg|$tag"
        val added = synchronized(lock) {
            if (seenWakelocks.size >= MAX_SEEN && key !in seenWakelocks) false else seenWakelocks.add(key)
        }
        if (added) scheduleFlush()
    }

    fun recordSeenAlarm(pkg: String, tag: String) {
        val cleanTag = tag.replace('|', ' ').take(48)
        val key = "$pkg|$cleanTag"
        val added = synchronized(lock) {
            if (seenAlarms.size >= MAX_SEEN && key !in seenAlarms) false else seenAlarms.add(key)
        }
        if (added) scheduleFlush()
    }

    fun markWakeLockHeld(pkg: String, tag: String, held: Boolean) {
        val key = "$pkg|$tag"
        val changed = synchronized(lock) {
            if (held) {
                if (seenWakelocks.size < MAX_SEEN) seenWakelocks.add(key)
                heldWakeLocks.add(key)
            } else {
                heldWakeLocks.remove(key)
            }
        }
        if (changed) scheduleFlush()
    }

    fun recordSeenShortcut(pkg: String, shortcutId: String, label: String) {
        val cleanLabel = label.replace('|', ' ').take(40)
        val key = "$pkg|$shortcutId|$cleanLabel"
        val added = synchronized(lock) {
            if (seenShortcuts.size >= MAX_SEEN && key !in seenShortcuts) false else seenShortcuts.add(key)
        }
        if (added) scheduleFlush()
    }

    fun recordStartBlocked(targetPkg: String, userId: Int, callerInfo: String, kind: String, detail: String) {
        synchronized(lock) {
            if (startRecords.size >= MAX_SUB_RECORDS) startRecords.removeLast()
            startRecords.addFirst(StartBlockRecord(System.currentTimeMillis(), targetPkg, userId, callerInfo, kind, detail))
        }
        recordEvent(EVENT_START_BLOCK, "$userId:$targetPkg", "$kind:$detail <- $callerInfo")
    }

    fun recordPrivacyOp(pkg: String, userId: Int, opCode: Int, opName: String, blocked: Boolean): Boolean {
        val added = synchronized(lock) {
            privacyRemindCount++
            val head = privacyEvents.peekFirst()
            val now = System.currentTimeMillis()
            if (head != null && head.packageName == pkg && head.opCode == opCode && (now - head.timestampMs) < 3500L) {
                return@synchronized false
            }
            if (privacyEvents.size >= MAX_SUB_RECORDS) privacyEvents.removeLast()
            privacyEvents.addFirst(PrivacyOpEvent(now, pkg, userId, opCode, opName, blocked))
            true
        }
        if (added) scheduleFlush()
        return added
    }

    fun recordPrivacyCheat(pkg: String, fieldName: String, spoofedValue: String) {
        synchronized(lock) {
            val head = cheatRecords.peekFirst()
            val now = System.currentTimeMillis()
            if (head != null && head.packageName == pkg && head.fieldName == fieldName && (now - head.timestampMs) < 3000L) {
                return
            }
            if (cheatRecords.size >= MAX_SUB_RECORDS) cheatRecords.removeLast()
            cheatRecords.addFirst(PrivacyCheatRecord(now, pkg, fieldName, spoofedValue))
        }
        scheduleFlush()
    }

    fun recordClipboardAudit(pkg: String, userId: Int, action: String, outcome: String, logRecord: Boolean = true) {
        synchronized(lock) {
            if (outcome.startsWith("blocked")) clipboardBlockedCount++
            else if (outcome.startsWith("whitelist")) clipboardWhitelistPassCount++
            if (logRecord) {
                val head = clipboardRecords.peekFirst()
                val now = System.currentTimeMillis()
                if (head != null &&
                    head.packageName == pkg &&
                    head.userId == userId &&
                    head.action == action &&
                    head.outcome == outcome &&
                    (now - head.timestampMs) < 2500L
                ) {
                    return
                }
                if (clipboardRecords.size >= MAX_SUB_RECORDS) clipboardRecords.removeLast()
                clipboardRecords.addFirst(ClipboardAuditRecord(now, pkg, userId, action, outcome))
            }
        }
        scheduleFlush()
    }

    fun recordNotification(pkg: String, userId: Int, title: String, text: String) {
        synchronized(lock) {
            if (notifications.size >= MAX_SUB_RECORDS) notifications.removeLast()
            notifications.addFirst(NotificationRecord(System.currentTimeMillis(), pkg, userId, title.take(120), text.take(240)))
        }
        scheduleFlush()
    }

    fun recordAudioFocus(pkg: String, userId: Int, focusGain: Int) {
        synchronized(lock) {
            val head = audioHistory.peekFirst()
            val now = System.currentTimeMillis()
            if (head != null && head.packageName == pkg && (now - head.timestampMs) < 2000L) return
            if (audioHistory.size >= MAX_SUB_RECORDS) audioHistory.removeLast()
            audioHistory.addFirst(AudioFocusRecord(now, pkg, userId, focusGain))
        }
        scheduleFlush()
    }

    fun recordEvent(type: String, target: String, detail: String) {
        synchronized(lock) {
            when (type) {
                EVENT_UNFREEZE -> unfreezeCount++
                EVENT_FREEZE -> freezeCount++
                EVENT_FORCE_STOP -> forceStopCount++
                EVENT_START_BLOCK -> startBlockedCount++
                EVENT_WAKELOCK -> wakelockBlockedCount++
                EVENT_ALARM -> alarmBlockedCount++
                EVENT_LAUNCH_OTHER -> launchOtherBlockedCount++
                EVENT_APPLOCK -> appLockInterceptCount++
                EVENT_TRAMPOLINE -> trampolineCount++
                EVENT_PREVENT -> preventProtectCount++
                EVENT_SHORTCUT -> shortcutFilterCount++
                EVENT_PROFILE -> profileTriggerCount++
                EVENT_STANDBY -> standbyCount++
            }
            if (events.size >= MAX_EVENTS) events.removeLast()
            events.addFirst(RuntimeEvent(System.currentTimeMillis(), type, target, detail))
        }
        onTelemetryEvent?.let { cb ->
            if (type == EVENT_FREEZE || type == EVENT_UNFREEZE || type == EVENT_FORCE_STOP || type == EVENT_START_BLOCK) {
                val pkg = target.substringAfter(':', target)
                if (pkg.isNotBlank()) cb(type, pkg)
            }
        }
        scheduleFlush()
    }

    fun buildSnapshot(): RuntimeStatus = synchronized(lock) {
        RuntimeStatus(
            active = true,
            frameworkName = frameworkName,
            frameworkVersion = frameworkVersion,
            apiVersion = apiVersion,
            sdkInt = sdkInt,
            bootTimeMs = bootTimeMs,
            lastUpdatedMs = System.currentTimeMillis(),
            configSource = configSource,
            hooks = LinkedHashMap(hooks),
            unfreezeCount = unfreezeCount,
            freezeCount = freezeCount,
            forceStopCount = forceStopCount,
            startBlockedCount = startBlockedCount,
            wakelockBlockedCount = wakelockBlockedCount,
            alarmBlockedCount = alarmBlockedCount,
            launchOtherBlockedCount = launchOtherBlockedCount,
            appLockInterceptCount = appLockInterceptCount,
            trampolineCount = trampolineCount,
            preventProtectCount = preventProtectCount,
            privacyRemindCount = privacyRemindCount,
            shortcutFilterCount = shortcutFilterCount,
            profileTriggerCount = profileTriggerCount,
            standbyCount = standbyCount,
            clipboardBlockedCount = clipboardBlockedCount,
            clipboardWhitelistPassCount = clipboardWhitelistPassCount,
            heldWakeLocks = ArrayList(heldWakeLocks),
            seenWakelocks = ArrayList(seenWakelocks),
            seenAlarms = ArrayList(seenAlarms),
            seenShortcuts = ArrayList(seenShortcuts),
            startRecords = ArrayList(startRecords),
            privacyEvents = ArrayList(privacyEvents),
            cheatRecords = ArrayList(cheatRecords),
            clipboardRecords = ArrayList(clipboardRecords),
            notifications = ArrayList(notifications),
            audioFocusHistory = ArrayList(audioHistory),
            events = ArrayList(events)
        )
    }

    fun flushNow() {
        val snapshot = buildSnapshot()
        runCatching {
            val dir = File(ConfigCodec.SYSTEM_DIR)
            if (!dir.exists()) dir.mkdirs()
            val tmp = File(ConfigCodec.SYSTEM_DIR, "status.json.tmp")
            val dst = File(ConfigCodec.SYSTEM_STATUS_PATH)
            tmp.writeText(ConfigCodec.encodeStatus(snapshot), Charsets.UTF_8)
            tmp.setReadable(true, false)
            if (!tmp.renameTo(dst)) {
                dst.writeText(ConfigCodec.encodeStatus(snapshot), Charsets.UTF_8)
                dst.setReadable(true, false)
                tmp.delete()
            }
        }.onFailure { err ->
            logWarn("Failed to flush runtime status to ${ConfigCodec.SYSTEM_STATUS_PATH}", err)
        }
    }

    private fun scheduleFlush() {
        val h = flushHandler ?: return
        if (flushScheduled) return
        flushScheduled = true
        h.postDelayed({
            flushScheduled = false
            flushNow()
        }, 500L)
    }

    companion object {
        private const val MAX_EVENTS = 80
        private const val MAX_SUB_RECORDS = 60
        private const val MAX_SEEN = 180

        const val EVENT_UNFREEZE = "UNFREEZE"
        const val EVENT_FREEZE = "FREEZE"
        const val EVENT_FORCE_STOP = "FORCE_STOP"
        const val EVENT_START_BLOCK = "START_BLOCK"
        const val EVENT_WAKELOCK = "WAKELOCK"
        const val EVENT_ALARM = "ALARM"
        const val EVENT_LAUNCH_OTHER = "LAUNCH_OTHER"
        const val EVENT_APPLOCK = "APPLOCK"
        const val EVENT_TRAMPOLINE = "TRAMPOLINE"
        const val EVENT_PREVENT = "PREVENT"
        const val EVENT_SHORTCUT = "SHORTCUT"
        const val EVENT_PROFILE = "PROFILE"
        const val EVENT_STANDBY = "STANDBY"
        const val EVENT_IM_RELAY = "IM_RELAY"
        const val EVENT_CLIPBOARD = "CLIPBOARD"
        const val EVENT_SYSTEM = "SYSTEM"
    }
}
