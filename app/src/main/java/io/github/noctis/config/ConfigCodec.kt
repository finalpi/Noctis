package io.github.noctis.config

import io.github.noctis.model.AccessibilityHideMode
import io.github.noctis.model.AppLockMethod
import io.github.noctis.model.AudioFocusRecord
import io.github.noctis.model.BlurMode
import io.github.noctis.model.ClipboardAuditRecord
import io.github.noctis.model.ClipboardPrivacyMode
import io.github.noctis.model.CustomOptimizationTemplate
import io.github.noctis.model.FreezeGroup
import io.github.noctis.model.FreezeMethod
import io.github.noctis.model.HomeWidgetId
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.LaunchOtherAppMode
import io.github.noctis.model.LaunchOtherAppRule
import io.github.noctis.model.NotificationRecord
import io.github.noctis.model.PrivacyCheatEntry
import io.github.noctis.model.PrivacyCheatRecord
import io.github.noctis.model.PrivacyOpEvent
import io.github.noctis.model.ProfileAction
import io.github.noctis.model.ProfileRule
import io.github.noctis.model.ProfileTrigger
import io.github.noctis.model.RuntimeEvent
import io.github.noctis.model.RuntimeStatus
import io.github.noctis.model.SensitiveOps
import io.github.noctis.model.SensorOffMode
import io.github.noctis.model.StartBlockRecord
import io.github.noctis.model.TemplateRuleAction
import io.github.noctis.model.TrafficFontStyle
import io.github.noctis.model.TrafficOverlayConfig
import io.github.noctis.model.TrafficOverlayLayout
import io.github.noctis.model.TrafficOverlayStyle
import io.github.noctis.model.TrafficStatusBarSlot
import io.github.noctis.model.TrampolineRule
import io.github.noctis.model.UserPkg
import io.github.noctis.model.VirtualGalleryPolicy
import io.github.noctis.model.VirtualGalleryTempItem
import org.json.JSONArray
import org.json.JSONObject

object ConfigCodec {

    const val PREF_GROUP = "noctis_config"
    const val KEY_CONFIG_JSON = "config_json"
    const val KEY_APPLOCK_UNLOCK = "applock_unlock"
    const val KEY_LAUNCH_OTHER_ALLOW = "launch_other_allow"
    const val SYSTEM_DIR = "/data/system/noctis"
    const val SYSTEM_CONFIG_PATH = "$SYSTEM_DIR/config.json"
    const val SYSTEM_STATUS_PATH = "$SYSTEM_DIR/status.json"
    const val SYSTEM_UNLOCK_PATH = "$SYSTEM_DIR/applock_unlock.json"
    const val SYSTEM_LAUNCH_ALLOW_PATH = "$SYSTEM_DIR/launch_allow.json"

