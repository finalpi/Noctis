package io.github.noctis.ui

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisDivider

data class RouteGuide(
    val key: String,
    val title: String,
    val brief: String,
    val bullets: List<String>,
    val isWarning: Boolean = false
)

object RouteHelpRegistry {
    private const val PREFS_NAME = "noctis_ui_guides"

    fun isDismissed(context: Context, key: String): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean("dismissed_$key", false)

    fun dismiss(context: Context, key: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean("dismissed_$key", true)
            .apply()
    }

    fun guideFor(route: FeatureRoute): RouteGuide? = when (route) {
        FeatureRoute.PROCESS_MANAGE -> RouteGuide(
            key = "process",
            title = "进程管理说明",
            brief = "实时查看运行中应用、原生后台守护进程（如 mihomo/sshd）与后台缓存进程，支持按内存/CPU 排序及精细控制。",
            bullets = listOf(
                "全部 / 第三方 / 原生 / 系统 / 双开：默认展示全部进程并按内存降序排列，可一键切换仅看第三方应用或原生守护进程。",
                "原生后台进程：自动识别非 Zygote 后台核心（如 mihomo、lspd、sshd 等），展示完整命令行、UID 与实时内存/CPU，终止前需二次确认防误触。",
                "点击单个应用可进入详情，针对单个子进程或后台服务做精细控制。"
            )
        )
        FeatureRoute.TRAFFIC_MONITOR -> RouteGuide(
            key = "traffic_monitor",
            title = "流量悬浮窗与统计说明",
            brief = "内置 1:1 真实状态栏模拟器、物理网卡 1× 精准测速、显隐阈值，以及兼容透明代理的多日历史流量统计。",
            bullets = listOf(
                "真实状态栏模拟：自动读取本机真实状态栏高度与挖孔区域，可在页面中央安全拖动或一键贴齐挖孔左右，不触发侧边返回手势。",
                "物理网卡 1× 测速：优先直读物理网卡并过滤 utun/tun/lo 等虚拟隧道，开启透明代理（如 mihomo）时网速不翻倍。",
                "状态栏自动取色：通过系统框架实时感知浅色/深色状态栏自动切换深黑或纯白文字；勾选「系统界面」作用域后还可启用原生挤让排版。",
                "显示阈值：支持始终显示或仅在网速达到指定 KB/s（如 >1K / >10K / 自定义）时出现，息屏自动停止采样。",
                "历史流量统计：整机总量与趋势直读系统内核 NetworkStats；开启透明代理时零轮询通过亮灭屏事件记录内核 UID 账本，自动还原多日单应用真实流量。"
            )
        )
        FeatureRoute.SMART_FREEZE, FeatureRoute.SMART_STANDBY -> RouteGuide(
            key = "freeze_standby",
            title = "冻结与休眠说明",
            brief = "点击顶部标题可直接切换「冻结」与「休眠」；抽屉、多选代理、分组依赖与策略收纳在右上角菜单中。",
            bullets = listOf(
                "智能冻结：默认挂起（暗色图标），熄屏自动冻结并强停，点桌面图标直接秒醒；筛选与系统应用在搜索栏右侧漏斗里。",
                "独立代理：使用 Noctis App Logo 角标（左上/右上/左下/右下/无角标可选），支持多选一键批量创建。",
                "分组依赖：支持自动识别 YouTube Morphe / ReVanced 与 MicroG RE，打开主应用前先自动解冻框架。",
                "乖巧休眠：切后台优雅停服置闲不改图标，可在右上角菜单配置 KEEP 保留规则与策略。"
            )
        )
        FeatureRoute.BG_CONTROL_HUB, FeatureRoute.BG_RESTRICT, FeatureRoute.START_BLOCK, FeatureRoute.TASK_CLEAN, FeatureRoute.RESIDENT -> RouteGuide(
            key = "bg_control",
            title = "后台综合治理说明",
            brief = "息屏强停、拦截后台自启、划卡即清与常驻白名单已整合在同一页面。",
            bullets = listOf(
                "息屏强停：锁屏后自动强停勾选的后台应用，支持跳过前台、播音、通知与最近任务。",
                "拦自启：拦截跨应用广播、Service 与 ContentProvider 链式唤醒，支持自定义 ALLOW / BLOCK 规则。",
                "划卡清：在最近任务划掉卡片后立即强停对应进程，同时可控制卡片在最近任务中强制隐藏或显示。",
                "常驻白名单：加入后全局免受冻结、强停、自启拦截与一键加速影响（建议放代理、输入法、密码库）。"
            )
        )
        FeatureRoute.VIRTUAL_GALLERY -> RouteGuide(
            key = "virtual_gallery",
            title = "全局虚拟相册说明",
            brief = "隔离第三方应用的相册读取，仅展示默认目录（如截图）与临时放行的照片。",
            bullets = listOf(
                "需在 LSPosed 中额外勾选「媒体存储 (MediaProvider)」并重启一次即可生效。",
                "「临时放行照片」会自动映射到独立相册 Pictures/NoctisShare（自动选择硬链接或临时镜像映射），撤销或到期自动清理映射，绝不动原图。",
                "「同步截图到 NoctisShare」可一键把最近截图同步进合集相册，方便在系统照片选择器或微信里直接选。",
                "推荐搭配：在 Android 14–17 系统权限中将微信/TG 设为「仅允许访问选定的照片」，系统原生隔离更彻底，Noctis 会自动动态放行截图与 NoctisShare。"
            )
        )
        FeatureRoute.CLIPBOARD_PRIVACY -> RouteGuide(
            key = "clipboard_privacy",
            title = "剪贴板隐私与白名单说明",
            brief = "在系统层 Hook ClipboardService：既放行可信应用后台/锁屏读写，又防止第三方应用偷读剪贴板。",
            bullets = listOf(
                "白名单放行：把跨设备剪贴板同步工具、验证码助手或剪贴板管理工具加入白名单并开启「锁屏读写与监听」后，即使处于后台或锁屏界面也能正常写入验证码、接收变更回调并读取文字与图片 URI。",
                "新截图自动写入剪贴板：在 system_server 内零耗电监听新截图落盘，自动将截图写入系统剪贴板并为白名单应用预授 URI 读取权限，任意支持剪贴板图片的应用均可直接粘贴或后台同步。",
                "隐私拦截：可在「白名单放行」「拦截禁止名单」与「严格仅白名单」之间自由切换；严格模式会自动豁免系统核心组件与当前默认输入法。",
                "自动清空与脱敏审计：支持复制后延时清空与息屏延时清空（绝不误清锁屏新复制的验证码）；访问审计仅记录包名、动作与策略结果，绝不保存剪贴板明文。"
            )
        )
        FeatureRoute.DUAL_APPS -> RouteGuide(
            key = "dual_apps",
            title = "经典双开与风控提示",
            brief = "使用 Android 原生分身空间；微信/QQ 等强风控应用在非厂商白名单空间登录可能拉高风控权重。",
            bullets = listOf(
                "Noctis 调用 Android 原生多用户/分身空间（CLONE Profile），非虚拟容器改包。",
                "微信、QQ 等强风控应用内置厂商分身白名单，底层直接校验内核 UID、/data/user 路径与 ROM 属性。",
                "在非厂商自带分身空间（如自建 User 10/11）中登录微信，会拉高环境风控权重，后续叠加协议或插件时更容易进小黑屋/封号；无法通过伪装设备属性安全绕过。",
                "建议：如手机自带系统分身（通常为 User 999），优先用系统自带分身；自建空间仅用于普通应用、浏览器、Telegram 或测试账号。"
            ),
            isWarning = true
        )
        FeatureRoute.IM_RELAY -> RouteGuide(
            key = "im_relay",
            title = "推送代收（实验性）说明",
            brief = "实验性功能，可能存在漏推或丢消息；需先冻结或强停目标 IM，断开原长连接后才走推送通道。",
            bullets = listOf(
                "免唤醒代发通知（推荐）：在 system_server 截获 FCM / 厂商推送广播并由 Noctis 代发通知，不启动原 IM 进程，点击通知秒醒跳转。",
                "强推唤醒模式：收到推送或语音/视频来电时自动解冻并唤醒原应用。",
                "注意：此功能高度依赖目标 App 是否实际走 FCM/厂商推送（例如国内版企业微信往往不走 FCM），存在漏推或丢消息风险，重要工作账号请谨慎开启。"
            ),
            isWarning = true
        )
        FeatureRoute.OPTIMIZE_PRESETS -> RouteGuide(
            key = "optimize_presets",
            title = "优化模板与 AI 配置说明",
            brief = "内置模板支持增减任意应用，也可新建个人模板或导出给 AI 定制再一键导入。",
            bullets = listOf(
                "内置模板按本机已装应用自动匹配，点击卡片后可自由勾选/增减应用与规则。",
                "「新建模板」可自由组合 13 项原子规则并保存为个人常用方案。",
                "「AI 定制」可一键复制本机第三方应用清单与 JSON 规范发给任意 AI，直接粘贴 AI 回复即可校验并导入。"
            )
        )
        FeatureRoute.MEMORY_OPTIMIZER -> RouteGuide(
            key = "memory_optimizer",
            title = "编译与内存优化说明",
            brief = "顶栏可切换「编译」应用列表与「内存」清理，右上角齿轮内提供锁屏自动瘦身、Freezer 与 ZRAM 调优。",
            bullets = listOf(
                "编译列表：直接勾选应用、选好底部模式点开始即可，勾选实时保存；点右侧 ⋮ 可对单个应用一键编译，下拉可刷新状态。",
                "模式建议：高频主力选「常用加速 (speed-profile)」，刚更新的大应用可选「全量提速 (speed)」，低频/冻结应用选「低频瘦身」或「省空间」。",
                "内存清理：温和瘦身不杀后台、切回不重载；寄生子进程清理仅回收 :appbrand / :tools / :push 等闲置子进程，不动主界面。"
            )
        )
        FeatureRoute.LAN_SYNC -> RouteGuide(
            key = "lan_sync",
            title = "局域网配置与 AI 接口说明",
            brief = "在手机本地开启轻量 HTTP API，方便同一 Wi-Fi 下的 AI 工具直接读取本机应用、行为画像与配置并增量下发。",
            bullets = listOf(
                "点击「一键复制给 AI 的连接指令」发给 Claude Code / Codex / OpenClaw 等助手，AI 即可直接拉取手机应用清单、本地习惯画像（/api/insights）与配置。",
                "支持 PATCH /api/config 局部增量更新（含 add/remove 数组增删，不会误删其他规则），且每次写入前都会自动保存备份。",
                "如 AI 改动不满意，点击「撤销上次远程修改」或调用 POST /api/rollback 即可秒级恢复；不用时关闭开关即停止后台服务。"
            )
        )
        FeatureRoute.BEHAVIOR_INSIGHTS -> RouteGuide(
            key = "behavior_insights",
            title = "本地行为洞察与智能进化",
            brief = "严格本地 0600 私有存储、排除云备份；支持一键采纳/忽略/锁定建议，并记录息屏掉电溯源供你与 AI 调优。",
            bullets = listOf(
                "数据仅保存在 Noctis 私有目录 files/insights/（0600），其他应用不可读，且已排除出云备份与换机传输。",
                "识别出的进化建议支持「一键采纳」「忽略」与「锁定策略」；被锁定的应用端侧与局域网 AI 均不会再建议修改。",
                "息屏未充电待机超过 3 分钟后会自动记录掉电率与期间活跃的 WakeLock / Alarm / 后台唤醒来源，同步暴露在 GET /api/insights。"
            )
        )
        FeatureRoute.APP_PROTECT_HUB, FeatureRoute.PREVENT_UNINSTALL, FeatureRoute.PREVENT_CLEAR_DATA, FeatureRoute.PREVENT_UPDATE -> RouteGuide(
            key = "app_protect",
            title = "防误操作保护说明",
            brief = "通过系统包管理层 Hook 阻止勾选应用被卸载、清除数据或被应用商店覆盖更新。",
            bullets = listOf(
                "防卸载：拦截 ProtectedPackages、DeletePackageHelper 与 PackageInstallerService 卸载请求。",
                "防清数据：拦截 AMS.clearApplicationUserData 清除用户数据请求。",
                "防更新：拦截 InstallPackageHelper.preparePackage 与 PackageInstallerService 覆盖安装请求。"
            )
        )
        FeatureRoute.PRIVACY_SHIELD_HUB, FeatureRoute.PRIVACY_CHEAT, FeatureRoute.TASK_BLUR, FeatureRoute.OPS_REMINDER -> RouteGuide(
            key = "privacy_shield",
            title = "隐匿与卡片防窥说明",
            brief = "系统层实现：隐藏无障碍服务列表、Android ID 伪装、隐藏已装应用列表、多任务遮罩防窥与敏感调用监控。",
            bullets = listOf(
                "隐藏无障碍服务：支持全局或按应用双模式——「仅隐藏列表」屏蔽 AccessibilityManager、Settings.Secure 与服务扫描且不影响 GKD / 自动化正常工作；「彻底隐身」伪装无障碍总开关关闭且不派发事件，适合银行与强风控应用（全局模式自动豁免已启用的无障碍工具自身）。",
                "隐匿伪装：按应用独立伪装 Android ID，或拦截 getInstalledPackages / getInstalledApplications 隐藏其他第三方应用，并记录拦截读取审计。",
                "卡片模糊：在最近任务截屏阶段遮罩勾选应用内容，防偷窥。",
                "隐私提醒：实时记录并提醒相机、麦克风、定位、剪贴板等敏感调用。"
            )
        )
        FeatureRoute.APP_LOCK -> RouteGuide(
            key = "app_lock",
            title = "应用锁说明",
            brief = "打开受保护应用前验证 PIN、系统指纹或当前时间密码；取消验证会自动退回桌面。",
            bullets = listOf(
                "支持 PIN、系统生物识别与动态时间密码 (HHmm)。",
                "可配置白名单页面（如微信扫一扫）与切后台/息屏重锁策略。"
            )
        )
        FeatureRoute.APP_OPS -> RouteGuide(
            key = "app_ops",
            title = "权限管理 (AppOps) 说明",
            brief = "管理 35 项系统 AppOps 权限，支持按应用或按权限矩阵批量设为允许、仅前台、忽略或拒绝。",
            bullets = listOf(
                "「忽略」会返回空数据而不报错，通常比「拒绝」更不易导致国产 App 闪退或反复弹窗。"
            )
        )
        FeatureRoute.SENSOR_OFF -> RouteGuide(
            key = "sensor_off",
            title = "关闭传感器（防摇一摇）说明",
            brief = "通过 sensorservice 静音指定应用传感器，有效屏蔽摇一摇开屏广告。",
            bullets = listOf(
                "「启动时关闭」：仅在应用启动后前 5.5 秒屏蔽加速度计/陀螺仪，不影响进入后的横竖屏与扫码。",
                "「始终关闭」：全程禁用该应用的传感器读取。"
            )
        )
        FeatureRoute.JUMP_CONTROL_HUB, FeatureRoute.LAUNCH_OTHER_APP, FeatureRoute.TRAMPOLINE, FeatureRoute.SHORTCUT_CLEANER -> RouteGuide(
            key = "jump_control",
            title = "跳转与快捷净化说明",
            brief = "集中管理防互跳拦截、页面重定向（移花接木）与长按快捷菜单净化。",
            bullets = listOf(
                "防互跳：可按应用设置允许、每次询问、仅白名单或静默禁止跳转其他 App。",
                "移花接木：将指定启动页 Activity 重定向到目标页面（例如跳过广告中转页）。",
                "净化快捷：隐藏桌面长按应用图标时多余的广告/推广快捷方式。"
            )
        )
        FeatureRoute.PROFILES -> RouteGuide(
            key = "profiles",
            title = "情景模式说明",
            brief = "基于息屏、亮屏、充放电、Wi-Fi、低电量与应用切换等事件自动执行冻结、强停或休眠。",
            bullets = listOf(
                "内置多条常用模板，勾选启用即可自动生效，也可按需新增自定义规则。"
            )
        )
        FeatureRoute.WAKELOCK_BLOCKER -> RouteGuide(
            key = "wakelock",
            title = "唤醒锁拦截说明",
            brief = "拦截后台应用滥用 PowerManager WakeLock，降低息屏待机耗电。",
            bullets = listOf(
                "支持按 `包名|Tag` 精准拦截，也支持 `包名|*` 拦截该应用全部唤醒锁。"
            )
        )
        FeatureRoute.NOTIFY_HUB, FeatureRoute.NOTIFICATION_RECORDER, FeatureRoute.LIGHT_ON_NOTIFICATION, FeatureRoute.AUDIO_FOCUS_HISTORY -> RouteGuide(
            key = "notify_hub",
            title = "通知与音频中心说明",
            brief = "集中查看历史/撤回通知、配置息屏来通知亮屏以及排查抢占音频焦点的应用。",
            bullets = listOf(
                "通知记录：留存系统通知历史，方便找回误划或撤回的消息。",
                "通知亮屏：仅在勾选应用发来通知时点亮屏幕。",
                "音频焦点：排查是谁偷偷打断了音乐或播客播放。"
            )
        )
        else -> null
    }
}

