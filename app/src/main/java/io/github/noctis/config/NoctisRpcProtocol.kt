package io.github.noctis.config

import io.github.noctis.model.PolicyEngine

/**
 * Shared system_server IPC protocol constants and pure helpers used by both
 * system_server (SystemServerIpc) and app client (SystemRpcClient).
 */
object NoctisRpcProtocol {

    const val SETTINGS_URI = "content://settings"
    const val METHOD_NOCTIS_RPC = "NOCTIS_RPC"

    // Bundle keys
    const val KEY_OK = "ok"
    const val KEY_ERROR = "error"
    const val KEY_JSON = "json"
    const val KEY_COUNT = "count"
    const val KEY_ACTIVE = "active"
    const val KEY_FRAMEWORK_NAME = "fw_name"
    const val KEY_FRAMEWORK_VERSION = "fw_ver"
    const val KEY_API_VERSION = "api_ver"
    const val KEY_SDK_INT = "sdk_int"
    const val KEY_PID = "pid"
    const val KEY_SYSTEM_READY = "sys_ready"
    const val KEY_PKG = "pkg"
    const val KEY_USER_ID = "uid"
    const val KEY_METHOD = "method"
    const val KEY_TARGETS = "targets"
    const val KEY_USER_IDS = "user_ids"
    const val KEY_PIDS = "pids"
    const val KEY_PROCESS_NAME = "proc_name"
    const val KEY_COMPONENT = "component"
    const val KEY_ENABLED = "enabled"
    const val KEY_OP_NAME = "op_name"
    const val KEY_MODE = "mode"
    const val KEY_NAME = "name"
    const val KEY_TOKEN = "token"
    const val KEY_APK_BYTES = "apk_bytes"
    const val KEY_APK_FD = "apk_fd"
    const val KEY_APK_SIZE = "apk_size"
    const val KEY_RELAUNCH = "relaunch"
    const val KEY_FORCE = "force"
    const val KEY_RANGE = "range"
    const val KEY_NET_FILTER = "net_filter"
    const val KEY_START_MS = "start_ms"
    const val KEY_END_MS = "end_ms"

    // RPC commands
    const val CMD_PING = "ping"
    const val CMD_GET_STATUS = "get_status"
    const val CMD_GET_CONFIG = "get_config"
    const val CMD_SAVE_CONFIG = "save_config"
    const val CMD_LIST_USERS = "list_users"
    const val CMD_CREATE_CLONE_USER = "create_clone_user"
    const val CMD_CLONE_APP = "clone_app"
    const val CMD_REMOVE_CLONED_APP = "remove_cloned_app"
    const val CMD_LIST_APPS = "list_apps"
    const val CMD_QUERY_DISABLED = "query_disabled"
    const val CMD_FREEZE_SINGLE = "freeze_single"
    const val CMD_UNFREEZE_SINGLE = "unfreeze_single"
    const val CMD_FREEZE_ACTIVE = "freeze_active"
    const val CMD_UNFREEZE_ALL = "unfreeze_all"
    const val CMD_UNFREEZE_AND_LAUNCH = "unfreeze_and_launch"
    const val CMD_FORCE_STOP = "force_stop"
    const val CMD_FORCE_STOP_ALL = "force_stop_all"
    const val CMD_ONE_KEY_BOOST = "one_key_boost"
    const val CMD_READ_OVERVIEW = "read_overview"
    const val CMD_PROCESS_SNAPSHOT = "process_snapshot"
    const val CMD_EXACT_MEM = "exact_mem"
    const val CMD_KILL_PROCESS = "kill_process"
    const val CMD_STOP_SERVICE = "stop_service"
    const val CMD_LIST_COMPONENTS = "list_components"
    const val CMD_SET_COMPONENT = "set_component"
    const val CMD_RESTORE_COMPONENTS = "restore_components"
    const val CMD_GET_APP_OPS = "get_app_ops"
    const val CMD_SET_APP_OP = "set_app_op"
    const val CMD_QUERY_OP_MATRIX = "query_op_matrix"
    const val CMD_RECENT_USAGE = "recent_usage"
    const val CMD_APPLY_STANDBY = "apply_standby"
    const val CMD_WHITELIST_BATTERY = "whitelist_battery"
    const val CMD_CLEAR_CACHE = "clear_cache"
    const val CMD_UNLOCK_APPLOCK = "unlock_applock"
    const val CMD_ALLOW_LAUNCH_OTHER = "allow_launch_other"
    const val CMD_SCAN_LEGACY_CONFIG = "scan_legacy_config"
    const val CMD_INSTALL_PROXY_APK = "install_proxy_apk"
    const val CMD_UNINSTALL_PROXY_APK = "uninstall_proxy_apk"
    const val CMD_INSTALL_SELF_UPDATE = "install_self_update"
    const val CMD_IM_RELAY_PULSE_NOW = "im_relay_pulse_now"
    const val CMD_REPORT_MEDIA_HOOK = "report_media_hook"
    const val CMD_MEM_SNAPSHOT = "mem_snapshot"
    const val CMD_MEM_GENTLE_TRIM = "mem_gentle_trim"
    const val CMD_MEM_CLEAN_CHILDREN = "mem_clean_children"
    const val CMD_MEM_DEXOPT = "mem_dexopt"
    const val CMD_MEM_ART_STATUS = "mem_art_status"
    const val CMD_SYS_TUNING_SNAPSHOT = "sys_tuning_snapshot"
    const val CMD_SYS_SET_FREEZER = "sys_set_freezer"
    const val CMD_SYS_TRIM_CACHES = "sys_trim_caches"
    const val CMD_SYS_FSTRIM = "sys_fstrim"
    const val CMD_DRAIN_TELEMETRY = "drain_telemetry"
    const val CMD_TRAFFIC_SNAPSHOT = "traffic_snapshot"
    const val CMD_TRAFFIC_HISTORY = "traffic_history"
    const val CMD_REPORT_SYSTEMUI_TRAFFIC = "report_systemui_traffic"
    const val CMD_GET_TRAFFIC_STATE = "get_traffic_state"

    const val SYSTEMUI_PACKAGE = "com.android.systemui"

    val MEDIA_PROVIDER_PACKAGES: Set<String> = setOf(
        "com.android.providers.media.module",
        "com.google.android.providers.media.module",
        "com.android.providers.media"
    )

    data class ExtractedCall(val cmd: String, val extrasIndex: Int)

    /**
     * Extracts (cmd, extrasIndex) from ContentProvider$Transport.call / ContentProvider.call args
     * regardless of Android 12-17 parameter-list shifts (zero allocation on hot path).
     */
    fun extractRpcCall(args: List<Any?>): ExtractedCall? {
        for (i in args.indices) {
            if (args[i] == METHOD_NOCTIS_RPC) {
                val cmd = args.getOrNull(i + 1) as? String ?: return null
                return ExtractedCall(cmd = cmd, extrasIndex = i + 2)
            }
        }
        return null
    }

    /**
     * Strict caller gate: ONLY allows io.github.noctis (or system/root internal calls).
     */
    fun isAuthorizedCaller(callingUid: Int, packagesForUid: Array<String>): Boolean {
        if (callingUid == 0 || callingUid == 1000) return true
        if (callingUid < 10000) return false
        return PolicyEngine.SELF_PACKAGE in packagesForUid
    }

    fun isAuthorizedMediaProvider(packagesForUid: Array<String>): Boolean =
        packagesForUid.any { it in MEDIA_PROVIDER_PACKAGES }

    fun isAuthorizedSystemUi(packagesForUid: Array<String>): Boolean =
        SYSTEMUI_PACKAGE in packagesForUid
}
