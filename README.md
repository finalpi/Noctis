# Noctis (v0.1.1)

面向 Android 12–17（实机验证：Android 16–17 / LSPosed API 101/102）的开源、轻量级 **纯 LSP 零 Root** Android 后台管控、智能冻结（默认挂起暗色图标 + 分组/依赖自动解冻）、全局虚拟相册、推送代收（实验性）、自定义优化与 AI 配置模板、进程监控、隐私防护与情景自动化框架。

## 核心亮点（v0.1.0）
- **纯 LSP 零 Root 架构**：仅需在 LSPosed 中启用 Noctis（作用域已锁定为系统框架 `system`）并重启一次手机，通过 `system_server` Binder IPC（严格校验调用方 UID）零 Root 接管全部能力；未重启前自动优雅降级至可选 Root 回退。
- **全量统一 Material 3 简洁界面**：贴边底栏（无遮挡）、概览/冻结/进程/工具四大分区职责清晰，全量 20+ 子页面统一卡片、搜索栏、分段切换与单手 `ModalBottomSheet` 策略面板，勾选不跳动、连续多选零丢失。
- **默认挂起模式（SUSPEND 暗色图标）+ 点开秒醒**：冻结保留桌面图标并变暗、同步强停后台进程；拦截 `LauncherApps` 与系统暂停弹窗，点击暗色图标无缝解挂拉起。
- **冻结分组与依赖自动解冻**：支持冻结分组（一键冻/解整组与联动唤醒）及依赖绑定，一键自动识别 `ReVanced / Vanced → microG / GmsCore`，打开主应用自动先解冻依赖且主应用活跃/播音时不误冻依赖。
- **国内 IM 推送代收（实验性，可能漏推或丢消息）**：在 `BroadcastController` / `AMS.broadcastIntentLocked` 提前截获 FCM / MiPush / HMS / OPPO / vivo / Flyme 推送，默认免唤醒解析载荷并由 Noctis 代发原生聚合通知（点击秒醒跳转、打开自动清除），可选强推唤醒与语音/视频来电自动唤醒。
- **一键优化模板 & AI 可编辑配置**：内置 6 套自动匹配本机已装应用的优化方案，支持一键导出「已装应用清单 + `noctis_template_v1` 规范」交由任意 AI 定制，并支持粘贴 JSON（自动剥离 Markdown 代码块）与 `.json` 文件导入导出。

## 其它核心功能一览

### 独立代理应用 & 完整智能唤醒
- **独立桌面代理应用（`io.github.noctis.proxy.*`）**：无需 Root，直接通过纯 Kotlin APK v2 签名器与 `system_server` `PackageInstaller` IPC 静默生成并安装轻量代理应用（约 4.8 KB，默认命名如「微信代理 / 微信代理(双开)」，支持自定义名称、雪花微标与原位改名更新），冻结本体后桌面、抽屉与 Tasker 均可直接秒醒拉起。
- **全链路智能唤醒**：在 `ActivityStarter.resolveActivity`、`LauncherApps.startShortcut`、`ComputerEngine.queryIntentActivitiesInternal`（预检支付/登录 Scheme、系统分享面板，同时严格屏蔽桌面查询防止冻结图标回显）与前台调用方 `ActiveServices.startServiceLocked / bindServiceLocked` 四重联动，跨应用跳转、支付、分享均能按需瞬时解冻目标应用。

### 桌面微件 & 快捷设置磁贴
- **智能冻结搜索微件（`SmartFreezeWidgetProvider`）**：自适应深浅色半透明圆角搜索条（支持 `1×1 ~ 5×1` 自由拉伸），点击秒开冻结抽屉（~15 ms 首帧直出）并自动展开搜索框与软键盘；抽屉右上角 `+` 支持直接用开关增删任意冻结应用，长按图标可快速冻结/解冻/固定快捷方式/移出并恢复。
- **Noctis 快捷控制栏微件（`QuickControlWidgetProvider`）**：`4×1` 桌面控制条，一键「搜冻结 / 一键加速 / 一键冻结 / 进程管理」。
- **下拉快捷设置磁贴**：提供「一键冻结（仅冻结当前已激活应用）」与「一键加速（安全模式）」双系统磁贴。

