package io.github.noctis.config

import android.content.Context
import io.github.noctis.model.BehaviorInsightsEngine
import io.github.noctis.model.TelemetryStore
import java.io.File

/**
 * Strictly local, owner-only (0600) storage for metadata-only behavior telemetry.
 * Stored under context.filesDir/insights/ and explicitly excluded from cloud/ADB backups
 * via backup_rules.xml and data_extraction_rules.xml.
 */
class BehaviorTelemetryRepository(context: Context) {

    private val dir = File(context.applicationContext.filesDir, "insights")
    private val file = File(dir, "behavior_v1.json")

    @Synchronized
    fun load(): TelemetryStore {
        if (!file.isFile || !file.canRead()) return TelemetryStore()
        return runCatching {
            BehaviorInsightsEngine.decodeStore(file.readText(Charsets.UTF_8))
        }.getOrDefault(TelemetryStore())
    }

    @Synchronized
    fun mergeDeltaAndPrune(deltaJson: String?, retentionDays: Int): TelemetryStore {
        val current = load()
        val delta = if (deltaJson.isNullOrBlank()) TelemetryStore() else BehaviorInsightsEngine.decodeStore(deltaJson)
        val merged = BehaviorInsightsEngine.mergeAndPrune(
            current = current,
            delta = delta,
            retentionDays = retentionDays
        )
        saveAtomic(merged)
        return merged
    }

    @Synchronized
    fun pruneOnly(retentionDays: Int): TelemetryStore {
        val current = load()
        val pruned = BehaviorInsightsEngine.mergeAndPrune(
            current = current,
            delta = TelemetryStore(),
            retentionDays = retentionDays
        )
        saveAtomic(pruned)
        return pruned
    }

    @Synchronized
    fun clearAll() {
        runCatching {
            if (file.exists()) file.delete()
            File(dir, "behavior_v1.json.tmp").takeIf { it.exists() }?.delete()
        }
    }

    @Synchronized
    fun storageBytes(): Long = if (file.isFile) file.length() else 0L

    private fun saveAtomic(store: TelemetryStore) {
        runCatching {
            if (!dir.exists()) {
                dir.mkdirs()
                dir.setReadable(false, false)
                dir.setReadable(true, true)
                dir.setWritable(false, false)
                dir.setWritable(true, true)
                dir.setExecutable(false, false)
                dir.setExecutable(true, true)
            }
            val tmp = File(dir, "behavior_v1.json.tmp")
            tmp.writeText(BehaviorInsightsEngine.encodeStore(store), Charsets.UTF_8)
            tmp.setReadable(false, false)
            tmp.setReadable(true, true)
            tmp.setWritable(false, false)
            tmp.setWritable(true, true)
            if (!tmp.renameTo(file)) {
                file.writeText(BehaviorInsightsEngine.encodeStore(store), Charsets.UTF_8)
                tmp.delete()
            }
            file.setReadable(false, false)
            file.setReadable(true, true)
            file.setWritable(false, false)
            file.setWritable(true, true)
        }
    }
}
