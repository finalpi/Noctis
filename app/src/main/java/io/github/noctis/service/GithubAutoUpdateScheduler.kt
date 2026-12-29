package io.github.noctis.service

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import io.github.noctis.BuildConfig
import io.github.noctis.config.ConfigRepository
import io.github.noctis.model.GithubAutoUpdateConfig
import io.github.noctis.model.GithubUpdateHistoryEntry
import io.github.noctis.model.GithubUpdateSource
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.PolicyEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

object GithubAutoUpdateScheduler {

    const val JOB_ID = 0x4E4F4354 // "NOCT"

    fun syncSchedule(context: Context, config: GithubAutoUpdateConfig) {
        val appCtx = context.applicationContext
        val js = appCtx.getSystemService(JobScheduler::class.java) ?: return
        val activeSources = config.effectiveSources().filter { it.enabled }
        if (!config.enabled || activeSources.isEmpty()) {
            runCatching { js.cancel(JOB_ID) }
            return
        }

        val intervalMs = config.intervalHours
            .coerceIn(GithubAutoUpdateConfig.MIN_INTERVAL_HOURS, GithubAutoUpdateConfig.MAX_INTERVAL_HOURS) *
            3_600_000L
        val netType = if (config.wifiOnly) {
            JobInfo.NETWORK_TYPE_UNMETERED
        } else {
            JobInfo.NETWORK_TYPE_ANY
        }

        // Avoid redundant rescheduling if an identical job is already pending
        val existing = js.getPendingJob(JOB_ID)
        if (existing != null &&
            existing.intervalMillis == intervalMs &&
            existing.networkType == netType
        ) {
            return
        }

        val comp = ComponentName(appCtx, GithubAutoUpdateJobService::class.java)
        val persistedResult = runCatching {
            val info = JobInfo.Builder(JOB_ID, comp)
                .setPeriodic(intervalMs)
                .setRequiredNetworkType(netType)
                .setRequiresBatteryNotLow(true)
                .setPersisted(true)
                .build()
            js.schedule(info)
        }
        if (persistedResult.isFailure) {
            runCatching {
                val fallback = JobInfo.Builder(JOB_ID, comp)
                    .setPeriodic(intervalMs)
                    .setRequiredNetworkType(netType)
                    .setRequiresBatteryNotLow(true)
                    .build()
                js.schedule(fallback)
            }
        }
    }

    fun isScheduled(context: Context): Boolean {
        val js = context.applicationContext.getSystemService(JobScheduler::class.java) ?: return false
        return js.getPendingJob(JOB_ID) != null
    }

    internal fun loadCurrentConfig(context: Context): NoctisConfig {
        return SystemRpcClient.getConfig(context)
            ?: ConfigRepository(context).load()
    }
}

class GithubAutoUpdateJobService : JobService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var runningJob: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val appCtx = applicationContext
        runningJob?.cancel()
        runningJob = scope.launch {
            try {
                val cfg = GithubAutoUpdateScheduler.loadCurrentConfig(appCtx)
                if (cfg.githubAutoUpdate.enabled) {
                    GithubAutoUpdateEngine.runAllSources(
                        context = appCtx,
                        noctisConfig = cfg,
                        manualTrigger = false
                    )
                } else {
                    GithubAutoUpdateScheduler.syncSchedule(appCtx, cfg.githubAutoUpdate)
                }
            } catch (_: Throwable) {
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        runningJob?.cancel()
        runningJob = null
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

/**
 * Handles:
 * 1. `ACTION_MY_PACKAGE_REPLACED`: finalizes pending Noctis self-update notification & history
 *    (since PackageInstaller kills our own process during self-replacement) and restores JobScheduler.
 * 2. `ACTION_BOOT_COMPLETED`: restores JobScheduler schedule after reboot.
 */
class GithubAutoUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val appCtx = context.applicationContext
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (action == Intent.ACTION_MY_PACKAGE_REPLACED) {
                    GithubAutoUpdateEngine.cleanupCache(appCtx)
                    UpdateChecker.cleanupStaleUpdateApks(appCtx)
                    val marker = GithubUpdaterStateStore.consumePendingSelfUpdate(appCtx)
                    if (marker != null && System.currentTimeMillis() - marker.timestampMs < 30 * 60_000L) {
                        val nowVer = BuildConfig.VERSION_NAME
                        GithubUpdaterStateStore.appendHistory(
                            appCtx,
                            GithubUpdateHistoryEntry(
                                timestampMs = System.currentTimeMillis(),
                                packageName = PolicyEngine.SELF_PACKAGE,
                                appLabel = "Noctis",
                                repo = GithubUpdateSource.SELF_REPO,
                                fromVersion = marker.fromVersion,
                                toVersion = nowVer,
                                tagName = marker.targetTag,
                                assetName = marker.assetName,
                                success = true,
                                message = "自动静默更新完成"
                            )
                        )
                        GithubUpdateNotifier.notifySilentUpdateSuccess(
                            context = appCtx,
                            appLabel = "Noctis",
                            packageName = PolicyEngine.SELF_PACKAGE,
                            fromVersion = marker.fromVersion,
                            toVersion = nowVer,
                            tagName = marker.targetTag,
                            releaseNotes = marker.releaseNotes
                        )
                    }
                }
                val cfg = GithubAutoUpdateScheduler.loadCurrentConfig(appCtx)
                GithubAutoUpdateScheduler.syncSchedule(appCtx, cfg.githubAutoUpdate)
            } catch (_: Throwable) {
            } finally {
                pendingResult.finish()
            }
        }
    }
}
