package io.github.noctis.xposed

import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import io.github.noctis.model.PolicyEngine
import io.github.noctis.model.TrafficFontStyle
import io.github.noctis.model.TrafficHistoryPolicy
import io.github.noctis.model.TrafficHistoryRange
import io.github.noctis.model.TrafficLayoutPolicy
import io.github.noctis.model.TrafficNetworkFilter
import io.github.noctis.model.TrafficOverlayConfig
import io.github.noctis.model.TrafficOverlayLayout
import io.github.noctis.model.TrafficOverlayStyle
import io.github.noctis.model.TrafficStatsFormatter
import io.github.noctis.model.TrafficUidLedger
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Calendar
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * system_server native floating traffic monitor & per-UID bandwidth sampler (Scheme B):
 * - Zero extra app process, zero persistent notification, zero SYSTEM_ALERT_WINDOW grant needed
 * - Supports both StatusBar touch-through dock mode and free draggable interactive capsule mode
 * - Samples TrafficStats (with deduplicated /proc/net/dev fallback) on NoctisCore worker thread
 * - Renders a lightweight native TextView on system_server UiThread with full exception isolation
 */
class TrafficOverlayController(
    private val classLoader: ClassLoader,
    private val bridge: SystemBridge,
    private val configProvider: () -> TrafficOverlayConfig,
    private val contextProvider: () -> Context?,
    private val amsProvider: () -> Any?,
    private val workerHandlerProvider: () -> Handler?,
    private val onPositionPersisted: (posXDp: Int, posYDp: Int) -> Unit,
    private val logWarn: (String, Throwable?) -> Unit
) {
    private data class CachedUidMeta(
        val uid: Int,
        val userId: Int,
        val packageName: String,
        val label: String
    )

    private data class SampledAppTraffic(
        val uid: Int,
        val userId: Int,
        val packageName: String,
        val label: String,
        val rxBps: Long,
        val txBps: Long,
        val sessionRx: Long,
        val sessionTx: Long
    )

    private val uiHandler: Handler by lazy { resolveSystemUiHandler() }

    @Volatile
    private var destroyed = false

    @Volatile
    private var screenInteractive = true

    @Volatile
    private var lastAppliedCfg: TrafficOverlayConfig? = null

    @Volatile
    private var lastSnapshotRequestMs: Long = 0L

    // Overlay window state (strictly owned by uiHandler!)
    private var windowContext: Context? = null
    private var windowManager: WindowManager? = null
    private var rootView: LinearLayout? = null
    private var textView: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var attachedWindowType: Int = 0
    private var attachedTouchThrough: Boolean = false
    private var isDragging = false

    @Volatile
    private var overlayAttached: Boolean = false

    @Volatile
    private var overlayError: String = ""

    @Volatile
    private var lastTopAppName: String = ""

    @Volatile
    private var systemUiAttached: Boolean = false

    @Volatile
    private var lastSystemUiHeartbeatMs: Long = 0L

    @Volatile
    private var lastScreenOnElapsedMs: Long = 0L

    private val screenOnFallbackCheckRunnable = Runnable {
        if (!destroyed && screenInteractive) {
            val cfg = configProvider()
            if (cfg.enabled && cfg.style == TrafficOverlayStyle.STATUS_BAR && !isSystemUiNativeActive()) {
                applyConfig(cfg)
            }
        }
    }

    @Volatile
    private var lastStatusBarHeightDp: Int = 0

    @Volatile
    private var lastCutoutLeftDp: Int = 0

    @Volatile
    private var lastCutoutRightDp: Int = 0

    @Volatile
    private var livePosXDp: Int = -1

    @Volatile
    private var livePosYDp: Int = -1

    @Volatile
    private var isLightStatusBar: Boolean = false

    @Volatile
    private var statusBarVisible: Boolean = true

    // Event-driven per-UID daily traffic ledger (restores per-app multi-day history under mihomo/utun)
    private val uidLedger = TrafficUidLedger()
    private val uidLedgerLock = Any()
    private var uidLedgerLoaded = false
    private var lastLedgerCheckpointMs: Long = 0L
    private var lastLedgerPersistMs: Long = 0L
    private var lastLedgerNetType: String = ""

    // Sampling state (strictly owned by samplerLock)
    private val samplerLock = Any()
    private var lastSampleElapsedMs: Long = 0L
    private var lastTotalRx: Long = -1L
    private var lastTotalTx: Long = -1L
    private var lastRxBps: Long = 0L
    private var lastTxBps: Long = 0L
    private var todayRxBytes: Long = 0L
    private var todayTxBytes: Long = 0L
    private var currentDayOfYear: Int = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)
    private var idleSinceMs: Long = 0L
    private var currentNetworkType: String = "NONE"

    private var cachedUidMeta: List<CachedUidMeta> = emptyList()
    private var lastUidMetaRefreshMs: Long = 0L
    private var lastUidScanMs: Long = 0L
    private val prevUidCounters = HashMap<Int, Pair<Long, Long>>()
    private val sessionUidTotals = HashMap<Int, Pair<Long, Long>>()

    @Volatile
    private var latestTopApps: List<SampledAppTraffic> = emptyList()

    @Volatile
    private var cachedTodayNetStatsRx: Long = 0L

    @Volatile
    private var cachedTodayNetStatsTx: Long = 0L

    @Volatile
    private var lastTodayNetStatsRefreshMs: Long = 0L

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (destroyed) return
            val cfg = configProvider()
            if (!cfg.enabled || !screenInteractive) return
            runCatching {
                performSampleAndPushUi(cfg, forceUidScan = false)
            }.onFailure {
                logWarn("TrafficOverlay tick error", it)
            }
            val interval = cfg.refreshIntervalMs.coerceIn(500, 3000).toLong()
            workerHandlerProvider()?.postDelayed(this, interval)
        }
    }

    fun isSystemUiNativeActive(): Boolean =
        TrafficLayoutPolicy.isSystemUiHeartbeatValid(
            attached = systemUiAttached,
            lastHeartbeatMs = lastSystemUiHeartbeatMs,
            nowMs = SystemClock.elapsedRealtime(),
            screenOnAtMs = lastScreenOnElapsedMs
        )

    fun captureHotReloadState(): Pair<Boolean, Long> = systemUiAttached to lastSystemUiHeartbeatMs

    fun restoreHotReloadState(attached: Boolean, heartbeatMs: Long) {
        if (attached && heartbeatMs > 0L) {
            systemUiAttached = true
            lastSystemUiHeartbeatMs = heartbeatMs
        }
    }

    fun onSystemUiHeartbeat(attached: Boolean, slotName: String) {
        val wasNative = isSystemUiNativeActive()
        systemUiAttached = attached
        lastSystemUiHeartbeatMs = SystemClock.elapsedRealtime()
        val nowNative = isSystemUiNativeActive()
        if (wasNative != nowNative || (nowNative && overlayAttached)) {
            applyConfig(configProvider())
        }
    }

    fun onStatusBarAppearanceChanged(isLight: Boolean) {
        if (isLightStatusBar == isLight) return
        isLightStatusBar = isLight
        if (destroyed || !overlayAttached) return
        val cfg = configProvider()
        if (!cfg.enabled || !cfg.autoStatusBarColor || cfg.style != TrafficOverlayStyle.STATUS_BAR) return
        uiHandler.post {
            if (!destroyed && overlayAttached) {
                val container = rootView ?: return@post
                val tv = textView ?: return@post
                val wCtx = windowContext ?: return@post
                applyStyleToViews(container, tv, cfg, wCtx.resources.displayMetrics.density)
                renderSampleOnUi(cfg, lastRxBps, lastTxBps, lastTopAppName, false)
            }
        }
    }

    fun onStatusBarVisibilityChanged(visible: Boolean) {
        if (statusBarVisible == visible) return
        statusBarVisible = visible
        if (destroyed || !overlayAttached) return
        val cfg = configProvider()
        if (!cfg.enabled) return
        uiHandler.post {
            if (!destroyed && overlayAttached) {
                renderSampleOnUi(cfg, lastRxBps, lastTxBps, lastTopAppName, false)
            }
        }
    }

    fun buildTrafficStateForSystemUiJson(): String {
        val cfg = configProvider()
        val cfgObj = JSONObject()
            .put("enabled", cfg.enabled)
            .put("style", cfg.style.name)
            .put("layout", cfg.layout.name)
            .put("statusBarSlot", cfg.statusBarSlot.name)
            .put("touchThrough", cfg.touchThrough)
            .put("showTopApp", cfg.showTopApp)
            .put("hideWhenIdle", cfg.hideThresholdKBps > 0 || cfg.hideWhenIdle)
            .put("hideThresholdKBps", cfg.hideThresholdKBps)
            .put("hideInLandscape", cfg.hideInLandscape)
            .put("snapToEdge", cfg.snapToEdge)
            .put("autoStatusBarColor", cfg.autoStatusBarColor)
            .put("fontStyle", cfg.fontStyle.name)
            .put("fontSizeSp", cfg.fontSizeSp)
            .put("opacityPercent", cfg.opacityPercent)
            .put("refreshIntervalMs", cfg.refreshIntervalMs)
            .put("posXDp", cfg.posXDp)
            .put("posYDp", cfg.posYDp)
        return JSONObject()
            .put("cfg", cfgObj)
            .put("topApp", lastTopAppName)
            .put("sbVisible", statusBarVisible)
            .toString()
    }

    fun onSystemReady() {
        if (destroyed) return
        screenInteractive = isScreenCurrentlyInteractive()
        refreshDisplayCutoutMetrics()
        val cfg = configProvider()
        // On STATUS_BAR mode before first SystemUI heartbeat arrives (e.g. fresh boot or hot-reload),
        // wait briefly so native SystemUI can claim ownership and never flash a duplicate fallback overlay.
        if (cfg.enabled && cfg.style == TrafficOverlayStyle.STATUS_BAR && !isSystemUiNativeActive() && lastSystemUiHeartbeatMs == 0L) {
            val worker = workerHandlerProvider()
            if (worker != null) {
                worker.postDelayed({
                    if (!destroyed) applyConfig(configProvider())
                }, 3200L)
                return
            }
        }
        applyConfig(cfg)
    }

    fun applyConfig(newCfg: TrafficOverlayConfig) {
        if (destroyed) return
        lastAppliedCfg = newCfg
        val worker = workerHandlerProvider() ?: return
        worker.removeCallbacks(tickRunnable)

        val delegatedToSystemUi = newCfg.enabled &&
            newCfg.style == TrafficOverlayStyle.STATUS_BAR &&
            isSystemUiNativeActive()

        if (!newCfg.enabled || delegatedToSystemUi) {
            overlayError = ""
            uiHandler.post { detachOverlayOnUi() }
            return
        }

        // Keep overlay visible briefly as live preview while user adjusts sliders/options
        synchronized(samplerLock) { idleSinceMs = 0L }

        uiHandler.post {
            if (destroyed) return@post
            val needsReattach = !overlayAttached || attachedTouchThrough != newCfg.touchThrough
            if (needsReattach) {
                detachOverlayOnUi()
                attachOverlayOnUi(newCfg)
            } else {
                updateOverlayLayoutAndStyleOnUi(newCfg)
            }
        }

        if (screenInteractive) {
            worker.post {
                if (destroyed) return@post
                runCatching { performSampleAndPushUi(newCfg, forceUidScan = newCfg.showTopApp) }
                worker.removeCallbacks(tickRunnable)
                worker.postDelayed(tickRunnable, newCfg.refreshIntervalMs.coerceIn(500, 3000).toLong())
            }
        }
    }

    fun onScreenOff() {
        screenInteractive = false
        workerHandlerProvider()?.removeCallbacks(tickRunnable)
        workerHandlerProvider()?.removeCallbacks(screenOnFallbackCheckRunnable)
        workerHandlerProvider()?.post {
            if (!destroyed) runCatching { recordUidLedgerCheckpoint(forcePersist = true) }
        }
        uiHandler.post {
            rootView?.visibility = View.GONE
        }
    }

    fun onScreenOn() {
        screenInteractive = true
        lastScreenOnElapsedMs = SystemClock.elapsedRealtime()
        synchronized(samplerLock) {
            lastSampleElapsedMs = 0L
            idleSinceMs = 0L
        }
        workerHandlerProvider()?.post {
            if (!destroyed) runCatching { recordUidLedgerCheckpoint(forcePersist = false) }
        }
        val cfg = configProvider()
        if (!cfg.enabled || destroyed) return
        if (cfg.style == TrafficOverlayStyle.STATUS_BAR && isSystemUiNativeActive()) {
            // SystemUI pauses heartbeats while screen is off; verify again after the wake grace window
            // so fallback still takes over if SystemUI died during sleep, without flashing duplicates.
            workerHandlerProvider()?.let { h ->
                h.removeCallbacks(screenOnFallbackCheckRunnable)
                h.postDelayed(screenOnFallbackCheckRunnable, 5_300L)
            }
            return
        }
        uiHandler.post {
            if (!overlayAttached) {
                attachOverlayOnUi(cfg)
            } else {
                rootView?.visibility = View.VISIBLE
            }
        }
        workerHandlerProvider()?.let { h ->
            h.removeCallbacks(tickRunnable)
            h.postDelayed(tickRunnable, 350L)
        }
    }

    fun destroy() {
        destroyed = true
        workerHandlerProvider()?.removeCallbacks(tickRunnable)
        workerHandlerProvider()?.removeCallbacks(screenOnFallbackCheckRunnable)
        if (Looper.myLooper() == uiHandler.looper) {
            detachOverlayOnUi()
            return
        }
        val latch = CountDownLatch(1)
        val posted = uiHandler.post {
            try {
                detachOverlayOnUi()
            } finally {
                latch.countDown()
            }
        }
        if (posted) {
            runCatching { latch.await(600L, TimeUnit.MILLISECONDS) }
        }
    }

    /**
     * Called by SystemServerIpc (`CMD_TRAFFIC_SNAPSHOT`) from a Binder thread.
     * Samples fresh total + per-UID bandwidth if stale (> 650ms) so live ranking works even when overlay is off.
     */
    fun buildSnapshotJson(): String {
        val now = SystemClock.elapsedRealtime()
        lastSnapshotRequestMs = now
        val shouldFreshSample = synchronized(samplerLock) {
            now - lastSampleElapsedMs >= 650L || now - lastUidScanMs >= 950L
        }
        if (shouldFreshSample) {
            runCatching {
                sampleTrafficInternal(forceUidScan = true)
            }.onFailure {
                logWarn("TrafficOverlay snapshot sample error", it)
            }
        }

        val rxBps: Long
        val txBps: Long
        val memTodayRx: Long
        val memTodayTx: Long
        val netType: String
        synchronized(samplerLock) {
            rxBps = lastRxBps
            txBps = lastTxBps
            memTodayRx = todayRxBytes
            memTodayTx = todayTxBytes
            netType = currentNetworkType
        }

        // Refresh kernel-accurate NetworkStatsManager today total (throttled to 12s, zero background overhead)
        refreshTodayNetStatsIfNeeded(now)
        val tRx = maxOf(cachedTodayNetStatsRx, memTodayRx)
        val tTx = maxOf(cachedTodayNetStatsTx, memTodayTx)

        val appsArr = JSONArray()
        latestTopApps.take(15).forEach { item ->
            appsArr.put(
                JSONObject()
                    .put("uid", item.uid)
                    .put("u", item.userId)
                    .put("pkg", item.packageName)
                    .put("label", item.label)
                    .put("rxBps", item.rxBps)
                    .put("txBps", item.txBps)
                    .put("sRx", item.sessionRx)
                    .put("sTx", item.sessionTx)
            )
        }

        if (lastStatusBarHeightDp <= 0) {
            refreshDisplayCutoutMetrics()
        }

        return JSONObject()
            .put("rxBps", rxBps)
            .put("txBps", txBps)
            .put("todayRx", tRx)
            .put("todayTx", tTx)
            .put("net", netType)
            .put("attached", overlayAttached)
            .put("winType", attachedWindowType)
            .put("err", overlayError)
            .put("sysUiNative", isSystemUiNativeActive())
            .put("sbH", lastStatusBarHeightDp)
            .put("cutL", lastCutoutLeftDp)
            .put("cutR", lastCutoutRightDp)
            .put("posX", if (livePosXDp >= 0) livePosXDp else configProvider().posXDp)
            .put("posY", if (livePosYDp >= 0) livePosYDp else configProvider().posYDp)
            .put("lightSb", isLightStatusBar)
            .put("topApps", appsArr)
            .toString()
    }

    /**
     * On-demand historical traffic query backed directly by Android's kernel NetworkStatsManager:
     * - Zero background polling, zero extra database, survives reboots & screen-off
     * - Separates Wi-Fi vs Mobile and Foreground vs Background traffic per UID
     * - Supports drilling into a specific day / 2-hour slot via [overrideStartMs] / [overrideEndMs]
     */
    @Suppress("DEPRECATION")
    fun buildHistoryJson(
        rangeName: String?,
        netFilterName: String?,
        overrideStartMs: Long = 0L,
        overrideEndMs: Long = 0L
    ): String {
        val range = TrafficHistoryRange.fromName(rangeName)
        val filter = TrafficNetworkFilter.fromName(netFilterName)
        val nowWallMs = System.currentTimeMillis()
        val slots = TrafficHistoryPolicy.buildTimeSlots(range, nowWallMs)
        val fullStartMs = slots.firstOrNull()?.startMs ?: TrafficHistoryPolicy.startOfLocalDay(nowWallMs)
        val fullEndMs = nowWallMs
        val appStartMs = if (overrideStartMs > 0L && overrideEndMs > overrideStartMs) overrideStartMs else fullStartMs
        val appEndMs = if (overrideStartMs > 0L && overrideEndMs > overrideStartMs) minOf(overrideEndMs, nowWallMs) else fullEndMs

        val sysCtx = contextProvider()
            ?: return JSONObject().put("err", "systemContext 尚未就绪").toString()

        return withClearedIdentity {
            runCatching {
                val nsm = sysCtx.getSystemService(NetworkStatsManager::class.java)
                    ?: error("NetworkStatsManager 不可用")
                val includeWifi = filter == TrafficNetworkFilter.ALL || filter == TrafficNetworkFilter.WIFI
                val includeMobile = filter == TrafficNetworkFilter.ALL || filter == TrafficNetworkFilter.MOBILE

                // 1. Trend buckets via lightweight querySummaryForDevice
                val bucketsArr = JSONArray()
                for (slot in slots) {
                    var wRx = 0L
                    var wTx = 0L
                    var mRx = 0L
                    var mTx = 0L
                    if (slot.startMs < nowWallMs) {
                        val sEnd = minOf(slot.endMs, nowWallMs)
                        if (includeWifi) {
                            queryDeviceBucketSafe(nsm, ConnectivityManager.TYPE_WIFI, slot.startMs, sEnd)?.let { (r, t) ->
                                wRx = r; wTx = t
                            }
                        }
                        if (includeMobile) {
                            queryDeviceBucketSafe(nsm, ConnectivityManager.TYPE_MOBILE, slot.startMs, sEnd)?.let { (r, t) ->
                                mRx = r; mTx = t
                            }
                        }
                    }
                    bucketsArr.put(
                        JSONObject()
                            .put("l", slot.label)
                            .put("dl", slot.detailLabel)
                            .put("s", slot.startMs)
                            .put("e", slot.endMs)
                            .put("wRx", wRx)
                            .put("wTx", wTx)
                            .put("mRx", mRx)
                            .put("mTx", mTx)
                    )
                }

                // 2. Per-UID breakdown (Wi-Fi / Mobile + Foreground / Background) for active window
                class UidAcc {
                    var wRx = 0L; var wTx = 0L; var mRx = 0L; var mTx = 0L
                    var fg = 0L; var bg = 0L
                    var fromProxyLedger = false
                    val total: Long get() = wRx + wTx + mRx + mTx
                }
                val perUid = HashMap<Int, UidAcc>(96)

                fun collectNetwork(netType: Int, isWifi: Boolean) {
                    val stats = runCatching { nsm.querySummary(netType, null, appStartMs, appEndMs) }.getOrNull() ?: return
                    val bucket = NetworkStats.Bucket()
                    try {
                        while (stats.hasNextBucket()) {
                            if (!stats.getNextBucket(bucket)) break
                            val rx = bucket.rxBytes.coerceAtLeast(0L)
                            val tx = bucket.txBytes.coerceAtLeast(0L)
                            if (rx == 0L && tx == 0L) continue
                            val acc = perUid.getOrPut(bucket.uid) { UidAcc() }
                            if (isWifi) {
                                acc.wRx += rx
                                acc.wTx += tx
                            } else {
                                acc.mRx += rx
                                acc.mTx += tx
                            }
                            if (bucket.state == NetworkStats.Bucket.STATE_FOREGROUND) {
                                acc.fg += rx + tx
                            } else {
                                acc.bg += rx + tx
                            }
                        }
                    } finally {
                        runCatching { stats.close() }
                    }
                }

                if (appStartMs < appEndMs) {
                    if (includeWifi) collectNetwork(ConnectivityManager.TYPE_WIFI, isWifi = true)
                    if (includeMobile) collectNetwork(ConnectivityManager.TYPE_MOBILE, isWifi = false)
                }

                val nowMono = SystemClock.elapsedRealtime()
                if (cachedUidMeta.isEmpty() || nowMono - lastUidMetaRefreshMs >= 60_000L) {
                    refreshCachedUidMeta(nowMono)
                }

                // Always flush freshest mAppUidStatsMap delta into daily ledger on history query
                runCatching { recordUidLedgerCheckpoint(forcePersist = true) }

                // Detect transparent TUN/TPROXY proxy (e.g. mihomo running as uid=0 over utun)
                val uid0Total = perUid[0]?.total ?: 0L
                val rawUidSum = perUid.values.sumOf { it.total }
                val proxyDominated = uid0Total >= 512L * 1024L &&
                    rawUidSum > 0L &&
                    (uid0Total.toDouble() / rawUidSum.toDouble()) >= 0.40

                val isSubDaySlot = overrideStartMs > 0L &&
                    overrideEndMs > overrideStartMs &&
                    (overrideEndMs - overrideStartMs) < 12L * 3600_000L

                var proxyRestoredCount = 0
                if (proxyDominated && !isSubDaySlot && appStartMs < appEndMs) {
                    val ledgerByUid = synchronized(uidLedgerLock) {
                        ensureUidLedgerLoadedLocked()
                        uidLedger.queryRange(appStartMs, appEndMs)
                    }
                    for ((uid, led) in ledgerByUid) {
                        if (uid < 10_000) continue
                        val ledWRx = if (includeWifi) led.wifiRx else 0L
                        val ledWTx = if (includeWifi) led.wifiTx else 0L
                        val ledMRx = if (includeMobile) led.mobileRx else 0L
                        val ledMTx = if (includeMobile) led.mobileTx else 0L
                        val ledTotal = ledWRx + ledWTx + ledMRx + ledMTx
                        if (ledTotal <= 0L) continue

                        val acc = perUid.getOrPut(uid) { UidAcc() }
                        val prevTotal = acc.total
                        if (includeWifi) {
                            if (ledWRx > acc.wRx) acc.wRx = ledWRx
                            if (ledWTx > acc.wTx) acc.wTx = ledWTx
                        }
                        if (includeMobile) {
                            if (ledMRx > acc.mRx) acc.mRx = ledMRx
                            if (ledMTx > acc.mTx) acc.mTx = ledMTx
                        }
                        if (acc.total > prevTotal) {
                            acc.fromProxyLedger = true
                            proxyRestoredCount++
                        }
                    }
                }

                val metaByUid = cachedUidMeta.associateBy { it.uid }
                val pm = sysCtx.packageManager

                var sumRx = 0L
                var sumTx = 0L
                var sumWifi = 0L
                var sumMobile = 0L
                var sumFg = 0L
                var sumBg = 0L

                val sortedEntries = perUid.entries
                    .filter { it.value.total > 0L }
                    .sortedByDescending { it.value.total }

                val appsArr = JSONArray()
                sortedEntries.forEachIndexed { idx, (uid, acc) ->
                    sumRx += acc.wRx + acc.mRx
                    sumTx += acc.wTx + acc.mTx
                    sumWifi += acc.wRx + acc.wTx
                    sumMobile += acc.mRx + acc.mTx
                    // When transparent proxy (uid=0) dominates NetworkStats, exclude uid=0 from FG/BG totals
                    // so proxy foreground traffic isn't misreported as 95%+ system background traffic.
                    if (!(proxyDominated && uid == 0)) {
                        sumFg += acc.fg
                        sumBg += acc.bg
                    }

                    if (idx < 80) {
                        val resolved = if (proxyDominated && uid == 0) {
                            ResolvedHistoryUid("android.proxy", "透明代理 / 系统内核", true, 0)
                        } else {
                            resolveHistoryUidMeta(uid, metaByUid, pm)
                        }
                        appsArr.put(
                            JSONObject()
                                .put("uid", uid)
                                .put("u", resolved.userId)
                                .put("pkg", resolved.packageName)
                                .put("label", resolved.label)
                                .put("sys", resolved.isSystem)
                                .put("wRx", acc.wRx)
                                .put("wTx", acc.wTx)
                                .put("mRx", acc.mRx)
                                .put("mTx", acc.mTx)
                                .put("fg", acc.fg)
                                .put("bg", acc.bg)
                                .put("pl", acc.fromProxyLedger)
                        )
                    }
                }

                // Cross-check device totals: when proxyDominated, lock hero totals to physical NICs
                // so restored per-app entries + uid=0 proxy entry never double-count total bytes.
                var devWifiRx = 0L; var devWifiTx = 0L; var devMobRx = 0L; var devMobTx = 0L
                if (appStartMs < appEndMs) {
                    if (includeWifi) {
                        queryDeviceBucketSafe(nsm, ConnectivityManager.TYPE_WIFI, appStartMs, appEndMs)?.let { (r, t) ->
                            devWifiRx = r; devWifiTx = t
                        }
                    }
                    if (includeMobile) {
                        queryDeviceBucketSafe(nsm, ConnectivityManager.TYPE_MOBILE, appStartMs, appEndMs)?.let { (r, t) ->
                            devMobRx = r; devMobTx = t
                        }
                    }
                }
                val devRx = devWifiRx + devMobRx
                val devTx = devWifiTx + devMobTx
                val devWifi = devWifiRx + devWifiTx
                val devMob = devMobRx + devMobTx

                val finalRx = if (proxyDominated && devRx > 0L) devRx else maxOf(sumRx, devRx)
                val finalTx = if (proxyDominated && devTx > 0L) devTx else maxOf(sumTx, devTx)
                val finalWifi = if (proxyDominated && (devWifi > 0L || devMob > 0L)) devWifi else maxOf(sumWifi, devWifi)
                val finalMobile = if (proxyDominated && (devWifi > 0L || devMob > 0L)) devMob else maxOf(sumMobile, devMob)

                JSONObject()
                    .put("range", range.name)
                    .put("net", filter.name)
                    .put("startMs", appStartMs)
                    .put("endMs", appEndMs)
                    .put("rx", finalRx)
                    .put("tx", finalTx)
                    .put("wifi", finalWifi)
                    .put("mobile", finalMobile)
                    .put("fg", sumFg)
                    .put("bg", sumBg)
                    .put("buckets", bucketsArr)
                    .put("apps", appsArr)
                    .put("proxy", proxyDominated)
                    .put("restored", proxyRestoredCount)
                    .put("ts", nowWallMs)
                    .toString()
            }.getOrElse { err ->
                logWarn("TrafficOverlay buildHistoryJson failed", err)
                JSONObject().put("err", err.message ?: err.javaClass.simpleName).toString()
            }
        }
    }

    private fun ensureUidLedgerLoadedLocked() {
        if (uidLedgerLoaded) return
        uidLedgerLoaded = true
        runCatching {
            val file = File(UID_LEDGER_PATH)
            if (file.exists() && file.canRead()) {
                uidLedger.loadFromJson(file.readText(Charsets.UTF_8))
            }
        }
    }

    private fun recordUidLedgerCheckpoint(forcePersist: Boolean) {
        val nowMono = SystemClock.elapsedRealtime()
        if (!forcePersist && nowMono - lastLedgerCheckpointMs < 20_000L) return
        if (cachedUidMeta.isEmpty() || nowMono - lastUidMetaRefreshMs >= 90_000L) {
            refreshCachedUidMeta(nowMono)
        }
        val metas = cachedUidMeta
        if (metas.isEmpty()) return

        val netType = detectActiveNetworkType()
        val isWifi = netType == "WIFI" || netType == "ETHERNET"
        val samples = HashMap<Int, Pair<Long, Long>>(metas.size)
        for (meta in metas) {
            val rx = runCatching { TrafficStats.getUidRxBytes(meta.uid) }.getOrDefault(-1L)
            val tx = runCatching { TrafficStats.getUidTxBytes(meta.uid) }.getOrDefault(-1L)
            if (rx >= 0L || tx >= 0L) {
                samples[meta.uid] = rx.coerceAtLeast(0L) to tx.coerceAtLeast(0L)
            }
        }

        val nowWall = System.currentTimeMillis()
        val bootEpochSec = ((nowWall - nowMono) / 1000L).coerceAtLeast(0L)
        val encodedToWrite: String? = synchronized(uidLedgerLock) {
            ensureUidLedgerLoadedLocked()
            val dirty = uidLedger.recordCheckpoint(
                nowMs = nowWall,
                currentBootEpochSec = bootEpochSec,
                isWifi = isWifi,
                uidTotals = samples
            )
            lastLedgerCheckpointMs = nowMono
            lastLedgerNetType = netType
            if (dirty && (forcePersist || nowMono - lastLedgerPersistMs >= 45_000L)) {
                lastLedgerPersistMs = nowMono
                uidLedger.encodeJson()
            } else null
        }

        if (encodedToWrite != null) {
            runCatching {
                val target = File(UID_LEDGER_PATH)
                target.parentFile?.mkdirs()
                val tmp = File(UID_LEDGER_PATH + ".tmp")
                tmp.writeText(encodedToWrite, Charsets.UTF_8)
                if (!tmp.renameTo(target)) {
                    target.writeText(encodedToWrite, Charsets.UTF_8)
                    tmp.delete()
                }
            }.onFailure { err ->
                logWarn("TrafficOverlay persist uid ledger failed", err)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun refreshTodayNetStatsIfNeeded(nowMonoMs: Long) {
        if (nowMonoMs - lastTodayNetStatsRefreshMs < 12_000L && lastTodayNetStatsRefreshMs > 0L) return
        val sysCtx = contextProvider() ?: return
        lastTodayNetStatsRefreshMs = nowMonoMs
        withClearedIdentity {
            runCatching {
                val nsm = sysCtx.getSystemService(NetworkStatsManager::class.java) ?: return@runCatching
                val nowWall = System.currentTimeMillis()
                val startOfToday = TrafficHistoryPolicy.startOfLocalDay(nowWall)
                var rx = 0L
                var tx = 0L
                queryDeviceBucketSafe(nsm, ConnectivityManager.TYPE_WIFI, startOfToday, nowWall)?.let { (r, t) ->
                    rx += r; tx += t
                }
                queryDeviceBucketSafe(nsm, ConnectivityManager.TYPE_MOBILE, startOfToday, nowWall)?.let { (r, t) ->
                    rx += r; tx += t
                }
                cachedTodayNetStatsRx = rx
                cachedTodayNetStatsTx = tx
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun queryDeviceBucketSafe(
        nsm: NetworkStatsManager,
        networkType: Int,
        startMs: Long,
        endMs: Long
    ): Pair<Long, Long>? = runCatching {
        if (endMs <= startMs) return null
        val b = nsm.querySummaryForDevice(networkType, null, startMs, endMs) ?: return null
        b.rxBytes.coerceAtLeast(0L) to b.txBytes.coerceAtLeast(0L)
    }.getOrNull()

    private data class ResolvedHistoryUid(
        val packageName: String,
        val label: String,
        val isSystem: Boolean,
        val userId: Int
    )

    private fun resolveHistoryUidMeta(
        uid: Int,
        metaByUid: Map<Int, CachedUidMeta>,
        pm: android.content.pm.PackageManager
    ): ResolvedHistoryUid {
        when (uid) {
            NetworkStats.Bucket.UID_TETHERING -> return ResolvedHistoryUid("android.tethering", "个人热点与共享", true, 0)
            NetworkStats.Bucket.UID_REMOVED -> return ResolvedHistoryUid("android.removed", "已卸载应用", true, 0)
            0 -> return ResolvedHistoryUid("android", "系统内核", true, 0)
            1000 -> return ResolvedHistoryUid("android", "Android 系统", true, 0)
        }
        if (uid < 10000) {
            return ResolvedHistoryUid("android.uid.$uid", "系统组件 ($uid)", true, 0)
        }
        metaByUid[uid]?.let { m ->
            return ResolvedHistoryUid(m.packageName, m.label, false, m.userId)
        }
        val userId = (uid / 100_000).coerceAtLeast(0)
        val pkg = bridge.getPackagesForUid(uid).firstOrNull().orEmpty()
        if (pkg.isBlank()) {
            return ResolvedHistoryUid("uid.$uid", "未知应用 ($uid)", true, userId)
        }
        val label = runCatching {
            val ai = pm.getApplicationInfo(pkg, android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS)
            pm.getApplicationLabel(ai).toString()
        }.getOrDefault(pkg.substringAfterLast('.'))
        return ResolvedHistoryUid(pkg, label.ifBlank { pkg.substringAfterLast('.') }, false, userId)
    }

    private fun refreshDisplayCutoutMetrics() {
        val sysCtx = contextProvider() ?: return
        withClearedIdentity {
            runCatching {
                val dm = sysCtx.getSystemService(DisplayManager::class.java)
                val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
                val dCtx = if (display != null) sysCtx.createDisplayContext(display) else sysCtx
                val wm = dCtx.getSystemService(WindowManager::class.java) ?: return@runCatching
                val density = dCtx.resources.displayMetrics.density.coerceAtLeast(1f)
                val metrics = wm.currentWindowMetrics
                val sbTopPx = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
                val cutTop = metrics.windowInsets.displayCutout?.boundingRectTop
                val fallbackSbPx = runCatching {
                    val id = dCtx.resources.getIdentifier("status_bar_height", "dimen", "android")
                    if (id != 0) dCtx.resources.getDimensionPixelSize(id) else 0
                }.getOrDefault(0)
                val effectiveSbPx = sbTopPx.takeIf { it > 0 } ?: cutTop?.height()?.takeIf { it > 0 } ?: fallbackSbPx
                if (effectiveSbPx > 0) {
                    lastStatusBarHeightDp = (effectiveSbPx / density).roundToInt()
                }
                if (cutTop != null && cutTop.width() > 0) {
                    lastCutoutLeftDp = (cutTop.left / density).roundToInt()
                    lastCutoutRightDp = (cutTop.right / density).roundToInt()
                }
            }
        }
    }

    private fun performSampleAndPushUi(cfg: TrafficOverlayConfig, forceUidScan: Boolean) {
        val now = SystemClock.elapsedRealtime()
        val scanUids = forceUidScan ||
            cfg.showTopApp ||
            (now - lastSnapshotRequestMs < 8_000L)
        sampleTrafficInternal(forceUidScan = scanUids)

        val rxBps: Long
        val txBps: Long
        val shouldHideIdle: Boolean
        synchronized(samplerLock) {
            rxBps = lastRxBps
            txBps = lastTxBps
            val totalBps = rxBps + txBps
            val thresholdBps = cfg.effectiveHideThresholdBytes
            if (thresholdBps > 0L && totalBps < thresholdBps) {
                if (idleSinceMs == 0L) idleSinceMs = now
            } else {
                idleSinceMs = 0L
            }
            shouldHideIdle = thresholdBps > 0L && idleSinceMs > 0L && (now - idleSinceMs >= 2500L)
        }

        val topAppName = if (cfg.showTopApp && (rxBps + txBps) >= 12 * 1024L) {
            latestTopApps.firstOrNull { (it.rxBps + it.txBps) >= 8 * 1024L }?.label.orEmpty()
        } else {
            ""
        }
        lastTopAppName = topAppName

        uiHandler.post {
            if (destroyed || !overlayAttached) return@post
            renderSampleOnUi(cfg, rxBps, txBps, topAppName, shouldHideIdle)
        }
    }

    private fun sampleTrafficInternal(forceUidScan: Boolean) {
        val now = SystemClock.elapsedRealtime()
        val (curRx, curTx) = readTotalTrafficBytes()
        val netType = detectActiveNetworkType()

        var deltaRx = 0L
        var deltaTx = 0L
        var deltaMs = 0L

        synchronized(samplerLock) {
            val day = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)
            if (day != currentDayOfYear) {
                currentDayOfYear = day
                todayRxBytes = 0L
                todayTxBytes = 0L
            }
            currentNetworkType = netType

            if (lastSampleElapsedMs > 0L && lastTotalRx >= 0L && lastTotalTx >= 0L) {
                deltaMs = now - lastSampleElapsedMs
                val rxRate = TrafficStatsFormatter.computeSafeRate(lastTotalRx, curRx, deltaMs)
                val txRate = TrafficStatsFormatter.computeSafeRate(lastTotalTx, curTx, deltaMs)
                lastRxBps = rxRate
                lastTxBps = txRate
                if (deltaMs in 200L..15_000L) {
                    if (curRx > lastTotalRx) deltaRx = curRx - lastTotalRx
                    if (curTx > lastTotalTx) deltaTx = curTx - lastTotalTx
                    todayRxBytes += deltaRx
                    todayTxBytes += deltaTx
                }
            } else {
                lastRxBps = 0L
                lastTxBps = 0L
            }
            lastTotalRx = curRx
            lastTotalTx = curTx
            lastSampleElapsedMs = now
        }

        val totalBps = synchronized(samplerLock) { lastRxBps + lastTxBps }
        // Opportunistic zero-polling checkpoint on network change (Wi-Fi <-> Cellular) or every 15 min
        if ((netType != "NONE" && lastLedgerNetType.isNotEmpty() && netType != lastLedgerNetType) ||
            (lastLedgerCheckpointMs > 0L && now - lastLedgerCheckpointMs >= 15L * 60_000L)
        ) {
            runCatching { recordUidLedgerCheckpoint(forcePersist = false) }
        }
        val needScan = forceUidScan && (totalBps >= 2048L || now - lastSnapshotRequestMs < 8_000L || latestTopApps.isEmpty())
        if (needScan) {
            val uidDeltaMs = synchronized(samplerLock) {
                val d = if (lastUidScanMs > 0L) now - lastUidScanMs else 0L
                if (d in 1L..550L) return // debounce rapid back-to-back scans
                lastUidScanMs = now
                d
            }
            scanPerUidTraffic(now, uidDeltaMs)
        }
    }

    private fun readTotalTrafficBytes(): Pair<Long, Long> =
        PhysicalTrafficReader.readPhysicalTotalBytes()

    private fun detectActiveNetworkType(): String {
        val ctx = contextProvider() ?: return "NONE"
        return withClearedIdentity {
            runCatching {
                val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return@runCatching "NONE"
                val net = cm.activeNetwork ?: return@runCatching "NONE"
                val caps = cm.getNetworkCapabilities(net) ?: return@runCatching "NONE"
                when {
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WIFI"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "CELLULAR"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ETHERNET"
                    else -> "OTHER"
                }
            }.getOrDefault("NONE")
        }
    }

    private fun scanPerUidTraffic(nowMs: Long, deltaMs: Long) {
        if (nowMs - lastUidMetaRefreshMs >= 45_000L || cachedUidMeta.isEmpty()) {
            refreshCachedUidMeta(nowMs)
        }
        val metas = cachedUidMeta
        if (metas.isEmpty()) return

        val results = ArrayList<SampledAppTraffic>(24)
        for (meta in metas) {
            val rx = runCatching { TrafficStats.getUidRxBytes(meta.uid) }.getOrDefault(-1L)
            val tx = runCatching { TrafficStats.getUidTxBytes(meta.uid) }.getOrDefault(-1L)
            if (rx < 0L && tx < 0L) continue
            val safeRx = rx.coerceAtLeast(0L)
            val safeTx = tx.coerceAtLeast(0L)

            val prev = prevUidCounters[meta.uid]
            prevUidCounters[meta.uid] = safeRx to safeTx

            var rxBps = 0L
            var txBps = 0L
            if (prev != null && deltaMs in 200L..15_000L) {
                rxBps = TrafficStatsFormatter.computeSafeRate(prev.first, safeRx, deltaMs)
                txBps = TrafficStatsFormatter.computeSafeRate(prev.second, safeTx, deltaMs)
                val addRx = (safeRx - prev.first).coerceAtLeast(0L)
                val addTx = (safeTx - prev.second).coerceAtLeast(0L)
                if (addRx > 0L || addTx > 0L) {
                    val prevTot = sessionUidTotals[meta.uid] ?: (0L to 0L)
                    sessionUidTotals[meta.uid] = (prevTot.first + addRx) to (prevTot.second + addTx)
                }
            }

            val sess = sessionUidTotals[meta.uid] ?: (0L to 0L)
            if (rxBps > 0L || txBps > 0L || sess.first > 0L || sess.second > 0L) {
                results += SampledAppTraffic(
                    uid = meta.uid,
                    userId = meta.userId,
                    packageName = meta.packageName,
                    label = meta.label,
                    rxBps = rxBps,
                    txBps = txBps,
                    sessionRx = sess.first,
                    sessionTx = sess.second
                )
            }
        }

        results.sortWith(
            compareByDescending<SampledAppTraffic> { it.rxBps + it.txBps }
                .thenByDescending { it.sessionRx + it.sessionTx }
        )
        latestTopApps = results.take(50)
    }

    private fun refreshCachedUidMeta(nowMs: Long) {
        val ctx = contextProvider() ?: return
        val pm = ctx.packageManager
        val list = ArrayList<CachedUidMeta>(96)
        val seenUids = HashSet<Int>()

        val users = bridge.listUsers(amsProvider()).map { it.id }.ifEmpty { listOf(0) }
        for (uidSpace in users) {
            val pkgs = bridge.getInstalledPackages(0, uidSpace)
            for (pi in pkgs) {
                val ai = pi.applicationInfo ?: continue
                val appUid = ai.uid
                if (appUid < 10000 || !seenUids.add(appUid)) continue
                val pkg = pi.packageName
                if (pkg.isBlank()) continue
                val label = runCatching {
                    withClearedIdentity { pm.getApplicationLabel(ai).toString() }
                }.getOrDefault(pkg.substringAfterLast('.'))
                list += CachedUidMeta(
                    uid = appUid,
                    userId = uidSpace,
                    packageName = pkg,
                    label = label.ifBlank { pkg.substringAfterLast('.') }
                )
            }
        }
        cachedUidMeta = list
        lastUidMetaRefreshMs = nowMs
    }

    // ==================== UI Thread WindowManager Rendering ====================

    private fun attachOverlayOnUi(cfg: TrafficOverlayConfig) {
        val sysCtx = contextProvider()
        if (sysCtx == null) {
            overlayError = "systemContext 尚未就绪"
            return
        }

        val candidateTypes = if (cfg.touchThrough) {
            intArrayOf(
                TYPE_NAVIGATION_BAR_PANEL,
                TYPE_SECURE_SYSTEM_OVERLAY,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            )
        } else {
            intArrayOf(
                TYPE_NAVIGATION_BAR_PANEL,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            )
        }

        var lastErr = ""
        var attachedOk = false
        withClearedIdentity {
            val dm = sysCtx.getSystemService(DisplayManager::class.java)
            val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)

            for (winType in candidateTypes) {
                try {
                    val wCtx = if (display != null) {
                        sysCtx.createDisplayContext(display).createWindowContext(winType, null)
                    } else {
                        sysCtx.createWindowContext(winType, null)
                    }
                    val wm = wCtx.getSystemService(WindowManager::class.java)
                        ?: error("WindowManager unavailable")

                    val density = wCtx.resources.displayMetrics.density
                    val lp = buildLayoutParams(winType, cfg, density)
                    val (container, tv) = buildOverlayViews(wCtx, cfg, density)
                    wireTouchListener(container, wCtx, density)

                    wm.addView(container, lp)

                    windowContext = wCtx
                    windowManager = wm
                    rootView = container
                    textView = tv
                    layoutParams = lp
                    attachedWindowType = winType
                    attachedTouchThrough = cfg.touchThrough
                    livePosXDp = cfg.posXDp
                    livePosYDp = cfg.posYDp
                    overlayAttached = true
                    overlayError = ""
                    attachedOk = true

                    renderSampleOnUi(cfg, lastRxBps, lastTxBps, "", false)
                    break
                } catch (t: Throwable) {
                    lastErr = "type=$winType ${t.javaClass.simpleName}: ${t.message}"
                    logWarn("TrafficOverlay attach attempt failed ($lastErr)", t)
                }
            }
        }

        if (!attachedOk) {
            overlayAttached = false
            attachedWindowType = 0
            overlayError = lastErr.ifBlank { "无法挂载系统悬浮窗" }
        }
    }

    private fun detachOverlayOnUi() {
        val wm = windowManager
        val view = rootView
        if (wm != null && view != null) {
            withClearedIdentity {
                runCatching { wm.removeViewImmediate(view) }
                    .onFailure { runCatching { wm.removeView(view) } }
            }
        }
        windowContext = null
        windowManager = null
        rootView = null
        textView = null
        layoutParams = null
        overlayAttached = false
        attachedWindowType = 0
        isDragging = false
    }

    private fun updateOverlayLayoutAndStyleOnUi(cfg: TrafficOverlayConfig) {
        val wCtx = windowContext ?: return
        val wm = windowManager ?: return
        val container = rootView ?: return
        val tv = textView ?: return
        val lp = layoutParams ?: return
        val density = wCtx.resources.displayMetrics.density

        applyStyleToViews(container, tv, cfg, density)
        if (!isDragging) {
            lp.x = dpToPx(cfg.posXDp, density)
            lp.y = dpToPx(cfg.posYDp, density)
            livePosXDp = cfg.posXDp
            livePosYDp = cfg.posYDp
        }
        withClearedIdentity {
            runCatching { wm.updateViewLayout(container, lp) }
        }
        renderSampleOnUi(cfg, lastRxBps, lastTxBps, lastTopAppName, false)
    }

    private fun buildLayoutParams(
        winType: Int,
        cfg: TrafficOverlayConfig,
        density: Float
    ): WindowManager.LayoutParams {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        flags = if (cfg.touchThrough || winType == TYPE_SECURE_SYSTEM_OVERLAY) {
            flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        } else {
            flags or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        }

        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            winType,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dpToPx(cfg.posXDp, density)
            y = dpToPx(cfg.posYDp, density)
            title = "NoctisTrafficOverlay"
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
    }

    private fun buildOverlayViews(
        wCtx: Context,
        cfg: TrafficOverlayConfig,
        density: Float
    ): Pair<LinearLayout, TextView> {
        val container = LinearLayout(wCtx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val tv = TextView(wCtx).apply {
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            fontFeatureSettings = "tnum"
            includeFontPadding = false
            isFallbackLineSpacing = false
            minHeight = 0
            minimumHeight = 0
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            maxLines = 2
        }
        container.addView(
            tv,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        applyStyleToViews(container, tv, cfg, density)
        return container to tv
    }

    private fun applyStyleToViews(
        container: LinearLayout,
        tv: TextView,
        cfg: TrafficOverlayConfig,
        density: Float
    ) {
        val opacity = cfg.opacityPercent.coerceIn(25, 100) / 100f
        tv.includeFontPadding = false
        tv.isFallbackLineSpacing = false
        tv.maxLines = if (cfg.layout == TrafficOverlayLayout.DUAL_LINE) 2 else 1
        tv.typeface = when (cfg.fontStyle) {
            TrafficFontStyle.CONDENSED_BOLD -> Typeface.create("sans-serif-condensed", Typeface.BOLD)
            TrafficFontStyle.NORMAL -> Typeface.create("sans-serif", Typeface.NORMAL)
            TrafficFontStyle.MONOSPACE -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }

        when (cfg.style) {
            TrafficOverlayStyle.CAPSULE -> {
                val sp = cfg.fontSizeSp.coerceIn(7, 18).toFloat()
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
                val bgAlpha = (opacity * 222f).roundToInt().coerceIn(55, 232)
                val borderAlpha = (opacity * 110f).roundToInt().coerceIn(30, 125)
                container.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dpToPx(999, density).toFloat()
                    setColor(Color.argb(bgAlpha, 10, 17, 30))
                    setStroke(dpToPx(1, density).coerceAtLeast(1), Color.argb(borderAlpha, 56, 189, 248))
                }
                val hPad = dpToPx(9, density)
                val vPad = dpToPx(4, density)
                container.setPadding(hPad, vPad, hPad, vPad)
                tv.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
                tv.setLineSpacing(0f, 1.04f)
                container.alpha = 1f
            }
            TrafficOverlayStyle.STATUS_BAR -> {
                val sbHpx = if (lastStatusBarHeightDp > 0) (lastStatusBarHeightDp * 0.45f * density).roundToInt() else 0
                val effectiveDp = TrafficLayoutPolicy.computeEffectiveFontSizeDp(
                    configuredSizeSp = cfg.fontSizeSp,
                    layout = cfg.layout,
                    parentHeightPx = sbHpx,
                    density = density
                )
                tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, effectiveDp)
                container.background = null
                val hPad = dpToPx(2, density)
                val vPad = dpToPx(0, density)
                container.setPadding(hPad, vPad, hPad, vPad)
                val useDarkInk = cfg.autoStatusBarColor && isLightStatusBar
                if (useDarkInk) {
                    tv.setShadowLayer(1.2f, 0f, 0.5f, 0x33FFFFFF)
                } else {
                    tv.setShadowLayer(2.0f, 0f, 1f, 0xAA000000.toInt())
                }
                tv.setLineSpacing(0f, TrafficLayoutPolicy.lineSpacingMultiplierFor(cfg.layout))
                container.alpha = opacity
            }
        }
    }

    private fun wireTouchListener(
        container: LinearLayout,
        wCtx: Context,
        density: Float
    ) {
        val touchSlop = ViewConfiguration.get(wCtx).scaledTouchSlop
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var moved = false

        container.setOnTouchListener { v, ev ->
            val cfg = configProvider()
            if (cfg.touchThrough) return@setOnTouchListener false
            val wm = windowManager ?: return@setOnTouchListener false
            val lp = layoutParams ?: return@setOnTouchListener false

            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = ev.rawX
                    downRawY = ev.rawY
                    startX = lp.x
                    startY = lp.y
                    moved = false
                    isDragging = true
                    v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(90).start()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downRawX
                    val dy = ev.rawY - downRawY
                    if (!moved && hypot(dx.toDouble(), dy.toDouble()) > touchSlop) {
                        moved = true
                    }
                    if (moved) {
                        val dm = wCtx.resources.displayMetrics
                        val maxX = (dm.widthPixels - v.width).coerceAtLeast(0)
                        val maxY = (dm.heightPixels - v.height).coerceAtLeast(0)
                        lp.x = (startX + dx.roundToInt()).coerceIn(0, maxX)
                        lp.y = (startY + dy.roundToInt()).coerceIn(0, maxY)
                        withClearedIdentity { runCatching { wm.updateViewLayout(v, lp) } }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isDragging = false
                    v.animate().scaleX(1f).scaleY(1f).setDuration(110).start()
                    if (!moved && ev.actionMasked == MotionEvent.ACTION_UP) {
                        openTrafficMonitorPage()
                    } else if (moved) {
                        val dm = wCtx.resources.displayMetrics
                        val maxX = (dm.widthPixels - v.width).coerceAtLeast(0)
                        val snapMargin = dpToPx(8, density)
                        val snapZone = dpToPx(34, density)
                        if (cfg.snapToEdge) {
                            when {
                                lp.x <= snapZone -> lp.x = snapMargin.coerceAtMost(maxX)
                                maxX - lp.x <= snapZone -> lp.x = (maxX - snapMargin).coerceAtLeast(0)
                            }
                            withClearedIdentity { runCatching { wm.updateViewLayout(v, lp) } }
                        }
                        val xDp = (lp.x / density).roundToInt().coerceIn(0, 600)
                        val yDp = (lp.y / density).roundToInt().coerceIn(0, 1200)
                        livePosXDp = xDp
                        livePosYDp = yDp
                        workerHandlerProvider()?.post { onPositionPersisted(xDp, yDp) }
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun renderSampleOnUi(
        cfg: TrafficOverlayConfig,
        rxBps: Long,
        txBps: Long,
        topAppName: String,
        hideIdle: Boolean
    ) {
        val container = rootView ?: return
        val tv = textView ?: return
        val wCtx = windowContext ?: return

        val isLandscape = wCtx.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
            wCtx.resources.displayMetrics.widthPixels > wCtx.resources.displayMetrics.heightPixels

        val shouldHide = TrafficLayoutPolicy.shouldHideTrafficView(
            enabled = cfg.enabled,
            screenInteractive = screenInteractive,
            statusBarHidden = !statusBarVisible,
            hideInLandscape = cfg.hideInLandscape,
            isLandscape = isLandscape,
            hideIdle = hideIdle
        )
        val targetAlpha = if (shouldHide) {
            0f
        } else if (cfg.style == TrafficOverlayStyle.STATUS_BAR) {
            cfg.opacityPercent.coerceIn(25, 100) / 100f
        } else {
            1f
        }

        if (shouldHide) {
            if (container.visibility == View.VISIBLE && container.alpha > 0.02f) {
                container.animate().alpha(0f).setDuration(180).withEndAction {
                    if (container.alpha <= 0.02f) container.visibility = View.GONE
                }.start()
            }
            return
        } else {
            if (container.visibility != View.VISIBLE) {
                container.alpha = 0f
                container.visibility = View.VISIBLE
            }
            if (abs(container.alpha - targetAlpha) > 0.03f) {
                container.animate().alpha(targetAlpha).setDuration(160).start()
            }
        }

        val compact = cfg.style == TrafficOverlayStyle.STATUS_BAR || cfg.layout == TrafficOverlayLayout.DUAL_LINE
        val downStr = TrafficStatsFormatter.formatSpeed(rxBps, compact = compact)
        val upStr = TrafficStatsFormatter.formatSpeed(txBps, compact = compact)
        val trimmedApp = if (topAppName.length > 6) topAppName.take(5) + "…" else topAppName

        val isStatusBar = cfg.style == TrafficOverlayStyle.STATUS_BAR
        val useDarkInk = isStatusBar && cfg.autoStatusBarColor && isLightStatusBar
        val downColor = when {
            rxBps >= 5L * 1024L * 1024L -> if (useDarkInk) 0xFFD97706.toInt() else 0xFFFBBF24.toInt()
            useDarkInk -> 0xE6111827.toInt()
            isStatusBar -> Color.WHITE
            else -> 0xFF38BDF8.toInt()
        }
        val upColor = when {
            useDarkInk -> 0xB8334155.toInt()
            isStatusBar -> 0xFFE2E8F0.toInt()
            else -> 0xFF34D399.toInt()
        }
        val textColor = if (useDarkInk) 0xE6111827.toInt() else Color.WHITE
        val appColor = if (useDarkInk) 0xCC334155.toInt() else 0xFFCBD5E1.toInt()

        val sb = SpannableStringBuilder()
        fun appendColored(text: String, color: Int) {
            val start = sb.length
            sb.append(text)
            sb.setSpan(ForegroundColorSpan(color), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }

        val arrowGap = if (isStatusBar) "" else " "
        when (cfg.layout) {
            TrafficOverlayLayout.DUAL_LINE -> {
                appendColored("↑$arrowGap", upColor)
                appendColored(upStr, textColor)
                sb.append('\n')
                appendColored("↓$arrowGap", downColor)
                appendColored(downStr, textColor)
                if (trimmedApp.isNotEmpty() && !isStatusBar) {
                    appendColored(" · $trimmedApp", appColor)
                }
            }
            TrafficOverlayLayout.SINGLE_BOTH -> {
                appendColored("↑", upColor)
                appendColored(upStr, textColor)
                appendColored(" ↓", downColor)
                appendColored(downStr, textColor)
                if (trimmedApp.isNotEmpty() && !isStatusBar) {
                    appendColored(" · $trimmedApp", appColor)
                }
            }
            TrafficOverlayLayout.SINGLE_DOWN -> {
                appendColored("↓$arrowGap", downColor)
                appendColored(downStr, textColor)
                if (trimmedApp.isNotEmpty() && !isStatusBar) {
                    appendColored(" · $trimmedApp", appColor)
                }
            }
        }
        tv.text = sb
    }

    private fun openTrafficMonitorPage() {
        val ctx = contextProvider() ?: return
        withClearedIdentity {
            runCatching {
                val intent = Intent().apply {
                    component = ComponentName(PolicyEngine.SELF_PACKAGE, "io.github.noctis.ui.MainActivity")
                    putExtra("extra_route", "TRAFFIC_MONITOR")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                ctx.startActivity(intent)
            }.onFailure {
                logWarn("Failed to open TrafficMonitor page from overlay", it)
            }
        }
    }

    private fun isScreenCurrentlyInteractive(): Boolean {
        val ctx = contextProvider() ?: return true
        return withClearedIdentity {
            runCatching {
                ctx.getSystemService(PowerManager::class.java)?.isInteractive ?: true
            }.getOrDefault(true)
        }
    }

    private fun resolveSystemUiHandler(): Handler {
        return runCatching {
            val clazz = Class.forName("com.android.server.UiThread", false, classLoader)
            clazz.getMethod("getHandler").invoke(null) as? Handler
        }.getOrNull() ?: Handler(Looper.getMainLooper())
    }

    private fun dpToPx(dp: Int, density: Float): Int = (dp * density).roundToInt()

    private inline fun <T> withClearedIdentity(block: () -> T): T {
        val token = Binder.clearCallingIdentity()
        return try {
            block()
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    companion object {
        private const val TYPE_SECURE_SYSTEM_OVERLAY = 2015
        private const val TYPE_NAVIGATION_BAR_PANEL = 2024
        private const val UID_LEDGER_PATH = "/data/system/noctis/traffic_uid_history.json"
    }
}
