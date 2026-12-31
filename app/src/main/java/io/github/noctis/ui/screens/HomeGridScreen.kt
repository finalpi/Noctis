package io.github.noctis.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.State
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloseFullscreen
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.zIndex
import io.github.noctis.BuildConfig
import io.github.noctis.model.HomeWidgetId
import io.github.noctis.model.RenderedHomeWidget
import io.github.noctis.model.TrafficStatsFormatter
import io.github.noctis.root.RootProcessController
import io.github.noctis.root.SystemOverviewStats
import io.github.noctis.service.LanConfigServer
import io.github.noctis.ui.FeatureRoute
import io.github.noctis.ui.FreezeDrawerActivity
import io.github.noctis.ui.IconPackManager
import io.github.noctis.ui.InstalledIconPack
import io.github.noctis.ui.MainUiState
import io.github.noctis.ui.MainViewModel
import io.github.noctis.ui.theme.AnimatedBentoMetricBar
import io.github.noctis.ui.theme.AuroraGlassCard
import io.github.noctis.ui.theme.FlagshipOrbitalGauge
import io.github.noctis.ui.theme.LiveTelemetrySparkline
import io.github.noctis.ui.theme.CardLaunchOrigin
import io.github.noctis.ui.theme.LocalActiveExpandingCardKeyState
import io.github.noctis.ui.theme.LocalCardLaunchReporter
import io.github.noctis.ui.theme.LocalLayer1TransformActive
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisActionRow
import io.github.noctis.ui.theme.NoctisCard
import io.github.noctis.ui.theme.NoctisDivider
import io.github.noctis.ui.theme.NoctisFlipCardEntrance
import io.github.noctis.ui.theme.NoctisMotion
import io.github.noctis.ui.theme.NoctisSwitchRow
import io.github.noctis.ui.theme.noctisCardGesture
import io.github.noctis.ui.theme.recordToGraphicsLayer
import kotlinx.coroutines.delay