    fun encodeConfig(config: NoctisConfig): String {
        val obj = JSONObject()
        obj.put("schemaVersion", 3)
        obj.put("oneKeyBoostFreezeAppEnabled", config.oneKeyBoostFreezeAppEnabled)

        obj.put("smartFreezeScreenOffEnabled", config.smartFreezeScreenOffEnabled)
        obj.put("smartFreezeDelaySeconds", config.smartFreezeDelaySeconds.coerceAtLeast(0))
        obj.put("freezeMethod", config.freezeMethod.name)
        obj.put("suspendKeepIconColorEnabled", config.suspendKeepIconColorEnabled)
        obj.put("enableOnLaunchEnabled", config.enableOnLaunchEnabled)
        obj.put("enableOnLaunchByDefault", config.enableOnLaunchByDefault)
        obj.put("smartFreezeShowTips", config.smartFreezeShowTips)
        obj.put("smartFreezeSkipForeground", config.smartFreezeSkipForeground)
        obj.put("smartFreezeSkipAudio", config.smartFreezeSkipAudio)
        obj.put("smartFreezeSkipNotification", config.smartFreezeSkipNotification)
        obj.put("smartFreezeOnTaskRemovedEnabled", config.smartFreezeOnTaskRemovedEnabled)
        obj.put("smartFreezePkgs", encodePkgSet(config.smartFreezePkgs))
        obj.put("enableOnLaunchPkgs", encodePkgSet(config.enableOnLaunchPkgs))
        val grpArr = JSONArray()
        config.freezeGroups.forEach { g ->
            grpArr.put(
                JSONObject()
                    .put("id", g.id)
                    .put("name", g.name)
                    .put("pkgs", encodePkgSet(g.packages))
                    .put("autoUnfreeze", g.autoUnfreezeTogether)
            )
        }
        obj.put("freezeGroups", grpArr)
        val depObj = JSONObject()
        config.freezeDependencies.forEach { (k, deps) ->
            if (deps.isNotEmpty()) depObj.put(k.toKey(), encodePkgSet(deps))
        }
        obj.put("freezeDependencies", depObj)

        obj.put("bgRestrictScreenOffEnabled", config.bgRestrictScreenOffEnabled)
        obj.put("bgRestrictDelaySeconds", config.bgRestrictDelaySeconds.coerceAtLeast(0))
        obj.put("bgSkipForeground", config.bgSkipForeground)
        obj.put("bgSkipAudioFocus", config.bgSkipAudioFocus)
        obj.put("bgSkipNotification", config.bgSkipNotification)
        obj.put("bgSkipRecentTask", config.bgSkipRecentTask)
        obj.put("bgRestrictPkgs", encodePkgSet(config.bgRestrictPkgs))

        obj.put("cleanOnTaskRemovedEnabled", config.cleanOnTaskRemovedEnabled)
        obj.put("taskRemovalCleanPkgs", encodePkgSet(config.taskRemovalCleanPkgs))
        obj.put("taskRemovalSkipNotification", config.taskRemovalSkipNotification)
        obj.put("taskRemovalSkipAudio", config.taskRemovalSkipAudio)
        obj.put("taskRemovalSkipVpn", config.taskRemovalSkipVpn)
        obj.put("recentForceExcludePkgs", encodePkgSet(config.recentForceExcludePkgs))
        obj.put("recentForceIncludePkgs", encodePkgSet(config.recentForceIncludePkgs))

        obj.put("startBlockerEnabled", config.startBlockerEnabled)
        obj.put("startBlockPkgs", encodePkgSet(config.startBlockPkgs))
        obj.put("startRules", JSONArray(config.startRules))

        obj.put("protectAudioFocus", config.protectAudioFocus)
        obj.put("protectForeground", config.protectForeground)
        obj.put("residentPkgs", encodePkgSet(config.residentPkgs))

        obj.put("smartStandbyEnabled", config.smartStandbyEnabled)
        obj.put("standbyStopService", config.standbyStopService)
        obj.put("standbyUnbindService", config.standbyUnbindService)
        obj.put("standbySetInactive", config.standbySetInactive)
        obj.put("standbyBlockBgServiceStart", config.standbyBlockBgServiceStart)
        obj.put("standbyBypassNotification", config.standbyBypassNotification)
        obj.put("standbyBypassVisibleWindow", config.standbyBypassVisibleWindow)
        obj.put("standbyOnScreenOff", config.standbyOnScreenOff)
        obj.put("standbyDelaySeconds", config.standbyDelaySeconds.coerceAtLeast(0))
        obj.put("standbyRules", JSONArray(config.standbyRules))
        obj.put("smartStandbyPkgs", encodePkgSet(config.smartStandbyPkgs))

        obj.put("appLockEnabled", config.appLockEnabled)
        obj.put("appLockMethod", config.appLockMethod.name)
        obj.put("appLockPinHash", config.appLockPinHash)
        obj.put("appLockCustomHint", config.appLockCustomHint)
        obj.put("appLockTimeoutSeconds", config.appLockTimeoutSeconds.coerceAtLeast(10))
        obj.put("appLockOnScreenOff", config.appLockOnScreenOff)
        obj.put("appLockOnAppSwitch", config.appLockOnAppSwitch)
        obj.put("appLockOnTaskRemoved", config.appLockOnTaskRemoved)
        obj.put("appLockWhitelistComponents", JSONArray(config.appLockWhitelistComponents.sorted()))
        obj.put("appLockPkgs", encodePkgSet(config.appLockPkgs))

        obj.put("taskBlurEnabled", config.taskBlurEnabled)
        obj.put("taskBlurMode", config.taskBlurMode.name)
        obj.put("taskBlurPkgs", encodePkgSet(config.taskBlurPkgs))

        obj.put("opsReminderEnabled", config.opsReminderEnabled)
        obj.put("opsReminderToastEnabled", config.opsReminderToastEnabled)
        obj.put("opsReminderCodes", JSONArray(config.opsReminderCodes.sorted()))
        obj.put("opsReminderPkgs", encodePkgSet(config.opsReminderPkgs))

        obj.put("sensorOffEnabled", config.sensorOffEnabled)
        obj.put("globalSensorOff", config.globalSensorOff)
        val sensorObj = JSONObject()
        config.sensorOffModes.forEach { (k, v) ->
            if (v != SensorOffMode.DEFAULT) sensorObj.put(k.toKey(), v.name)
        }
        obj.put("sensorOffModes", sensorObj)

        obj.put("preventUninstallPkgs", encodePkgSet(config.preventUninstallPkgs))
        obj.put("preventClearDataPkgs", encodePkgSet(config.preventClearDataPkgs))
        obj.put("preventUpdatePkgs", encodePkgSet(config.preventUpdatePkgs))

        obj.put("privacyCheatEnabled", config.privacyCheatEnabled)
        obj.put("globalHideA11y", config.globalAccessibilityHideMode.name)
        val cheatsObj = JSONObject()
        config.privacyCheats.forEach { (k, v) ->
            if (v.isActive) {
                cheatsObj.put(
                    k.toKey(),
                    JSONObject()
                        .put("androidId", v.spoofAndroidId)
                        .put("imei", v.spoofImei)
                        .put("meid", v.spoofMeid)
                        .put("line1", v.spoofLine1Number)
                        .put("simSerial", v.spoofSimSerial)
                        .put("simCountry", v.spoofSimCountryIso)
                        .put("simOpName", v.spoofSimOperatorName)
                        .put("netCountry", v.spoofNetCountryIso)
                        .put("netOpName", v.spoofNetOperatorName)
                        .put("hideApps", v.hideInstalledApps)
                        .put("hideA11y", v.hideAccessibilityMode.name)
                )
            }
        }
        obj.put("privacyCheats", cheatsObj)

        val opsObj = JSONObject()
        config.customAppOps.forEach { (k, v) -> opsObj.put(k, v) }
        obj.put("customAppOps", opsObj)

        obj.put("trampolineEnabled", config.trampolineEnabled)
        val trampArr = JSONArray()
        config.trampolineRules.forEach { r ->
            trampArr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("fromPkg", r.fromPackage)
                    .put("fromAct", r.fromActivity)
                    .put("toPkg", r.toPackage)
                    .put("toAct", r.toActivity)
                    .put("enabled", r.enabled)
                    .put("note", r.note)
            )
        }
        obj.put("trampolineRules", trampArr)

