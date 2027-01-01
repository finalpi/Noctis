package io.github.noctis.xposed

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.net.TrafficStats
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import io.github.noctis.config.ConfigCodec
import io.github.noctis.config.NoctisRpcProtocol
import io.github.noctis.model.TrafficFontStyle
import io.github.noctis.model.TrafficLayoutPolicy
import io.github.noctis.model.TrafficOverlayConfig
import io.github.noctis.model.TrafficOverlayLayout
import io.github.noctis.model.TrafficOverlayStyle
import io.github.noctis.model.TrafficStatsFormatter
import io.github.noctis.model.TrafficStatusBarSlot
import org.json.JSONObject
import java.io.File
import java.lang.ref.WeakReference
import java.lang.reflect.Executable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Native SystemUI StatusBar embedded traffic view (Scheme 2):
 * - Inserts a lightweight TextView directly into PhoneStatusBarView's native LinearLayout
 *   (left of system icons, right of clock, or left of clock) so Wi-Fi/BT/VPN/notification icons
 *   reflow smoothly with ZERO overlap ever.
 * - Automatically syncs Dark/Light status bar tint directly from the stock Clock view
 *   (frame-accurate via Clock.onDarkChanged hook + tick fallback).
 * - Reports heartbeat to system_server so the fallback floating overlay automatically stands down
 *   when native STATUS_BAR mode is active, and takes over seamlessly in CAPSULE mode or if SystemUI
 *   is not enabled in LSPosed scope.
 */
