package io.github.noctis.ui.theme

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sign
import kotlin.math.sin

/**
 * Extra bottom clearance inset for scrollable content (e.g. gesture bar on sub-pages).
 */
val LocalNoctisBottomInset = compositionLocalOf { 0.dp }

/**
 * Exact screen-space bounds, surface appearance & live GPU content layer of the tapped card
 * that launched a route transition.
 */
data class CardLaunchOrigin(
    val key: String,
    val rect: Rect,
    val cornerRadius: Dp = 20.dp,
    val containerColor: Color = Color.Unspecified,
    val contentLayer: GraphicsLayer? = null,
    val title: String = "",
    val subtitle: String = "",
    val icon: ImageVector? = null,
    val iconTint: Color = Color.Unspecified
)

/**
 * Callback provided by [NoctisRoot] so any clickable card can report its exact root bounds
 * and shared elements right before invoking navigation, driving the shared-element container transform.
 */
val LocalCardLaunchReporter = compositionLocalOf<((CardLaunchOrigin) -> Unit)?> { null }

/**
 * State holder of the card key currently airborne in a shared-element transition.
 * Read ONLY inside [Modifier.graphicsLayer] so hiding/showing the card causes ZERO recompositions!
 */
val LocalActiveExpandingCardKeyState = compositionLocalOf<State<String?>> {
    mutableStateOf(null)
}

/**
 * True while Layer 1 is scaled/dimmed behind an active overlay transition.
 * Cards must ignore onGloballyPositioned bounds updates while true so scaled coordinates
 * never overwrite their true 1:1 resting bounds.
 */
val LocalLayer1TransformActive = compositionLocalOf<State<Boolean>> {
    mutableStateOf(false)
}

/**
 * Records a card's exact interior into a hardware [GraphicsLayer] on draw without capturing the
 * outer Surface border/background, enabling pixel-exact, zero-shift container transforms.
 */
fun Modifier.recordToGraphicsLayer(layer: GraphicsLayer?): Modifier =
    if (layer == null) this
    else this.drawWithContent {
        if (!layer.isReleased) {
            layer.record {
                this@drawWithContent.drawContent()
            }
            drawLayer(layer)
        } else {
            drawContent()
        }
    }

/**
 * Per-page staggered reveal coordinator ("错峰出现"):
 * Cards hold cleanly at hidden pre-stagger state until [triggerReveal] fires right as
 * the container expansion starts, then cascade visibly via pure GPU graphicsLayer!
 */
class NoctisStaggerCoordinator(val sessionId: Int) {
    private var revealTriggeredAtMs: Long = 0L
    private var nextSlot: Int = 0
    val revealStarted = mutableStateOf(false)

    fun triggerReveal() {
        if (!revealStarted.value) {
            revealTriggeredAtMs = SystemClock.uptimeMillis()
            revealStarted.value = true
        }
    }

    fun claimSlotIfActive(): Int {
        if (revealStarted.value) {
            val elapsed = SystemClock.uptimeMillis() - revealTriggeredAtMs
            if (elapsed > 480L) return -1
        }
        val slot = nextSlot
        nextSlot++
        return if (slot <= 6) slot else -1
    }
}

val LocalNoctisStagger = compositionLocalOf<NoctisStaggerCoordinator?> { null }

/**
 * Tactile spring scale micro-interaction on press.
 */
fun Modifier.bounceClick(
    enabled: Boolean = true,
    scaleDown: Float = 0.97f,
    haptic: Boolean = false,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val hapticFeedback = LocalHapticFeedback.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) scaleDown else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "bounce_scale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled
        ) {
            if (haptic) hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }
}

/**
 * Unified clean card with crisp 0.75dp hairline border, consistent geometry,
 * and automatic staggered wave reveal when mounted inside an expanding sub-page.
 */
