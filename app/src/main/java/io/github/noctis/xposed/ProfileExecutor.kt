package io.github.noctis.xposed

import android.os.Handler
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.PolicyEngine
import io.github.noctis.model.ProfileAction
import io.github.noctis.model.ProfileRule
import io.github.noctis.model.ProfileTrigger
import io.github.noctis.model.UserPkg

class ProfileExecutor(
    private val configProvider: () -> NoctisConfig,
    private val handlerProvider: () -> Handler?,
    private val statusWriter: RuntimeStatusWriter,
    private val onFreezeApp: (UserPkg, String) -> Unit,
    private val onUnfreezeApp: (UserPkg, String) -> Unit,
    private val onFreezeAll: () -> Unit,
    private val onForceStopApp: (UserPkg, String) -> Unit,
    private val onForceStopAllBg: () -> Unit,
    private val onStandbyIdle: (UserPkg, String) -> Unit,
    private val onShowToast: (String) -> Unit
) {
    fun dispatch(trigger: ProfileTrigger, eventPackage: String? = null, eventUserId: Int = 0) {
        val cfg = configProvider()
        val matched = PolicyEngine.matchingProfileRules(cfg, trigger, eventPackage)
        if (matched.isEmpty()) return

        val handler = handlerProvider()
        for (rule in matched) {
            val task = Runnable { executeRule(rule, eventPackage, eventUserId) }
            val delayMs = rule.delaySeconds.coerceAtLeast(0) * 1000L
            if (handler != null && delayMs > 0L) {
                handler.postDelayed(task, delayMs)
            } else if (handler != null) {
                handler.post(task)
            } else {
                task.run()
            }
        }
    }

    private fun executeRule(rule: ProfileRule, eventPackage: String?, eventUserId: Int) {
        val target = resolveTarget(rule, eventPackage, eventUserId)
        val reason = "profile:${rule.name}"
        when (rule.action) {
            ProfileAction.FREEZE_APP -> if (target != null) onFreezeApp(target, reason)
            ProfileAction.UNFREEZE_APP -> if (target != null) onUnfreezeApp(target, reason)
            ProfileAction.FREEZE_ALL -> onFreezeAll()
            ProfileAction.FORCE_STOP -> if (target != null) onForceStopApp(target, reason)
            ProfileAction.FORCE_STOP_ALL_BG -> onForceStopAllBg()
            ProfileAction.STANDBY_IDLE -> if (target != null) onStandbyIdle(target, reason)
            ProfileAction.SHOW_TOAST -> onShowToast(rule.actionTarget.ifBlank { rule.name })
            ProfileAction.LOG_ONLY -> Unit
        }
        statusWriter.recordEvent(
            RuntimeStatusWriter.EVENT_PROFILE,
            target?.toKey() ?: (eventPackage ?: "*"),
            "${rule.trigger.name} -> ${rule.action.name} (${rule.name})"
        )
    }

    private fun resolveTarget(rule: ProfileRule, eventPackage: String?, eventUserId: Int): UserPkg? {
        if (rule.actionTarget.isNotBlank()) {
            UserPkg.parse(rule.actionTarget)?.let { return it }
        }
        return if (!eventPackage.isNullOrBlank()) UserPkg(eventUserId, eventPackage) else null
    }
}