### 首页实时仪表盘 & 进程管理
- **CPU & 内存/Swap 实时监控卡**：每 4 秒自动刷新真实 CPU 总占用 %、内存 (RAM) 与虚拟内存 (Swap) 使用进度条，点击直达进程管理。
- **正在运行应用预览卡**：展示当前运行中第三方应用数量、活跃/缓存数与应用图标横排预览，点击直达进程管理。
- **进程管理与单进程/单服务控制**：按「正在运行 / 后台缓存 / 未运行」三组折叠展示，实时轮询每个应用的内存占用与 CPU %，支持按内存或 CPU 排序、搜索与范围筛选、行内一键强停、FAB 一键安全加速；点进任意应用可查看各子进程精确内核 `PSS / SwapPss / RSS`、实时 CPU %、运行中服务列表，并支持**单独结束指定进程 (`kill -9`)**、**单独停止指定服务 (`am stopservice`)** 或**强行停止整个应用**。

### 核心控制（8 项）
1. **一键加速（安全模式）**：**只强停「后台运行限制」名单中的活跃应用**，动态保护输入法、无障碍（如 GKD）、通知监听、动态壁纸、前台、音频、Termux/KernelSU/Magisk 及常驻白名单；支持「加速同步冻结」开关、原生桌面固定快捷方式，并温和回收空缓存（`am kill-all`）与统计 `/proc/meminfo` 释放量。
2. **后台启动**：使用安全系统切点——**`ActiveServices.startServiceLocked`（返回 `null`）+ `bindServiceLocked`（返回 `0`）** + `IntentFirewall.checkBroadcast`（仅广播）+ `ContentProviderHelper.getContentProviderImpl`，不引发调用方 `SecurityException` 崩溃；提供「应用拦截 / 实时拦截记录 / 自定义 `ALLOW|BLOCK` 规则」三视图（内置 FCM/GCM 推送豁免）。
3. **后台运行**：熄屏自动强停后台限制清单，支持 **4 项跳过保护**（跳过前台 / 跳过音频焦点 / 跳过有通知 / 跳过最近任务）、延迟配置、实时运行监控与一键强停。
4. **任务清理**：完全独立的「划卡即清」应用名单，接入原生 `RecentTasks$Callbacks` 回调并内置前台与同包多任务（如小程序）防误杀保护，搭配实时读取的 **3 项跳过保护**（实时活跃通知 / 音频焦点 / 活跃 VPN），以及三态互斥的最近任务卡片可见性设置（默认 / 隐藏 / 强制显示，同时剥离 Intent 与 Manifest 静态 `excludeFromRecents`）。
5. **智能冻结**：主空间 `User 0` + 双开空间 `User 999` 熄屏冻结（`DISABLE` 停用彻底隔离 / `SUSPEND` 挂起保留灰图标）、按需自动解冻启动（智能唤醒，含显式启动、桌面快捷方式与 `MATCH_DISABLED_COMPONENTS` 隐式深链/支付跳转）、支持**前台不冻结 / 播放音频不冻结 / 有通知不冻结 / 划卡自动冻结**保护，一键冻结严格只冻结当前已激活应用。
6. **最近打开的应用**：基于 `dumpsys usagestats` 展示最近打开时间与前台使用时长，支持一键启动/强停/进详情。
7. **查看全部应用 & 组件管理**：全应用检索，点进任意应用可管理全部 `Activity / Service / Receiver / Provider` 组件（支持**一键恢复全部禁用组件**）、调整 35 项分类 AppOps、清缓存与集中配置全策略开关。

### 隐私（9 项）
8. **隐匿**：完整设备与网络伪装档案（Android ID / IMEI / MEID / 手机号 / SIM 序列号与运营商 / 网络国家码与运营商 + 一键随机整套虚拟设备）+ `ComputerEngine.getInstalledPackagesBody` 隐藏已安装应用列表 + **伪装读取审计记录**。
9. **权限管理**：支持「按应用管理」与「按权限批量管理」双视图，覆盖 6 大类 **35 项**核心 AppOps（`allow / ignore / deny / foreground / default`），支持一键批量设为忽略或恢复默认。
10. **应用锁**：支持 **3 种验证方式**（SHA-256 PIN / **系统指纹与锁屏验证** `KeyguardManager` / **当前时间动态密码 `HHmm`**）、**3 种重锁条件**（熄屏重锁 / 切走应用重锁 / 划掉卡片重锁）、自定义锁屏提示语及**白名单组件直通**。
11. **卡片模糊**：Hook `TaskSnapshotController.recordSnapshot`，支持「纯遮罩隐藏 / 高斯模糊」双模式配置（不影响应用内正常截屏）。
12. **隐私提醒**：Hook `AppOpsService.noteOperationImpl/startOperationImpl`，支持实时时间线记录、**实时系统 Toast 提醒**、11 项敏感操作开关及可选分应用监控过滤。
13. **关闭传感器**：支持 **3 模式**（默认 / 启动时关闭治摇一摇 / 始终关闭）+ 全局开关，联动 Android 16 原生 `cmd sensorservice set-uid-state` 硬件级屏蔽加速度计/陀螺仪摇一摇开屏广告与 `AppOpsService` 传感器拦截。
14. **阻止卸载**：三重 Hook `ProtectedPackages.isPackageStateProtected` + `DeletePackageHelper.deletePackageX` + `PackageInstallerService.uninstall`。
15. **阻止清除数据**：双重 Hook `ProtectedPackages.isPackageDataProtected` + `ActivityManagerService.clearApplicationUserData`。
16. **阻止更新**：双重 Hook `InstallPackageHelper.preparePackage` + `PackageInstallerService.createSessionInternal`。

