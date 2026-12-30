package io.github.noctis.xposed

import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.Process
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import io.github.libxposed.api.XposedInterface
import io.github.noctis.model.ClipboardPrivacyMode
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.PolicyEngine
import io.github.noctis.model.SensitiveOps
import io.github.noctis.model.UserPkg
import io.github.noctis.service.ClipboardScreenshotStagingProvider
import java.lang.reflect.Executable
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicLong

/**
 * System-level ClipboardService Hook inside system_server (Android 11-17):
 * - Whitelist bypass: allows trusted apps (e.g. UniClipboard / OTP tools / clip managers)
 *   to read, write, listen for changes, and receive image/screenshot URI grants in the
 *   background AND while the device is locked (isDeviceLocked == true).
 * - Privacy protection: supports WHITELIST_ONLY, BLOCK_BLACKLIST, and STRICT_WHITELIST
 *   (protecting system core & active default IME automatically).
 * - Toast suppression: hides "App pasted from your clipboard" access notifications for whitelisted apps.
 * - Generation-safe Auto-Clear: clears clipboard N seconds after copy or after screen-off
 *   WITHOUT wiping verification codes copied AFTER the screen turned off.
 * - Privacy-safe Audit Log: records package/action/outcome only — NEVER stores clipboard content.
 */