@Composable
fun NoctisCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 18.dp,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    borderColor: Color? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val ext = LocalNoctisColors.current
    val shape = RoundedCornerShape(cornerRadius)
    val stagger = LocalNoctisStagger.current
    val staggerSlot = remember(stagger?.sessionId) {
        stagger?.claimSlotIfActive() ?: -1
    }

    val revealModifier = if (stagger != null && staggerSlot >= 0) {
        val anim = remember(stagger.sessionId) { Animatable(0f) }
        val started = stagger.revealStarted.value
        LaunchedEffect(stagger.sessionId, started) {
            if (started) {
                delay(70L + staggerSlot * 52L)
                anim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = NoctisMotion.STAGGER_ITEM_MS,
                        easing = NoctisMotion.FlipEasing
                    )
                )
            }
        }
        Modifier.graphicsLayer {
            val p = anim.value
            val s = 0.91f + 0.09f * p
            scaleX = s
            scaleY = s
            translationY = (1f - p) * 32f * density
            alpha = p.coerceIn(0f, 1f)
        }
    } else {
        Modifier
    }

    val cardMod = if (onClick != null) {
        modifier
            .then(revealModifier)
            .clip(shape)
            .clickable(onClick = onClick)
    } else {
        modifier.then(revealModifier)
    }
    Surface(
        modifier = cardMod,
        shape = shape,
        color = containerColor,
        border = BorderStroke(0.75.dp, borderColor ?: ext.cardBorder),
        shadowElevation = if (ext.isDark || containerColor.alpha < 0.99f) 0.dp else 0.5.dp
    ) {
        Column(content = content)
    }
}

/**
 * Subtle hairline divider aligned with Noctis cards.
 */
@Composable
fun NoctisDivider(
    modifier: Modifier = Modifier,
    insetStart: Dp = 0.dp
) {
    HorizontalDivider(
        modifier = modifier.padding(start = insetStart),
        thickness = 0.6.dp,
        color = LocalNoctisColors.current.subtleDivider
    )
}

/**
 * Clean switch setting row for use inside NoctisCard or BottomSheets.
 */
@Composable
fun NoctisSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.primary
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(iconTint.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = iconTint, modifier = Modifier.size(18.dp))
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/**
 * Clean navigation/action row with optional icon, summary value, and chevron.
 */