/**
 * True FlClash-style Editable Home Dashboard:
 * - Zero orphan half-width gaps: auto full-width tiling packer guarantees every row fills 100% width.
 * - Dual redesigned layouts (Half-width square & Full-width horizontal wide) for every card.
 * - Edit Mode: continuous out-of-phase jiggle/wobble animation, real direct finger drag-and-drop
 *   reordering with live swap, one-tap Half/Full width toggle, and inline bottom "Add Widgets" tray.
 * - Normal Mode: Single tap = immediate primary action/open, Long press = secondary settings sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeGridScreen(
    state: MainUiState,
    vm: MainViewModel,
    onNavigate: (FeatureRoute) -> Unit,
    editMode: Boolean = false,
    showSettingsSheet: Boolean = false,
    onSetShowSettingsSheet: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val ext = LocalNoctisColors.current
    val reportLaunchOrigin = LocalCardLaunchReporter.current
    val activeExpandingKeyState = LocalActiveExpandingCardKeyState.current
    val layer1ScaledState = LocalLayer1TransformActive.current
    val defaultCardBg = MaterialTheme.colorScheme.surfaceContainerLow
    val heroCardBg = if (ext.isDark) defaultCardBg else Color.White
    val cfg = state.config
    val lanState by LanConfigServer.state.collectAsState()

    var showIconPackDialog by remember { mutableStateOf(false) }
    var showPreUninstallDialog by remember { mutableStateOf(false) }
    var installedIconPacks by remember { mutableStateOf<List<InstalledIconPack>>(emptyList()) }
    val selectedIconPackPkg by IconPackManager.selectedPack.collectAsState()
    var isPullRefreshing by remember { mutableStateOf(false) }
    var longPressWidget by remember { mutableStateOf<HomeWidgetId?>(null) }

    // Per-card subtle tap feedback counters
    var boostFlipSeed by remember { mutableIntStateOf(0) }
    var freezeFlipSeed by remember { mutableIntStateOf(0) }

    // Local live order buffer so drag-and-drop swaps are instant 120fps without waiting on disk IO
    var liveOrder by remember { mutableStateOf(HomeWidgetId.sanitize(cfg.homeWidgets)) }
    var draggingId by remember { mutableStateOf<HomeWidgetId?>(null) }
    val dragOffsetXState = remember { mutableFloatStateOf(0f) }
    val dragOffsetYState = remember { mutableFloatStateOf(0f) }
    var pointerRootPos by remember { mutableStateOf(Offset.Zero) }
    val itemBounds = remember { mutableStateMapOf<HomeWidgetId, Rect>() }

    LaunchedEffect(cfg.homeWidgets) {
        if (draggingId == null) {
            liveOrder = HomeWidgetId.sanitize(cfg.homeWidgets)
        }
    }

    LaunchedEffect(editMode) {
        if (editMode) {
            longPressWidget = null
        } else {
            draggingId = null
            dragOffsetXState.floatValue = 0f
            dragOffsetYState.floatValue = 0f
        }
    }

    val renderedWidgets = remember(liveOrder, cfg.homeWideWidgets) {
        HomeWidgetId.computeRenderedWidgets(liveOrder, cfg.homeWideWidgets)
    }
    val hiddenWidgets = remember(liveOrder) {
        HomeWidgetId.entries.filterNot { it in liveOrder }
    }

    // Organic iOS-style edit-mode micro-wobble:
    // - ONLY instantiated while editMode == true (0% CPU/GPU & 0 recompositions in normal mode!)
    // - Two slightly incommensurate smooth sine waves read ONLY inside graphicsLayer (0 recompositions!)
    val wobbleWaveA: State<Float>?
    val wobbleWaveB: State<Float>?
    if (editMode) {
        val wobbleTransition = rememberInfiniteTransition(label = "edit_wobble")
        wobbleWaveA = wobbleTransition.animateFloat(
            initialValue = -1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 118, easing = EaseInOutSine),
                repeatMode = RepeatMode.Reverse
            ),
            label = "edit_wobble_a"
        )
        wobbleWaveB = wobbleTransition.animateFloat(
            initialValue = 1f,
            targetValue = -1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 133, easing = EaseInOutSine),
                repeatMode = RepeatMode.Reverse
            ),
            label = "edit_wobble_b"
        )
    } else {
        wobbleWaveA = null
        wobbleWaveB = null
    }

    val cpuHistory = remember { mutableStateListOf<Float>() }
    val ov = state.systemOverview
    LaunchedEffect(ov.cpuPercent, ov.memUsedMb) {
        val sample = (ov.cpuPercent / 100f).coerceIn(0.04f, 1f)
        if (cpuHistory.isEmpty()) {
            listOf(0.86f, 0.94f, 0.90f, 1.04f, 0.96f, 1.0f).forEach { factor ->
                cpuHistory.add((sample * factor).coerceIn(0.04f, 1f))
            }
        } else {
            cpuHistory.add(sample)
            if (cpuHistory.size > 16) cpuHistory.removeAt(0)
        }
    }

    LaunchedEffect(state.loading, state.busy) {
        if (!state.loading && !state.busy && isPullRefreshing) {
            delay(220)
            isPullRefreshing = false
        }
    }

    LaunchedEffect(state.hasBackend, liveOrder) {
        if (!state.hasBackend) return@LaunchedEffect
        while (true) {
            delay(4000)
            vm.refreshHomeOverviewOnly()
            if (HomeWidgetId.STAT_TRAFFIC in liveOrder) {
                vm.refreshTrafficSnapshot()
            }
        }
    }

    val activeFreezeCount = remember(state.apps, cfg.smartFreezePkgs) {
        state.apps.count { it.userPkg in cfg.smartFreezePkgs && !it.isFrozen }
    }
    val frozenCount = (cfg.smartFreezePkgs.size - activeFreezeCount).coerceAtLeast(0)
    val runningTotalCount = remember(state.runningApps, state.cachedApps) {
        state.runningApps.size + state.cachedApps.size
    }
    val animatedCpu by animateIntAsState(
        targetValue = ov.cpuPercent.coerceIn(0, 100),
        animationSpec = tween(420, easing = NoctisMotion.NonlinearEasing),
        label = "hero_cpu_num"
    )
    val animatedFrozen by animateIntAsState(
        targetValue = frozenCount,
        animationSpec = tween(380, easing = NoctisMotion.NonlinearEasing),
        label = "bento_frozen"
    )
    val animatedRunning by animateIntAsState(
        targetValue = runningTotalCount,
        animationSpec = tween(380, easing = NoctisMotion.NonlinearEasing),
        label = "bento_running"
    )
    val animatedBgRestrict by animateIntAsState(
        targetValue = cfg.bgRestrictPkgs.size,
        animationSpec = tween(380, easing = NoctisMotion.NonlinearEasing),
        label = "bento_bg"
    )

    val heroAccent = when {
        ov.memUsedPercent >= 85 -> ext.rose
        ov.memUsedPercent >= 70 -> ext.amber
        else -> ext.frost
    }

    fun removeWidget(id: HomeWidgetId) {
        if (liveOrder.size <= 1) return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val next = liveOrder.filterNot { it == id }
        liveOrder = next
        vm.updateHomeWidgets(next)
    }

    fun addWidget(id: HomeWidgetId) {
        if (id in liveOrder) return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val next = liveOrder + id
        liveOrder = next
        vm.updateHomeWidgets(next)
    }

    fun trySwapDraggedWithHitTarget(dragged: HomeWidgetId, fingerRoot: Offset) {
        val fromIdx = liveOrder.indexOf(dragged)
        if (fromIdx < 0) return
        val hitEntry = itemBounds.entries.firstOrNull { (otherId, rect) ->
            otherId != dragged && otherId in liveOrder && rect.contains(fingerRoot)
        } ?: return
        val toIdx = liveOrder.indexOf(hitEntry.key)
        if (toIdx < 0 || toIdx == fromIdx) return

        val oldRect = itemBounds[dragged]
        val targetRect = hitEntry.value
        val updated = liveOrder.toMutableList()
        val item = updated.removeAt(fromIdx)
        updated.add(toIdx, item)
        liveOrder = updated
        if (oldRect != null) {
            dragOffsetXState.floatValue += (oldRect.center.x - targetRect.center.x)
            dragOffsetYState.floatValue += (oldRect.center.y - targetRect.center.y)
        }
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    PullToRefreshBox(
        isRefreshing = isPullRefreshing,
        onRefresh = {
            if (!editMode) {
                isPullRefreshing = true
                vm.refreshAll()
            }
        },
        modifier = Modifier.fillMaxSize()
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            userScrollEnabled = draggingId == null,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Active Home Widgets (strictly tiled with zero orphan half-width gaps!)
            itemsIndexed(
                items = renderedWidgets,
                key = { _, slot -> slot.id.name },
                span = { _, slot -> GridItemSpan(if (slot.isFullWidth) 2 else 1) }
            ) { index, slot ->
                val widgetId = slot.id
                val cardKey = "home_${widgetId.name}"
                val cardContentLayer = rememberGraphicsLayer()
                val isDragging = draggingId == widgetId
                val pulseSeed = when (widgetId) {
                    HomeWidgetId.QUICK_BOOST -> boostFlipSeed
                    HomeWidgetId.QUICK_FREEZE -> freezeFlipSeed
                    else -> 0
                }
                val wobbleAmpDeg = if (slot.isFullWidth) 0.28f else 0.56f
                val wobbleWave = if (index % 2 == 0) wobbleWaveA else wobbleWaveB
                val wobbleSign = if ((index / 2) % 2 == 0) 1f else -1f

                val dragScaleState = animateFloatAsState(
                    targetValue = when {
                        isDragging -> 1.04f
                        editMode -> 0.98f
                        else -> 1f
                    },
                    animationSpec = NoctisMotion.pressSpring(),
                    label = "drag_card_scale"
                )

                val itemModifier = Modifier
                    .zIndex(if (isDragging) 20f else 0f)
                    .onGloballyPositioned { coords ->
                        if (!layer1ScaledState.value) {
                            itemBounds[widgetId] = coords.boundsInRoot()
                        }
                    }
                    .then(
                        if (!isDragging) {
                            Modifier.animateItem(
                                fadeInSpec = tween(200, easing = NoctisMotion.NonlinearEasing),
                                fadeOutSpec = tween(160, easing = NoctisMotion.NonlinearEasing),
                                placementSpec = NoctisMotion.pressSpring()
                            )
                        } else Modifier
                    )
                    .graphicsLayer {
                        val wave = if (editMode && !isDragging) (wobbleWave?.value ?: 0f) * wobbleSign else 0f
                        translationX = if (isDragging) dragOffsetXState.floatValue else 0f
                        translationY = if (isDragging) dragOffsetYState.floatValue else wave * 0.45f * density
                        rotationZ = wave * wobbleAmpDeg
                        val sc = dragScaleState.value
                        scaleX = sc
                        scaleY = sc
                        alpha = if (activeExpandingKeyState.value == cardKey) 0f else 1f
                    }
                    .then(
                        if (editMode) {
                            Modifier.pointerInput(widgetId, editMode) {
                                detectDragGestures(
                                    onDragStart = { localOffset ->
                                        val rect = itemBounds[widgetId]
                                        draggingId = widgetId
                                        dragOffsetXState.floatValue = 0f
                                        dragOffsetYState.floatValue = 0f
                                        pointerRootPos = if (rect != null) {
                                            Offset(rect.left + localOffset.x, rect.top + localOffset.y)
                                        } else Offset.Zero
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragOffsetXState.floatValue += dragAmount.x
                                        dragOffsetYState.floatValue += dragAmount.y
                                        pointerRootPos += dragAmount
                                        trySwapDraggedWithHitTarget(widgetId, pointerRootPos)
                                    },
                                    onDragEnd = {
                                        val committed = liveOrder
                                        draggingId = null
                                        dragOffsetXState.floatValue = 0f
                                        dragOffsetYState.floatValue = 0f
                                        vm.updateHomeWidgets(committed)
                                    },
                                    onDragCancel = {
                                        draggingId = null
                                        dragOffsetXState.floatValue = 0f
                                        dragOffsetYState.floatValue = 0f
                                        liveOrder = HomeWidgetId.sanitize(cfg.homeWidgets)
                                    }
                                )
                            }
                        } else Modifier
                    )

                NoctisFlipCardEntrance(
                    index = index,
                    flipPulse = pulseSeed,
                    modifier = itemModifier
                ) {
                    FlClashEditableCardFrame(
                        editMode = editMode,
                        isDragging = isDragging,
                        canToggleWidth = !widgetId.alwaysFullWidth,
                        isCurrentlyFullWidth = slot.isFullWidth,
                        canRemove = liveOrder.size > 1,
                        onToggleWidth = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            vm.toggleHomeWidgetWide(widgetId)
                        },
                        onRemove = { removeWidget(widgetId) }
                    ) {
                        RenderHomeWidgetCard(
                            slot = slot,
                            state = state,
                            ov = ov,
                            animatedCpu = animatedCpu,
                            animatedFrozen = animatedFrozen,
                            animatedRunning = animatedRunning,
                            animatedBgRestrict = animatedBgRestrict,
                            activeFreezeCount = activeFreezeCount,
                            frozenCount = frozenCount,
                            cpuHistory = cpuHistory.toList(),
                            heroAccent = heroAccent,
                            lanState = lanState,
                            editMode = editMode,
                            contentLayer = cardContentLayer,
                            onBoost = {
                                boostFlipSeed++
                                vm.runOneKeyBoost()
                            },
                            onFreezeAll = {
                                freezeFlipSeed++
                                vm.freezeAllSmartFreeze()
                            },
                            onOpenDrawer = {
                                context.startActivity(Intent(context, FreezeDrawerActivity::class.java))
                            },
                            onNavigate = { targetRoute ->
                                itemBounds[widgetId]?.let { rect ->
                                    reportLaunchOrigin?.invoke(
                                        CardLaunchOrigin(
                                            key = cardKey,
                                            rect = rect,
                                            cornerRadius = if (widgetId == HomeWidgetId.SYSTEM_TELEMETRY) 24.dp else 20.dp,
                                            containerColor = if (widgetId == HomeWidgetId.SYSTEM_TELEMETRY) heroCardBg else defaultCardBg,
                                            contentLayer = cardContentLayer,
                                            title = widgetId.title,
                                            subtitle = widgetId.subtitle,
                                            icon = widgetIconFor(widgetId),
                                            iconTint = when (widgetId) {
                                                HomeWidgetId.SYSTEM_TELEMETRY -> heroAccent
                                                HomeWidgetId.STAT_VIRTUAL_GALLERY, HomeWidgetId.STAT_CLIPBOARD, HomeWidgetId.STAT_MEMORY_OPT -> ext.emerald
                                                HomeWidgetId.STAT_FREEZE, HomeWidgetId.STAT_TRAFFIC, HomeWidgetId.QUICK_FREEZE, HomeWidgetId.QUICK_BOOST -> ext.frost
                                                else -> Color.Unspecified
                                            }
                                        )
                                    )
                                }
                                onNavigate(targetRoute)
                            },
                            onLongPress = { longPressWidget = it }
                        )
                    }
                }
            }

            // FlClash-style INLINE bottom "Add Widgets" tray (visible ONLY in Edit Mode!)
            if (editMode) {
                item(key = "inline_add_divider", span = { GridItemSpan(2) }) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(0.8.dp)
                                .background(ext.cardBorder)
                        )
                        Text(
                            text = if (hiddenWidgets.isNotEmpty()) {
                                "点击下方组件添加到首页 (${hiddenWidgets.size})"
                            } else {
                                "全部组件均已在首页展示"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(0.8.dp)
                                .background(ext.cardBorder)
                        )
                    }
                }

                if (hiddenWidgets.isNotEmpty()) {
                    val hiddenPacked = HomeWidgetId.computeRenderedWidgets(hiddenWidgets)
                    itemsIndexed(
                        items = hiddenPacked,
                        key = { _, h -> "add_${h.id.name}" },
                        span = { _, h -> GridItemSpan(if (h.isFullWidth) 2 else 1) }
                    ) { idx, hiddenSlot ->
                        InlineAddWidgetTile(
                            widgetId = hiddenSlot.id,
                            isFullWidth = hiddenSlot.isFullWidth,
                            onAdd = { addWidget(hiddenSlot.id) },
                            modifier = Modifier.animateItem(
                                fadeInSpec = tween(220, easing = NoctisMotion.NonlinearEasing),
                                fadeOutSpec = tween(180, easing = NoctisMotion.NonlinearEasing),
                                placementSpec = NoctisMotion.pressSpring()
                            )
                        )
                    }
                }
            }

            item(key = "home_bottom_spacer", span = { GridItemSpan(2) }) {
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    // Unified Long-Press Secondary Settings BottomSheet for EVERY Home card
    longPressWidget?.let { target ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { longPressWidget = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("${target.title} · 快捷设置", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                when (target) {
                    HomeWidgetId.QUICK_BOOST -> {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            NoctisSwitchRow(
                                title = "加速时同步冻结应用",
                                subtitle = "同时冻结智能冻结名单中已激活的应用",
                                checked = cfg.oneKeyBoostFreezeAppEnabled,
                                onCheckedChange = { v -> vm.updateConfig { it.copy(oneKeyBoostFreezeAppEnabled = v) } }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "固定桌面一键加速图标",
                                icon = Icons.Outlined.PushPin,
                                onClick = {
                                    longPressWidget = null
                                    vm.pinOneKeyBoostShortcut()
                                }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "管理加速清理名单（后台治理）",
                                icon = Icons.Outlined.PauseCircleOutline,
                                onClick = {
                                    longPressWidget = null
                                    onNavigate(FeatureRoute.BG_CONTROL_HUB)
                                }
                            )
                        }
                        state.lastBoostResult?.let { last ->
                            NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 14.dp) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        "上次加速：释放 +${last.freedMb} MB",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = ext.emerald
                                    )
                                    Text(
                                        "强停 ${last.stoppedCount} 个 · 冻结 ${last.frozenCount} 个 · 保护 ${last.protectedCount} 项活跃服务",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    HomeWidgetId.QUICK_FREEZE, HomeWidgetId.STAT_FREEZE -> {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            NoctisSwitchRow(
                                title = "熄屏自动冻结",
                                checked = cfg.smartFreezeScreenOffEnabled,
                                onCheckedChange = { v -> vm.updateConfig { it.copy(smartFreezeScreenOffEnabled = v) } }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "打开冻结与休眠管理",
                                icon = Icons.Outlined.AcUnit,
                                onClick = {
                                    longPressWidget = null
                                    onNavigate(FeatureRoute.SMART_FREEZE)
                                }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "打开冻结抽屉",
                                icon = Icons.Outlined.Apps,
                                onClick = {
                                    longPressWidget = null
                                    context.startActivity(Intent(context, FreezeDrawerActivity::class.java))
                                }
                            )
                        }
                    }

                    HomeWidgetId.QUICK_DRAWER -> {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            NoctisActionRow(
                                title = "打开冻结抽屉",
                                icon = Icons.Outlined.Apps,
                                onClick = {
                                    longPressWidget = null
                                    context.startActivity(Intent(context, FreezeDrawerActivity::class.java))
                                }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "进入智能冻结管理",
                                icon = Icons.Outlined.AcUnit,
                                onClick = {
                                    longPressWidget = null
                                    onNavigate(FeatureRoute.SMART_FREEZE)
                                }
                            )
                        }
                    }

                    HomeWidgetId.QUICK_PRESETS -> {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            NoctisActionRow(
                                title = "打开一键优化模板",
                                icon = Icons.Outlined.AutoAwesome,
                                onClick = {
                                    longPressWidget = null
                                    onNavigate(FeatureRoute.OPTIMIZE_PRESETS)
                                }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "扫描导入旧配置",
                                icon = Icons.Outlined.Download,
                                onClick = {
                                    longPressWidget = null
                                    vm.scanLegacyConfig()
                                }
                            )
                        }
                    }

                    HomeWidgetId.SYSTEM_TELEMETRY, HomeWidgetId.STAT_PROCESS -> {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            NoctisActionRow(
                                title = "进入进程管理",
                                icon = Icons.Outlined.Memory,
                                onClick = {
                                    longPressWidget = null
                                    onNavigate(FeatureRoute.PROCESS_MANAGE)
                                }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "内存深度优化",
                                icon = Icons.Outlined.Speed,
                                onClick = {
                                    longPressWidget = null
                                    onNavigate(FeatureRoute.MEMORY_OPTIMIZER)
                                }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "内核日志与诊断",
                                icon = Icons.AutoMirrored.Outlined.Article,
                                onClick = {
                                    longPressWidget = null
                                    onNavigate(FeatureRoute.LOGS)
                                }
                            )
                        }
                    }

                    HomeWidgetId.STAT_BG_CONTROL -> {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            NoctisSwitchRow(
                                title = "息屏自动强停受限应用",
                                checked = cfg.bgRestrictScreenOffEnabled,
                                onCheckedChange = { v -> vm.updateConfig { it.copy(bgRestrictScreenOffEnabled = v) } }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisSwitchRow(
                                title = "拦截后台链式自启",
                                checked = cfg.startBlockerEnabled,
                                onCheckedChange = { v -> vm.updateConfig { it.copy(startBlockerEnabled = v) } }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "打开后台综合治理",
                                icon = Icons.Outlined.PauseCircleOutline,
                                onClick = {
                                    longPressWidget = null
                                    onNavigate(FeatureRoute.BG_CONTROL_HUB)
                                }
                            )
                        }
                    }

                    HomeWidgetId.STAT_VIRTUAL_GALLERY -> {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            NoctisSwitchRow(
                                title = "启用全局虚拟相册",
                                checked = cfg.virtualGalleryEnabled,
                                onCheckedChange = { v -> vm.updateConfig { it.copy(virtualGalleryEnabled = v) } }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "固定桌面虚拟相册快捷方式",
                                icon = Icons.Outlined.PushPin,
                                onClick = {
                                    longPressWidget = null
                                    vm.pinVirtualGalleryShortcut()
                                }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "打开虚拟相册配置",
                                icon = Icons.Outlined.Shield,
                                onClick = {
                                    longPressWidget = null
                                    onNavigate(FeatureRoute.VIRTUAL_GALLERY)
                                }
                            )
                        }
                    }

                    HomeWidgetId.STAT_CLIPBOARD -> {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            NoctisSwitchRow(
                                title = "启用剪贴板隐私与白名单",
                                checked = cfg.clipboardGuardEnabled,
                                onCheckedChange = { v -> vm.updateConfig { it.copy(clipboardGuardEnabled = v) } }
                            )
                            NoctisDivider(Modifier.padding(horizontal = 14.dp))
                            NoctisSwitchRow(
                                title = "允许白名单在锁屏读写与监听",
                                checked = cfg.clipboardAllowLockscreenForWhitelist,
                                onCheckedChange = { v -> vm.updateConfig { it.copy(clipboardAllowLockscreenForWhitelist = v) } }
                            )
                            NoctisDivider(Modifier.padding(horizontal = 14.dp))
                            NoctisActionRow(
                                title = "打开剪贴板隐私配置",
                                icon = Icons.Outlined.ContentPaste,
                                onClick = {
                                    longPressWidget = null
                                    onNavigate(FeatureRoute.CLIPBOARD_PRIVACY)
                                }
                            )
                        }
                    }

                    HomeWidgetId.STAT_TRAFFIC -> {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            NoctisSwitchRow(
                                title = "开启流量悬浮窗",
                                checked = cfg.trafficOverlay.enabled,
                                onCheckedChange = { v -> vm.updateTrafficOverlay { it.copy(enabled = v) } }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisSwitchRow(
                                title = "锁定当前位置（点击穿透）",
                                checked = cfg.trafficOverlay.touchThrough,
                                onCheckedChange = { v -> vm.setTrafficOverlayLocked(v) }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "打开流量悬浮窗设置",
                                icon = Icons.Outlined.Speed,
                                onClick = {
                                    longPressWidget = null
                                    onNavigate(FeatureRoute.TRAFFIC_MONITOR)
                                }
                            )
                        }
                    }

                    HomeWidgetId.STAT_MEMORY_OPT -> {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            NoctisSwitchRow(
                                title = "息屏自动温和瘦身",
                                checked = cfg.memAutoTrimOnScreenOff,
                                onCheckedChange = { v -> vm.updateConfig { it.copy(memAutoTrimOnScreenOff = v) } }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisSwitchRow(
                                title = "息屏清理寄生子进程",
                                checked = cfg.memAutoCleanChildOnScreenOff,
                                onCheckedChange = { v -> vm.updateConfig { it.copy(memAutoCleanChildOnScreenOff = v) } }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "打开内存深度优化",
                                icon = Icons.Outlined.Memory,
                                onClick = {
                                    longPressWidget = null
                                    onNavigate(FeatureRoute.MEMORY_OPTIMIZER)
                                }
                            )
                        }
                    }

                    HomeWidgetId.STAT_INSIGHTS -> {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            NoctisSwitchRow(
                                title = "开启纯本地行为统计",
                                checked = cfg.telemetryEnabled,
                                onCheckedChange = { v -> vm.updateConfig { it.copy(telemetryEnabled = v) } }
                            )
                            NoctisDivider(insetStart = 16.dp)
                            NoctisActionRow(
                                title = "打开行为洞察统计",
                                icon = Icons.Outlined.Insights,
                                onClick = {
                                    longPressWidget = null
                                    onNavigate(FeatureRoute.BEHAVIOR_INSIGHTS)
                                }
                            )
                        }
                    }

                    HomeWidgetId.STAT_LAN_SYNC -> {
                        NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            NoctisActionRow(
                                title = "打开局域网配置服务",
                                icon = Icons.Outlined.Lan,
                                onClick = {
                                    longPressWidget = null
                                    onNavigate(FeatureRoute.LAN_SYNC)
                                }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Home Quick Settings & Migration BottomSheet
    if (showSettingsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val currentPackLabel = remember(selectedIconPackPkg, context) {
            if (selectedIconPackPkg.isBlank()) "系统默认"
            else runCatching {
                val ai = context.packageManager.getApplicationInfo(selectedIconPackPkg, 0)
                context.packageManager.getApplicationLabel(ai).toString()
            }.getOrDefault(selectedIconPackPkg)
        }
        val okHooks = state.runtimeStatus?.hooks?.values?.count { it.startsWith("OK") } ?: 0
        val totalHooks = state.runtimeStatus?.hooks?.size ?: 0
        ModalBottomSheet(
            onDismissRequest = { onSetShowSettingsSheet(false) },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("设置与迁移", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                    NoctisSwitchRow(
                        title = "加速时同步冻结应用",
                        subtitle = "同时冻结智能冻结名单中已激活的应用",
                        checked = cfg.oneKeyBoostFreezeAppEnabled,
                        onCheckedChange = { v -> vm.updateConfig { it.copy(oneKeyBoostFreezeAppEnabled = v) } }
                    )
                    NoctisDivider(insetStart = 16.dp)
                    NoctisActionRow(
                        title = "内核日志与诊断",
                        subtitle = if (totalHooks > 0) "已挂载 $okHooks/$totalHooks Hook" else "查看系统框架连接状态",
                        icon = Icons.AutoMirrored.Outlined.Article,
                        iconTint = ext.frost,
                        onClick = {
                            onSetShowSettingsSheet(false)
                            onNavigate(FeatureRoute.LOGS)
                        }
                    )
                    NoctisDivider(insetStart = 16.dp)
                    NoctisActionRow(
                        title = "应用图标包",
                        subtitle = "支持 ADW / Nova / Lawnchair 第三方图标包",
                        trailingText = currentPackLabel,
                        icon = Icons.Outlined.Palette,
                        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                        onClick = {
                            installedIconPacks = IconPackManager.listInstalledIconPacks(context)
                            onSetShowSettingsSheet(false)
                            showIconPackDialog = true
                        }
                    )
                    NoctisDivider(insetStart = 16.dp)
                    NoctisActionRow(
                        title = "检查更新",
                        subtitle = state.updateInfo?.let {
                            if (it.hasUpdate) "发现新版本 ${it.tagName}" else "当前已是最新版本"
                        } ?: "从 GitHub Releases 检测新版本",
                        trailingText = if (state.checkingUpdate) "检测中..." else "v${BuildConfig.VERSION_NAME}",
                        icon = Icons.Outlined.Download,
                        iconTint = ext.frost,
                        onClick = {
                            onSetShowSettingsSheet(false)
                            vm.checkForUpdates(silent = false)
                        }
                    )
                    NoctisDivider(insetStart = 16.dp)
                    NoctisActionRow(
                        title = "卸载前一键恢复",
                        subtitle = "解冻全部应用、还原传感器与保护",
                        icon = Icons.Outlined.Restore,
                        iconTint = ext.rose,
                        onClick = {
                            onSetShowSettingsSheet(false)
                            showPreUninstallDialog = true
                        }
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(
                        onClick = {
                            vm.pinOneKeyBoostShortcut()
                            onSetShowSettingsSheet(false)
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.PushPin, null, Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("固定加速图标", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            onSetShowSettingsSheet(false)
                            vm.scanLegacyConfig()
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Download, null, Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("导入旧配置", maxLines = 1)
                    }
                }

                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (showIconPackDialog) {
        AlertDialog(
            onDismissRequest = { showIconPackDialog = false },
            title = { Text("选择应用图标包") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                IconPackManager.selectIconPack(context, "")
                                showIconPackDialog = false
                            }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selectedIconPackPkg.isBlank(), onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("系统默认图标", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("原生应用图标，无额外外框", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (installedIconPacks.isEmpty()) {
                        Text(
                            "未检测到已安装的第三方图标包（支持 Nova / ADW / Lawnchair 图标包）。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(8.dp)
                        )
                    } else {
                        installedIconPacks.forEach { pack ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        IconPackManager.selectIconPack(context, pack.packageName)
                                        showIconPackDialog = false
                                    }
                                    .padding(horizontal = 8.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = selectedIconPackPkg == pack.packageName, onClick = null)
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(pack.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text(pack.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showIconPackDialog = false }) { Text("关闭") }
            }
        )
    }

    if (showPreUninstallDialog) {
        PreUninstallRestoreDialog(
            state = state,
            vm = vm,
            onDismiss = { showPreUninstallDialog = false }
        )
    }

    state.legacyImportPreview?.let { preview ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { vm.dismissLegacyImportPreview() },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("发现可迁移的旧配置", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("来源目录：${preview.sourceDir}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                NoctisCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("用户空间：${preview.detectedUsers.joinToString(", ") { if (it == 0) "主空间(0)" else "双开($it)" }}", style = MaterialTheme.typography.bodyMedium)
                        Text("• 智能冻结：${preview.smartFreezePkgs.size} 个", style = MaterialTheme.typography.bodySmall)
                        Text("• 按需自动解冻：${preview.enableOnLaunchPkgs.size} 个", style = MaterialTheme.typography.bodySmall)
                        Text("• 后台运行限制：${preview.bgRestrictPkgs.size} 个", style = MaterialTheme.typography.bodySmall)
                        Text("• 后台保护常驻：${preview.residentPkgs.size} 个", style = MaterialTheme.typography.bodySmall)
                        if (preview.remindingOpCodes.isNotEmpty()) {
                            Text("• 隐私提醒监控项：${preview.remindingOpCodes.size} 项", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Text("只读迁移，不会改动原有配置数据。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { vm.dismissLegacyImportPreview() },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("取消") }
                    Button(
                        onClick = { vm.confirmImportLegacyConfig() },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("确认导入") }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun RenderHomeWidgetCard(
    slot: RenderedHomeWidget,
    state: MainUiState,
    ov: SystemOverviewStats,
    animatedCpu: Int,
    animatedFrozen: Int,
    animatedRunning: Int,
    animatedBgRestrict: Int,
    activeFreezeCount: Int,
    frozenCount: Int,
    cpuHistory: List<Float>,
    heroAccent: Color,
    lanState: io.github.noctis.service.LanServerState,
    editMode: Boolean,
    contentLayer: GraphicsLayer?,
    onBoost: () -> Unit,
    onFreezeAll: () -> Unit,
    onOpenDrawer: () -> Unit,
    onNavigate: (FeatureRoute) -> Unit,
    onLongPress: (HomeWidgetId) -> Unit
) {
    val ext = LocalNoctisColors.current
    val cfg = state.config
    val full = slot.isFullWidth

    when (slot.id) {
        HomeWidgetId.SYSTEM_TELEMETRY -> {
            HeroTelemetryCard(
                ov = ov,
                animatedCpu = animatedCpu,
                cpuHistory = cpuHistory,
                heroAccent = heroAccent,
                busy = state.busy,
                enabled = !editMode,
                contentLayer = contentLayer,
                onClick = { onNavigate(FeatureRoute.PROCESS_MANAGE) },
                onLongClick = { onLongPress(HomeWidgetId.SYSTEM_TELEMETRY) }
            )
        }

        HomeWidgetId.QUICK_BOOST -> {
            val memFrac = if (ov.memTotalMb > 0) (ov.memAvailMb.toFloat() / ov.memTotalMb).coerceIn(0.08f, 1f) else null
            AdaptiveDashboardCard(
                isFullWidth = full,
                title = if (state.busy) "正在加速..." else "一键加速",
                subtitle = if (ov.memAvailMb > 0) "可用 ${RootProcessController.formatMemMb(ov.memAvailMb)} · 长按设置" else "释放后台内存 · 长按设置",
                metricText = if (ov.memAvailMb > 0) RootProcessController.formatMemMb(ov.memAvailMb) else "就绪",
                metricColor = ext.frost,
                icon = Icons.Outlined.RocketLaunch,
                iconTint = ext.frost,
                primaryProgress = memFrac,
                primaryBarColor = ext.frost,
                enabled = !editMode && !state.busy,
                contentLayer = contentLayer,
                onClick = onBoost,
                onLongClick = { onLongPress(HomeWidgetId.QUICK_BOOST) }
            )
        }

        HomeWidgetId.QUICK_FREEZE -> {
            val hasTargets = activeFreezeCount > 0
            // Pass State<Float>? so crystal rotation runs 100% in GPU graphicsLayer (0 recompositions/sec!)
            val crystalAngleState: State<Float>? = if (hasTargets || state.busy) {
                val infinite = rememberInfiniteTransition(label = "frost_crystal")
                infinite.animateFloat(
                    initialValue = 0f,
                    targetValue = 360f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 16_000, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart
                    ),
                    label = "frost_spin"
                )
            } else null
            val tintColor by animateColorAsState(
                targetValue = if (hasTargets) ext.frost else MaterialTheme.colorScheme.onSurfaceVariant,
                animationSpec = tween(260),
                label = "freeze_tint"
            )
            val freezeRatio = if (cfg.smartFreezePkgs.isEmpty()) null else (frozenCount.toFloat() / cfg.smartFreezePkgs.size)
            AdaptiveDashboardCard(
                isFullWidth = full,
                title = if (hasTargets) "冻结 $activeFreezeCount 个" else "均已冻结",
                subtitle = if (cfg.smartFreezePkgs.isNotEmpty()) "名单共 ${cfg.smartFreezePkgs.size} 个 · 长按策略" else "暂未添加冻结",
                metricText = "$animatedFrozen / ${cfg.smartFreezePkgs.size}",
                metricColor = if (hasTargets) ext.frost else MaterialTheme.colorScheme.onSurface,
                icon = Icons.Outlined.AcUnit,
                iconTint = tintColor,
                iconRotationState = crystalAngleState,
                primaryProgress = freezeRatio,
                primaryBarColor = ext.frost,
                enabled = !editMode && !state.busy,
                contentLayer = contentLayer,
                onClick = onFreezeAll,
                onLongClick = { onLongPress(HomeWidgetId.QUICK_FREEZE) }
            )
        }

        HomeWidgetId.QUICK_DRAWER -> {
            AdaptiveDashboardCard(
                isFullWidth = full,
                title = "冻结抽屉",
                subtitle = "${cfg.smartFreezePkgs.size} 个受管应用 · 点开秒醒",
                metricText = "${cfg.smartFreezePkgs.size}",
                metricColor = MaterialTheme.colorScheme.onSurface,
                icon = Icons.Outlined.Apps,
                iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                primaryProgress = null,
                primaryBarColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                enabled = !editMode,
                contentLayer = contentLayer,
                onClick = onOpenDrawer,
                onLongClick = { onLongPress(HomeWidgetId.QUICK_DRAWER) }
            )
        }

        HomeWidgetId.QUICK_PRESETS -> {
            val tplCount = 6 + cfg.customTemplates.size
            AdaptiveDashboardCard(
                isFullWidth = full,
                title = "优化预设",
                subtitle = "内置与自定义方案 · AI 导入",
                metricText = "${tplCount} 套",
                metricColor = MaterialTheme.colorScheme.onSurface,
                icon = Icons.Outlined.AutoAwesome,
                iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                primaryProgress = null,
                primaryBarColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                enabled = !editMode,
                contentLayer = contentLayer,
                onClick = { onNavigate(FeatureRoute.OPTIMIZE_PRESETS) },
                onLongClick = { onLongPress(HomeWidgetId.QUICK_PRESETS) }
            )
        }

        HomeWidgetId.STAT_FREEZE -> {
            val freezeRatio = if (cfg.smartFreezePkgs.isEmpty()) null else (frozenCount.toFloat() / cfg.smartFreezePkgs.size)
            AdaptiveDashboardCard(
                isFullWidth = full,
                title = "智能冻结",
                subtitle = if (activeFreezeCount > 0) "$activeFreezeCount 个运行待冻" else "名单已全部休眠",
                metricText = "$animatedFrozen / ${cfg.smartFreezePkgs.size}",
                metricColor = MaterialTheme.colorScheme.onSurface,
                icon = Icons.Outlined.AcUnit,
                iconTint = ext.frost,
                primaryProgress = freezeRatio,
                primaryBarColor = ext.frost,
                enabled = !editMode,
                contentLayer = contentLayer,
                onClick = { onNavigate(FeatureRoute.SMART_FREEZE) },
                onLongClick = { onLongPress(HomeWidgetId.STAT_FREEZE) }
            )
        }

        HomeWidgetId.STAT_PROCESS -> {
            val appActiveProcs = state.runningApps.count { !it.isNative }
            val nativeProcs = state.runningApps.count { it.isNative }
            val activeProcs = state.runningApps.size
            val cachedProcs = state.cachedApps.size
            val totalProcs = activeProcs + cachedProcs
            val procSubtitle = if (nativeProcs > 0) {
                "应用 $appActiveProcs · 原生 $nativeProcs · 缓存 $cachedProcs"
            } else {
                "活跃 $appActiveProcs · 缓存 $cachedProcs"
            }
            AdaptiveDashboardCard(
                isFullWidth = full,
                title = "运行进程",
                subtitle = procSubtitle,
                metricText = "$animatedRunning",
                metricColor = MaterialTheme.colorScheme.onSurface,
                icon = Icons.Outlined.Memory,
                iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                primaryProgress = if (totalProcs > 0) activeProcs.toFloat() / totalProcs else null,
                primaryBarColor = ext.frost,
                secondaryProgress = if (totalProcs > 0) cachedProcs.toFloat() / totalProcs else 0f,
                enabled = !editMode,
                contentLayer = contentLayer,
                onClick = { onNavigate(FeatureRoute.PROCESS_MANAGE) },
                onLongClick = { onLongPress(HomeWidgetId.STAT_PROCESS) }
            )
        }

        HomeWidgetId.STAT_BG_CONTROL -> {
            val totalRules = cfg.bgRestrictPkgs.size + cfg.startBlockPkgs.size + cfg.residentPkgs.size
            AdaptiveDashboardCard(
                isFullWidth = full,
                title = "后台治理",
                subtitle = "自启 ${cfg.startBlockPkgs.size} · 常驻 ${cfg.residentPkgs.size}",
                metricText = "$animatedBgRestrict",
                metricColor = MaterialTheme.colorScheme.onSurface,
                icon = Icons.Outlined.PauseCircleOutline,
                iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                primaryProgress = if (totalRules > 0) cfg.bgRestrictPkgs.size.toFloat() / totalRules else null,
                primaryBarColor = ext.frost,
                secondaryProgress = if (totalRules > 0) cfg.startBlockPkgs.size.toFloat() / totalRules else 0f,
                enabled = !editMode,
                contentLayer = contentLayer,
                onClick = { onNavigate(FeatureRoute.BG_CONTROL_HUB) },
                onLongClick = { onLongPress(HomeWidgetId.STAT_BG_CONTROL) }
            )
        }

        HomeWidgetId.STAT_VIRTUAL_GALLERY -> {
            val activeTempCount = remember(cfg.virtualGalleryTempItems) {
                cfg.virtualGalleryTempItems.count { it.isActive() }
            }
            AdaptiveDashboardCard(
                isFullWidth = full,
                title = "虚拟相册",
                subtitle = "${cfg.virtualGalleryAllowedFolders.size} 目录 · $activeTempCount 临时放行",
                metricText = if (cfg.virtualGalleryEnabled) "守护中" else "未开启",
                metricColor = if (cfg.virtualGalleryEnabled) ext.emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                icon = Icons.Outlined.Shield,
                iconTint = if (cfg.virtualGalleryEnabled) ext.emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                primaryProgress = null,
                primaryBarColor = ext.emerald,
                enabled = !editMode,
                contentLayer = contentLayer,
                onClick = { onNavigate(FeatureRoute.VIRTUAL_GALLERY) },
                onLongClick = { onLongPress(HomeWidgetId.STAT_VIRTUAL_GALLERY) }
            )
        }

        HomeWidgetId.STAT_CLIPBOARD -> {
            AdaptiveDashboardCard(
                isFullWidth = full,
                title = "剪贴板隐私",
                subtitle = if (cfg.clipboardGuardEnabled) {
                    "${cfg.clipboardPrivacyMode.label} · 禁读 ${cfg.clipboardBlockReadPkgs.size}"
                } else {
                    "白名单锁屏放行与隐私防护"
                },
                metricText = if (cfg.clipboardGuardEnabled) "白名单 ${cfg.clipboardWhitelistPkgs.size}" else "未开启",
                metricColor = if (cfg.clipboardGuardEnabled) ext.emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                icon = Icons.Outlined.ContentPaste,
                iconTint = if (cfg.clipboardGuardEnabled) ext.emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                primaryProgress = null,
                primaryBarColor = ext.emerald,
                enabled = !editMode,
                contentLayer = contentLayer,
                onClick = { onNavigate(FeatureRoute.CLIPBOARD_PRIVACY) },
                onLongClick = { onLongPress(HomeWidgetId.STAT_CLIPBOARD) }
            )
        }

        HomeWidgetId.STAT_TRAFFIC -> {
            val snap = state.trafficSnapshot
            val down = snap?.rxBytesPerSec ?: 0L
            val up = snap?.txBytesPerSec ?: 0L
            AdaptiveDashboardCard(
                isFullWidth = full,
                title = "流量悬浮窗",
                subtitle = if (snap != null) {
                    "今日 ${TrafficStatsFormatter.formatBytes(snap.todayTotalBytes)} · ↓${TrafficStatsFormatter.formatSpeed(down, true)}"
                } else "实时网速与流量榜",
                metricText = if (cfg.trafficOverlay.enabled) {
                    TrafficStatsFormatter.formatSpeed(down + up, compact = true)
                } else "已关闭",
                metricColor = if (cfg.trafficOverlay.enabled) ext.frost else MaterialTheme.colorScheme.onSurfaceVariant,
                icon = Icons.Outlined.Speed,
                iconTint = if (cfg.trafficOverlay.enabled) ext.frost else MaterialTheme.colorScheme.onSurfaceVariant,
                primaryProgress = null,
                primaryBarColor = ext.frost,
                enabled = !editMode,
                contentLayer = contentLayer,
                onClick = { onNavigate(FeatureRoute.TRAFFIC_MONITOR) },
                onLongClick = { onLongPress(HomeWidgetId.STAT_TRAFFIC) }
            )
        }

        HomeWidgetId.STAT_MEMORY_OPT -> {
            val autoOn = cfg.memAutoTrimOnScreenOff || cfg.memAutoCleanChildOnScreenOff
            AdaptiveDashboardCard(
                isFullWidth = full,
                title = "内存深度优化",
                subtitle = "温和瘦身 · 子进程清理 · ART",
                metricText = if (autoOn) "自动" else "手动",
                metricColor = if (autoOn) ext.emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                icon = Icons.Outlined.Memory,
                iconTint = if (autoOn) ext.emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                primaryProgress = null,
                primaryBarColor = if (autoOn) ext.emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                enabled = !editMode,
                contentLayer = contentLayer,
                onClick = { onNavigate(FeatureRoute.MEMORY_OPTIMIZER) },
                onLongClick = { onLongPress(HomeWidgetId.STAT_MEMORY_OPT) }
            )
        }

        HomeWidgetId.STAT_INSIGHTS -> {
            AdaptiveDashboardCard(
                isFullWidth = full,
                title = "行为洞察",
                subtitle = "纯本地习惯画像与掉电溯源",
                metricText = if (cfg.telemetryEnabled) "${cfg.telemetryRetentionDays}天" else "暂停",
                metricColor = if (cfg.telemetryEnabled) ext.frost else MaterialTheme.colorScheme.onSurfaceVariant,
                icon = Icons.Outlined.Insights,
                iconTint = if (cfg.telemetryEnabled) ext.frost else MaterialTheme.colorScheme.onSurfaceVariant,
                primaryProgress = null,
                primaryBarColor = ext.frost,
                enabled = !editMode,
                contentLayer = contentLayer,
                onClick = { onNavigate(FeatureRoute.BEHAVIOR_INSIGHTS) },
                onLongClick = { onLongPress(HomeWidgetId.STAT_INSIGHTS) }
            )
        }

        HomeWidgetId.STAT_LAN_SYNC -> {
            AdaptiveDashboardCard(
                isFullWidth = full,
                title = "局域网服务",
                subtitle = if (lanState.running) {
                    lanState.urls.firstOrNull()?.removePrefix("http://") ?: "端口 ${lanState.port}"
                } else "局域网 AI 读写配置接口",
                metricText = if (lanState.running) "运行中" else "未启动",
                metricColor = if (lanState.running) ext.emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                icon = Icons.Outlined.Lan,
                iconTint = if (lanState.running) ext.emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                primaryProgress = null,
                primaryBarColor = ext.emerald,
                enabled = !editMode,
                contentLayer = contentLayer,
                onClick = { onNavigate(FeatureRoute.LAN_SYNC) },
                onLongClick = { onLongPress(HomeWidgetId.STAT_LAN_SYNC) }
            )
        }
    }
}

private fun widgetIconFor(id: HomeWidgetId): ImageVector = when (id) {
    HomeWidgetId.SYSTEM_TELEMETRY -> Icons.Outlined.Memory
    HomeWidgetId.QUICK_BOOST -> Icons.Outlined.RocketLaunch
    HomeWidgetId.QUICK_FREEZE -> Icons.Outlined.AcUnit
    HomeWidgetId.QUICK_DRAWER -> Icons.Outlined.Apps
    HomeWidgetId.QUICK_PRESETS -> Icons.Outlined.AutoAwesome
    HomeWidgetId.STAT_FREEZE -> Icons.Outlined.AcUnit
    HomeWidgetId.STAT_PROCESS -> Icons.Outlined.Memory
    HomeWidgetId.STAT_BG_CONTROL -> Icons.Outlined.PauseCircleOutline
    HomeWidgetId.STAT_VIRTUAL_GALLERY -> Icons.Outlined.Shield
    HomeWidgetId.STAT_CLIPBOARD -> Icons.Outlined.ContentPaste
    HomeWidgetId.STAT_TRAFFIC -> Icons.Outlined.Speed
    HomeWidgetId.STAT_MEMORY_OPT -> Icons.Outlined.Memory
    HomeWidgetId.STAT_INSIGHTS -> Icons.Outlined.Insights
    HomeWidgetId.STAT_LAN_SYNC -> Icons.Outlined.Lan
}

/**
 * FlClash-style editable card frame:
 * - Lifted shadow & crisp highlight border while being dragged
 * - Top-left one-tap Half/Full width switch pill (when supported)
 * - Top-right circular remove badge (×)
 */