class SystemUiTrafficHook(
    private val xposed: XposedInterface,
    private val classLoader: ClassLoader
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val hookHandles = mutableListOf<XposedInterface.HookHandle>()
    private val settingsUri: Uri = Uri.parse(NoctisRpcProtocol.SETTINGS_URI)

    private var workerThread: HandlerThread? = null
    private var workerHandler: Handler? = null
    private var screenReceiver: BroadcastReceiver? = null
    private var remotePrefs: SharedPreferences? = null

    @Volatile
    private var destroyed = false

    @Volatile
    private var screenInteractive = true

    @Volatile
    private var config: TrafficOverlayConfig = TrafficOverlayConfig()

    @Volatile
    private var lastTopAppName: String = ""

    @Volatile
    private var lastSyncMs: Long = 0L

    @Volatile
    private var lastSyncFailLogMs: Long = 0L

    @Volatile
    private var currentAttachedSlot: TrafficStatusBarSlot? = null

    @Volatile
    private var lastTintColor: Int = Color.WHITE

    @Volatile
    private var statusBarWindowVisible: Boolean = true

    @Volatile
    private var remoteStatusBarVisible: Boolean = true

    private var lastMeasuredParentHeightPx: Int = 0
    private var lastAppliedEffectiveDp: Float = -1f
    private var lastAppliedLayout: TrafficOverlayLayout? = null
    private var lastAppliedFontStyle: TrafficFontStyle? = null
    private var lastAppliedOpacity: Int = -1
    private var attachedParentLayoutRef: WeakReference<View>? = null

    private val parentLayoutListener = View.OnLayoutChangeListener { v, _, top, _, bottom, _, oldTop, _, oldBottom ->
        val h = bottom - top
        val oldH = oldBottom - oldTop
        if (h > 0 && h != oldH && h != lastMeasuredParentHeightPx && !destroyed) {
            lastMeasuredParentHeightPx = h
            val tv = speedViewRef?.get() ?: return@OnLayoutChangeListener
            applyTypographyAndSizing(tv, config)
        }
    }

    private var appContextRef: WeakReference<Context>? = null
    private var statusBarRootRef: WeakReference<ViewGroup>? = null
    private var clockViewRef: WeakReference<TextView>? = null
    private var speedViewRef: WeakReference<TextView>? = null

    private var lastSampleElapsedMs: Long = 0L
    private var lastTotalRx: Long = -1L
    private var lastTotalTx: Long = -1L
    private var idleSinceMs: Long = 0L

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == ConfigCodec.KEY_CONFIG_JSON || key == null) {
            reloadFromRemotePrefs(prefs)
        }
    }

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (destroyed) return
            val now = SystemClock.elapsedRealtime()
            if (now - lastSyncMs >= 2500L) {
                if (syncWithSystemServer()) {
                    lastSyncMs = now
                }
            }

            val cfg = config
            val activeNative = cfg.enabled && cfg.style == TrafficOverlayStyle.STATUS_BAR && screenInteractive
            if (!activeNative) {
                mainHandler.post {
                    if (!destroyed) {
                        speedViewRef?.get()?.visibility = View.GONE
                    }
                }
                if (screenInteractive) {
                    workerHandler?.postDelayed(this, 2500L)
                }
                return
            }

            val (curRx, curTx) = readTotalTrafficBytes()
            var rxBps = 0L
            var txBps = 0L
            if (lastSampleElapsedMs > 0L && lastTotalRx >= 0L && lastTotalTx >= 0L) {
                val deltaMs = now - lastSampleElapsedMs
                rxBps = TrafficStatsFormatter.computeSafeRate(lastTotalRx, curRx, deltaMs)
                txBps = TrafficStatsFormatter.computeSafeRate(lastTotalTx, curTx, deltaMs)
            }
            lastTotalRx = curRx
            lastTotalTx = curTx
            lastSampleElapsedMs = now

            val totalBps = rxBps + txBps
            val thresholdBps = cfg.effectiveHideThresholdBytes
            if (thresholdBps > 0L && totalBps < thresholdBps) {
                if (idleSinceMs == 0L) idleSinceMs = now
            } else {
                idleSinceMs = 0L
            }
            val hideIdle = thresholdBps > 0L && idleSinceMs > 0L && (now - idleSinceMs >= 2500L)

            val finalRx = rxBps
            val finalTx = txBps
            mainHandler.post {
                if (!destroyed) {
                    ensureAttachedAndRenderOnMain(cfg, finalRx, finalTx, hideIdle)
                }
            }

            val delayMs = cfg.refreshIntervalMs.coerceIn(500, 3000).toLong()
            workerHandler?.postDelayed(this, delayMs)
        }
    }

    fun install(restoredRoot: ViewGroup? = null) {
        xposed.log(Log.INFO, TAG, "Noctis SystemUiTrafficHook starting (SDK ${Build.VERSION.SDK_INT})")
        loadInitialPrefs()
        val thread = HandlerThread("NoctisSysUiTraffic").apply { start() }
        workerThread = thread
        workerHandler = Handler(thread.looper)

        hookCollapsedStatusBarFragment()
        hookPhoneStatusBarView()
        hookClockDarkChanged()
        hookCommandQueueWindowState()

        if (restoredRoot != null && restoredRoot.isAttachedToWindow) {
            mainHandler.post { onStatusBarRootCaptured(restoredRoot) }
        }
    }

    fun captureStatusBarRoot(): ViewGroup? = statusBarRootRef?.get()

    fun destroy() {
        destroyed = true
        runCatching { remotePrefs?.unregisterOnSharedPreferenceChangeListener(prefListener) }
        runCatching {
            val ctx = appContextRef?.get()
            val rcv = screenReceiver
            if (ctx != null && rcv != null) ctx.unregisterReceiver(rcv)
        }
        workerHandler?.removeCallbacksAndMessages(null)
        workerThread?.quitSafely()
        val cleanup = {
            runCatching {
                attachedParentLayoutRef?.get()?.removeOnLayoutChangeListener(parentLayoutListener)
                attachedParentLayoutRef = null
                val root = statusBarRootRef?.get()
                if (root != null) {
                    collectTaggedViews(root, NOCTIS_VIEW_TAG).forEach { v ->
                        (v.parent as? ViewGroup)?.removeView(v)
                    }
                }
                val v = speedViewRef?.get()
                (v?.parent as? ViewGroup)?.removeView(v)
            }
            speedViewRef = null
            currentAttachedSlot = null
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            cleanup()
        } else {
            val latch = CountDownLatch(1)
            val posted = mainHandler.post {
                try {
                    cleanup()
                } finally {
                    latch.countDown()
                }
            }
            if (posted) {
                runCatching { latch.await(500L, TimeUnit.MILLISECONDS) }
            }
        }
        hookHandles.forEach { runCatching { it.unhook() } }
        hookHandles.clear()
        xposed.log(Log.INFO, TAG, "Noctis SystemUiTrafficHook stopped")
    }

    private fun registerHook(exec: Executable, hooker: XposedInterface.Hooker) {
        val h = xposed.hook(exec).intercept(hooker)
        hookHandles += h
    }

    private fun loadInitialPrefs() {
        runCatching {
            val prefs = xposed.getRemotePreferences(ConfigCodec.PREF_GROUP)
            remotePrefs = prefs
            prefs.registerOnSharedPreferenceChangeListener(prefListener)
            reloadFromRemotePrefs(prefs)
        }.onFailure {
            xposed.log(Log.WARN, TAG, "RemotePreferences unavailable in SystemUI yet", it)
        }
    }

    private fun reloadFromRemotePrefs(prefs: SharedPreferences) {
        runCatching {
            val raw = prefs.getString(ConfigCodec.KEY_CONFIG_JSON, null)
            if (!raw.isNullOrBlank()) {
                val decoded = ConfigCodec.decodeConfig(raw).trafficOverlay
                applyConfigUpdate(decoded)
            }
        }
    }

    private fun applyConfigUpdate(newCfg: TrafficOverlayConfig) {
        val prev = config
        config = newCfg
        if (prev == newCfg) return
        idleSinceMs = 0L
        mainHandler.post {
            if (destroyed) return@post
            val root = statusBarRootRef?.get() ?: return@post
            if (!newCfg.enabled || newCfg.style != TrafficOverlayStyle.STATUS_BAR) {
                speedViewRef?.get()?.visibility = View.GONE
            } else {
                attachOrMoveSpeedViewOnMain(root, newCfg)
            }
        }
        workerHandler?.let { h ->
            h.removeCallbacks(tickRunnable)
            h.post {
                if (syncWithSystemServer()) {
                    lastSyncMs = SystemClock.elapsedRealtime()
                }
            }
            if (screenInteractive) {
                h.postDelayed(tickRunnable, 80L)
            }
        }
    }

    private fun hookCollapsedStatusBarFragment() {
        runCatching {
            val clazz = Class.forName(
                "com.android.systemui.statusbar.phone.fragment.CollapsedStatusBarFragment",
                false,
                classLoader
            )
            val methods = clazz.declaredMethods.filter {
                it.name == "onViewCreated" && it.parameterTypes.size >= 1
            }
            methods.forEach { m ->
                registerHook(m) { chain ->
                    val res = chain.proceed()
                    val root = chain.args.firstOrNull() as? ViewGroup
                    if (root != null) {
                        mainHandler.post { onStatusBarRootCaptured(root) }
                    }
                    res
                }
            }
            xposed.log(Log.INFO, TAG, "Hooked CollapsedStatusBarFragment.onViewCreated (${methods.size})")
        }.onFailure {
            xposed.log(Log.WARN, TAG, "CollapsedStatusBarFragment hook skipped: ${it.message}")
        }
    }

    private fun hookPhoneStatusBarView() {
        runCatching {
            val clazz = Class.forName(
                "com.android.systemui.statusbar.phone.PhoneStatusBarView",
                false,
                classLoader
            )
            val m = clazz.declaredMethods.firstOrNull {
                it.name == "onFinishInflate" && it.parameterTypes.isEmpty()
            } ?: return
            registerHook(m) { chain ->
                val res = chain.proceed()
                val view = chain.thisObject as? ViewGroup
                if (view != null) {
                    mainHandler.post { onStatusBarRootCaptured(view) }
                }
                res
            }
            xposed.log(Log.INFO, TAG, "Hooked PhoneStatusBarView.onFinishInflate")
        }.onFailure {
            xposed.log(Log.WARN, TAG, "PhoneStatusBarView hook skipped: ${it.message}")
        }
    }

    private fun hookClockDarkChanged() {
        runCatching {
            val clazz = Class.forName(
                "com.android.systemui.statusbar.policy.Clock",
                false,
                classLoader
            )
            val methods = clazz.declaredMethods.filter { it.name == "onDarkChanged" }
            methods.forEach { m ->
                registerHook(m) { chain ->
                    val res = chain.proceed()
                    val clock = chain.thisObject as? TextView
                    val tracked = clockViewRef?.get()
                    if (clock != null && (tracked == null || clock === tracked)) {
                        val color = if (config.autoStatusBarColor) clock.currentTextColor else Color.WHITE
                        speedViewRef?.get()?.let { tv ->
                            applyTextTint(tv, color)
                        }
                    }
                    res
                }
            }
            xposed.log(Log.INFO, TAG, "Hooked Clock.onDarkChanged (${methods.size})")
        }.onFailure {
            xposed.log(Log.WARN, TAG, "Clock.onDarkChanged hook skipped: ${it.message}")
        }
    }

    private fun hookCommandQueueWindowState() {
        runCatching {
            val clazz = Class.forName(
                "com.android.systemui.statusbar.CommandQueue",
                false,
                classLoader
            )
            val methods = clazz.declaredMethods.filter {
                it.name == "setWindowState" &&
                    it.parameterTypes.size >= 3 &&
                    it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                    it.parameterTypes[1] == Int::class.javaPrimitiveType &&
                    it.parameterTypes[2] == Int::class.javaPrimitiveType
            }
            methods.forEach { m ->
                registerHook(m) { chain ->
                    val displayId = (chain.args.getOrNull(0) as? Int) ?: -1
                    val window = (chain.args.getOrNull(1) as? Int) ?: -1
                    val state = (chain.args.getOrNull(2) as? Int) ?: -1
                    if (displayId == 0 && window == WINDOW_STATUS_BAR) {
                        val visible = (state == WINDOW_STATE_SHOWING)
                        if (statusBarWindowVisible != visible) {
                            statusBarWindowVisible = visible
                            mainHandler.post {
                                if (!destroyed) {
                                    if (!visible) {
                                        speedViewRef?.get()?.visibility = View.GONE
                                    } else {
                                        workerHandler?.let { h ->
                                            h.removeCallbacks(tickRunnable)
                                            h.post(tickRunnable)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    chain.proceed()
                }
            }
            xposed.log(Log.INFO, TAG, "Hooked CommandQueue.setWindowState (${methods.size})")
        }.onFailure {
            xposed.log(Log.WARN, TAG, "CommandQueue.setWindowState hook skipped: ${it.message}")
        }
    }

    private fun onStatusBarRootCaptured(root: ViewGroup) {
        if (destroyed) return
        val ctx = root.context.applicationContext ?: root.context
        appContextRef = WeakReference(ctx)
        statusBarRootRef = WeakReference(root)

        registerScreenReceiverOnce(ctx)
        screenInteractive = runCatching {
            ctx.getSystemService(PowerManager::class.java)?.isInteractive ?: true
        }.getOrDefault(true)

        val cfg = config
        attachOrMoveSpeedViewOnMain(root, cfg)

        workerHandler?.let { h ->
            h.removeCallbacks(tickRunnable)
            postSyncWithInitialRetry(h, remainingRetries = 3)
            if (screenInteractive) {
                h.postDelayed(tickRunnable, 250L)
            }
        }
    }

    private fun postSyncWithInitialRetry(handler: Handler, remainingRetries: Int) {
        handler.post {
            if (destroyed) return@post
            if (syncWithSystemServer()) {
                lastSyncMs = SystemClock.elapsedRealtime()
            } else if (remainingRetries > 0 && !destroyed) {
                // system_server may finish hot-reload ~50-200ms after SystemUI; retry briefly even if screen is off
                handler.postDelayed({
                    if (!destroyed) postSyncWithInitialRetry(handler, remainingRetries - 1)
                }, 1_000L)
            }
        }
    }

    private fun registerScreenReceiverOnce(ctx: Context) {
        if (screenReceiver != null) return
        val rcv = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        screenInteractive = false
                        workerHandler?.removeCallbacks(tickRunnable)
                    }
                    Intent.ACTION_SCREEN_ON -> {
                        screenInteractive = true
                        lastSampleElapsedMs = 0L
                        idleSinceMs = 0L
                        workerHandler?.let { h ->
                            h.removeCallbacks(tickRunnable)
                            // Send fresh heartbeat immediately on wake so system_server never triggers fallback overlay
                            h.post {
                                if (!destroyed && syncWithSystemServer()) {
                                    lastSyncMs = SystemClock.elapsedRealtime()
                                }
                            }
                            h.postDelayed(tickRunnable, 350L)
                        }
                    }
                }
            }
        }
        screenReceiver = rcv
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ctx.registerReceiver(rcv, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                ctx.registerReceiver(rcv, filter)
            }
        }
    }

    private fun attachOrMoveSpeedViewOnMain(root: ViewGroup, cfg: TrafficOverlayConfig) {
        // Walk from window rootView to purge ALL duplicate views left behind across hot-reloads or fragment rebuilds
        val scanRoot = (root.rootView as? ViewGroup) ?: root
        val allTagged = collectTaggedViews(scanRoot, NOCTIS_VIEW_TAG).filterIsInstance<TextView>()
        val existingTagged = allTagged.firstOrNull()
        if (allTagged.size > 1) {
            allTagged.drop(1).forEach { dup ->
                (dup.parent as? ViewGroup)?.removeView(dup)
            }
        }
        val prevTracked = speedViewRef?.get()
        if (prevTracked != null && existingTagged != null && prevTracked !== existingTagged) {
            (prevTracked.parent as? ViewGroup)?.removeView(prevTracked)
        }
        val speedView = existingTagged ?: prevTracked ?: TextView(root.context).apply {
            tag = NOCTIS_VIEW_TAG
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            fontFeatureSettings = "tnum"
            includeFontPadding = false
            isFallbackLineSpacing = false
            minHeight = 0
            minimumHeight = 0
            setPadding(0, 0, 0, 0)
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            maxLines = 2
            setLineSpacing(0f, 0.82f)
        }
        speedViewRef = WeakReference(speedView)

        val clockView = findClockView(root)
        if (clockView != null) {
            clockViewRef = WeakReference(clockView)
        }

        val desiredSlot = cfg.statusBarSlot
        if (speedView.parent == null || currentAttachedSlot != desiredSlot) {
            attachedParentLayoutRef?.get()?.removeOnLayoutChangeListener(parentLayoutListener)
            attachedParentLayoutRef = null
            (speedView.parent as? ViewGroup)?.removeView(speedView)
            val inserted = insertIntoStatusBarSlot(root, clockView, speedView, desiredSlot)
            if (inserted) {
                currentAttachedSlot = desiredSlot
                lastAppliedEffectiveDp = -1f
                (speedView.parent as? View)?.let { parentView ->
                    parentView.addOnLayoutChangeListener(parentLayoutListener)
                    attachedParentLayoutRef = WeakReference(parentView)
                    lastMeasuredParentHeightPx = parentView.height
                }
            } else {
                currentAttachedSlot = null
            }
        }

        applyTypographyAndSizing(speedView, cfg)
        if (cfg.autoStatusBarColor) {
            clockView?.currentTextColor?.let { applyTextTint(speedView, it) }
        } else {
            applyTextTint(speedView, Color.WHITE)
        }

        val shouldHide = computeShouldHideOnMain(root, cfg, hideIdle = false)
        if (shouldHide) {
            speedView.visibility = View.GONE
        }
    }

    private fun applyTypographyAndSizing(tv: TextView, cfg: TrafficOverlayConfig) {
        val density = tv.resources.displayMetrics.density.coerceAtLeast(1f)
        val parentH = (tv.parent as? View)?.height?.takeIf { it > 0 } ?: lastMeasuredParentHeightPx
        val effectiveDp = TrafficLayoutPolicy.computeEffectiveFontSizeDp(
            configuredSizeSp = cfg.fontSizeSp,
            layout = cfg.layout,
            parentHeightPx = parentH,
            density = density
        )
        val needTypoUpdate = kotlin.math.abs(effectiveDp - lastAppliedEffectiveDp) > 0.05f ||
            lastAppliedLayout != cfg.layout ||
            lastAppliedFontStyle != cfg.fontStyle
        if (needTypoUpdate) {
            lastAppliedEffectiveDp = effectiveDp
            lastAppliedLayout = cfg.layout
            lastAppliedFontStyle = cfg.fontStyle
            tv.includeFontPadding = false
            tv.isFallbackLineSpacing = false
            tv.minHeight = 0
            tv.minimumHeight = 0
            tv.setPadding(0, 0, 0, 0)
            tv.maxLines = if (cfg.layout == TrafficOverlayLayout.DUAL_LINE) 2 else 1
            tv.setLineSpacing(0f, TrafficLayoutPolicy.lineSpacingMultiplierFor(cfg.layout))
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, effectiveDp)
            tv.typeface = when (cfg.fontStyle) {
                TrafficFontStyle.CONDENSED_BOLD -> Typeface.create("sans-serif-condensed", Typeface.BOLD)
                TrafficFontStyle.NORMAL -> Typeface.create("sans-serif", Typeface.NORMAL)
                TrafficFontStyle.MONOSPACE -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
        }
        val op = cfg.opacityPercent.coerceIn(25, 100)
        if (lastAppliedOpacity != op) {
            lastAppliedOpacity = op
            tv.alpha = op / 100f
        }
    }

    private fun computeShouldHideOnMain(
        root: ViewGroup,
        cfg: TrafficOverlayConfig,
        hideIdle: Boolean
    ): Boolean {
        val isLandscape = root.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
            root.resources.displayMetrics.widthPixels > root.resources.displayMetrics.heightPixels
        val statusBarHidden = !statusBarWindowVisible ||
            !remoteStatusBarVisible ||
            root.visibility != View.VISIBLE ||
            root.windowVisibility != View.VISIBLE ||
            root.alpha < 0.05f ||
            !root.isShown
        return TrafficLayoutPolicy.shouldHideTrafficView(
            enabled = cfg.enabled && cfg.style == TrafficOverlayStyle.STATUS_BAR,
            screenInteractive = screenInteractive,
            statusBarHidden = statusBarHidden,
            hideInLandscape = cfg.hideInLandscape,
            isLandscape = isLandscape,
            hideIdle = hideIdle
        )
    }

    private fun insertIntoStatusBarSlot(
        root: ViewGroup,
        clockView: TextView?,
        speedView: TextView,
        slot: TrafficStatusBarSlot
    ): Boolean {
        val density = root.resources.displayMetrics.density
        val marginPx = (3.5f * density).roundToInt()

        fun makeLayoutParams(parent: ViewGroup): ViewGroup.LayoutParams {
            return if (parent is LinearLayout) {
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    marginStart = marginPx
                    marginEnd = marginPx
                }
            } else {
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
        }

        val res = root.resources
        val pkg = root.context.packageName

        fun findByName(name: String): View? {
            val id = res.getIdentifier(name, "id", pkg)
            return if (id != 0) root.findViewById(id) else null
        }

        when (slot) {
            TrafficStatusBarSlot.LEFT_OF_ICONS -> {
                // Primary target: insert directly before statusIcons inside system_icons LinearLayout
                val statusIcons = findByName("statusIcons")
                val statusIconsParent = statusIcons?.parent as? ViewGroup
                if (statusIcons != null && statusIconsParent != null) {
                    val idx = statusIconsParent.indexOfChild(statusIcons).coerceAtLeast(0)
                    statusIconsParent.addView(speedView, idx, makeLayoutParams(statusIconsParent))
                    return true
                }
                val sysIcons = findByName("system_icons") as? ViewGroup
                    ?: findByName("status_icon_area") as? ViewGroup
                    ?: findByName("status_bar_end_side_content") as? ViewGroup
                if (sysIcons != null) {
                    sysIcons.addView(speedView, 0, makeLayoutParams(sysIcons))
                    return true
                }
            }
            TrafficStatusBarSlot.RIGHT_OF_CLOCK -> {
                val clockParent = clockView?.parent as? ViewGroup
                if (clockView != null && clockParent != null) {
                    val idx = (clockParent.indexOfChild(clockView) + 1).coerceIn(0, clockParent.childCount)
                    clockParent.addView(speedView, idx, makeLayoutParams(clockParent))
                    return true
                }
            }
            TrafficStatusBarSlot.LEFT_OF_CLOCK -> {
                val clockParent = clockView?.parent as? ViewGroup
                if (clockView != null && clockParent != null) {
                    val idx = clockParent.indexOfChild(clockView).coerceAtLeast(0)
                    clockParent.addView(speedView, idx, makeLayoutParams(clockParent))
                    return true
                }
            }
        }

        // Universal fallback: right after clock if icons container wasn't found, or inside clock parent
        val fallbackParent = clockView?.parent as? ViewGroup
        if (clockView != null && fallbackParent != null) {
            val idx = (fallbackParent.indexOfChild(clockView) + 1).coerceIn(0, fallbackParent.childCount)
            fallbackParent.addView(speedView, idx, makeLayoutParams(fallbackParent))
            return true
        }
        return false
    }

    private fun findClockView(root: ViewGroup): TextView? {
        val res = root.resources
        val pkg = root.context.packageName
        for (name in arrayOf("clock", "left_clock", "status_bar_clock")) {
            val id = res.getIdentifier(name, "id", pkg)
            if (id != 0) {
                val v = root.findViewById<View>(id)
                if (v is TextView) return v
            }
        }
        return findFirstByClassName(root, "com.android.systemui.statusbar.policy.Clock") as? TextView
    }

    private fun findFirstByClassName(group: ViewGroup, targetClassName: String): View? {
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child.javaClass.name == targetClassName) return child
            if (child is ViewGroup) {
                val found = findFirstByClassName(child, targetClassName)
                if (found != null) return found
            }
        }
        return null
    }

    private fun ensureAttachedAndRenderOnMain(
        cfg: TrafficOverlayConfig,
        rxBps: Long,
        txBps: Long,
        hideIdle: Boolean
    ) {
        val root = statusBarRootRef?.get() ?: return
        var tv = speedViewRef?.get()
        if (tv == null || tv.parent == null || currentAttachedSlot != cfg.statusBarSlot) {
            attachOrMoveSpeedViewOnMain(root, cfg)
            tv = speedViewRef?.get() ?: return
        }

        // Guard against stray sibling speed views left over by rapid LSPosed hot-reload races
        (tv.parent as? ViewGroup)?.let { parent ->
            for (i in parent.childCount - 1 downTo 0) {
                val child = parent.getChildAt(i)
                if (child !== tv && child.tag == NOCTIS_VIEW_TAG) {
                    parent.removeViewAt(i)
                }
            }
        }

        if (computeShouldHideOnMain(root, cfg, hideIdle)) {
            tv.visibility = View.GONE
            return
        }

        applyTypographyAndSizing(tv, cfg)

        val baseColor = if (cfg.autoStatusBarColor) {
            clockViewRef?.get()?.currentTextColor ?: Color.WHITE
        } else {
            Color.WHITE
        }
        val mutedColor = Color.argb(
            ((Color.alpha(baseColor) * 0.78f).roundToInt()).coerceIn(90, 255),
            Color.red(baseColor),
            Color.green(baseColor),
            Color.blue(baseColor)
        )

        val downStr = TrafficStatsFormatter.formatSpeed(rxBps, compact = true)
        val upStr = TrafficStatsFormatter.formatSpeed(txBps, compact = true)
        val sb = SpannableStringBuilder()
        fun append(t: String, color: Int) {
            val s = sb.length
            sb.append(t)
            sb.setSpan(ForegroundColorSpan(color), s, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }

        when (cfg.layout) {
            TrafficOverlayLayout.DUAL_LINE -> {
                append("↑", mutedColor)
                append(upStr, baseColor)
                sb.append('\n')
                append("↓", mutedColor)
                append(downStr, baseColor)
            }
            TrafficOverlayLayout.SINGLE_BOTH -> {
                append("↑", mutedColor)
                append(upStr, baseColor)
                append(" ↓", mutedColor)
                append(downStr, baseColor)
            }
            TrafficOverlayLayout.SINGLE_DOWN -> {
                append("↓", mutedColor)
                append(downStr, baseColor)
            }
        }
        tv.text = sb
        if (tv.visibility != View.VISIBLE) {
            tv.visibility = View.VISIBLE
        }
    }

    private fun applyTextTint(tv: TextView, color: Int) {
        if (color == lastTintColor && tv.currentTextColor == color) return
        lastTintColor = color
        tv.setTextColor(color)
        val text = tv.text
        if (text is Spanned && text.isNotEmpty()) {
            val sb = SpannableStringBuilder(text)
            sb.getSpans(0, sb.length, ForegroundColorSpan::class.java).forEach { sb.removeSpan(it) }
            sb.setSpan(ForegroundColorSpan(color), 0, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            tv.text = sb
        }
    }

    private fun syncWithSystemServer(): Boolean {
        val ctx = appContextRef?.get() ?: return false
        val attached = speedViewRef?.get()?.parent != null && currentAttachedSlot != null
        val slotName = currentAttachedSlot?.name ?: "NONE"
        val outcome = runCatching {
            val args = Bundle().apply {
                putBoolean(NoctisRpcProtocol.KEY_ACTIVE, attached)
                putString(NoctisRpcProtocol.KEY_MODE, slotName)
            }
            val res = ctx.contentResolver.call(
                settingsUri,
                NoctisRpcProtocol.METHOD_NOCTIS_RPC,
                NoctisRpcProtocol.CMD_GET_TRAFFIC_STATE,
                args
            )
            if (res != null && res.getBoolean(NoctisRpcProtocol.KEY_OK, false)) {
                val json = res.getString(NoctisRpcProtocol.KEY_JSON).orEmpty()
                if (json.isNotBlank()) {
                    val o = JSONObject(json)
                    val cfgObj = o.optJSONObject("cfg")
                    if (cfgObj != null) {
                        val remoteCfg = ConfigCodec.decodeConfig(
                            JSONObject().put("trafficOverlay", cfgObj).toString()
                        ).trafficOverlay
                        if (remoteCfg != config) {
                            applyConfigUpdate(remoteCfg)
                        }
                    }
                    lastTopAppName = o.optString("topApp", "")
                    if (o.has("sbVisible")) {
                        val remVis = o.optBoolean("sbVisible", true)
                        if (remoteStatusBarVisible != remVis) {
                            remoteStatusBarVisible = remVis
                            if (!remVis) {
                                mainHandler.post {
                                    if (!destroyed) speedViewRef?.get()?.visibility = View.GONE
                                }
                            }
                        }
                    }
                }
                true
            } else {
                val now = SystemClock.elapsedRealtime()
                if (now - lastSyncFailLogMs >= 60_000L) {
                    lastSyncFailLogMs = now
                    val err = res?.getString(NoctisRpcProtocol.KEY_ERROR) ?: "null_reply"
                    xposed.log(Log.WARN, TAG, "syncWithSystemServer failed: $err (attached=$attached, slot=$slotName)")
                }
                false
            }
        }
        outcome.exceptionOrNull()?.let { err ->
            val now = SystemClock.elapsedRealtime()
            if (now - lastSyncFailLogMs >= 60_000L) {
                lastSyncFailLogMs = now
                xposed.log(Log.WARN, TAG, "syncWithSystemServer threw: ${err.javaClass.simpleName}: ${err.message}")
            }
        }
        return outcome.getOrDefault(false)
    }

    private fun readTotalTrafficBytes(): Pair<Long, Long> =
        PhysicalTrafficReader.readPhysicalTotalBytes()

    private fun collectTaggedViews(root: ViewGroup, tag: String): List<View> {
        val result = mutableListOf<View>()
        fun walk(group: ViewGroup) {
            for (i in 0 until group.childCount) {
                val child = group.getChildAt(i)
                if (child.tag == tag) {
                    result += child
                }
                if (child is ViewGroup) {
                    walk(child)
                }
            }
        }
        walk(root)
        return result
    }

    companion object {
        private const val TAG = "NoctisSysUI"
        private const val NOCTIS_VIEW_TAG = "noctis_native_sb_traffic"
        private const val WINDOW_STATUS_BAR = 1
        private const val WINDOW_STATE_SHOWING = 0
    }
}