@Composable
fun NoctisActionRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailingText: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    showChevron: Boolean = true
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(iconTint.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = iconTint, modifier = Modifier.size(18.dp))
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (!trailingText.isNullOrBlank()) {
            Text(
                text = trailingText,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (showChevron) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Compact toggle pill button matching NoctisSearchBar height (44.dp),
 * used for "系统" or "排序" next to the search bar.
 */
@Composable
fun NoctisTogglePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    val ext = LocalNoctisColors.current
    val haptic = LocalHapticFeedback.current
    Surface(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(22.dp))
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        shape = RoundedCornerShape(22.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            0.7.dp,
            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else ext.cardBorder
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

/**
 * Global elastic spring overscroll container:
 * - Updates overscroll offset SYNCHRONOUSLY in nested-scroll callbacks (zero async snapTo race).
 * - NEVER suspends inside onPreFling / onPostFling so LazyColumn.isScrollInProgress ends immediately
 *   and the very first tap on any list item ALWAYS registers (never swallowed as "stop fling").
 * - Yields cleanly to child PullToRefreshBox (ignores frames where consumed.y != 0f or top pull when disabled).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NoctisSpringOverscrollBox(
    modifier: Modifier = Modifier,
    maxOverscrollDp: Dp = 52.dp,
    enableTopOverscroll: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val scope = rememberCoroutineScope()
    val maxPx = with(LocalDensity.current) { maxOverscrollDp.toPx() }
    val overscrollPxState = remember { mutableFloatStateOf(0f) }
    var reboundJob by remember { mutableStateOf<Job?>(null) }

    fun triggerRebound() {
        val start = overscrollPxState.floatValue
        if (abs(start) < 0.5f) {
            overscrollPxState.floatValue = 0f
            return
        }
        reboundJob?.cancel()
        reboundJob = scope.launch {
            animate(
                initialValue = start,
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.90f, stiffness = 560f)
            ) { value, _ ->
                overscrollPxState.floatValue = value
            }
            overscrollPxState.floatValue = 0f
        }
    }

    val connection = remember(maxPx, enableTopOverscroll) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                val cur = overscrollPxState.floatValue
                if (cur == 0f) return Offset.Zero
                // Cancel any active rebound immediately when the user touches & drags again
                reboundJob?.cancel()
                reboundJob = null
                // Pull smoothly back toward 0 when reversing direction while overscrolled
                if ((cur > 0f && available.y < 0f) || (cur < 0f && available.y > 0f)) {
                    val next = if (cur > 0f) {
                        (cur + available.y).coerceAtLeast(0f)
                    } else {
                        (cur + available.y).coerceAtMost(0f)
                    }
                    val consumedY = next - cur
                    overscrollPxState.floatValue = next
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                // Yield completely if a child scrollable or PullToRefreshBox already consumed vertical scroll
                if (consumed.y != 0f) return Offset.Zero
                if (abs(available.y) < 0.5f || abs(available.y) <= abs(available.x)) return Offset.Zero
                // Respect screens that own top pull-to-refresh so top overscroll never fights PullToRefreshBox
                if (!enableTopOverscroll && available.y > 0f && overscrollPxState.floatValue <= 0f) {
                    return Offset.Zero
                }
                reboundJob?.cancel()
                reboundJob = null
                val cur = overscrollPxState.floatValue
                val resistance = 1f / (1f + (abs(cur) / (maxPx * 0.5f)))
                val dampedDelta = available.y * 0.42f * resistance
                val minY = -maxPx
                val maxY = if (enableTopOverscroll) maxPx else 0f
                overscrollPxState.floatValue = (cur + dampedDelta).coerceIn(minY, maxY)
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                // Non-blocking fire-and-forget rebound so Scrollable immediately clears isScrollInProgress!
                if (overscrollPxState.floatValue != 0f) {
                    triggerRebound()
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (overscrollPxState.floatValue != 0f) {
                    triggerRebound()
                }
                return Velocity.Zero
            }
        }
    }

    CompositionLocalProvider(LocalOverscrollConfiguration provides null) {
        Box(
            modifier = modifier
                .nestedScroll(connection)
                .graphicsLayer { translationY = overscrollPxState.floatValue },
            content = content
        )
    }
}

data class UniformChipItem(
    val label: String,
    val selected: Boolean = false,
    val accent: Color? = null,
    val trailingClose: Boolean = false,
    val onClick: () -> Unit
)

/**
 * Strictly equal-width, uniform-height chip grid replacing jagged FlowRow chip groups app-wide.
 */
@Composable
fun NoctisUniformChipGrid(
    items: List<UniformChipItem>,
    columns: Int = 3,
    modifier: Modifier = Modifier,
    itemHeight: Dp = 36.dp,
    spacing: Dp = 8.dp
) {
    if (items.isEmpty()) return
    val ext = LocalNoctisColors.current
    val haptic = LocalHapticFeedback.current
    val cols = columns.coerceIn(1, 6)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing)
    ) {
        items.chunked(cols).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing)
            ) {
                rowItems.forEach { item ->
                    val activeTint = item.accent ?: MaterialTheme.colorScheme.primary
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(itemHeight)
                            .clip(RoundedCornerShape(11.dp))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                item.onClick()
                            },
                        shape = RoundedCornerShape(11.dp),
                        color = if (item.selected) {
                            activeTint.copy(alpha = if (ext.isDark) 0.20f else 0.14f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        border = BorderStroke(
                            width = if (item.selected) 0.9.dp else 0.6.dp,
                            color = if (item.selected) activeTint.copy(alpha = 0.50f) else ext.cardBorder
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (item.selected) FontWeight.SemiBold else FontWeight.Medium,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = if (item.selected) activeTint else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                            if (item.trailingClose) {
                                Spacer(Modifier.width(3.dp))
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = null,
                                    tint = activeTint,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                    }
                }
                repeat(cols - rowItems.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * Strictly equal-width, uniform-height read-only tag/metric grid (zero jagged FlowRow wrapping).
 */
@Composable
fun NoctisUniformTagGrid(
    tags: List<Pair<String, Color>>,
    columns: Int = 3,
    modifier: Modifier = Modifier,
    itemHeight: Dp = 28.dp,
    spacing: Dp = 6.dp
) {
    if (tags.isEmpty()) return
    val cols = columns.coerceIn(1, 5)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing)
    ) {
        tags.chunked(cols).forEach { rowTags ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing)
            ) {
                rowTags.forEach { (text, tint) ->
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(itemHeight),
                        shape = RoundedCornerShape(9.dp),
                        color = tint.copy(alpha = 0.13f)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = text,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Medium,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = tint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                repeat(cols - rowTags.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * Equal-width single-row compact mode selector for per-app mode selection (2 to 4 options).
 * Prevents messy uneven FlowRow wrapping on app cards.
 */
@Composable
fun NoctisInlineOptionRow(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (options.isEmpty()) return
    val ext = LocalNoctisColors.current
    val safeIndex = selectedIndex.coerceIn(0, options.lastIndex)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        options.forEachIndexed { idx, label ->
            val selected = idx == safeIndex
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { if (!selected) onSelect(idx) },
                shape = RoundedCornerShape(10.dp),
                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(
                    0.6.dp,
                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else ext.cardBorder
                )
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Clean centered empty state message with optional icon.
 */
@Composable
fun NoctisEmptyState(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Unified Noctis nonlinear motion system (FlClash-inspired fluid deceleration & 3D perspective flip).
 */
object NoctisMotion {
    /** Fast launch with silky nonlinear deceleration */
    val NonlinearEasing = CubicBezierEasing(0.20f, 1f, 0.32f, 1f)
    /** Pronounced nonlinear curve for card reveals */
    val FlipEasing = CubicBezierEasing(0.16f, 1f, 0.30f, 1f)
    const val TAB_SLIDE_MS = 240
    const val CARD_FLIP_MS = 320
    const val STAGGER_ITEM_MS = 360

    fun <T> pressSpring() = spring<T>(
        dampingRatio = 0.80f,
        stiffness = 460f
    )

    /** Fluid, tightly controlled spring for card container expand (sub-pixel settle, zero jitter) */
    fun expandSpring() = spring<Float>(
        dampingRatio = 0.92f,
        stiffness = 340f,
        visibilityThreshold = 0.001f
    )

    /** Rock-solid critically damped shrink-back spring (ZERO overshoot, ZERO wobble, sub-pixel landing) */
    fun collapseSpring() = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 500f,
        visibilityThreshold = 0.001f
    )
}

/**
 * Unified tactile card gesture: supports both single tap (primary action) and long press (secondary settings),
 * with consistent spring micro-compression and haptic feedback.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.noctisCardGesture(
    enabled: Boolean = true,
    scaleDown: Float = 0.965f,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val hapticFeedback = LocalHapticFeedback.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) scaleDown else 1f,
        animationSpec = NoctisMotion.pressSpring(),
        label = "card_press_scale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .combinedClickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
            onLongClick = onLongClick?.let { longCb ->
                {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                    longCb()
                }
            }
        )
}

/**
 * Nonlinear 3D flip card reveal & trigger impulse:
 * - On card open/appearance: flips smoothly from -18° rotationX to 0° with realistic camera perspective.
 * - Whenever [flipPulse] increments (e.g. clicking an action card): plays a crisp nonlinear 3D flip impulse.
 */
@Composable
fun NoctisFlipCardEntrance(
    index: Int,
    modifier: Modifier = Modifier,
    flipPulse: Int = 0,
    content: @Composable () -> Unit
) {
    val openAnim = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (index > 0) delay((index.coerceAtMost(6)) * 24L)
        openAnim.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = NoctisMotion.CARD_FLIP_MS, easing = NoctisMotion.FlipEasing)
        )
    }

    val impulseRotY = remember { Animatable(0f) }
    LaunchedEffect(flipPulse) {
        if (flipPulse > 0) {
            impulseRotY.snapTo(0f)
            impulseRotY.animateTo(
                targetValue = 12f,
                animationSpec = tween(durationMillis = 100, easing = NoctisMotion.NonlinearEasing)
            )
            impulseRotY.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.68f, stiffness = 420f)
            )
        }
    }

    Box(
        modifier = modifier.graphicsLayer {
            val p = openAnim.value
            cameraDistance = 16f * density
            rotationX = (1f - p) * -6f
            rotationY = impulseRotY.value
            val s = 0.955f + 0.045f * p
            scaleX = s
            scaleY = s
            translationY = (1f - p) * 14f * density
            alpha = p.coerceIn(0f, 1f)
        }
    ) {
        content()
    }
}

/**
 * Subtle staggered fade + rise reveal for primary dashboard cards (delegates to unified nonlinear flip reveal).
 */
@Composable
fun StaggeredEntrance(
    index: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    NoctisFlipCardEntrance(index = index, modifier = modifier, content = content)
}

/**
 * Animated 240-degree circular gauge with seam-free rotated sweep gradient.
 */
@Composable
fun AnimatedArcGauge(
    progress: Float,
    centerValue: String,
    centerLabel: String,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    numericValue: Int? = null,
    valueSuffix: String = "%",
    size: Dp = 90.dp,
    strokeWidth: Dp = 8.5.dp
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 220f),
        label = "arc_gauge"
    )
    val animatedAccent by animateColorAsState(
        targetValue = accentColor,
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "arc_color"
    )
    val animatedNumber by animateIntAsState(
        targetValue = numericValue ?: 0,
        animationSpec = tween(380, easing = FastOutSlowInEasing),
        label = "arc_number"
    )
    val displayValue = if (numericValue != null) "$animatedNumber$valueSuffix" else centerValue
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest

    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(size)) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx * 0.95f
            val arcSize = Size(this.size.width - inset * 2f, this.size.height - inset * 2f)
            val topLeft = Offset(inset, inset)
            val sweepTotal = 240f
            val activeSweep = sweepTotal * animatedProgress

            rotate(degrees = 150f, pivot = center) {
                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = sweepTotal,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )

                if (activeSweep > 0.8f) {
                    drawArc(
                        color = animatedAccent.copy(alpha = 0.14f),
                        startAngle = 0f,
                        sweepAngle = activeSweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx * 1.75f, cap = StrokeCap.Round)
                    )

                    drawArc(
                        brush = Brush.sweepGradient(
                            0.0f to animatedAccent.copy(alpha = 0.55f),
                            0.45f to animatedAccent.copy(alpha = 0.92f),
                            1.0f to animatedAccent
                        ),
                        startAngle = 0f,
                        sweepAngle = activeSweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )

                    val radius = arcSize.width / 2f
                    val endRad = activeSweep * (PI.toFloat() / 180f)
                    val tipOffset = Offset(
                        x = center.x + cos(endRad) * radius,
                        y = center.y + sin(endRad) * radius
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.85f),
                        radius = strokePx * 0.22f,
                        center = tipOffset
                    )
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = displayValue,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    fontFeatureSettings = "tnum"
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = centerLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Unified spring-gliding segmented pill selector. Use at most ONE per screen.
 */
@Composable
fun NoctisSegmentedControl(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    val ext = LocalNoctisColors.current
    val haptic = LocalHapticFeedback.current
    val safeIndex = selectedIndex.coerceIn(0, items.lastIndex)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.6.dp, ext.cardBorder)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.dp)
        ) {
            val segmentWidth = maxWidth / items.size
            val indicatorOffset by animateDpAsState(
                targetValue = segmentWidth * safeIndex,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 480f),
                label = "segment_slide"
            )

            Surface(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(segmentWidth)
                    .fillMaxHeight(),
                shape = RoundedCornerShape(11.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
            ) {}

            Row(modifier = Modifier.fillMaxSize()) {
                items.forEachIndexed { index, label ->
                    val selected = index == safeIndex
                    val textColor by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = tween(160),
                        label = "segment_text"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(11.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                if (index != safeIndex) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(index)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                fontFeatureSettings = "tnum"
                            ),
                            color = textColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * Live breathing indicator dot for active kernel status.
 */
@Composable
fun BreathingStatusDot(
    active: Boolean,
    activeColor: Color = LocalNoctisColors.current.emerald,
    inactiveColor: Color = MaterialTheme.colorScheme.outline
) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val pulseScale by transition.animateFloat(
        initialValue = 0.9f,
        targetValue = 1.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_scale"
    )
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_alpha"
    )

    Box(modifier = Modifier.size(16.dp), contentAlignment = Alignment.Center) {
        if (active) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .graphicsLayer {
                        scaleX = pulseScale
                        scaleY = pulseScale
                        alpha = pulseAlpha
                    }
                    .clip(CircleShape)
                    .background(activeColor)
            )
        }
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (active) activeColor else inactiveColor)
        )
    }
}

