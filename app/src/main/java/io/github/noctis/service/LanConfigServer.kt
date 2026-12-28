package io.github.noctis.service

import android.content.Context
import android.util.Log
import io.github.noctis.BuildConfig
import io.github.noctis.config.BehaviorTelemetryRepository
import io.github.noctis.config.ConfigCodec
import io.github.noctis.config.ConfigRepository
import io.github.noctis.config.LanConfigPatcher
import io.github.noctis.model.BehaviorInsightsEngine
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.OptimizationPresets
import io.github.noctis.root.ManagedAppInfo
import io.github.noctis.root.RootAppController
import io.github.noctis.root.RootShell
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class LanAuditEntry(
    val timeText: String,
    val clientIp: String,
    val method: String,
    val path: String,
    val status: Int,
    val detail: String
)

data class LanServerState(
    val running: Boolean = false,
    val port: Int = LanConfigServer.DEFAULT_PORT,
    val urls: List<String> = emptyList(),
    val authEnabled: Boolean = true,
    val authToken: String = "",
    val readOnly: Boolean = false,
    val hasRollbackBackup: Boolean = false,
    val lastError: String = "",
    val auditLogs: List<LanAuditEntry> = emptyList()
)

/**
 * Lightweight, zero-dependency LAN HTTP/1.1 JSON API Server for AI tools (Claude Code, Codex,
 * OpenClaw, curl, browsers) on the user's local Wi-Fi network to read apps/status/config and
 * safely patch or update NoctisConfig with automatic pre-write backup & rollback.
 */
object LanConfigServer {

    private const val TAG = "NoctisLanServer"
    private const val PREFS_NAME = "noctis_lan_server"
    private const val KEY_PORT = "port"
    private const val KEY_AUTH_ENABLED = "auth_enabled"
    private const val KEY_AUTH_TOKEN = "auth_token"
    private const val KEY_READ_ONLY = "read_only"
    private const val KEY_ROLLBACK_JSON = "rollback_config_json"
    private const val MAX_BODY_BYTES = 2 * 1024 * 1024
    const val DEFAULT_PORT = 23765

    private val _state = MutableStateFlow(LanServerState())
    val state: StateFlow<LanServerState> = _state.asStateFlow()

    private val runningFlag = AtomicBoolean(false)
    @Volatile
    private var serverSocket: ServerSocket? = null
    @Volatile
    private var acceptThread: Thread? = null
    @Volatile
    private var clientPool: ExecutorService? = null
    @Volatile
    private var appContext: Context? = null
    @Volatile
    private var onRemoteConfigApplied: ((NoctisConfig, String) -> Unit)? = null

    fun init(context: Context, onConfigApplied: ((NoctisConfig, String) -> Unit)? = null) {
        val ctx = context.applicationContext
        appContext = ctx
        if (onConfigApplied != null) onRemoteConfigApplied = onConfigApplied
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedPort = prefs.getInt(KEY_PORT, DEFAULT_PORT).coerceIn(1024, 65535)
        val savedAuthEnabled = prefs.getBoolean(KEY_AUTH_ENABLED, true)
        var token = prefs.getString(KEY_AUTH_TOKEN, "").orEmpty()
        if (token.isBlank()) {
            token = generateToken()
            prefs.edit().putString(KEY_AUTH_TOKEN, token).apply()
        }
        val savedReadOnly = prefs.getBoolean(KEY_READ_ONLY, false)
        val hasBackup = !prefs.getString(KEY_ROLLBACK_JSON, null).isNullOrBlank()
        _state.update {
            it.copy(
                port = savedPort,
                authEnabled = savedAuthEnabled,
                authToken = token,
                readOnly = savedReadOnly,
                hasRollbackBackup = hasBackup,
                urls = if (it.running) discoverLanUrls(savedPort) else emptyList()
            )
        }
    }

    fun setPort(context: Context, port: Int) {
        val safe = port.coerceIn(1024, 65535)
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putInt(KEY_PORT, safe).apply()
        _state.update { it.copy(port = safe) }
    }