@Composable
private fun FlClashEditableCardFrame(
    editMode: Boolean,
    isDragging: Boolean,
    canToggleWidth: Boolean,
    isCurrentlyFullWidth: Boolean,
    canRemove: Boolean,
    onToggleWidth: () -> Unit,
    onRemove: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(modifier = Modifier.fillMaxWidth()) {
        content()

        if (editMode) {
            Surface(
                modifier = Modifier.matchParentSize(),
                shape = RoundedCornerShape(20.dp),
                color = if (isDragging) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                } else {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.04f)
                },
                border = BorderStroke(
                    width = if (isDragging) 1.6.dp else 1.dp,
                    color = if (isDragging) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
                    }
                ),
                shadowElevation = if (isDragging) 14.dp else 0.dp
            ) {}

            if (canToggleWidth && !isDragging) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.96f),
                    border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onToggleWidth)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = if (isCurrentlyFullWidth) Icons.Outlined.CloseFullscreen else Icons.Outlined.OpenInFull,
                            contentDescription = "切换尺寸",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = if (isCurrentlyFullWidth) "半宽" else "全宽",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (canRemove && !isDragging) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onRemove)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "移除卡片",
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Inline bottom "Add Widget" preview tile (FlClash style — tap directly to add to Home!).
 */
@Composable
private fun InlineAddWidgetTile(
    widgetId: HomeWidgetId,
    isFullWidth: Boolean,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalNoctisColors.current
    Box(modifier = modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isFullWidth) 72.dp else 76.dp)
                .clip(RoundedCornerShape(18.dp))
                .clickable(onClick = onAdd),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, ext.cardBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 13.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = widgetIconFor(widgetId),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = widgetId.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = widgetId.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(5.dp)
                .size(22.dp)
                .clip(CircleShape)
                .clickable(onClick = onAdd)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = "添加",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