/**
 * Shimmering skeleton displayed during initial cold-start data load.
 */
@Composable
fun NoctisHomeSkeleton(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val shift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_shift"
    )
    val base = MaterialTheme.colorScheme.surfaceContainerLow
    val highlight = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f)
    val brush = Brush.linearGradient(
        colors = listOf(base, highlight, base),
        start = Offset(shift - 320f, 0f),
        end = Offset(shift, 220f)
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(172.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(brush)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(brush)
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(brush)
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(164.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(brush)
        )
    }
}

/**
 * Unified sleek pill search bar used across every screen.
 */
@Composable
fun NoctisSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    inputModifier: Modifier = Modifier
) {
    val ext = LocalNoctisColors.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.6.dp, ext.cardBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = keyboardOptions,
                    keyboardActions = keyboardActions,
                    modifier = inputModifier.fillMaxWidth()
                )
            }
            AnimatedVisibility(
                visible = query.isNotEmpty(),
                enter = fadeIn() + scaleIn(),
                exit = fadeOut() + scaleOut()
            ) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "清除",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
    }
}

/**
 * Compact tinted status pill with crisp contrast and tabular numerals.
 */
@Composable
fun NoctisPillBadge(
    text: String,
    tint: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = tint.copy(alpha = 0.14f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum"
            ),
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

/**
 * Clean section title row with optional trailing action text.
 */
@Composable
fun NoctisSectionHeader(
    title: String,
    trailingText: String? = null,
    onTrailingClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!trailingText.isNullOrBlank() && onTrailingClick != null) {
            Text(
                text = trailingText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onTrailingClick)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

/**
 * Clean obsidian hero container:
 * Solid refined surface with crisp hairline border and subtle active state highlight (no rainbow glow blobs).
 */
@Composable
fun AuroraGlassCard(
    primaryGlow: Color,
    secondaryGlow: Color,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    pulseActive: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val ext = LocalNoctisColors.current
    val shape = RoundedCornerShape(cornerRadius)
    val baseColor = if (ext.isDark) MaterialTheme.colorScheme.surfaceContainerLow else Color.White
    val borderColor by animateColorAsState(
        targetValue = if (pulseActive) primaryGlow.copy(alpha = 0.45f) else ext.cardBorder,
        animationSpec = tween(260, easing = FastOutSlowInEasing),
        label = "hero_border"
    )

    Surface(
        modifier = modifier,
        shape = shape,
        color = baseColor,
        border = BorderStroke(0.9.dp, borderColor),
        shadowElevation = if (ext.isDark) 0.dp else 1.5.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

/**
 * Precision 250-degree orbital telemetry dial with calibrated micro-ticks, ambient halo,
 * traveling specular sweep, kinetic boost pulse ring, and smooth rolling counter.
 */
@Composable
fun FlagshipOrbitalGauge(
    progress: Float,
    numericValue: Int?,
    centerLabel: String,
    accentColor: Color,
    secondaryColor: Color = accentColor,
    size: Dp = 114.dp,
    strokeWidth: Dp = 9.5.dp,
    kineticPulse: Boolean = false
) {
    val ext = LocalNoctisColors.current
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 190f),
        label = "orbital_progress"
    )
    val animatedAccent by animateColorAsState(
        targetValue = accentColor,
        animationSpec = tween(420, easing = FastOutSlowInEasing),
        label = "orbital_accent"
    )
    val animatedSecondary by animateColorAsState(
        targetValue = secondaryColor,
        animationSpec = tween(420, easing = FastOutSlowInEasing),
        label = "orbital_secondary"
    )
    val animatedNumber by animateIntAsState(
        targetValue = numericValue ?: 0,
        animationSpec = tween(460, easing = FastOutSlowInEasing),
        label = "orbital_number"
    )

    val infinite = rememberInfiniteTransition(label = "orbital_motion")
    val glintPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbital_glint"
    )
    val radarPhase = if (kineticPulse) {
        val radarInfinite = rememberInfiniteTransition(label = "orbital_radar_tx")
        radarInfinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "orbital_radar"
        ).value
    } else 0f

    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = if (ext.isDark) 0.72f else 0.90f)
    val tickColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (ext.isDark) 0.22f else 0.20f)

    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(size)) {
            val strokePx = strokeWidth.toPx()
            val outerTickInset = 2.dp.toPx()
            val arcInset = strokePx * 1.15f + 5.dp.toPx()
            val arcSize = Size(this.size.width - arcInset * 2f, this.size.height - arcInset * 2f)
            val topLeft = Offset(arcInset, arcInset)
            val sweepTotal = 250f
            val activeSweep = sweepTotal * animatedProgress

            // Kinetic radar wave when boost/freeze is running
            if (kineticPulse) {
                val r = (this.size.minDimension * 0.34f) + (this.size.minDimension * 0.17f * radarPhase)
                drawCircle(
                    color = animatedAccent.copy(alpha = (1f - radarPhase) * 0.42f),
                    radius = r,
                    center = center,
                    style = Stroke(width = 2.dp.toPx())
                )
            }

            // Clean solid-accent active arc (no multi-color halo noise)
            rotate(degrees = 145f, pivot = center) {
                val tickCount = 25
                val outerR = this.size.minDimension / 2f - outerTickInset
                for (i in 0..tickCount) {
                    val frac = i / tickCount.toFloat()
                    val deg = frac * sweepTotal
                    val rad = deg * (PI.toFloat() / 180f)
                    val isMajor = i % 5 == 0
                    val len = if (isMajor) 3.8.dp.toPx() else 2.dp.toPx()
                    val activeTick = frac <= animatedProgress + 0.01f
                    val color = if (activeTick) animatedAccent.copy(alpha = if (isMajor) 0.68f else 0.36f) else tickColor
                    drawLine(
                        color = color,
                        start = Offset(center.x + cos(rad) * (outerR - len), center.y + sin(rad) * (outerR - len)),
                        end = Offset(center.x + cos(rad) * outerR, center.y + sin(rad) * outerR),
                        strokeWidth = if (isMajor) 1.4.dp.toPx() else 1.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                // Base background track
                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = sweepTotal,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )

                if (activeSweep > 1f) {
                    drawArc(
                        color = animatedAccent,
                        startAngle = 0f,
                        sweepAngle = activeSweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )
                }
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = if (numericValue != null) "$animatedNumber" else "--",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp,
                        lineHeight = 26.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (numericValue != null) {
                    Text(
                        text = "%",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 3.dp, start = 1.dp)
                    )
                }
            }
            Text(
                text = centerLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Smooth real-time cubic Bezier area sparkline with glowing live endpoint dot.
 * Ideal for live CPU / load telemetry in the hero card.
 */
@Composable
fun LiveTelemetrySparkline(
    samples: List<Float>,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val ext = LocalNoctisColors.current
    val animAccent by animateColorAsState(
        targetValue = accentColor,
        animationSpec = tween(360),
        label = "spark_accent"
    )
    val infinite = rememberInfiniteTransition(label = "spark_dot")
    val dotPulse by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 2.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spark_dot_scale"
    )
    val dotAlpha by infinite.animateFloat(
        initialValue = 0.55f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spark_dot_alpha"
    )

    val safePoints = remember(samples) {
        when {
            samples.isEmpty() -> listOf(0.12f, 0.14f, 0.12f, 0.15f)
            samples.size == 1 -> listOf(samples[0], samples[0], samples[0], samples[0])
            else -> samples
        }
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 4f || h <= 4f) return@Canvas

        val padY = 5.dp.toPx()
        val padRight = 6.dp.toPx()
        val usableW = (w - padRight).coerceAtLeast(1f)
        val usableH = (h - padY * 2f).coerceAtLeast(1f)
        val stepX = usableW / (safePoints.size - 1).coerceAtLeast(1)

        // Subtle baseline grid line
        drawLine(
            color = animAccent.copy(alpha = if (ext.isDark) 0.10f else 0.12f),
            start = Offset(0f, h - padY),
            end = Offset(usableW, h - padY),
            strokeWidth = 0.8.dp.toPx()
        )

        val coords = safePoints.mapIndexed { idx, v ->
            val clamped = v.coerceIn(0.03f, 1f)
            Offset(
                x = idx * stepX,
                y = padY + usableH * (1f - clamped)
            )
        }

        val linePath = Path().apply {
            moveTo(coords.first().x, coords.first().y)
            for (i in 0 until coords.lastIndex) {
                val p0 = coords[i]
                val p1 = coords[i + 1]
                val midX = (p0.x + p1.x) / 2f
                cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
            }
        }

        val fillPath = Path().apply {
            addPath(linePath)
            lineTo(coords.last().x, h)
            lineTo(coords.first().x, h)
            close()
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    animAccent.copy(alpha = if (ext.isDark) 0.28f else 0.20f),
                    animAccent.copy(alpha = 0.02f),
                    Color.Transparent
                ),
                startY = padY,
                endY = h
            )
        )

        drawPath(
            path = linePath,
            color = animAccent,
            style = Stroke(
                width = 2.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )

        val last = coords.last()
        drawCircle(
            color = animAccent.copy(alpha = dotAlpha),
            radius = 3.2.dp.toPx() * dotPulse,
            center = last
        )
        drawCircle(
            color = animAccent,
            radius = 3.dp.toPx(),
            center = last
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.9f),
            radius = 1.2.dp.toPx(),
            center = last
        )
    }
}