    fun setAuthEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_AUTH_ENABLED, enabled).apply()
        _state.update { it.copy(authEnabled = enabled) }
    }

    fun setReadOnly(context: Context, readOnly: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_READ_ONLY, readOnly).apply()
        _state.update { it.copy(readOnly = readOnly) }
    }

    fun regenerateToken(context: Context): String {
        val token = generateToken()
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_AUTH_TOKEN, token).apply()
        _state.update { it.copy(authToken = token) }
        return token
    }

    fun refreshLanUrls() {
        val st = _state.value
        if (st.running) {
            _state.update { it.copy(urls = discoverLanUrls(st.port)) }
        }
    }

    fun start(context: Context): Result<List<String>> {
        init(context)
        if (runningFlag.get()) {
            val urls = discoverLanUrls(_state.value.port)
            _state.update { it.copy(urls = urls, lastError = "") }
            return Result.success(urls)
        }
        val port = _state.value.port
        return runCatching {
            val ss = ServerSocket(port)
            ss.reuseAddress = true
            serverSocket = ss
            val pool = Executors.newCachedThreadPool()
            clientPool = pool
            runningFlag.set(true)
            val urls = discoverLanUrls(port)
            _state.update { it.copy(running = true, urls = urls, lastError = "") }

            val t = Thread({
                while (runningFlag.get()) {
                    val sock = try {
                        ss.accept()
                    } catch (_: Throwable) {
                        break
                    }
                    pool.execute { handleClient(sock) }
                }
            }, "NoctisLanAccept")
            t.isDaemon = true
            t.start()
            acceptThread = t
            urls
        }.onFailure { e ->
            stop()
            _state.update { it.copy(running = false, lastError = "启动失败：${e.message}") }
        }
    }

    fun stop() {
        runningFlag.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { clientPool?.shutdownNow() }
        clientPool = null
        acceptThread = null
        _state.update { it.copy(running = false, urls = emptyList()) }
    }

    fun rollbackLastRemoteConfig(context: Context): Result<NoctisConfig> {
        val ctx = context.applicationContext
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_ROLLBACK_JSON, null)
            ?: return Result.failure(IllegalStateException("没有可撤销的远程修改备份"))
        return runCatching {
            val restored = ConfigCodec.decodeConfig(raw).copy(updatedAtMs = System.currentTimeMillis())
            persistConfigEverywhere(ctx, restored)
            prefs.edit().remove(KEY_ROLLBACK_JSON).apply()
            _state.update { it.copy(hasRollbackBackup = false) }
            onRemoteConfigApplied?.invoke(restored, "已撤销上次远程修改并恢复备份")
            restored
        }
    }

    fun buildAiConnectPrompt(): String {
        val st = _state.value
        val baseUrl = st.urls.firstOrNull() ?: "http://<手机局域网IP>:${st.port}"
        val authHeader = if (st.authEnabled && st.authToken.isNotBlank()) {
            "-H \"Authorization: Bearer ${st.authToken}\" "
        } else ""
        return buildString {
            appendLine("请直接通过局域网 HTTP API 读取并优化我的手机 Noctis 配置：")
            appendLine("- 服务地址：$baseUrl")
            if (st.authEnabled && st.authToken.isNotBlank()) {
                appendLine("- 认证 Header：`Authorization: Bearer ${st.authToken}`（也可拼在 URL 参数 `?token=${st.authToken}`）")
            } else {
                appendLine("- 认证：当前已关闭 Token 校验（仅限受信任家庭局域网）")
            }
            appendLine("- 写入权限：${if (st.readOnly) "当前为只读模式（仅分析建议，不可写入）" else "允许直接 PATCH/PUT 更新配置（更新前会自动备份）"}")
            appendLine()
            appendLine("常用接口：")
            appendLine("1. 查看接口说明与设备概览：`curl -s ${authHeader}\"$baseUrl/api/info\"`")
            appendLine("2. 读取手机已装第三方应用列表（含应用名、包名、冻结与运行状态）：`curl -s ${authHeader}\"$baseUrl/api/apps?thirdParty=1\"`")
            appendLine("3. 读取本地使用习惯画像与优化建议（滚动留存、仅行为元数据）：`curl -s ${authHeader}\"$baseUrl/api/insights\"`")
            appendLine("4. 读取当前完整配置：`curl -s ${authHeader}\"$baseUrl/api/config\"`")
            appendLine("5. 局部增量更新配置（推荐，不会清空未提及的字段）：")
            appendLine("   `curl -s -X PATCH ${authHeader}-H \"Content-Type: application/json\" -d '{\"add\":{\"smartFreezePkgs\":[\"com.example.app\"]},\"remove\":{\"smartFreezePkgs\":[]}}' \"$baseUrl/api/config\"`")
            appendLine("   （也支持直接发送 Noctis 可读模板 JSON 或 `PUT /api/config` 整体替换）")
            appendLine("6. 如有误改可回滚：`curl -s -X POST ${authHeader}\"$baseUrl/api/rollback\"`")
            appendLine()
            appendLine("请先拉取 `/api/apps?thirdParty=1`、`/api/insights` 和 `/api/config`，结合我的真实使用习惯给出分析，并在我确认后通过 `PATCH /api/config` 应用优化。")
        }
    }

    private fun handleClient(socket: Socket) {
        val clientIp = socket.inetAddress?.hostAddress ?: "unknown"
        socket.use { s ->
            runCatching {
                s.soTimeout = 10_000
                val input = BufferedInputStream(s.getInputStream())
                val output = s.getOutputStream()
                val req = parseHttpRequest(input) ?: return

                if (req.method == "OPTIONS") {
                    writeResponse(output, 204, "No Content", "text/plain; charset=utf-8", ByteArray(0))
                    return
                }

                // Public landing & API docs at GET /
                if (req.method == "GET" && (req.path == "/" || req.path == "/index.html")) {
                    val html = buildLandingHtml(_state.value)
                    writeResponse(output, 200, "OK", "text/html; charset=utf-8", html.toByteArray(Charsets.UTF_8))
                    return
                }

                // Auth check for /api/*
                val st = _state.value
                if (st.authEnabled && st.authToken.isNotBlank()) {
                    val bearer = req.headers["authorization"]
                        ?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
                        ?.substring(7)?.trim()
                    val headerToken = req.headers["x-noctis-token"]?.trim()
                    val queryToken = req.query["token"]?.trim()
                    val supplied = bearer ?: headerToken ?: queryToken
                    if (supplied != st.authToken) {
                        recordAudit(clientIp, req.method, req.path, 401, "Token 校验失败")
                        writeJson(output, 401, "Unauthorized", JSONObject().put("ok", false).put("error", "Invalid or missing token"))
                        return
                    }
                }

                val ctx = appContext ?: run {
                    writeJson(output, 500, "Internal Server Error", JSONObject().put("ok", false).put("error", "Context unavailable"))
                    return
                }

                when {
                    req.method == "GET" && req.path == "/api/info" -> {
                        val json = buildInfoJson(ctx, st)
                        recordAudit(clientIp, req.method, req.path, 200, "读取服务说明")
                        writeJson(output, 200, "OK", json)
                    }
                    req.method == "GET" && req.path == "/api/apps" -> {
                        val thirdPartyOnly = req.query["thirdParty"] in setOf("1", "true", "yes")
                        val runningOnly = req.query["running"] in setOf("1", "true", "yes")
                        val q = req.query["q"].orEmpty().trim().lowercase()
                        val apps = loadAppsList(ctx)
                            .filter { !thirdPartyOnly || !it.isSystem }
                            .filter { !runningOnly || it.isRunning }
                            .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.userPkg.packageName.lowercase().contains(q) }
                        val arr = JSONArray()
                        apps.forEach { a ->
                            arr.put(
                                JSONObject().apply {
                                    put("key", a.userPkg.toKey())
                                    put("userId", a.userPkg.userId)
                                    put("packageName", a.userPkg.packageName)
                                    put("label", a.label)
                                    put("isSystem", a.isSystem)
                                    put("isFrozen", a.isFrozen)
                                    put("isDisabled", a.isDisabled)
                                    put("isSuspended", a.isSuspended)
                                    put("isRunning", a.isRunning)
                                }
                            )
                        }
                        val out = JSONObject()
                            .put("ok", true)
                            .put("count", apps.size)
                            .put("apps", arr)
                        recordAudit(clientIp, req.method, req.path, 200, "返回 ${apps.size} 个应用")
                        writeJson(output, 200, "OK", out)
                    }
                    req.method == "GET" && req.path == "/api/config" -> {
                        val cfg = loadCurrentConfig(ctx)
                        val format = req.query["format"].orEmpty()
                        val out = JSONObject().apply {
                            put("ok", true)
                            put("readOnly", st.readOnly)
                            put("summary", LanConfigPatcher.buildConfigSummaryJson(cfg))
                            if (format == "template") {
                                put("template", JSONObject(OptimizationPresets.exportCurrentAsReadableTemplate(cfg)))
                            } else {
                                put("config", JSONObject(ConfigCodec.encodeConfig(cfg)))
                            }
                        }
                        recordAudit(clientIp, req.method, req.path, 200, "读取配置")
                        writeJson(output, 200, "OK", out)
                    }
                    req.method == "GET" && req.path == "/api/status" -> {
                        val status = SystemRpcClient.getRuntimeStatus(ctx)
                            ?: if (RootShell.isRootAvailable()) RootAppController.readSystemRuntimeStatus() else null
                        val mem = SystemRpcClient.fetchMemoryOptSnapshot(ctx)
                        val out = JSONObject().apply {
                            put("ok", true)
                            put("lspActive", SystemRpcClient.isAvailable)
                            if (status != null) put("runtime", JSONObject(ConfigCodec.encodeStatus(status)))
                            if (mem != null) {
                                put("memory", JSONObject().apply {
                                    put("memTotalMb", mem.memTotalMb)
                                    put("memUsedMb", mem.memUsedMb)
                                    put("memAvailMb", mem.memAvailMb)
                                    put("memUsedPct", mem.memUsedPct)
                                    put("swapTotalMb", mem.swapTotalMb)
                                    put("swapUsedMb", mem.swapUsedMb)
                                    put("parasiticChildCount", mem.parasiticChildren.size)
                                    put("parasiticTotalMb", mem.parasiticTotalMb)
                                })
                            }
                        }
                        recordAudit(clientIp, req.method, req.path, 200, "读取运行状态")
                        writeJson(output, 200, "OK", out)
                    }
                    req.method == "GET" && req.path == "/api/insights" -> {
                        val cfg = loadCurrentConfig(ctx)
                        val repo = BehaviorTelemetryRepository(ctx)
                        val delta = if (cfg.telemetryEnabled) SystemRpcClient.drainTelemetryDelta(ctx) else null
                        val store = if (delta != null) {
                            repo.mergeDeltaAndPrune(delta, cfg.telemetryRetentionDays)
                        } else {
                            repo.pruneOnly(cfg.telemetryRetentionDays)
                        }
                        val apps = loadAppsList(ctx)
                        val usage = SystemRpcClient.loadRecentUsageStats(ctx) ?: emptyList()
                        val report = BehaviorInsightsEngine.buildReport(
                            store = store,
                            config = cfg,
                            apps = apps,
                            recentUsage = usage,
                            retentionDays = cfg.telemetryRetentionDays
                        )
                        val maxApps = req.query["limit"]?.toIntOrNull()?.coerceIn(10, 400) ?: 120
                        val out = BehaviorInsightsEngine.encodeReportJson(
                            report = report,
                            recordingEnabled = cfg.telemetryEnabled,
                            storageBytes = repo.storageBytes(),
                            maxApps = maxApps
                        )
                        recordAudit(clientIp, req.method, req.path, 200, "读取 ${report.trackedAppCount} 个应用行为画像")
                        writeJson(output, 200, "OK", out)
                    }
                    (req.method == "PATCH" && req.path == "/api/config") ||
                        (req.method == "POST" && (req.path == "/api/config/patch" || req.path == "/api/config")) -> {
                        if (st.readOnly) {
                            recordAudit(clientIp, req.method, req.path, 403, "只读模式拒绝写入")
                            writeJson(output, 403, "Forbidden", JSONObject().put("ok", false).put("error", "Server is in read-only mode"))
                            return
                        }
                        val current = loadCurrentConfig(ctx)
                        val applied = LanConfigPatcher.applySmartPatch(current, req.body)
                        applied.onSuccess { res ->
                            saveRollbackBackup(ctx, current)
                            persistConfigEverywhere(ctx, res.config)
                            onRemoteConfigApplied?.invoke(res.config, "局域网已更新：${res.summary}")
                            recordAudit(clientIp, req.method, req.path, 200, res.summary)
                            writeJson(
                                output,
                                200,
                                "OK",
                                JSONObject()
                                    .put("ok", true)
                                    .put("mode", res.mode)
                                    .put("summary", res.summary)
                                    .put("changedKeys", JSONArray(res.changedKeys))
                                    .put("configSummary", LanConfigPatcher.buildConfigSummaryJson(res.config))
                            )
                        }.onFailure { e ->
                            recordAudit(clientIp, req.method, req.path, 400, "补丁无效: ${e.message}")
                            writeJson(output, 400, "Bad Request", JSONObject().put("ok", false).put("error", e.message ?: "Invalid patch"))
                        }
                    }
                    req.method == "PUT" && req.path == "/api/config" -> {
                        if (st.readOnly) {
                            recordAudit(clientIp, req.method, req.path, 403, "只读模式拒绝写入")
                            writeJson(output, 403, "Forbidden", JSONObject().put("ok", false).put("error", "Server is in read-only mode"))
                            return
                        }
                        val current = loadCurrentConfig(ctx)
                        val replaced = LanConfigPatcher.replaceFull(req.body)
                        replaced.onSuccess { res ->
                            saveRollbackBackup(ctx, current)
                            persistConfigEverywhere(ctx, res.config)
                            onRemoteConfigApplied?.invoke(res.config, "局域网已替换配置")
                            recordAudit(clientIp, req.method, req.path, 200, res.summary)
                            writeJson(
                                output,
                                200,
                                "OK",
                                JSONObject()
                                    .put("ok", true)
                                    .put("mode", res.mode)
                                    .put("summary", res.summary)
                                    .put("configSummary", LanConfigPatcher.buildConfigSummaryJson(res.config))
                            )
                        }.onFailure { e ->
                            recordAudit(clientIp, req.method, req.path, 400, "JSON 无效: ${e.message}")
                            writeJson(output, 400, "Bad Request", JSONObject().put("ok", false).put("error", e.message ?: "Invalid JSON"))
                        }
                    }
                    req.method == "POST" && req.path == "/api/rollback" -> {
                        if (st.readOnly) {
                            recordAudit(clientIp, req.method, req.path, 403, "只读模式拒绝回滚")
                            writeJson(output, 403, "Forbidden", JSONObject().put("ok", false).put("error", "Server is in read-only mode"))
                            return
                        }
                        rollbackLastRemoteConfig(ctx).onSuccess { restored ->
                            recordAudit(clientIp, req.method, req.path, 200, "已回滚到上次备份")
                            writeJson(
                                output,
                                200,
                                "OK",
                                JSONObject()
                                    .put("ok", true)
                                    .put("summary", "已恢复至上次远程修改前的配置")
                                    .put("configSummary", LanConfigPatcher.buildConfigSummaryJson(restored))
                            )
                        }.onFailure { e ->
                            recordAudit(clientIp, req.method, req.path, 400, e.message ?: "无备份")
                            writeJson(output, 400, "Bad Request", JSONObject().put("ok", false).put("error", e.message ?: "No backup"))
                        }
                    }
                    else -> {
                        recordAudit(clientIp, req.method, req.path, 404, "未找到接口")
                        writeJson(output, 404, "Not Found", JSONObject().put("ok", false).put("error", "Unknown endpoint: ${req.method} ${req.path}"))
                    }
                }
            }.onFailure { e ->
                Log.w(TAG, "Client request error from $clientIp: ${e.message}")
            }
        }
    }

    private fun loadCurrentConfig(ctx: Context): NoctisConfig {
        return SystemRpcClient.getConfig(ctx) ?: ConfigRepository(ctx).load()
    }

    private fun loadAppsList(ctx: Context): List<ManagedAppInfo> {
        return SystemRpcClient.loadManagedApps(ctx)
            ?: RootAppController.loadManagedApps(ctx, RootShell.isRootAvailable())
    }

    private fun saveRollbackBackup(ctx: Context, prev: NoctisConfig) {
        val raw = ConfigCodec.encodeConfig(prev)
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_ROLLBACK_JSON, raw).apply()
        _state.update { it.copy(hasRollbackBackup = true) }
    }

    private fun persistConfigEverywhere(ctx: Context, cfg: NoctisConfig) {
        val repo = ConfigRepository(ctx)
        repo.save(cfg, mirrorToSystemViaRoot = RootShell.isRootAvailable())
    }

    private fun buildInfoJson(ctx: Context, st: LanServerState): JSONObject = JSONObject().apply {
        put("ok", true)
        put("app", "Noctis")
        put("versionName", BuildConfig.VERSION_NAME)
        put("versionCode", BuildConfig.VERSION_CODE)
        put("readOnly", st.readOnly)
        put("hasRollbackBackup", st.hasRollbackBackup)
        put("lspActive", SystemRpcClient.isAvailable)
        put("urls", JSONArray(st.urls))
        put("endpoints", JSONObject().apply {
            put("GET /api/info", "Service manifest and schema")
            put("GET /api/apps", "Installed apps (?thirdParty=1&running=1&q=keyword)")
            put("GET /api/insights", "Local rolling behavior insights & AI hints (?limit=120)")
            put("GET /api/config", "Current NoctisConfig (?format=template for readable template)")
            put("PATCH /api/config", "Partial NoctisConfig merge, incremental add/remove arrays, or Noctis template JSON")
            put("PUT /api/config", "Full NoctisConfig JSON replace")
            put("GET /api/status", "Runtime hooks & live RAM/ZRAM status")
            put("POST /api/rollback", "Restore automatic pre-write config backup")
        })
        put("patchExample", JSONObject().apply {
            put("memAutoTrimOnScreenOff", true)
            put("add", JSONObject().put("smartFreezePkgs", JSONArray(listOf("com.example.heavyapp"))))
            put("remove", JSONObject().put("smartFreezePkgs", JSONArray(listOf("com.example.keep"))))
        })
        put("configSummary", LanConfigPatcher.buildConfigSummaryJson(loadCurrentConfig(ctx)))
    }

    private fun buildLandingHtml(st: LanServerState): String {
        val base = st.urls.firstOrNull() ?: "http://127.0.0.1:${st.port}"
        return """
            <!doctype html>
            <html lang="zh-CN">
            <head>
              <meta charset="utf-8"/>
              <meta name="viewport" content="width=device-width,initial-scale=1"/>
              <title>Noctis 局域网配置服务</title>
              <style>
                body{font-family:system-ui,-apple-system,sans-serif;background:#0b1220;color:#e5edf7;max-width:760px;margin:28px auto;padding:0 18px;line-height:1.6}
                .card{background:#121c30;border:1px solid #22324d;border-radius:14px;padding:16px 18px;margin-bottom:14px}
                code,pre{background:#09101d;border-radius:8px;padding:2px 6px;color:#7dd3fc;font-size:13px}
                pre{padding:12px;overflow:auto}
                h1{font-size:20px;margin:0 0 6px}
                .tag{display:inline-block;padding:2px 8px;border-radius:99px;font-size:12px;background:#1e3a5f;color:#7dd3fc;margin-right:6px}
              </style>
            </head>
            <body>
              <div class="card">
                <h1>Noctis v${BuildConfig.VERSION_NAME} · 局域网配置服务</h1>
                <div>
                  <span class="tag">${if (st.readOnly) "只读模式" else "可读写模式"}</span>
                  <span class="tag">${if (st.authEnabled) "已启用 Token 认证" else "免密模式"}</span>
                  <span class="tag">端口 ${st.port}</span>
                </div>
              </div>
              <div class="card">
                <strong>API 端点</strong>
                <ul>
                  <li><code>GET /api/info</code> — 服务说明与补丁格式示例</li>
                  <li><code>GET /api/apps?thirdParty=1</code> — 获取手机已装应用（含名称、包名、冻结/运行状态）</li>
                  <li><code>GET /api/insights</code> — 读取本地滚动行为画像、冷热/摩擦统计与 AI 建议</li>
                  <li><code>GET /api/config</code> — 读取当前完整配置（支持 <code>?format=template</code>）</li>
                  <li><code>PATCH /api/config</code> — 局部字段更新 / <code>add</code> &amp; <code>remove</code> 增删 / 模板导入</li>
                  <li><code>PUT /api/config</code> — 整体替换配置</li>
                  <li><code>POST /api/rollback</code> — 撤销上次远程修改</li>
                  <li><code>GET /api/status</code> — 内核 Hook 与实时内存状态</li>
                </ul>
                <pre>curl -s -H "Authorization: Bearer &lt;TOKEN&gt;" "$base/api/apps?thirdParty=1"</pre>
              </div>
            </body>
            </html>
        """.trimIndent()
    }

    private data class HttpRequest(
        val method: String,
        val path: String,
        val query: Map<String, String>,
        val headers: Map<String, String>,
        val body: String
    )

    private fun parseHttpRequest(input: BufferedInputStream): HttpRequest? {
        val headerBytes = ByteArrayOutputStream()
        var matched = 0
        while (headerBytes.size() < 32 * 1024) {
            val b = input.read()
            if (b == -1) return null
            headerBytes.write(b)
            matched = when {
                (matched == 0 || matched == 2) && b == '\r'.code -> matched + 1
                (matched == 1 || matched == 3) && b == '\n'.code -> matched + 1
                b == '\r'.code -> 1
                else -> 0
            }
            if (matched == 4) break
        }
        val headerText = headerBytes.toString(Charsets.UTF_8.name())
        val lines = headerText.split("\r\n").filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null
        val reqParts = lines[0].split(' ')
        if (reqParts.size < 2) return null
        val method = reqParts[0].uppercase(Locale.US)
        val rawTarget = reqParts[1]
        val qIdx = rawTarget.indexOf('?')
        val path = if (qIdx >= 0) rawTarget.substring(0, qIdx) else rawTarget
        val query = linkedMapOf<String, String>()
        if (qIdx >= 0 && qIdx + 1 < rawTarget.length) {
            rawTarget.substring(qIdx + 1).split('&').forEach { pair ->
                val eq = pair.indexOf('=')
                if (eq > 0) {
                    val k = runCatching { URLDecoder.decode(pair.substring(0, eq), "UTF-8") }.getOrDefault(pair.substring(0, eq))
                    val v = runCatching { URLDecoder.decode(pair.substring(eq + 1), "UTF-8") }.getOrDefault(pair.substring(eq + 1))
                    query[k] = v
                }
            }
        }
        val headers = linkedMapOf<String, String>()
        for (i in 1 until lines.size) {
            val idx = lines[i].indexOf(':')
            if (idx > 0) {
                headers[lines[i].substring(0, idx).trim().lowercase(Locale.US)] = lines[i].substring(idx + 1).trim()
            }
        }
        val contentLength = headers["content-length"]?.toIntOrNull()?.coerceIn(0, MAX_BODY_BYTES) ?: 0
        val body = if (contentLength > 0) {
            val buf = ByteArray(contentLength)
            var offset = 0
            while (offset < contentLength) {
                val read = input.read(buf, offset, contentLength - offset)
                if (read <= 0) break
                offset += read
            }
            String(buf, 0, offset, Charsets.UTF_8)
        } else ""
        return HttpRequest(method, path, query, headers, body)
    }

    private fun writeJson(out: OutputStream, status: Int, reason: String, json: JSONObject) {
        writeResponse(out, status, reason, "application/json; charset=utf-8", json.toString(2).toByteArray(Charsets.UTF_8))
    }

    private fun writeResponse(out: OutputStream, status: Int, reason: String, contentType: String, body: ByteArray) {
        val header = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Headers: Authorization, Content-Type, X-Noctis-Token\r\n")
            append("Access-Control-Allow-Methods: GET, POST, PUT, PATCH, OPTIONS\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.UTF_8))
        if (body.isNotEmpty()) out.write(body)
        out.flush()
    }

    private fun recordAudit(clientIp: String, method: String, path: String, status: Int, detail: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val entry = LanAuditEntry(time, clientIp, method, path, status, detail)
        _state.update { st ->
            st.copy(auditLogs = (listOf(entry) + st.auditLogs).take(30))
        }
    }

    private fun discoverLanUrls(port: Int): List<String> {
        val preferred = mutableListOf<String>()
        val others = mutableListOf<String>()
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val name = iface.name.lowercase(Locale.US)
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        val url = "http://$ip:$port"
                        if (name.startsWith("wlan") || name.startsWith("eth") || ip.startsWith("192.168.") || ip.startsWith("10.")) {
                            preferred += url
                        } else {
                            others += url
                        }
                    }
                }
            }
        }
        val combined = (preferred + others).distinct()
        return combined.ifEmpty { listOf("http://127.0.0.1:$port") }
    }

    private fun generateToken(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val rnd = SecureRandom()
        return CharArray(8) { alphabet[rnd.nextInt(alphabet.length)] }.concatToString()
    }
}
