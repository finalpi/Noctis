package io.github.noctis.config

import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.OptimizationPresets
import io.github.noctis.model.ParsedImportPlan
import io.github.noctis.model.PolicyEngine
import io.github.noctis.model.UserPkg
import org.json.JSONArray
import org.json.JSONObject

data class LanConfigApplyResult(
    val config: NoctisConfig,
    val mode: String,
    val changedKeys: List<String>,
    val summary: String
)

/**
 * Pure, JVM-testable JSON config patch/merge/template engine used by Noctis's LAN AI API Server.
 *
 * Supports 3 AI-friendly input formats:
 * 1. Full NoctisConfig replace (`PUT /api/config`)
 * 2. Noctis readable Optimization Template JSON (`format == "noctis-optimization-template"` or `rules` + `switches`)
 * 3. Partial NoctisConfig JSON merge + incremental `add` / `remove` array operations (`PATCH /api/config`):
 *    Example:
 *    {
 *      "memAutoTrimOnScreenOff": true,
 *      "add": { "smartFreezePkgs": ["com.taobao.taobao"], "bgRestrictPkgs": ["com.eg.android.AlipayGphone"] },
 *      "remove": { "smartFreezePkgs": ["com.tencent.mm"] }
 *    }
 */
object LanConfigPatcher {

    private val USER_PKG_ARRAY_KEYS = setOf(
        "smartFreezePkgs",
        "enableOnLaunchPkgs",
        "bgRestrictPkgs",
        "taskRemovalCleanPkgs",
        "recentForceExcludePkgs",
        "recentForceIncludePkgs",
        "startBlockPkgs",
        "residentPkgs",
        "smartStandbyPkgs",
        "appLockPkgs",
        "taskBlurPkgs",
        "opsReminderPkgs",
        "preventUninstallPkgs",
        "preventClearDataPkgs",
        "preventUpdatePkgs",
        "lightOnNotificationPkgs",
        "imRelayPkgs",
        "virtualGalleryWhitelistPkgs",
        "virtualGalleryTargetPkgs",
        "clipboardWhitelistPkgs",
        "clipboardBlockReadPkgs"
    )

    fun replaceFull(rawJson: String, nowMs: Long = System.currentTimeMillis()): Result<LanConfigApplyResult> {
        return runCatching {
            val trimmed = rawJson.trim()
            if (trimmed.isEmpty()) error("请求体为空")
            val obj = JSONObject(trimmed)
            if (obj.length() == 0) error("配置 JSON 不能为空对象")
            val decoded = ConfigCodec.decodeConfig(obj.toString()).copy(updatedAtMs = nowMs)
            LanConfigApplyResult(
                config = decoded,
                mode = "full_replace",
                changedKeys = obj.keys().asSequence().toList(),
                summary = "已完整替换配置（冻结 ${decoded.smartFreezePkgs.size} · 后台 ${decoded.bgRestrictPkgs.size} · 自启 ${decoded.startBlockPkgs.size}）"
            )
        }
    }