/**
 * Smooth spring-animated micro-visualizer bar for Bento metric cards (supports 1 or 2 segments).
 */
@Composable
fun AnimatedBentoMetricBar(
    primaryFraction: Float,
    primaryColor: Color,
    modifier: Modifier = Modifier,
    secondaryFraction: Float = 0f,
    secondaryColor: Color = Color.Transparent,
    height: Dp = 5.dp
) {
    val ext = LocalNoctisColors.current
    val animPrimary by animateFloatAsState(
        targetValue = primaryFraction.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 260f),
        label = "bento_bar_1"
    )
    val animSecondary by animateFloatAsState(
        targetValue = secondaryFraction.coerceIn(0f, (1f - animPrimary).coerceAtLeast(0f)),
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 260f),
        label = "bento_bar_2"
    )
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = if (ext.isDark) 0.85f else 0.95f)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(50))
    ) {
        val r = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(color = trackColor, cornerRadius = r)
        val w1 = size.width * animPrimary
        if (w1 > 1f) {
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(primaryColor.copy(alpha = 0.72f), primaryColor)
                ),
                size = Size(w1, size.height),
                cornerRadius = r
            )
        }
        val w2 = size.width * animSecondary
        if (w2 > 1f && secondaryColor.alpha > 0f) {
            val gap = if (w1 > 1f) 2.dp.toPx() else 0f
            val startX = (w1 + gap).coerceAtMost(size.width)
            val drawW = (w2 - gap).coerceAtLeast(0f).coerceAtMost(size.width - startX)
            if (drawW > 1f) {
                drawRoundRect(
                    color = secondaryColor,
                    topLeft = Offset(startX, 0f),
                    size = Size(drawW, size.height),
                    cornerRadius = r
                )
            }
        }
    }
}
