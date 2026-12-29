package io.github.noctis.service

import android.content.Context
import io.github.noctis.model.GithubSourceRuntimeState
import io.github.noctis.model.GithubUpdateHistoryEntry
import io.github.noctis.model.GithubUpdateStatus
import io.github.noctis.model.PendingSelfUpdateMarker
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class GithubUpdaterLocalStoreSnapshot(
    val lastFullScanAtMs: Long = 0L,
    val sourceStates: Map<String, GithubSourceRuntimeState> = emptyMap(),
    val history: List<GithubUpdateHistoryEntry> = emptyList(),
    val pendingSelfUpdate: PendingSelfUpdateMarker? = null
)

/**
 * App-private local persistence for volatile GitHub updater runtime state
 * (last checked timestamps, cached tags/notes, update history, pending self-update completion marker).
 * Intentionally separated from NoctisConfig so background scans never churn system_server config reloads.
 */
object GithubUpdaterStateStore {

    private const val STATE_FILE_NAME = "github_updater_state.json"
    private const val MAX_HISTORY_ENTRIES = 80
    private val lock = Any()

    private fun stateFile(context: Context): File =
        File(context.applicationContext.filesDir, STATE_FILE_NAME)

    fun read(context: Context): GithubUpdaterLocalStoreSnapshot = synchronized(lock) {
        val file = stateFile(context)
        if (!file.isFile) return GithubUpdaterLocalStoreSnapshot()
        runCatching { decode(file.readText(Charsets.UTF_8)) }
            .getOrDefault(GithubUpdaterLocalStoreSnapshot())
    }

    fun update(
        context: Context,
        transform: (GithubUpdaterLocalStoreSnapshot) -> GithubUpdaterLocalStoreSnapshot
    ): GithubUpdaterLocalStoreSnapshot = synchronized(lock) {
        val cur = read(context)
        val next = transform(cur).let { snap ->
            if (snap.history.size > MAX_HISTORY_ENTRIES) {
                snap.copy(history = snap.history.take(MAX_HISTORY_ENTRIES))
            } else snap
        }
        writeLocked(context, next)
        next
    }

    fun updateSourceState(context: Context, state: GithubSourceRuntimeState): GithubUpdaterLocalStoreSnapshot =
        update(context) { cur ->
            cur.copy(sourceStates = cur.sourceStates + (state.sourceId to state))
        }

    fun appendHistory(context: Context, entry: GithubUpdateHistoryEntry): GithubUpdaterLocalStoreSnapshot =
        update(context) { cur ->
            cur.copy(history = (listOf(entry) + cur.history).take(MAX_HISTORY_ENTRIES))
        }

    fun setPendingSelfUpdate(context: Context, marker: PendingSelfUpdateMarker?) {
        update(context) { cur -> cur.copy(pendingSelfUpdate = marker) }
    }

    fun consumePendingSelfUpdate(context: Context): PendingSelfUpdateMarker? = synchronized(lock) {
        val cur = read(context)
        val marker = cur.pendingSelfUpdate ?: return null
        writeLocked(context, cur.copy(pendingSelfUpdate = null))
        marker
    }

    fun clearHistory(context: Context): GithubUpdaterLocalStoreSnapshot =
        update(context) { cur -> cur.copy(history = emptyList()) }

    private fun writeLocked(context: Context, snapshot: GithubUpdaterLocalStoreSnapshot) {
        val file = stateFile(context)
        val tmp = File(file.parentFile, "${file.name}.tmp")
        runCatching {
            file.parentFile?.mkdirs()
            tmp.writeText(encode(snapshot), Charsets.UTF_8)
            if (file.exists()) file.delete()
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }
    }