/**
 * Dual-layout redesigned dashboard card:
 * - When [isFullWidth] is true: renders a spacious, balanced horizontal wide card (86.dp).
 * - When [isFullWidth] is false: renders a strictly equal-height square Bento card (126.dp).
 * Both modes share unified dark obsidian surface (zero confusing "selected" state).
 */
@Composable
private fun AdaptiveDashboardCard(
    isFullWidth: Boolean,
    title: String,
    subtitle: String,
    metricText: String,
    metricColor: Color,
    icon: ImageVector,
    iconTint: Color,
    primaryProgress: Float?,
    primaryBarColor: Color,
    enabled: Boolean,
    secondaryProgress: Float = 0f,
    iconRotationState: State<Float>? = null,
    contentLayer: GraphicsLayer? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val ext = LocalNoctisColors.current
    if (isFullWidth) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(86.dp)
                .noctisCardGesture(enabled = enabled, onClick = onClick, onLongClick = onLongClick),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(0.8.dp, ext.cardBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .recordToGraphicsLayer(contentLayer)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier
                            .size(22.dp)
                            .graphicsLayer { rotationZ = iconRotationState?.value ?: 0f }
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.width(86.dp)
                ) {
                    Text(
                        text = metricText,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.5.sp,
                            fontFeatureSettings = "tnum"
                        ),
                        color = metricColor,
                        maxLines = 1
                    )
                    if (primaryProgress != null) {
                        AnimatedBentoMetricBar(
                            primaryFraction = primaryProgress,
                            primaryColor = primaryBarColor,
                            secondaryFraction = secondaryProgress,
                            secondaryColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                            height = 5.dp
                        )
                    }
                }
            }
        }
    } else {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(128.dp)
                .noctisCardGesture(enabled = enabled, onClick = onClick, onLongClick = onLongClick),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(0.8.dp, ext.cardBorder)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .recordToGraphicsLayer(contentLayer)
                    .padding(15.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier
                                .size(19.dp)
                                .graphicsLayer { rotationZ = iconRotationState?.value ?: 0f }
                        )
                    }
                    Text(
                        text = metricText,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            fontFeatureSettings = "tnum"
                        ),
                        color = metricColor,
                        maxLines = 1
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    AnimatedContent(
                        targetState = title,
                        transitionSpec = {
                            (fadeIn(tween(180)) + slideInVertically { it / 2 })
                                .togetherWith(fadeOut(tween(140)) + slideOutVertically { -it / 2 })
                        },
                        label = "half_card_title"
                    ) { txt ->
                        Text(
                            text = txt,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.5.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (primaryProgress != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        AnimatedBentoMetricBar(
                            primaryFraction = primaryProgress,
                            primaryColor = primaryBarColor,
                            secondaryFraction = secondaryProgress,
                            secondaryColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                            height = 5.dp
                        )
                    }
                }
            }
        }
    }
}