class ClipboardHooks(
    private val xposed: XposedInterface,
    private val classLoader: ClassLoader,
    private val bridge: SystemBridge,
    private val statusWriter: RuntimeStatusWriter,
    private val configProvider: () -> NoctisConfig,
    private val contextProvider: () -> Context?,
    private val handlerProvider: () -> Handler?,
    private val registerHook: (Executable, XposedInterface.Hooker) -> Unit
) {
    @Volatile
    private var clipboardServiceInstance: Any? = null

    /** Reentrant counter allowing ClipboardService.isDeviceLocked() to return false for whitelisted operations */
    private val lockscreenBypassDepth = ThreadLocal.withInitial { 0 }

    /** Reentrant counter indicating we are inside sendClipChangedBroadcast so non-whitelisted listeners stay locked out */
    private val inClipChangedBroadcastDepth = ThreadLocal.withInitial { 0 }

    /** Monotonic clip write generation to prevent stale timers from clearing newer lockscreen OTP copies */
    private val clipGeneration = AtomicLong(0L)

    @Volatile
    private var pendingCopyClearRunnable: Runnable? = null

    @Volatile
    private var pendingScreenOffClearRunnable: Runnable? = null

    @Volatile
    private var screenshotObserver: ContentObserver? = null

    @Volatile
    private var pendingScreenshotCheckRunnable: Runnable? = null

    private val lastAutoCopiedScreenshotId = AtomicLong(-1L)

    fun installAll() {
        val hookName = "ClipboardService"
        runCatching {
            val serviceClazz = Class.forName("com.android.server.clipboard.ClipboardService", false, classLoader)
            var hooked = 0

            // 1. Hook clipboardAccessAllowed(...) — core read/write/listener authorization gate
            serviceClazz.declaredMethods
                .filter { it.name == "clipboardAccessAllowed" }
                .forEach { method ->
                    val params = method.parameterTypes
                    val strIdx = params.indexOfFirst { it == String::class.java }
                    val intsAfterStr = params.indices.filter { it > strIdx && params[it] == Int::class.javaPrimitiveType }
                    if (params.isNotEmpty() && params[0] == Int::class.javaPrimitiveType && strIdx >= 1 && intsAfterStr.isNotEmpty()) {
                        val uidIdx = intsAfterStr[0]
                        val userIdx = intsAfterStr.getOrNull(1) ?: -1
                        registerHook(method) { chain ->
                            chain.thisObject?.let { if (clipboardServiceInstance == null) clipboardServiceInstance = it }
                            val cfg = configProvider()
                            if (!cfg.clipboardGuardEnabled) return@registerHook chain.proceed()

                            val args = chain.args
                            val op = (args.getOrNull(0) as? Int) ?: return@registerHook chain.proceed()
                            val pkg = (args.getOrNull(strIdx) as? String) ?: return@registerHook chain.proceed()
                            val uid = (args.getOrNull(uidIdx) as? Int) ?: return@registerHook chain.proceed()
                            if (uid < 10000) return@registerHook chain.proceed()

                            val userId = if (userIdx >= 0) {
                                (args.getOrNull(userIdx) as? Int)?.let { if (it < 0) uid / 100000 else it } ?: (uid / 100000)
                            } else {
                                uid / 100000
                            }
                            val isWrite = op == SensitiveOps.OP_WRITE_CLIPBOARD
                            val target = UserPkg(userId, pkg)
                            val decision = PolicyEngine.evaluateClipboardAccess(
                                config = cfg,
                                target = target,
                                isWrite = isWrite,
                                isDefaultIme = !isWrite && isDefaultIme(chain.thisObject, userId, pkg)
                            )

                            when (decision) {
                                PolicyEngine.ClipboardDecision.ALLOW_WHITELIST -> {
                                    if (!isUidOwnerOfPkg(uid, pkg)) {
                                        return@registerHook chain.proceed()
                                    }
                                    val locked = isRealDeviceLocked(userId)
                                    if (locked && !cfg.clipboardAllowLockscreenForWhitelist) {
                                        return@registerHook chain.proceed()
                                    }
                                    val action = if (isWrite) "write" else "read"
                                    val outcome = if (locked) "whitelist_lock" else "whitelist_bg"
                                    statusWriter.recordClipboardAudit(pkg, userId, action, outcome, cfg.clipboardAuditEnabled)
                                    return@registerHook true
                                }

                                PolicyEngine.ClipboardDecision.BLOCK_READ -> {
                                    val outcome = if (cfg.clipboardPrivacyMode == ClipboardPrivacyMode.STRICT_WHITELIST) {
                                        "blocked_strict"
                                    } else {
                                        "blocked_blacklist"
                                    }
                                    statusWriter.recordClipboardAudit(pkg, userId, "read", outcome, cfg.clipboardAuditEnabled)
                                    return@registerHook false
                                }

                                PolicyEngine.ClipboardDecision.DEFAULT -> {
                                    // Never leak lockscreen clip-change broadcasts to non-whitelisted listeners
                                    if (!isWrite && (inClipChangedBroadcastDepth.get() ?: 0) > 0 && isRealDeviceLocked(userId)) {
                                        return@registerHook false
                                    }
                                    return@registerHook chain.proceed()
                                }
                            }
                        }
                        hooked++
                    }
                }

            // 2. Hook isDeviceLocked(...) — bypassed strictly inside whitelisted call stacks
            serviceClazz.declaredMethods
                .filter { it.name == "isDeviceLocked" }
                .forEach { method ->
                    registerHook(method) { chain ->
                        chain.thisObject?.let { if (clipboardServiceInstance == null) clipboardServiceInstance = it }
                        if ((lockscreenBypassDepth.get() ?: 0) > 0) {
                            return@registerHook false
                        }
                        chain.proceed()
                    }
                    hooked++
                }

            // 3. Hook sendClipChangedBroadcast(...) — let whitelisted listeners (e.g. Unic) receive
            //    change callbacks even when screen is locked (e.g. lockscreen OTP auto-copy / screenshot)
            serviceClazz.declaredMethods
                .filter { it.name == "sendClipChangedBroadcast" }
                .forEach { method ->
                    registerHook(method) { chain ->
                        chain.thisObject?.let { if (clipboardServiceInstance == null) clipboardServiceInstance = it }
                        val cfg = configProvider()
                        val shouldBypassLock = cfg.clipboardGuardEnabled &&
                            cfg.clipboardAllowLockscreenForWhitelist &&
                            cfg.clipboardWhitelistPkgs.isNotEmpty()
                        if (!shouldBypassLock) return@registerHook chain.proceed()
                        lockscreenBypassDepth.set((lockscreenBypassDepth.get() ?: 0) + 1)
                        inClipChangedBroadcastDepth.set((inClipChangedBroadcastDepth.get() ?: 0) + 1)
                        try {
                            chain.proceed()
                        } finally {
                            inClipChangedBroadcastDepth.set(((inClipChangedBroadcastDepth.get() ?: 1) - 1).coerceAtLeast(0))
                            lockscreenBypassDepth.set(((lockscreenBypassDepth.get() ?: 1) - 1).coerceAtLeast(0))
                        }
                    }
                    hooked++
                }

            // 4. Hook showAccessNotificationLocked(...) — suppress "App pasted from your clipboard" for whitelist
            serviceClazz.declaredMethods
                .filter { it.name == "showAccessNotificationLocked" }
                .forEach { method ->
                    val params = method.parameterTypes
                    val strIdx = params.indexOfFirst { it == String::class.java }
                    val ints = params.indices.filter { params[it] == Int::class.javaPrimitiveType }
                    if (strIdx >= 0 && ints.isNotEmpty()) {
                        val uidIdx = ints[0]
                        val userIdx = ints.getOrNull(1) ?: -1
                        registerHook(method) { chain ->
                            val cfg = configProvider()
                            if (!cfg.clipboardGuardEnabled || !cfg.clipboardHideToastForWhitelist) {
                                return@registerHook chain.proceed()
                            }
                            val pkg = (chain.args.getOrNull(strIdx) as? String) ?: return@registerHook chain.proceed()
                            val uid = (chain.args.getOrNull(uidIdx) as? Int) ?: return@registerHook chain.proceed()
                            val userId = if (userIdx >= 0) {
                                (chain.args.getOrNull(userIdx) as? Int)?.let { if (it < 0) uid / 100000 else it } ?: (uid / 100000)
                            } else {
                                uid / 100000
                            }
                            if (PolicyEngine.shouldHideClipboardAccessToast(cfg, UserPkg(userId, pkg))) {
                                return@registerHook defaultEmptyResult(method)
                            }
                            chain.proceed()
                        }
                        hooked++
                    }
                }

            // 5. Hook setPrimaryClipInternalLocked / setPrimaryClipInternal to track ALL clip updates
            //    (including system screenshots & lockscreen OTP writes) for generation-safe auto-clear
            val internalSetMethods = serviceClazz.declaredMethods.filter { it.name == "setPrimaryClipInternalLocked" }
                .ifEmpty { serviceClazz.declaredMethods.filter { it.name == "setPrimaryClipInternal" } }
            internalSetMethods.forEach { method ->
                val clipIdx = method.parameterTypes.indexOfFirst { it == ClipData::class.java }
                if (clipIdx >= 0) {
                    registerHook(method) { chain ->
                        chain.thisObject?.let { if (clipboardServiceInstance == null) clipboardServiceInstance = it }
                        val clip = chain.args.getOrNull(clipIdx) as? ClipData
                        val result = chain.proceed()
                        if (clip != null && clip.itemCount > 0) {
                            onClipWritten(clip)
                        }
                        result
                    }
                    hooked++
                }
            }

            // 6. Hook ClipboardImpl binder entrypoints — wrap lockscreen bypass + clean BLOCK_READ return
            val implClazz = runCatching {
                Class.forName("com.android.server.clipboard.ClipboardService\$ClipboardImpl", false, classLoader)
            }.getOrNull()
            if (implClazz != null) {
                val readMethods = setOf(
                    "getPrimaryClip",
                    "getPrimaryClipDescription",
                    "hasPrimaryClip",
                    "hasClipboardText",
                    "getPrimaryClipSource"
                )
                val writeMethods = setOf(
                    "setPrimaryClip",
                    "setPrimaryClipAsPackage"
                )
                val listenMethods = setOf(
                    "addPrimaryClipChangedListener"
                )
                implClazz.declaredMethods
                    .filter { it.name in readMethods || it.name in writeMethods || it.name in listenMethods }
                    .forEach { method ->
                        val strIdx = method.parameterTypes.indexOfFirst { it == String::class.java }
                        if (strIdx >= 0) {
                            val isWrite = method.name in writeMethods
                            val isRead = method.name in readMethods
                            registerHook(method) { chain ->
                                if (clipboardServiceInstance == null) {
                                    chain.thisObject?.let { impl ->
                                        bridge.readField(impl, "this\$0")?.let { clipboardServiceInstance = it }
                                    }
                                }
                                val cfg = configProvider()
                                if (!cfg.clipboardGuardEnabled) return@registerHook chain.proceed()

                                val callingUid = Binder.getCallingUid()
                                if (callingUid < 10000) return@registerHook chain.proceed()
                                val pkg = (chain.args.getOrNull(strIdx) as? String) ?: return@registerHook chain.proceed()
                                val userId = callingUid / 100000
                                val target = UserPkg(userId, pkg)
                                val decision = PolicyEngine.evaluateClipboardAccess(
                                    config = cfg,
                                    target = target,
                                    isWrite = isWrite,
                                    isDefaultIme = isRead && isDefaultIme(clipboardServiceInstance, userId, pkg)
                                )

                                when (decision) {
                                    PolicyEngine.ClipboardDecision.BLOCK_READ -> {
                                        if (isRead) {
                                            val outcome = if (cfg.clipboardPrivacyMode == ClipboardPrivacyMode.STRICT_WHITELIST) {
                                                "blocked_strict"
                                            } else {
                                                "blocked_blacklist"
                                            }
                                            statusWriter.recordClipboardAudit(pkg, userId, "read", outcome, cfg.clipboardAuditEnabled)
                                            return@registerHook defaultEmptyResult(method)
                                        }
                                        return@registerHook chain.proceed()
                                    }

                                    PolicyEngine.ClipboardDecision.ALLOW_WHITELIST -> {
                                        if (!cfg.clipboardAllowLockscreenForWhitelist || !isUidOwnerOfPkg(callingUid, pkg)) {
                                            return@registerHook chain.proceed()
                                        }
                                        lockscreenBypassDepth.set((lockscreenBypassDepth.get() ?: 0) + 1)
                                        try {
                                            chain.proceed()
                                        } finally {
                                            lockscreenBypassDepth.set(((lockscreenBypassDepth.get() ?: 1) - 1).coerceAtLeast(0))
                                        }
                                    }

                                    PolicyEngine.ClipboardDecision.DEFAULT -> chain.proceed()
                                }
                            }
                            hooked++
                        }
                    }
            }

            statusWriter.recordHook(hookName, if (hooked > 0) "OK($hooked)" else "NOT_FOUND")
        }.onFailure {
            statusWriter.recordHook(hookName, "ERR:${it.javaClass.simpleName}")
            xposed.log(Log.WARN, TAG, "Hook failed: $hookName", it)
        }
    }

    fun onScreenOff() {
        val cfg = configProvider()
        val handler = handlerProvider() ?: return
        cancelScreenOffClear(handler)
        if (!cfg.clipboardGuardEnabled || !cfg.clipboardClearOnScreenOffEnabled) return
        val snapshotGen = clipGeneration.get()
        val delayMs = cfg.clipboardClearOnScreenOffDelaySeconds.coerceIn(0, 300) * 1000L
        val runnable = Runnable {
            // Only clear if NOTHING newer was copied after screen turned off
            // (preserves verification codes auto-copied on the lockscreen!)
            if (clipGeneration.get() == snapshotGen) {
                clearSystemClipboardNow("cleared_screen_off")
            }
        }
        pendingScreenOffClearRunnable = runnable
        if (delayMs == 0L) handler.post(runnable) else handler.postDelayed(runnable, delayMs)
    }

    fun onScreenOn() {
        val handler = handlerProvider() ?: return
        cancelScreenOffClear(handler)
    }

    fun onSystemReady() {
        syncScreenshotObserver()
    }

    fun syncScreenshotObserver() {
        val ctx = contextProvider() ?: return
        val handler = handlerProvider() ?: return
        val cfg = configProvider()
        val want = cfg.clipboardGuardEnabled && cfg.clipboardAutoCopyScreenshots
        handler.post {
            if (want) {
                if (screenshotObserver == null) {
                    seedLatestScreenshotId(ctx)
                    val obs = object : ContentObserver(handler) {
                        override fun onChange(selfChange: Boolean) {
                            scheduleScreenshotScan(handler, retryIfPending = true)
                        }

                        override fun onChange(selfChange: Boolean, uri: Uri?) {
                            scheduleScreenshotScan(handler, retryIfPending = true)
                        }
                    }
                    runCatching {
                        ctx.contentResolver.registerContentObserver(
                            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                            true,
                            obs
                        )
                        screenshotObserver = obs
                    }.onFailure { err ->
                        xposed.log(Log.WARN, TAG, "Failed to register screenshot ContentObserver", err)
                    }
                }
            } else {
                unregisterScreenshotObserver(ctx, handler)
            }
        }
    }

    fun destroy() {
        val handler = handlerProvider()
        val ctx = contextProvider()
        if (handler != null) {
            cancelCopyClear(handler)
            cancelScreenOffClear(handler)
            if (ctx != null) {
                unregisterScreenshotObserver(ctx, handler)
            }
        }
        pendingCopyClearRunnable = null
        pendingScreenOffClearRunnable = null
        pendingScreenshotCheckRunnable = null
    }

    private fun unregisterScreenshotObserver(ctx: Context, handler: Handler) {
        pendingScreenshotCheckRunnable?.let { handler.removeCallbacks(it) }
        pendingScreenshotCheckRunnable = null
        screenshotObserver?.let { obs ->
            runCatching { ctx.contentResolver.unregisterContentObserver(obs) }
        }
        screenshotObserver = null
    }

    private fun scheduleScreenshotScan(handler: Handler, retryIfPending: Boolean) {
        pendingScreenshotCheckRunnable?.let { handler.removeCallbacks(it) }
        val r = Runnable {
            val sawPending = scanAndCopyLatestScreenshot()
            if (sawPending && retryIfPending) {
                scheduleScreenshotScan(handler, retryIfPending = false)
            }
        }
        pendingScreenshotCheckRunnable = r
        handler.postDelayed(r, if (retryIfPending) 280L else 650L)
    }

    private fun seedLatestScreenshotId(ctx: Context) {
        val token = Binder.clearCallingIdentity()
        try {
            val projection = arrayOf(MediaStore.Images.Media._ID)
            ctx.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                "${MediaStore.Images.Media._ID} DESC"
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val latestId = cursor.getLong(0)
                    if (latestId > lastAutoCopiedScreenshotId.get()) {
                        lastAutoCopiedScreenshotId.set(latestId)
                    }
                }
            }
        } catch (_: Throwable) {
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    /**
     * Queries the newest MediaStore image rows and auto-copies newly finished screenshots to clipboard.
     * Returns true if a screenshot row is currently IS_PENDING=1 so the caller schedules one follow-up scan.
     */
    private fun scanAndCopyLatestScreenshot(): Boolean {
        val cfg = configProvider()
        if (!cfg.clipboardGuardEnabled || !cfg.clipboardAutoCopyScreenshots) return false
        val ctx = contextProvider() ?: return false
        var sawPendingScreenshot = false
        val token = Binder.clearCallingIdentity()
        try {
            val projection = arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.RELATIVE_PATH,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.MIME_TYPE,
                MediaStore.Images.Media.IS_PENDING,
                MediaStore.Images.Media.SIZE,
                MediaStore.Images.Media.DATE_ADDED,
                MediaStore.Images.Media.DATE_MODIFIED
            )
            val nowSec = System.currentTimeMillis() / 1000L
            ctx.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                "${MediaStore.Images.Media.DATE_ADDED} >= ?",
                arrayOf((nowSec - 30L).toString()),
                "${MediaStore.Images.Media._ID} DESC"
            )?.use { cursor ->
                var inspected = 0
                while (cursor.moveToNext() && inspected < 8) {
                    inspected++
                    val id = cursor.getLong(0)
                    if (id <= lastAutoCopiedScreenshotId.get()) continue
                    val relPath = cursor.getString(1)
                    val displayName = cursor.getString(2)
                    val mimeType = cursor.getString(3).takeUnless { it.isNullOrBlank() } ?: "image/png"
                    val isPending = cursor.getInt(4)
                    val sizeBytes = cursor.getLong(5)
                    val dateAdded = cursor.getLong(6)
                    val dateModified = cursor.getLong(7)

                    val looksLikeScreenshot = (relPath ?: "").lowercase().contains("screenshot") ||
                        (displayName ?: "").lowercase().contains("screenshot")
                    if (!looksLikeScreenshot) continue

                    if (isPending != 0 || sizeBytes <= 0L) {
                        sawPendingScreenshot = true
                        continue
                    }

                    val fresh = PolicyEngine.isFreshScreenshotMedia(
                        relativePath = relPath,
                        displayName = displayName,
                        isPending = isPending,
                        sizeBytes = sizeBytes,
                        dateAddedSec = dateAdded,
                        dateModifiedSec = dateModified,
                        nowSec = nowSec
                    )
                    if (!fresh) continue

                    if (!lastAutoCopiedScreenshotId.compareAndSet(lastAutoCopiedScreenshotId.get(), id)) {
                        if (id <= lastAutoCopiedScreenshotId.get()) continue
                        lastAutoCopiedScreenshotId.set(id)
                    }
                    val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                    writeScreenshotClipToClipboard(ctx, cfg, id, uri, displayName, mimeType)
                    break
                }
            }
        } catch (t: Throwable) {
            xposed.log(Log.WARN, TAG, "Screenshot auto-copy scan failed", t)
        } finally {
            Binder.restoreCallingIdentity(token)
        }
        return sawPendingScreenshot
    }

    private fun writeScreenshotClipToClipboard(
        ctx: Context,
        cfg: NoctisConfig,
        mediaId: Long,
        mediaUri: Uri,
        displayName: String?,
        mimeType: String
    ) {
        val staged = stageScreenshotViaNoctisProvider(ctx, cfg, mediaId, mediaUri, displayName, mimeType)
        val clipUri = staged?.first ?: mediaUri
        val clipMime = staged?.second ?: mimeType

        val noctisUid = if (staged != null) {
            runCatching { ctx.packageManager.getPackageUid(PolicyEngine.SELF_PACKAGE, 0) }
                .getOrDefault(-1)
        } else {
            -1
        }
        val ownerUid = if (noctisUid >= 10000) noctisUid else Process.SYSTEM_UID
        val sourcePkg = if (noctisUid >= 10000) PolicyEngine.SELF_PACKAGE else "android"

        val clip = ClipData(
            ClipDescription("Screenshot", arrayOf(clipMime)),
            ClipData.Item(clipUri)
        )
        var written = false
        val svc = clipboardServiceInstance
        if (svc != null) {
            written = writeClipViaServiceReflection(svc, clip, ownerUid, sourcePkg)
        }
        if (!written) {
            val cm = ctx.getSystemService(ClipboardManager::class.java)
            if (cm != null) {
                cm.setPrimaryClip(clip)
                written = true
            }
        }
        if (written) {
            statusWriter.recordClipboardAudit(
                pkg = PolicyEngine.SELF_PACKAGE,
                userId = 0,
                action = "auto_copy",
                outcome = if (staged != null) "screenshot_copied" else "screenshot_copied_fallback",
                logRecord = cfg.clipboardAuditEnabled
            )
        }
    }

    private fun stageScreenshotViaNoctisProvider(
        ctx: Context,
        cfg: NoctisConfig,
        mediaId: Long,
        mediaUri: Uri,
        displayName: String?,
        mimeType: String
    ): Pair<Uri, String>? {
        val stagingUri = Uri.parse("content://${ClipboardScreenshotStagingProvider.AUTHORITY}")
        val whitelistPkgs = ArrayList<String>().apply {
            cfg.clipboardWhitelistPkgs
                .filter { it.userId == 0 }
                .mapTo(this) { it.packageName }
        }
        val pfd = runCatching {
            ctx.contentResolver.openFileDescriptor(mediaUri, "r")
        }.getOrNull()
        return try {
            val extras = Bundle(6).apply {
                if (pfd != null) putParcelable(ClipboardScreenshotStagingProvider.EXTRA_FD, pfd)
                putLong(ClipboardScreenshotStagingProvider.EXTRA_MEDIA_ID, mediaId)
                putString(ClipboardScreenshotStagingProvider.EXTRA_DISPLAY_NAME, displayName)
                putString(ClipboardScreenshotStagingProvider.EXTRA_MIME_TYPE, mimeType)
                putString(ClipboardScreenshotStagingProvider.EXTRA_MEDIA_URI, mediaUri.toString())
                putStringArrayList(ClipboardScreenshotStagingProvider.EXTRA_WHITELIST_PKGS, whitelistPkgs)
            }
            val result = ctx.contentResolver.call(
                stagingUri,
                ClipboardScreenshotStagingProvider.METHOD_STAGE,
                null,
                extras
            ) ?: return null
            val uriStr = result.getString(ClipboardScreenshotStagingProvider.RESULT_URI)
                ?.takeIf { it.isNotBlank() } ?: return null
            val resolvedMime = result.getString(ClipboardScreenshotStagingProvider.RESULT_MIME_TYPE)
                ?.takeIf { it.isNotBlank() } ?: mimeType
            Uri.parse(uriStr) to resolvedMime
        } catch (t: Throwable) {
            xposed.log(Log.WARN, TAG, "Staging screenshot via Noctis FileProvider failed; falling back", t)
            null
        } finally {
            runCatching { pfd?.close() }
        }
    }

    private fun onClipWritten(clip: ClipData) {
        val gen = clipGeneration.incrementAndGet()
        val cfg = configProvider()
        val handler = handlerProvider() ?: return
        cancelCopyClear(handler)
        if (!cfg.clipboardGuardEnabled || cfg.clipboardAutoClearAfterCopySeconds <= 0) return
        val delayMs = cfg.clipboardAutoClearAfterCopySeconds.coerceIn(5, 3600) * 1000L
        val runnable = Runnable {
            if (clipGeneration.get() == gen) {
                clearSystemClipboardNow("cleared_copy")
            }
        }
        pendingCopyClearRunnable = runnable
        handler.postDelayed(runnable, delayMs)
    }

    private fun cancelCopyClear(handler: Handler) {
        pendingCopyClearRunnable?.let { handler.removeCallbacks(it) }
        pendingCopyClearRunnable = null
    }

    private fun cancelScreenOffClear(handler: Handler) {
        pendingScreenOffClearRunnable?.let { handler.removeCallbacks(it) }
        pendingScreenOffClearRunnable = null
    }

    private fun clearSystemClipboardNow(outcome: String) {
        val cfg = configProvider()
        if (!cfg.clipboardGuardEnabled) return
        val token = Binder.clearCallingIdentity()
        try {
            var cleared = false
            val svc = clipboardServiceInstance
            if (svc != null) {
                cleared = clearViaServiceReflection(svc)
            }
            if (!cleared) {
                val cm = contextProvider()?.getSystemService(ClipboardManager::class.java)
                if (cm != null) {
                    cm.clearPrimaryClip()
                    cleared = true
                }
            }
            if (cleared) {
                statusWriter.recordClipboardAudit(
                    pkg = PolicyEngine.SELF_PACKAGE,
                    userId = 0,
                    action = "auto_clear",
                    outcome = outcome,
                    logRecord = cfg.clipboardAuditEnabled
                )
            }
        } catch (t: Throwable) {
            xposed.log(Log.WARN, TAG, "Auto-clear clipboard failed", t)
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    private fun clearViaServiceReflection(svc: Any): Boolean =
        writeClipViaServiceReflection(svc, null, Process.SYSTEM_UID, null)

    private fun writeClipViaServiceReflection(
        svc: Any,
        clip: ClipData?,
        ownerUid: Int,
        sourcePkg: String?
    ): Boolean {
        return runCatching {
            val clazz = svc.javaClass
            val lock = bridge.readField(svc, "mLock") ?: svc
            val getClip = clazz.declaredMethods.firstOrNull { m ->
                m.name == "getClipboardLocked" && (m.parameterTypes.size == 1 || m.parameterTypes.size == 2)
            }?.apply { isAccessible = true }

            val setMethods = clazz.declaredMethods.filter { it.name == "setPrimaryClipInternalLocked" }
            // Disambiguate overloads explicitly: Android 14-17 has BOTH
            //   (Clipboard, ClipData, int uid, String sourcePackage)
            //   (ClipData, int uid, int deviceId, String sourcePackage)
            val setWithClipObj4 = setMethods.firstOrNull { m ->
                val p = m.parameterTypes
                p.size == 4 &&
                    p[1] == ClipData::class.java &&
                    p[2] == Int::class.javaPrimitiveType &&
                    p[3] == String::class.java
            }?.apply { isAccessible = true }
            val setWithClipObj3 = setMethods.firstOrNull { m ->
                val p = m.parameterTypes
                p.size == 3 &&
                    p[1] == ClipData::class.java &&
                    p[2] == Int::class.javaPrimitiveType
            }?.apply { isAccessible = true }
            val setDirect4 = setMethods.firstOrNull { m ->
                val p = m.parameterTypes
                p.size == 4 &&
                    p[0] == ClipData::class.java &&
                    p[1] == Int::class.javaPrimitiveType &&
                    p[2] == Int::class.javaPrimitiveType &&
                    p[3] == String::class.java
            }?.apply { isAccessible = true }

            if (getClip != null && (setWithClipObj4 != null || setWithClipObj3 != null)) {
                synchronized(lock) {
                    val clipObj = when (getClip.parameterTypes.size) {
                        2 -> getClip.invoke(svc, 0, 0)
                        else -> getClip.invoke(svc, 0)
                    } ?: return@synchronized
                    if (setWithClipObj4 != null) {
                        setWithClipObj4.invoke(svc, clipObj, clip, ownerUid, sourcePkg)
                    } else {
                        setWithClipObj3!!.invoke(svc, clipObj, clip, ownerUid)
                    }
                }
                return@runCatching true
            }
            if (setDirect4 != null) {
                synchronized(lock) {
                    setDirect4.invoke(svc, clip, ownerUid, 0, sourcePkg)
                }
                return@runCatching true
            }
            false
        }.getOrDefault(false)
    }

    private fun isUidOwnerOfPkg(uid: Int, pkg: String): Boolean {
        if (uid < 10000) return false
        val pkgs = bridge.getPackagesForUid(uid)
        return pkgs.isEmpty() || pkg in pkgs
    }

    private fun isRealDeviceLocked(userId: Int): Boolean {
        val ctx = contextProvider() ?: return false
        val km = ctx.getSystemService(KeyguardManager::class.java) ?: return false
        return runCatching {
            val perUser = KeyguardManager::class.java.methods.firstOrNull {
                it.name == "isDeviceLocked" && it.parameterTypes.size == 1 && it.parameterTypes[0] == Int::class.javaPrimitiveType
            }
            if (perUser != null) {
                (perUser.invoke(km, userId) as? Boolean) ?: km.isDeviceLocked
            } else {
                km.isDeviceLocked
            }
        }.getOrElse { km.isDeviceLocked }
    }

    private fun isDefaultIme(service: Any?, userId: Int, pkg: String): Boolean {
        if (service != null) {
            val res = runCatching {
                val m = service.javaClass.declaredMethods.firstOrNull {
                    it.name == "isDefaultIme" && it.parameterTypes.size == 2 &&
                        it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                        it.parameterTypes[1] == String::class.java
                }?.apply { isAccessible = true }
                m?.invoke(service, userId, pkg) as? Boolean
            }.getOrNull()
            if (res != null) return res
        }
        val ctx = contextProvider() ?: return false
        return runCatching {
            val ime = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            !ime.isNullOrBlank() && ime.substringBefore('/') == pkg
        }.getOrDefault(false)
    }

    private fun defaultEmptyResult(method: Method): Any? = when (method.returnType) {
        Boolean::class.javaPrimitiveType, Boolean::class.javaObjectType -> false
        Int::class.javaPrimitiveType, Int::class.javaObjectType -> 0
        else -> null
    }

    companion object {
        private const val TAG = "NoctisClipboard"
    }
}