    fun applySmartPatch(
        current: NoctisConfig,
        rawJson: String,
        nowMs: Long = System.currentTimeMillis()
    ): Result<LanConfigApplyResult> {
        return runCatching {
            val trimmed = rawJson.trim()
            if (trimmed.isEmpty()) error("请求体为空")
            val payload = JSONObject(trimmed)
            if (payload.length() == 0) error("补丁 JSON 不能为空对象")

            // Auto-detect Noctis readable Optimization Template format (noctis_template_v1)
            val isTemplate = payload.optString("format").equals("noctis_template_v1", ignoreCase = true) ||
                payload.has("smartFreeze") ||
                payload.has("bgRestrict") ||
                payload.has("startBlock") ||
                payload.has("sensorOffOnStart") ||
                payload.has("imRelay") ||
                payload.has("dependencies")
            if (isTemplate) {
                return@runCatching when (val parsed = OptimizationPresets.parseImportJson(trimmed).getOrThrow()) {
                    is ParsedImportPlan.FromTemplate -> {
                        val updated = OptimizationPresets.applyTemplate(current, parsed.template).copy(updatedAtMs = nowMs)
                        LanConfigApplyResult(
                            config = updated,
                            mode = "template_${parsed.template.mode}",
                            changedKeys = listOf("template:${parsed.template.name}"),
                            summary = "已应用模板「${parsed.template.name}」(${parsed.template.mode})：冻结 ${updated.smartFreezePkgs.size} · 后台 ${updated.bgRestrictPkgs.size}"
                        )
                    }
                    is ParsedImportPlan.FromFullConfig -> {
                        val updated = parsed.config.copy(updatedAtMs = nowMs)
                        LanConfigApplyResult(
                            config = updated,
                            mode = "full_config",
                            changedKeys = listOf("full_config"),
                            summary = "已导入完整配置：冻结 ${updated.smartFreezePkgs.size} · 后台 ${updated.bgRestrictPkgs.size}"
                        )
                    }
                }
            }

            val base = JSONObject(ConfigCodec.encodeConfig(current))
            val changedKeys = linkedSetOf<String>()

            // 1. Direct top-level key overrides (excluding special "add" / "remove" helpers)
            val keys = payload.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (key == "add" || key == "remove") continue
                val value = payload.get(key)
                if (key in USER_PKG_ARRAY_KEYS && value is JSONArray) {
                    base.put(key, normalizeUserPkgArray(value))
                } else {
                    base.put(key, value)
                }
                changedKeys += key
            }

            // 2. Incremental "add": { "smartFreezePkgs": ["com.foo.bar", "0:com.baz"] }
            payload.optJSONObject("add")?.let { addObj ->
                val addKeys = addObj.keys()
                while (addKeys.hasNext()) {
                    val key = addKeys.next()
                    val toAdd = addObj.optJSONArray(key) ?: continue
                    val existing = base.optJSONArray(key) ?: JSONArray()
                    val merged = LinkedHashSet<String>()
                    for (i in 0 until existing.length()) {
                        existing.optString(i).takeIf { it.isNotBlank() }?.let { merged += it }
                    }
                    for (i in 0 until toAdd.length()) {
                        val rawItem = toAdd.optString(i).trim()
                        if (rawItem.isBlank()) continue
                        val normalized = if (key in USER_PKG_ARRAY_KEYS) {
                            normalizeSingleUserPkgKey(rawItem) ?: continue
                        } else rawItem
                        merged += normalized
                    }
                    base.put(key, JSONArray(merged.toList()))
                    changedKeys += "+$key"
                }
            }

            // 3. Incremental "remove": { "smartFreezePkgs": ["com.tencent.mm"] }
            payload.optJSONObject("remove")?.let { remObj ->
                val remKeys = remObj.keys()
                while (remKeys.hasNext()) {
                    val key = remKeys.next()
                    val toRem = remObj.optJSONArray(key) ?: continue
                    val existing = base.optJSONArray(key) ?: continue
                    val removeSet = HashSet<String>()
                    for (i in 0 until toRem.length()) {
                        val rawItem = toRem.optString(i).trim()
                        if (rawItem.isBlank()) continue
                        removeSet += rawItem
                        if (key in USER_PKG_ARRAY_KEYS) {
                            normalizeSingleUserPkgKey(rawItem)?.let { removeSet += it }
                            removeSet += rawItem.substringAfter(':', rawItem)
                        }
                    }
                    val kept = JSONArray()
                    for (i in 0 until existing.length()) {
                        val curItem = existing.optString(i)
                        val pkgPart = curItem.substringAfter(':', curItem)
                        if (curItem !in removeSet && pkgPart !in removeSet) {
                            kept.put(curItem)
                        }
                    }
                    base.put(key, kept)
                    changedKeys += "-$key"
                }
            }

            if (changedKeys.isEmpty()) error("未包含任何可应用的配置字段")

            val decoded = ConfigCodec.decodeConfig(base.toString()).copy(updatedAtMs = nowMs)
            val summary = buildString {
                append("已局部更新 ${changedKeys.size} 项（")
                append(changedKeys.take(4).joinToString(", "))
                if (changedKeys.size > 4) append(" 等")
                append("）")
            }
            LanConfigApplyResult(
                config = decoded,
                mode = "partial_patch",
                changedKeys = changedKeys.toList(),
                summary = summary
            )
        }
    }

    fun buildConfigSummaryJson(cfg: NoctisConfig): JSONObject = JSONObject().apply {
        put("smartFreezeCount", cfg.smartFreezePkgs.size)
        put("bgRestrictCount", cfg.bgRestrictPkgs.size)
        put("startBlockCount", cfg.startBlockPkgs.size)
        put("taskCleanCount", cfg.taskRemovalCleanPkgs.size)
        put("smartStandbyCount", cfg.smartStandbyPkgs.size)
        put("residentCount", cfg.residentPkgs.size)
        put("appLockCount", cfg.appLockPkgs.size)
        put("freezeMethod", cfg.freezeMethod.name)
        put("suspendKeepIconColorEnabled", cfg.suspendKeepIconColorEnabled)
        put("virtualGalleryEnabled", cfg.virtualGalleryEnabled)
        put("memAutoTrimOnScreenOff", cfg.memAutoTrimOnScreenOff)
        put("memAutoCleanChildOnScreenOff", cfg.memAutoCleanChildOnScreenOff)
        put("updatedAtMs", cfg.updatedAtMs)
    }

    private fun normalizeUserPkgArray(arr: JSONArray): JSONArray {
        val out = LinkedHashSet<String>()
        for (i in 0 until arr.length()) {
            normalizeSingleUserPkgKey(arr.optString(i))?.let { out += it }
        }
        return JSONArray(out.toList())
    }

    private fun normalizeSingleUserPkgKey(raw: String): String? {
        val s = raw.trim()
        if (s.isBlank()) return null
        val up = if (':' in s) {
            UserPkg.parse(s) ?: return null
        } else {
            UserPkg(0, s)
        }
        if (PolicyEngine.isProtectedCorePackage(up.packageName)) return null
        return up.toKey()
    }
}