    internal fun encode(snapshot: GithubUpdaterLocalStoreSnapshot): String {
        val root = JSONObject()
        root.put("lastFullScanAtMs", snapshot.lastFullScanAtMs)

        val statesObj = JSONObject()
        snapshot.sourceStates.forEach { (id, s) ->
            statesObj.put(
                id,
                JSONObject()
                    .put("sourceId", s.sourceId)
                    .put("etag", s.etag)
                    .put("lastCheckedAtMs", s.lastCheckedAtMs)
                    .put("lastTagName", s.lastTagName)
                    .put("lastAssetName", s.lastAssetName)
                    .put("lastAssetSizeBytes", s.lastAssetSizeBytes)
                    .put("lastReleaseUrl", s.lastReleaseUrl)
                    .put("lastReleaseNotes", s.lastReleaseNotes)
                    .put("installedVersionAtCheck", s.installedVersionAtCheck)
                    .put("fetchMode", s.fetchMode)
                    .put("status", s.status.name)
                    .put("statusMessage", s.statusMessage)
            )
        }
        root.put("sourceStates", statesObj)

        val histArr = JSONArray()
        snapshot.history.forEach { h ->
            histArr.put(
                JSONObject()
                    .put("ts", h.timestampMs)
                    .put("pkg", h.packageName)
                    .put("label", h.appLabel)
                    .put("repo", h.repo)
                    .put("fromVer", h.fromVersion)
                    .put("toVer", h.toVersion)
                    .put("tag", h.tagName)
                    .put("asset", h.assetName)
                    .put("ok", h.success)
                    .put("msg", h.message)
            )
        }
        root.put("history", histArr)

        snapshot.pendingSelfUpdate?.let { p ->
            root.put(
                "pendingSelfUpdate",
                JSONObject()
                    .put("fromVer", p.fromVersion)
                    .put("fromCode", p.fromVersionCode)
                    .put("tag", p.targetTag)
                    .put("toVer", p.targetVersion)
                    .put("asset", p.assetName)
                    .put("notes", p.releaseNotes)
                    .put("ts", p.timestampMs)
            )
        }
        return root.toString()
    }

    internal fun decode(raw: String): GithubUpdaterLocalStoreSnapshot {
        if (raw.isBlank()) return GithubUpdaterLocalStoreSnapshot()
        val root = JSONObject(raw)
        val states = linkedMapOf<String, GithubSourceRuntimeState>()
        root.optJSONObject("sourceStates")?.let { obj ->
            val keys = obj.keys()
            while (keys.hasNext()) {
                val id = keys.next()
                val s = obj.optJSONObject(id) ?: continue
                states[id] = GithubSourceRuntimeState(
                    sourceId = s.optString("sourceId", id),
                    etag = s.optString("etag", ""),
                    lastCheckedAtMs = s.optLong("lastCheckedAtMs", 0L),
                    lastTagName = s.optString("lastTagName", ""),
                    lastAssetName = s.optString("lastAssetName", ""),
                    lastAssetSizeBytes = s.optLong("lastAssetSizeBytes", 0L),
                    lastReleaseUrl = s.optString("lastReleaseUrl", ""),
                    lastReleaseNotes = s.optString("lastReleaseNotes", ""),
                    installedVersionAtCheck = s.optString("installedVersionAtCheck", ""),
                    fetchMode = s.optString("fetchMode", ""),
                    status = GithubUpdateStatus.fromName(s.optString("status")),
                    statusMessage = s.optString("statusMessage", "")
                )
            }
        }

        val hist = mutableListOf<GithubUpdateHistoryEntry>()
        root.optJSONArray("history")?.let { arr ->
            for (i in 0 until arr.length()) {
                val h = arr.optJSONObject(i) ?: continue
                hist += GithubUpdateHistoryEntry(
                    timestampMs = h.optLong("ts", 0L),
                    packageName = h.optString("pkg", ""),
                    appLabel = h.optString("label", ""),
                    repo = h.optString("repo", ""),
                    fromVersion = h.optString("fromVer", ""),
                    toVersion = h.optString("toVer", ""),
                    tagName = h.optString("tag", ""),
                    assetName = h.optString("asset", ""),
                    success = h.optBoolean("ok", false),
                    message = h.optString("msg", "")
                )
            }
        }

        val pending = root.optJSONObject("pendingSelfUpdate")?.let { p ->
            PendingSelfUpdateMarker(
                fromVersion = p.optString("fromVer", ""),
                fromVersionCode = p.optLong("fromCode", 0L),
                targetTag = p.optString("tag", ""),
                targetVersion = p.optString("toVer", ""),
                assetName = p.optString("asset", ""),
                releaseNotes = p.optString("notes", ""),
                timestampMs = p.optLong("ts", 0L)
            )
        }

        return GithubUpdaterLocalStoreSnapshot(
            lastFullScanAtMs = root.optLong("lastFullScanAtMs", 0L),
            sourceStates = states,
            history = hist,
            pendingSelfUpdate = pending
        )
    }
}