### 拓展（8 项）
17. **移花接木**：Hook `ActivityStarter$Request.resolveActivity` 改写启动目标 `ComponentName`，内置**可视化应用与 Activity 选择器**。
18. **情景模式**：内置 `system_server` 事件驱动自动化引擎（10 种触发：熄屏 / 亮屏 / 应用启动 / 应用切后台 / 划卡 / 充断电 / Wi-Fi / 低电量；8 种动作：冻结 / 解冻 / 全冻结 / 强停 / 全清后台 / 乖巧闲置 / **弹出系统 Toast** / 日志；内置 7 条常用模板）。
19. **乖巧模式**：支持 **6 项全实装子策略**（停止后台服务 / `ActiveServices` 真实解绑服务 / 置为闲置 `Inactive` / 拦截含同包自启的后台启服务 / 实时活跃通知跳过 / `WindowManagerService` 悬浮窗与画中画跳过）、可配置防抖切后台延迟、熄屏同步开关，以及兼容原版的 **`KEEP 包名/服务` 保留规则**（支持剪贴板导入导出与组件页一键添加）。
20. **唤醒锁拦截**：Hook `PowerManagerService`（`acquireWakeLockInternal` + `notifyWakeLockAcquiredLocked` + `notifyWakeLockReleasedLocked`），提供「**当前正持有** / 历史与拦截」双视图，按 `pkg|tag` 或 `pkg|*` 精准拦截。
21. **经典双开**：Hook `UserTypeFactory.getUserTypes()` 突破系统 `CLONE/MANAGED` 多开数量上限，管理现有双开空间（如 Nothing OS `User 999`）并支持一键双开/启动/移除。
22. **打开其他应用**：支持 **4 模式**（允许 / **每次询问弹窗 `LaunchOtherAppAskActivity`** 支持记住选择与复制 Intent URI / **仅白名单** / 静默禁止）。
23. **后台保护**：常驻保护白名单（绝对豁免一键加速、熄屏冻结、后台清理、划卡清理、乖巧模式与自启拦截）+ 一键系统电池白名单。
24. **净化快捷方式**：双切点 Hook `LauncherAppsService$LauncherAppsImpl.getShortcuts` + `ShortcutService$LocalService.getShortcuts`，支持「单条快捷方式过滤」与「按应用清空全部 (`pkg|*`)」双视图。

### 通知中心（3 项）+ 系统与迁移
25. **息屏通知亮屏**：Hook `NotificationManagerService.enqueueNotificationInternal`，息屏收到目标应用新通知时自动唤醒屏幕。
26. **通知记录**：留存近期 60 条通知标题与正文（含已撤回/划掉通知），支持按应用计数标签筛选与全文检索。
27. **音频焦点历史**：Hook `MediaFocusControl.requestAudioFocus`，追踪谁抢占或打断了音频焦点。
28. **旧配置无损迁移**：提供只读旧配置导入工具（`LegacyConfigImporter`），支持扫描设备上既有 XML 配置目录，一键无损迁移冻结名单、按需解冻、后台限制、常驻保护与隐私提醒项，不改动原始数据。
29. **内核日志与诊断**：实时展示全部 25 项 `system_server` Hook 挂载状态、13 项计数与精简事件流。

## 构建与签名

- **运行单元测试与本地打包**：
  ```bash
  ./gradlew testDebugUnitTest assembleRelease
  ```
- **Release 正式签名**：通过环境变量（`NOCTIS_KEYSTORE_PATH`、`NOCTIS_KEYSTORE_PASSWORD`、`NOCTIS_KEY_ALIAS`、`NOCTIS_KEY_PASSWORD`）或在项目根目录放置未入库的 `keystore.properties` 提供正式签名；未提供时自动回退至调试签名以便本地验证。
- **GitHub Actions 自动发布**：推送 `v*` 标签（如 `git tag v4.0.3 && git push origin v4.0.3`）后自动执行单测、使用仓库 Secrets 签名构建并发布 GitHub Release 及 SHA-256 校验文件。

## License

[Apache License 2.0](LICENSE)