/**
 * First-time inline guide card:
 * - Visible ONLY on the first visit (until user taps "知道了")
 * - Once dismissed, takes ZERO vertical space; full guide remains 1 tap away via TopAppBar "?" button.
 */
@Composable
fun NoctisFirstTimeGuide(
    guide: RouteGuide,
    onShowDetail: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val ext = LocalNoctisColors.current
    var dismissed by remember(guide.key) {
        mutableStateOf(RouteHelpRegistry.isDismissed(context, guide.key))
    }
    if (dismissed) return

    val accent = if (guide.isWarning) ext.amber else MaterialTheme.colorScheme.primary
    NoctisCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        containerColor = accent.copy(alpha = 0.09f),
        borderColor = accent.copy(alpha = 0.25f)
    ) {
        Column(
            modifier = Modifier.padding(start = 14.dp, end = 10.dp, top = 11.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Lightbulb,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = guide.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                    modifier = Modifier.weight(1f)
                )
            }
            Text(
                text = guide.brief,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onShowDetail != null) {
                    TextButton(
                        onClick = onShowDetail,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                    ) {
                        Text("详细说明", style = MaterialTheme.typography.labelMedium)
                    }
                }
                TextButton(
                    onClick = {
                        RouteHelpRegistry.dismiss(context, guide.key)
                        dismissed = true
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                ) {
                    Text("知道了", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/**
 * Unified first-time tip popover anchored directly beneath the TopAppBar "?" help icon.
 * Appears once per route key until dismissed ("知道了" or tapping "?" / "详细说明"),
 * then stays tucked cleanly inside the top "?" button without ever cluttering page content.
 */
@Composable
fun NoctisTopHelpTipPopover(
    guide: RouteGuide,
    onShowDetail: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val accent = if (guide.isWarning) ext.amber else cs.primary
    Surface(
        modifier = modifier.widthIn(min = 230.dp, max = 318.dp),
        shape = RoundedCornerShape(16.dp),
        color = cs.surfaceContainerHigh,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.42f)),
        shadowElevation = 8.dp,
        tonalElevation = 4.dp
    ) {
        Column(
            modifier = Modifier.padding(start = 14.dp, end = 10.dp, top = 11.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = guide.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                    modifier = Modifier.weight(1f)
                )
            }
            Text(
                text = guide.brief,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onShowDetail,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                ) {
                    Text("详细说明", style = MaterialTheme.typography.labelMedium)
                }
                TextButton(
                    onClick = onDismiss,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                ) {
                    Text("知道了", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/**
 * Clean ModalBottomSheet displaying the full structured guide when the user taps the TopAppBar "?" button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoctisGuideBottomSheet(
    guide: RouteGuide,
    onDismiss: () -> Unit
) {
    val ext = LocalNoctisColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val accent = if (guide.isWarning) ext.amber else MaterialTheme.colorScheme.primary
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.AutoMirrored.Outlined.HelpOutline, null, tint = accent, modifier = Modifier.size(20.dp))
                Text(
                    text = guide.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = guide.brief,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            NoctisDivider()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                guide.bullets.forEach { line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("•", style = MaterialTheme.typography.bodySmall, color = accent, fontWeight = FontWeight.Bold)
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