        obj.put("profileEnabled", config.profileEnabled)
        val profArr = JSONArray()
        config.profileRules.forEach { r ->
            profArr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("name", r.name)
                    .put("enabled", r.enabled)
                    .put("trigger", r.trigger.name)
                    .put("matchPkg", r.matchPackage)
                    .put("delay", r.delaySeconds)
                    .put("action", r.action.name)
                    .put("target", r.actionTarget)
            )
        }
        obj.put("profileRules", profArr)

        obj.put("wakelockBlockerEnabled", config.wakelockBlockerEnabled)
        obj.put("blockedWakelocks", JSONArray(config.blockedWakelocks.sorted()))
        obj.put("alarmBlockerEnabled", config.alarmBlockerEnabled)
        obj.put("blockedAlarms", JSONArray(config.blockedAlarms.sorted()))

        obj.put("launchOtherAppEnabled", config.launchOtherAppEnabled)
        val loaObj = JSONObject()
        config.launchOtherAppRules.forEach { (k, r) ->
            if (r.mode != LaunchOtherAppMode.ALLOW) {
                loaObj.put(
                    k.toKey(),
                    JSONObject()
                        .put("mode", r.mode.name)
                        .put("allowed", JSONArray(r.allowedTargets.sorted()))
                )
            }
        }
        obj.put("launchOtherAppRules", loaObj)

        obj.put("shortcutCleanerEnabled", config.shortcutCleanerEnabled)
        obj.put("hiddenShortcuts", JSONArray(config.hiddenShortcuts.sorted()))

        obj.put("notificationRecorderEnabled", config.notificationRecorderEnabled)
        obj.put("lightOnNotificationEnabled", config.lightOnNotificationEnabled)
        obj.put("lightOnNotificationPkgs", encodePkgSet(config.lightOnNotificationPkgs))
        obj.put("audioFocusHistoryEnabled", config.audioFocusHistoryEnabled)

        obj.put("imRelayEnabled", config.imRelayEnabled)
        obj.put("imRelayPkgs", encodePkgSet(config.imRelayPkgs))
        obj.put("imRelayPushWakeEnabled", config.imRelayPushWakeEnabled)
        obj.put("imRelayShowContent", config.imRelayShowContent)
        obj.put("imRelaySkipIfRunning", config.imRelaySkipIfRunning)
        obj.put("imRelayWakeAppOnPush", config.imRelayWakeAppOnPush)
        obj.put("imRelayWakeOnCall", config.imRelayWakeOnCall)
        obj.put("imRelayPulseEnabled", config.imRelayPulseEnabled)
        obj.put("imRelayPulseIntervalMinutes", config.imRelayPulseIntervalMinutes.coerceIn(5, 180))
        obj.put("imRelayWakeWindowSeconds", config.imRelayWakeWindowSeconds.coerceIn(10, 120))
        obj.put("imRelayPulseOnScreenOff", config.imRelayPulseOnScreenOff)
        obj.put("imRelayKeepNotification", config.imRelayKeepNotification)

        val customTplArr = JSONArray()
        config.customTemplates.forEach { t ->
            customTplArr.put(
                JSONObject()
                    .put("id", t.id)
                    .put("name", t.name)
                    .put("note", t.note)
                    .put("actions", JSONArray(t.actions.map { it.name }.sorted()))
                    .put("pkgs", encodePkgSet(t.packages))
                    .apply { t.freezeMethod?.let { put("freezeMethod", it.name) } }
                    .put("updatedAtMs", t.updatedAtMs)
            )
        }
        obj.put("customTemplates", customTplArr)

        obj.put("virtualGalleryEnabled", config.virtualGalleryEnabled)
        obj.put("virtualGalleryGlobalMode", config.virtualGalleryGlobalMode)
        obj.put("virtualGalleryAllowSelfOwned", config.virtualGalleryAllowSelfOwned)
        obj.put("virtualGalleryAllowedFolders", JSONArray(config.virtualGalleryAllowedFolders.sorted()))
        obj.put("virtualGalleryWhitelistPkgs", encodePkgSet(config.virtualGalleryWhitelistPkgs))
        obj.put("virtualGalleryTargetPkgs", encodePkgSet(config.virtualGalleryTargetPkgs))
        val vgTempArr = JSONArray()
        config.virtualGalleryTempItems.forEach { item ->
            vgTempArr.put(
                JSONObject()
                    .put("id", item.mediaId)
                    .put("path", item.path)
                    .put("name", item.displayName)
                    .put("added", item.addedAtMs)
                    .put("expires", item.expiresAtMs)
                    .put("targetPkg", item.targetPackage)
                    .put("uri", item.uriString)
                    .put("mirrorUri", item.mirrorUriString)
                    .put("mirrorPath", item.mirrorPath)
                    .put("mirrorMode", item.mirrorMode)
            )
        }
        obj.put("virtualGalleryTempItems", vgTempArr)

        obj.put("memAutoTrimOnScreenOff", config.memAutoTrimOnScreenOff)
        obj.put("memAutoTrimDelaySeconds", config.memAutoTrimDelaySeconds.coerceIn(0, 120))
        obj.put("memAutoCleanChildOnScreenOff", config.memAutoCleanChildOnScreenOff)

        obj.put("telemetryEnabled", config.telemetryEnabled)
        obj.put("telemetryRetentionDays", config.telemetryRetentionDays.coerceIn(7, 180))
        obj.put("insightLockedPkgs", JSONArray(config.insightLockedPkgs.sorted()))
        obj.put("insightDismissedKeys", JSONArray(config.insightDismissedKeys.sorted()))

        val to = config.trafficOverlay
        obj.put(
            "trafficOverlay",
            JSONObject()
                .put("enabled", to.enabled)
                .put("style", to.style.name)
                .put("layout", to.layout.name)
                .put("statusBarSlot", to.statusBarSlot.name)
                .put("touchThrough", to.touchThrough)
                .put("showTopApp", to.showTopApp)
                .put("hideWhenIdle", to.hideThresholdKBps > 0 || to.hideWhenIdle)
                .put("hideThresholdKBps", to.hideThresholdKBps.coerceIn(0, 100_000))
                .put("hideInLandscape", to.hideInLandscape)
                .put("snapToEdge", to.snapToEdge)
                .put("autoStatusBarColor", to.autoStatusBarColor)
                .put("fontStyle", to.fontStyle.name)
                .put("fontSizeSp", to.fontSizeSp.coerceIn(7, 18))
                .put("opacityPercent", to.opacityPercent.coerceIn(25, 100))
                .put("refreshIntervalMs", to.refreshIntervalMs.coerceIn(500, 3000))
                .put("posXDp", to.posXDp.coerceIn(0, 600))
                .put("posYDp", to.posYDp.coerceIn(0, 1200))
        )

        obj.put("homeWidgets", JSONArray(HomeWidgetId.sanitize(config.homeWidgets).map { it.name }))
        obj.put("homeWideWidgets", JSONArray(config.homeWideWidgets.map { it.name }.sorted()))

        obj.put("clipboardGuardEnabled", config.clipboardGuardEnabled)
        obj.put("clipboardPrivacyMode", config.clipboardPrivacyMode.name)
        obj.put("clipboardAllowLockscreenForWhitelist", config.clipboardAllowLockscreenForWhitelist)
        obj.put("clipboardHideToastForWhitelist", config.clipboardHideToastForWhitelist)
        obj.put("clipboardAutoCopyScreenshots", config.clipboardAutoCopyScreenshots)
        obj.put("clipboardAutoClearAfterCopySeconds", config.clipboardAutoClearAfterCopySeconds.coerceIn(0, 3600))
        obj.put("clipboardClearOnScreenOffEnabled", config.clipboardClearOnScreenOffEnabled)
        obj.put("clipboardClearOnScreenOffDelaySeconds", config.clipboardClearOnScreenOffDelaySeconds.coerceIn(0, 300))
        obj.put("clipboardAuditEnabled", config.clipboardAuditEnabled)
        obj.put("clipboardWhitelistPkgs", encodePkgSet(config.clipboardWhitelistPkgs))
        obj.put("clipboardBlockReadPkgs", encodePkgSet(config.clipboardBlockReadPkgs))

        obj.put("updatedAtMs", config.updatedAtMs)
        return obj.toString()
    }

    fun decodeConfig(json: String?): NoctisConfig {
        if (json.isNullOrBlank()) return NoctisConfig()
        return try {
            val obj = JSONObject(json)

            val reminderCodes = obj.optJSONArray("opsReminderCodes")?.let { arr ->
                val s = linkedSetOf<Int>()
                for (i in 0 until arr.length()) s += arr.optInt(i)
                s
            } ?: setOf(
                SensitiveOps.OP_CAMERA,
                SensitiveOps.OP_RECORD_AUDIO,
                SensitiveOps.OP_FINE_LOCATION,
                SensitiveOps.OP_READ_CLIPBOARD
            )

            val sensorModes = linkedMapOf<UserPkg, SensorOffMode>()
            obj.optJSONObject("sensorOffModes")?.let { sObj ->
                val keys = sObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val up = UserPkg.parse(k) ?: continue
                    val mode = SensorOffMode.fromName(sObj.optString(k))
                    if (mode != SensorOffMode.DEFAULT) sensorModes[up] = mode
                }
            }
            // Backwards compatibility with v2 sensorOffPkgs array
            decodePkgSet(obj.optJSONArray("sensorOffPkgs")).forEach { up ->
                sensorModes.putIfAbsent(up, SensorOffMode.ALWAYS)
            }

            val cheats = linkedMapOf<UserPkg, PrivacyCheatEntry>()
            obj.optJSONObject("privacyCheats")?.let { cObj ->
                val keys = cObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val up = UserPkg.parse(k) ?: continue
                    val item = cObj.optJSONObject(k) ?: continue
                    cheats[up] = PrivacyCheatEntry(
                        spoofAndroidId = item.optString("androidId", ""),
                        spoofImei = item.optString("imei", ""),
                        spoofMeid = item.optString("meid", ""),
                        spoofLine1Number = item.optString("line1", ""),
                        spoofSimSerial = item.optString("simSerial", ""),
                        spoofSimCountryIso = item.optString("simCountry", ""),
                        spoofSimOperatorName = item.optString("simOpName", ""),
                        spoofNetCountryIso = item.optString("netCountry", ""),
                        spoofNetOperatorName = item.optString("netOpName", ""),
                        hideInstalledApps = item.optBoolean("hideApps", false),
                        hideAccessibilityMode = AccessibilityHideMode.fromName(item.optString("hideA11y", "OFF"))
                    )
                }
            }

            val customOps = linkedMapOf<String, Int>()
            obj.optJSONObject("customAppOps")?.let { oObj ->
                val keys = oObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    customOps[k] = oObj.optInt(k, 0)
                }
            }

            val trampRules = mutableListOf<TrampolineRule>()
            obj.optJSONArray("trampolineRules")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val it = arr.optJSONObject(i) ?: continue
                    trampRules += TrampolineRule(
                        id = it.optString("id", "t_$i"),
                        fromPackage = it.optString("fromPkg", ""),
                        fromActivity = it.optString("fromAct", "*"),
                        toPackage = it.optString("toPkg", ""),
                        toActivity = it.optString("toAct", ""),
                        enabled = it.optBoolean("enabled", true),
                        note = it.optString("note", "")
                    )
                }
            }

            val profRules = mutableListOf<ProfileRule>()
            obj.optJSONArray("profileRules")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val it = arr.optJSONObject(i) ?: continue
                    profRules += ProfileRule(
                        id = it.optString("id", "p_$i"),
                        name = it.optString("name", "规则"),
                        enabled = it.optBoolean("enabled", true),
                        trigger = ProfileTrigger.fromName(it.optString("trigger")),
                        matchPackage = it.optString("matchPkg", "*"),
                        delaySeconds = it.optInt("delay", 0).coerceAtLeast(0),
                        action = ProfileAction.fromName(it.optString("action")),
                        actionTarget = it.optString("target", "")
                    )
                }
            }

            val loaRules = linkedMapOf<UserPkg, LaunchOtherAppRule>()
            obj.optJSONObject("launchOtherAppRules")?.let { lObj ->
                val keys = lObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val up = UserPkg.parse(k) ?: continue
                    val item = lObj.optJSONObject(k) ?: continue
                    loaRules[up] = LaunchOtherAppRule(
                        mode = LaunchOtherAppMode.fromName(item.optString("mode")),
                        allowedTargets = decodeStringSet(item.optJSONArray("allowed"))
                    )
                }
            }

            val freezeGroups = mutableListOf<FreezeGroup>()
            obj.optJSONArray("freezeGroups")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val it = arr.optJSONObject(i) ?: continue
                    freezeGroups += FreezeGroup(
                        id = it.optString("id", "fg_$i"),
                        name = it.optString("name", "分组"),
                        packages = decodePkgSet(it.optJSONArray("pkgs")),
                        autoUnfreezeTogether = it.optBoolean("autoUnfreeze", true)
                    )
                }
            }

            val freezeDeps = linkedMapOf<UserPkg, Set<UserPkg>>()
            obj.optJSONObject("freezeDependencies")?.let { dObj ->
                val keys = dObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val up = UserPkg.parse(k) ?: continue
                    val deps = decodePkgSet(dObj.optJSONArray(k))
                    if (deps.isNotEmpty()) freezeDeps[up] = deps
                }
            }

            val customTemplates = mutableListOf<CustomOptimizationTemplate>()
            obj.optJSONArray("customTemplates")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val it = arr.optJSONObject(i) ?: continue
                    val actions = linkedSetOf<TemplateRuleAction>()
                    it.optJSONArray("actions")?.let { aArr ->
                        for (j in 0 until aArr.length()) {
                            TemplateRuleAction.fromName(aArr.optString(j))?.let { act -> actions += act }
                        }
                    }
                    customTemplates += CustomOptimizationTemplate(
                        id = it.optString("id", "ctpl_$i"),
                        name = it.optString("name", "自定义模板 ${i + 1}").ifBlank { "自定义模板 ${i + 1}" },
                        note = it.optString("note", ""),
                        actions = actions,
                        packages = decodePkgSet(it.optJSONArray("pkgs")),
                        freezeMethod = if (it.has("freezeMethod")) FreezeMethod.fromName(it.optString("freezeMethod")) else null,
                        updatedAtMs = it.optLong("updatedAtMs", 0L)
                    )
                }
            }

            val vgFolders = if (obj.has("virtualGalleryAllowedFolders")) {
                decodeStringSet(obj.optJSONArray("virtualGalleryAllowedFolders"))
            } else {
                VirtualGalleryPolicy.DEFAULT_ALLOWED_FOLDERS
            }
            val vgTemps = mutableListOf<VirtualGalleryTempItem>()
            obj.optJSONArray("virtualGalleryTempItems")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val it = arr.optJSONObject(i) ?: continue
                    vgTemps += VirtualGalleryTempItem(
                        mediaId = it.optLong("id", -1L),
                        path = it.optString("path", ""),
                        displayName = it.optString("name", ""),
                        addedAtMs = it.optLong("added", 0L),
                        expiresAtMs = it.optLong("expires", 0L),
                        targetPackage = it.optString("targetPkg", ""),
                        uriString = it.optString("uri", ""),
                        mirrorUriString = it.optString("mirrorUri", ""),
                        mirrorPath = it.optString("mirrorPath", ""),
                        mirrorMode = it.optString("mirrorMode", "")
                    )
                }
            }

            val trafficOverlayCfg = obj.optJSONObject("trafficOverlay")?.let { t ->
                val legacyHideIdle = t.optBoolean("hideWhenIdle", false)
                val thresholdKb = if (t.has("hideThresholdKBps")) {
                    t.optInt("hideThresholdKBps", 0).coerceIn(0, 100_000)
                } else if (legacyHideIdle) {
                    1
                } else 0
                TrafficOverlayConfig(
                    enabled = t.optBoolean("enabled", false),
                    style = TrafficOverlayStyle.fromName(t.optString("style")),
                    layout = TrafficOverlayLayout.fromName(t.optString("layout")),
                    statusBarSlot = TrafficStatusBarSlot.fromName(t.optString("statusBarSlot")),
                    touchThrough = t.optBoolean("touchThrough", false),
                    showTopApp = t.optBoolean("showTopApp", false),
                    hideWhenIdle = thresholdKb > 0,
                    hideThresholdKBps = thresholdKb,
                    hideInLandscape = t.optBoolean("hideInLandscape", true),
                    snapToEdge = t.optBoolean("snapToEdge", false),
                    autoStatusBarColor = t.optBoolean("autoStatusBarColor", true),
                    fontStyle = TrafficFontStyle.fromName(t.optString("fontStyle")),
                    fontSizeSp = t.optInt("fontSizeSp", 10).coerceIn(7, 18),
                    opacityPercent = t.optInt("opacityPercent", 90).coerceIn(25, 100),
                    refreshIntervalMs = t.optInt("refreshIntervalMs", 1000).coerceIn(500, 3000),
                    posXDp = t.optInt("posXDp", 72).coerceIn(0, 600),
                    posYDp = t.optInt("posYDp", 10).coerceIn(0, 1200)
                )
            } ?: TrafficOverlayConfig()

            NoctisConfig(
                oneKeyBoostFreezeAppEnabled = obj.optBoolean("oneKeyBoostFreezeAppEnabled", false),
                smartFreezeScreenOffEnabled = obj.optBoolean("smartFreezeScreenOffEnabled", true),
                smartFreezeDelaySeconds = obj.optInt("smartFreezeDelaySeconds", 0).coerceAtLeast(0),
                freezeMethod = FreezeMethod.fromName(obj.optString("freezeMethod", FreezeMethod.SUSPEND.name)),
                suspendKeepIconColorEnabled = obj.optBoolean("suspendKeepIconColorEnabled", false),
                enableOnLaunchEnabled = obj.optBoolean("enableOnLaunchEnabled", true),
                enableOnLaunchByDefault = obj.optBoolean("enableOnLaunchByDefault", true),
                smartFreezeShowTips = obj.optBoolean("smartFreezeShowTips", false),
                smartFreezeSkipForeground = obj.optBoolean("smartFreezeSkipForeground", obj.optBoolean("protectForeground", true)),
                smartFreezeSkipAudio = obj.optBoolean("smartFreezeSkipAudio", obj.optBoolean("protectAudioFocus", true)),
                smartFreezeSkipNotification = obj.optBoolean("smartFreezeSkipNotification", false),
                smartFreezeOnTaskRemovedEnabled = obj.optBoolean("smartFreezeOnTaskRemovedEnabled", false),
                smartFreezePkgs = decodePkgSet(obj.optJSONArray("smartFreezePkgs")),
                enableOnLaunchPkgs = decodePkgSet(obj.optJSONArray("enableOnLaunchPkgs")),
                freezeGroups = freezeGroups,
                freezeDependencies = freezeDeps,
                bgRestrictScreenOffEnabled = obj.optBoolean("bgRestrictScreenOffEnabled", true),
                bgRestrictDelaySeconds = obj.optInt("bgRestrictDelaySeconds", 0).coerceAtLeast(0),
                bgSkipForeground = obj.optBoolean("bgSkipForeground", true),
                bgSkipAudioFocus = obj.optBoolean("bgSkipAudioFocus", true),
                bgSkipNotification = obj.optBoolean("bgSkipNotification", false),
                bgSkipRecentTask = obj.optBoolean("bgSkipRecentTask", false),
                bgRestrictPkgs = decodePkgSet(obj.optJSONArray("bgRestrictPkgs")),
                cleanOnTaskRemovedEnabled = obj.optBoolean("cleanOnTaskRemovedEnabled", false),
                taskRemovalCleanPkgs = decodePkgSet(obj.optJSONArray("taskRemovalCleanPkgs")),
                taskRemovalSkipNotification = obj.optBoolean("taskRemovalSkipNotification", true),
                taskRemovalSkipAudio = obj.optBoolean("taskRemovalSkipAudio", true),
                taskRemovalSkipVpn = obj.optBoolean("taskRemovalSkipVpn", true),
                recentForceExcludePkgs = decodePkgSet(obj.optJSONArray("recentForceExcludePkgs")),
                recentForceIncludePkgs = decodePkgSet(obj.optJSONArray("recentForceIncludePkgs")),
                startBlockerEnabled = obj.optBoolean("startBlockerEnabled", false),
                startBlockPkgs = decodePkgSet(obj.optJSONArray("startBlockPkgs")),
                startRules = decodeStringList(obj.optJSONArray("startRules")),
                protectAudioFocus = obj.optBoolean("protectAudioFocus", true),
                protectForeground = obj.optBoolean("protectForeground", true),
                residentPkgs = decodePkgSet(obj.optJSONArray("residentPkgs")),
                smartStandbyEnabled = obj.optBoolean("smartStandbyEnabled", false),
                standbyStopService = obj.optBoolean("standbyStopService", true),
                standbyUnbindService = obj.optBoolean("standbyUnbindService", false),
                standbySetInactive = obj.optBoolean("standbySetInactive", true),
                standbyBlockBgServiceStart = obj.optBoolean("standbyBlockBgServiceStart", true),
                standbyBypassNotification = obj.optBoolean("standbyBypassNotification", true),
                standbyBypassVisibleWindow = obj.optBoolean("standbyBypassVisibleWindow", true),
                standbyOnScreenOff = obj.optBoolean("standbyOnScreenOff", true),
                standbyDelaySeconds = obj.optInt("standbyDelaySeconds", 3).coerceAtLeast(0),
                standbyRules = decodeStringList(obj.optJSONArray("standbyRules")),
                smartStandbyPkgs = decodePkgSet(obj.optJSONArray("smartStandbyPkgs")),
                appLockEnabled = obj.optBoolean("appLockEnabled", false),
                appLockMethod = AppLockMethod.fromName(obj.optString("appLockMethod")),
                appLockPinHash = obj.optString("appLockPinHash", ""),
                appLockCustomHint = obj.optString("appLockCustomHint", ""),
                appLockTimeoutSeconds = obj.optInt("appLockTimeoutSeconds", 180).coerceAtLeast(10),
                appLockOnScreenOff = obj.optBoolean("appLockOnScreenOff", true),
                appLockOnAppSwitch = obj.optBoolean("appLockOnAppSwitch", false),
                appLockOnTaskRemoved = obj.optBoolean("appLockOnTaskRemoved", true),
                appLockWhitelistComponents = decodeStringSet(obj.optJSONArray("appLockWhitelistComponents")),
                appLockPkgs = decodePkgSet(obj.optJSONArray("appLockPkgs")),
                taskBlurEnabled = obj.optBoolean("taskBlurEnabled", false),
                taskBlurMode = BlurMode.fromName(obj.optString("taskBlurMode")),
                taskBlurPkgs = decodePkgSet(obj.optJSONArray("taskBlurPkgs")),
                opsReminderEnabled = obj.optBoolean("opsReminderEnabled", false),
                opsReminderToastEnabled = obj.optBoolean("opsReminderToastEnabled", true),
                opsReminderCodes = reminderCodes,
                opsReminderPkgs = decodePkgSet(obj.optJSONArray("opsReminderPkgs")),
                sensorOffEnabled = obj.optBoolean("sensorOffEnabled", false),
                globalSensorOff = obj.optBoolean("globalSensorOff", false),
                sensorOffModes = sensorModes,
                preventUninstallPkgs = decodePkgSet(obj.optJSONArray("preventUninstallPkgs")),
                preventClearDataPkgs = decodePkgSet(obj.optJSONArray("preventClearDataPkgs")),
                preventUpdatePkgs = decodePkgSet(obj.optJSONArray("preventUpdatePkgs")),
                privacyCheatEnabled = obj.optBoolean("privacyCheatEnabled", false),
                globalAccessibilityHideMode = AccessibilityHideMode.fromName(obj.optString("globalHideA11y", "OFF")),
                privacyCheats = cheats,
                customAppOps = customOps,
                trampolineEnabled = obj.optBoolean("trampolineEnabled", false),
                trampolineRules = trampRules,
                profileEnabled = obj.optBoolean("profileEnabled", false),
                profileRules = profRules,
                wakelockBlockerEnabled = obj.optBoolean("wakelockBlockerEnabled", false),
                blockedWakelocks = decodeStringSet(obj.optJSONArray("blockedWakelocks")),
                alarmBlockerEnabled = obj.optBoolean("alarmBlockerEnabled", false),
                blockedAlarms = decodeStringSet(obj.optJSONArray("blockedAlarms")),
                launchOtherAppEnabled = obj.optBoolean("launchOtherAppEnabled", false),
                launchOtherAppRules = loaRules,
                shortcutCleanerEnabled = obj.optBoolean("shortcutCleanerEnabled", false),
                hiddenShortcuts = decodeStringSet(obj.optJSONArray("hiddenShortcuts")),
                notificationRecorderEnabled = obj.optBoolean("notificationRecorderEnabled", false),
                lightOnNotificationEnabled = obj.optBoolean("lightOnNotificationEnabled", false),
                lightOnNotificationPkgs = decodePkgSet(obj.optJSONArray("lightOnNotificationPkgs")),
                audioFocusHistoryEnabled = obj.optBoolean("audioFocusHistoryEnabled", true),
                imRelayEnabled = obj.optBoolean("imRelayEnabled", false),
                imRelayPkgs = decodePkgSet(obj.optJSONArray("imRelayPkgs")),
                imRelayPushWakeEnabled = obj.optBoolean("imRelayPushWakeEnabled", true),
                imRelayShowContent = obj.optBoolean("imRelayShowContent", true),
                imRelaySkipIfRunning = obj.optBoolean("imRelaySkipIfRunning", true),
                imRelayWakeAppOnPush = obj.optBoolean("imRelayWakeAppOnPush", false),
                imRelayWakeOnCall = obj.optBoolean("imRelayWakeOnCall", true),
                imRelayPulseEnabled = obj.optBoolean("imRelayPulseEnabled", false),
                imRelayPulseIntervalMinutes = obj.optInt("imRelayPulseIntervalMinutes", 15).coerceIn(5, 180),
                imRelayWakeWindowSeconds = obj.optInt("imRelayWakeWindowSeconds", 20).coerceIn(10, 120),
                imRelayPulseOnScreenOff = obj.optBoolean("imRelayPulseOnScreenOff", true),
                imRelayKeepNotification = obj.optBoolean("imRelayKeepNotification", true),
                customTemplates = customTemplates,
                virtualGalleryEnabled = obj.optBoolean("virtualGalleryEnabled", false),
                virtualGalleryGlobalMode = obj.optBoolean("virtualGalleryGlobalMode", true),
                virtualGalleryAllowSelfOwned = obj.optBoolean("virtualGalleryAllowSelfOwned", true),
                virtualGalleryAllowedFolders = vgFolders,
                virtualGalleryWhitelistPkgs = decodePkgSet(obj.optJSONArray("virtualGalleryWhitelistPkgs")),
                virtualGalleryTargetPkgs = decodePkgSet(obj.optJSONArray("virtualGalleryTargetPkgs")),
                virtualGalleryTempItems = vgTemps,
                memAutoTrimOnScreenOff = obj.optBoolean("memAutoTrimOnScreenOff", false),
                memAutoTrimDelaySeconds = obj.optInt("memAutoTrimDelaySeconds", 5).coerceIn(0, 120),
                memAutoCleanChildOnScreenOff = obj.optBoolean("memAutoCleanChildOnScreenOff", false),
                telemetryEnabled = obj.optBoolean("telemetryEnabled", true),
                telemetryRetentionDays = obj.optInt("telemetryRetentionDays", 30).coerceIn(7, 180),
                insightLockedPkgs = decodeStringSet(obj.optJSONArray("insightLockedPkgs")),
                insightDismissedKeys = decodeStringSet(obj.optJSONArray("insightDismissedKeys")),
                trafficOverlay = trafficOverlayCfg,
                homeWidgets = run {
                    val arr = obj.optJSONArray("homeWidgets")
                    if (arr == null || arr.length() == 0) {
                        HomeWidgetId.DEFAULT_ORDER
                    } else {
                        val parsed = buildList {
                            for (i in 0 until arr.length()) {
                                HomeWidgetId.fromNameOrNull(arr.optString(i))?.let(::add)
                            }
                        }
                        HomeWidgetId.sanitize(parsed)
                    }
                },
                homeWideWidgets = run {
                    val arr = obj.optJSONArray("homeWideWidgets")
                    if (arr == null || arr.length() == 0) {
                        emptySet()
                    } else {
                        buildSet {
                            for (i in 0 until arr.length()) {
                                HomeWidgetId.fromNameOrNull(arr.optString(i))?.let(::add)
                            }
                        }
                    }
                },
                clipboardGuardEnabled = obj.optBoolean("clipboardGuardEnabled", false),
                clipboardPrivacyMode = ClipboardPrivacyMode.fromName(obj.optString("clipboardPrivacyMode")),
                clipboardAllowLockscreenForWhitelist = obj.optBoolean("clipboardAllowLockscreenForWhitelist", true),
                clipboardHideToastForWhitelist = obj.optBoolean("clipboardHideToastForWhitelist", true),
                clipboardAutoCopyScreenshots = obj.optBoolean("clipboardAutoCopyScreenshots", false),
                clipboardAutoClearAfterCopySeconds = obj.optInt("clipboardAutoClearAfterCopySeconds", 0).coerceIn(0, 3600),
                clipboardClearOnScreenOffEnabled = obj.optBoolean("clipboardClearOnScreenOffEnabled", false),
                clipboardClearOnScreenOffDelaySeconds = obj.optInt("clipboardClearOnScreenOffDelaySeconds", 15).coerceIn(0, 300),
                clipboardAuditEnabled = obj.optBoolean("clipboardAuditEnabled", true),
                clipboardWhitelistPkgs = decodePkgSet(obj.optJSONArray("clipboardWhitelistPkgs")),
                clipboardBlockReadPkgs = decodePkgSet(obj.optJSONArray("clipboardBlockReadPkgs")),
                updatedAtMs = obj.optLong("updatedAtMs", 0L)
            )
        } catch (_: Throwable) {
            NoctisConfig()
        }
    }

    fun encodeStatus(status: RuntimeStatus): String {
        val obj = JSONObject()
        obj.put("active", status.active)
        obj.put("frameworkName", status.frameworkName)
        obj.put("frameworkVersion", status.frameworkVersion)
        obj.put("apiVersion", status.apiVersion)
        obj.put("sdkInt", status.sdkInt)
        obj.put("bootTimeMs", status.bootTimeMs)
        obj.put("lastUpdatedMs", status.lastUpdatedMs)
        obj.put("configSource", status.configSource)
        val hooksObj = JSONObject()
        status.hooks.forEach { (k, v) -> hooksObj.put(k, v) }
        obj.put("hooks", hooksObj)

        obj.put("unfreezeCount", status.unfreezeCount)
        obj.put("freezeCount", status.freezeCount)
        obj.put("forceStopCount", status.forceStopCount)
        obj.put("startBlockedCount", status.startBlockedCount)
        obj.put("wakelockBlockedCount", status.wakelockBlockedCount)
        obj.put("alarmBlockedCount", status.alarmBlockedCount)
        obj.put("launchOtherBlockedCount", status.launchOtherBlockedCount)
        obj.put("appLockInterceptCount", status.appLockInterceptCount)
        obj.put("trampolineCount", status.trampolineCount)
        obj.put("preventProtectCount", status.preventProtectCount)
        obj.put("privacyRemindCount", status.privacyRemindCount)
        obj.put("shortcutFilterCount", status.shortcutFilterCount)
        obj.put("profileTriggerCount", status.profileTriggerCount)
        obj.put("standbyCount", status.standbyCount)
        obj.put("clipboardBlockedCount", status.clipboardBlockedCount)
        obj.put("clipboardWhitelistPassCount", status.clipboardWhitelistPassCount)

        obj.put("heldWakeLocks", JSONArray(status.heldWakeLocks))
        obj.put("seenWakelocks", JSONArray(status.seenWakelocks))
        obj.put("seenAlarms", JSONArray(status.seenAlarms))
        obj.put("seenShortcuts", JSONArray(status.seenShortcuts))

        val srArr = JSONArray()
        status.startRecords.forEach { r ->
            srArr.put(
                JSONObject().put("ts", r.timestampMs).put("pkg", r.targetPkg).put("uid", r.userId)
                    .put("caller", r.callerInfo).put("kind", r.kind).put("detail", r.detail)
            )
        }
        obj.put("startRecords", srArr)

        val privArr = JSONArray()
        status.privacyEvents.forEach { p ->
            privArr.put(
                JSONObject().put("ts", p.timestampMs).put("pkg", p.packageName).put("uid", p.userId)
                    .put("code", p.opCode).put("name", p.opName).put("blocked", p.blocked)
            )
        }
        obj.put("privacyEvents", privArr)

        val cheatArr = JSONArray()
        status.cheatRecords.forEach { c ->
            cheatArr.put(
                JSONObject().put("ts", c.timestampMs).put("pkg", c.packageName)
                    .put("field", c.fieldName).put("val", c.spoofedValue)
            )
        }
        obj.put("cheatRecords", cheatArr)

        val clipArr = JSONArray()
        status.clipboardRecords.forEach { r ->
            clipArr.put(
                JSONObject().put("ts", r.timestampMs).put("pkg", r.packageName)
                    .put("uid", r.userId).put("act", r.action).put("out", r.outcome)
            )
        }
        obj.put("clipboardRecords", clipArr)

        val notifArr = JSONArray()
        status.notifications.forEach { n ->
            notifArr.put(
                JSONObject().put("ts", n.timestampMs).put("pkg", n.packageName).put("uid", n.userId)
                    .put("title", n.title).put("text", n.text)
            )
        }
        obj.put("notifications", notifArr)

        val audioArr = JSONArray()
        status.audioFocusHistory.forEach { a ->
            audioArr.put(
                JSONObject().put("ts", a.timestampMs).put("pkg", a.packageName)
                    .put("uid", a.userId).put("gain", a.focusGain)
            )
        }
        obj.put("audioFocusHistory", audioArr)

        val eventsArr = JSONArray()
        status.events.forEach { ev ->
            eventsArr.put(
                JSONObject().put("ts", ev.timestampMs).put("type", ev.type)
                    .put("target", ev.target).put("detail", ev.detail)
            )
        }
        obj.put("events", eventsArr)
        return obj.toString()
    }

    fun decodeStatus(json: String?): RuntimeStatus {
        if (json.isNullOrBlank()) return RuntimeStatus()
        return try {
            val obj = JSONObject(json)
            val hooks = linkedMapOf<String, String>()
            obj.optJSONObject("hooks")?.let { hObj ->
                val it = hObj.keys()
                while (it.hasNext()) {
                    val key = it.next()
                    hooks[key] = hObj.optString(key, "")
                }
            }
            val startRecs = mutableListOf<StartBlockRecord>()
            obj.optJSONArray("startRecords")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val r = arr.optJSONObject(i) ?: continue
                    startRecs += StartBlockRecord(
                        r.optLong("ts", 0L), r.optString("pkg", ""), r.optInt("uid", 0),
                        r.optString("caller", ""), r.optString("kind", ""), r.optString("detail", "")
                    )
                }
            }
            val privEvents = mutableListOf<PrivacyOpEvent>()
            obj.optJSONArray("privacyEvents")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val p = arr.optJSONObject(i) ?: continue
                    privEvents += PrivacyOpEvent(
                        p.optLong("ts", 0L), p.optString("pkg", ""), p.optInt("uid", 0),
                        p.optInt("code", -1), p.optString("name", ""), p.optBoolean("blocked", false)
                    )
                }
            }
            val cheatRecs = mutableListOf<PrivacyCheatRecord>()
            obj.optJSONArray("cheatRecords")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val c = arr.optJSONObject(i) ?: continue
                    cheatRecs += PrivacyCheatRecord(
                        c.optLong("ts", 0L), c.optString("pkg", ""),
                        c.optString("field", ""), c.optString("val", "")
                    )
                }
            }
            val clipRecs = mutableListOf<ClipboardAuditRecord>()
            obj.optJSONArray("clipboardRecords")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val r = arr.optJSONObject(i) ?: continue
                    clipRecs += ClipboardAuditRecord(
                        r.optLong("ts", 0L), r.optString("pkg", ""),
                        r.optInt("uid", 0), r.optString("act", ""), r.optString("out", "")
                    )
                }
            }
            val notifs = mutableListOf<NotificationRecord>()
            obj.optJSONArray("notifications")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val n = arr.optJSONObject(i) ?: continue
                    notifs += NotificationRecord(
                        n.optLong("ts", 0L), n.optString("pkg", ""), n.optInt("uid", 0),
                        n.optString("title", ""), n.optString("text", "")
                    )
                }
            }
            val audioHist = mutableListOf<AudioFocusRecord>()
            obj.optJSONArray("audioFocusHistory")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val a = arr.optJSONObject(i) ?: continue
                    audioHist += AudioFocusRecord(
                        a.optLong("ts", 0L), a.optString("pkg", ""),
                        a.optInt("uid", 0), a.optInt("gain", 0)
                    )
                }
            }
            val events = mutableListOf<RuntimeEvent>()
            obj.optJSONArray("events")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val e = arr.optJSONObject(i) ?: continue
                    events += RuntimeEvent(
                        e.optLong("ts", 0L), e.optString("type", ""),
                        e.optString("target", ""), e.optString("detail", "")
                    )
                }
            }
            RuntimeStatus(
                active = obj.optBoolean("active", false),
                frameworkName = obj.optString("frameworkName", ""),
                frameworkVersion = obj.optString("frameworkVersion", ""),
                apiVersion = obj.optInt("apiVersion", 0),
                sdkInt = obj.optInt("sdkInt", 0),
                bootTimeMs = obj.optLong("bootTimeMs", 0L),
                lastUpdatedMs = obj.optLong("lastUpdatedMs", 0L),
                configSource = obj.optString("configSource", "unknown"),
                hooks = hooks,
                unfreezeCount = obj.optInt("unfreezeCount", 0),
                freezeCount = obj.optInt("freezeCount", 0),
                forceStopCount = obj.optInt("forceStopCount", 0),
                startBlockedCount = obj.optInt("startBlockedCount", 0),
                wakelockBlockedCount = obj.optInt("wakelockBlockedCount", 0),
                alarmBlockedCount = obj.optInt("alarmBlockedCount", 0),
                launchOtherBlockedCount = obj.optInt("launchOtherBlockedCount", 0),
                appLockInterceptCount = obj.optInt("appLockInterceptCount", 0),
                trampolineCount = obj.optInt("trampolineCount", 0),
                preventProtectCount = obj.optInt("preventProtectCount", 0),
                privacyRemindCount = obj.optInt("privacyRemindCount", 0),
                shortcutFilterCount = obj.optInt("shortcutFilterCount", 0),
                profileTriggerCount = obj.optInt("profileTriggerCount", 0),
                standbyCount = obj.optInt("standbyCount", 0),
                clipboardBlockedCount = obj.optInt("clipboardBlockedCount", 0),
                clipboardWhitelistPassCount = obj.optInt("clipboardWhitelistPassCount", 0),
                heldWakeLocks = decodeStringList(obj.optJSONArray("heldWakeLocks")),
                seenWakelocks = decodeStringList(obj.optJSONArray("seenWakelocks")),
                seenAlarms = decodeStringList(obj.optJSONArray("seenAlarms")),
                seenShortcuts = decodeStringList(obj.optJSONArray("seenShortcuts")),
                startRecords = startRecs,
                privacyEvents = privEvents,
                cheatRecords = cheatRecs,
                clipboardRecords = clipRecs,
                notifications = notifs,
                audioFocusHistory = audioHist,
                events = events
            )
        } catch (_: Throwable) {
            RuntimeStatus()
        }
    }

    private fun encodePkgSet(set: Set<UserPkg>): JSONArray {
        val arr = JSONArray()
        set.sorted().forEach { arr.put(it.toKey()) }
        return arr
    }

    private fun decodePkgSet(arr: JSONArray?): Set<UserPkg> {
        if (arr == null) return emptySet()
        val out = linkedSetOf<UserPkg>()
        for (i in 0 until arr.length()) {
            UserPkg.parse(arr.optString(i, ""))?.let { out += it }
        }
        return out
    }

    private fun decodeStringSet(arr: JSONArray?): Set<String> {
        if (arr == null) return emptySet()
        val out = linkedSetOf<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotEmpty()) out += s
        }
        return out
    }

    private fun decodeStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotEmpty()) out += s
        }
        return out
    }
}
