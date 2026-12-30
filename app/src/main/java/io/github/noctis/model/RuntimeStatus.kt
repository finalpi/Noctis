package io.github.noctis.model

data class RuntimeEvent(
    val timestampMs: Long,
    val type: String,
    val target: String,
    val detail: String
)

data class PrivacyOpEvent(
    val timestampMs: Long,
    val packageName: String,
    val userId: Int,
    val opCode: Int,
    val opName: String,
    val blocked: Boolean
)

data class NotificationRecord(
    val timestampMs: Long,
    val packageName: String,
    val userId: Int,
    val title: String,
    val text: String
)

data class StartBlockRecord(
    val timestampMs: Long,
    val targetPkg: String,
    val userId: Int,
    val callerInfo: String,
    val kind: String, // service / bind / broadcast / provider
    val detail: String
)

data class AudioFocusRecord(
    val timestampMs: Long,
    val packageName: String,
    val userId: Int,
    val focusGain: Int
)

data class PrivacyCheatRecord(
    val timestampMs: Long,
    val packageName: String,
    val fieldName: String,
    val spoofedValue: String
)

/**
 * Privacy-safe clipboard audit record: stores ONLY package, action and policy outcome —
 * NEVER stores any clipboard text, URI or content!
 */
data class ClipboardAuditRecord(
    val timestampMs: Long,
    val packageName: String,
    val userId: Int,
    val action: String,   // read / write / listen / auto_clear
    val outcome: String   // whitelist_bg / whitelist_lock / blocked_blacklist / blocked_strict / cleared_copy / cleared_screen_off
)

data class RuntimeStatus(
    val active: Boolean = false,
    val frameworkName: String = "",
    val frameworkVersion: String = "",
    val apiVersion: Int = 0,
    val sdkInt: Int = 0,
    val bootTimeMs: Long = 0L,
    val lastUpdatedMs: Long = 0L,
    val configSource: String = "unknown",
    val hooks: Map<String, String> = emptyMap(),
    val unfreezeCount: Int = 0,
    val freezeCount: Int = 0,
    val forceStopCount: Int = 0,
    val startBlockedCount: Int = 0,
    val wakelockBlockedCount: Int = 0,
    val alarmBlockedCount: Int = 0,
    val launchOtherBlockedCount: Int = 0,
    val appLockInterceptCount: Int = 0,
    val trampolineCount: Int = 0,
    val preventProtectCount: Int = 0,
    val privacyRemindCount: Int = 0,
    val shortcutFilterCount: Int = 0,
    val profileTriggerCount: Int = 0,
    val standbyCount: Int = 0,
    val clipboardBlockedCount: Int = 0,
    val clipboardWhitelistPassCount: Int = 0,
    val heldWakeLocks: List<String> = emptyList(),
    val seenWakelocks: List<String> = emptyList(),
    val seenAlarms: List<String> = emptyList(),
    val seenShortcuts: List<String> = emptyList(),
    val startRecords: List<StartBlockRecord> = emptyList(),
    val privacyEvents: List<PrivacyOpEvent> = emptyList(),
    val cheatRecords: List<PrivacyCheatRecord> = emptyList(),
    val clipboardRecords: List<ClipboardAuditRecord> = emptyList(),
    val notifications: List<NotificationRecord> = emptyList(),
    val audioFocusHistory: List<AudioFocusRecord> = emptyList(),
    val events: List<RuntimeEvent> = emptyList()
)