/**
 * Clean, enlarged Hero Telemetry Card (no "系统引擎运行中" status strip clutter).
 */
@Composable
private fun HeroTelemetryCard(
    ov: SystemOverviewStats,
    animatedCpu: Int,
    cpuHistory: List<Float>,
    heroAccent: Color,
    busy: Boolean,
    enabled: Boolean,
    contentLayer: GraphicsLayer? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val ext = LocalNoctisColors.current
    AuroraGlassCard(
        primaryGlow = heroAccent,
        secondaryGlow = heroAccent,
        cornerRadius = 24.dp,
        pulseActive = busy,
        modifier = Modifier
            .fillMaxWidth()
            .noctisCardGesture(enabled = enabled, scaleDown = 0.98f, onClick = onClick, onLongClick = onLongClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .recordToGraphicsLayer(contentLayer)
                .padding(horizontal = 18.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            FlagshipOrbitalGauge(
                progress = (ov.memUsedPercent / 100f).coerceIn(0f, 1f),
                numericValue = if (ov.memTotalMb > 0) ov.memUsedPercent else null,
                centerLabel = "内存占用",
                accentColor = heroAccent,
                secondaryColor = heroAccent,
                size = 128.dp,
                strokeWidth = 9.5.dp,
                kineticPulse = busy
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "实时算力负载",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val cpuTint = if (animatedCpu >= 70) ext.rose else ext.emerald
                    Text(
                        text = "CPU $animatedCpu%",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = cpuTint
                    )
                }

                LiveTelemetrySparkline(
                    samples = cpuHistory,
                    accentColor = if (animatedCpu >= 70) ext.rose else ext.frost,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                )

                Text(
                    text = if (ov.memTotalMb > 0) {
                        "已用 ${RootProcessController.formatMemMb(ov.memUsedMb)} / ${RootProcessController.formatMemMb(ov.memTotalMb)} · 剩余 ${RootProcessController.formatMemMb(ov.memAvailMb)}"
                    } else {
                        "请在 LSPosed 启用 Noctis 并重启手机"
                    },
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (ov.swapEnabled) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "Swap 交换分区",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                            )
                            Text(
                                "${RootProcessController.formatMemMb(ov.swapUsedMb)} / ${RootProcessController.formatMemMb(ov.swapTotalMb)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        AnimatedBentoMetricBar(
                            primaryFraction = (ov.swapUsedPercent / 100f).coerceIn(0f, 1f),
                            primaryColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                            height = 5.dp
                        )
                    }
                }
            }
        }
    }
}
