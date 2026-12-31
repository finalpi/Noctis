package io.github.noctis.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.noctis.ui.AppIconImage
import io.github.noctis.ui.theme.LocalNoctisColors
import io.github.noctis.ui.theme.NoctisPillBadge

/**
 * Curated PassMark-inspired vibrant categorical bar palette.
 * High clarity in both light and obsidian dark themes with ZERO background track.
 */
private val TRAFFIC_RANK_BAR_PALETTE = listOf(
    Color(0xFF9C27B0), // Violet Purple
    Color(0xFFCC7E3B), // Warm Bronze
    Color(0xFFD4AF37), // Gold
    Color(0xFF43A047), // Emerald Green
    Color(0xFF4FC3F7), // Sky Blue
    Color(0xFFAB47BC), // Orchid
    Color(0xFFCA7B80), // Dusty Coral
    Color(0xFFE5B869), // Sand Amber
    Color(0xFF4E79E8), // Royal Blue
    Color(0xFF26A69A)  // Teal
)

data class TrafficRankEntry(
    val key: String,
    val packageName: String,
    val label: String,
    val userId: Int = 0,
    val isSystem: Boolean = false,
    val isFrozen: Boolean = false,
    val metricValue: Long,
    val metricText: String,
    val detailLines: List<String>,
    val badgeText: String? = null,
    val badgeAmber: Boolean = false,
    val canManage: Boolean = false,
    val freezeActionLabel: String = "冻结",
    val onForceStop: (() -> Unit)? = null,
    val onFreezeAction: (() -> Unit)? = null
)

/**
 * Automatically expands [visibleLimit] by [pageSize] when the user scrolls near the bottom
 * of [listState], while strictly keeping the initial view capped at the first 10 items until scrolled.
 */
@Composable
fun RememberScrollPaginationEffect(
    listState: LazyListState,
    totalCount: Int,
    visibleLimit: Int,
    pageSize: Int = 10,
    onLoadMore: (Int) -> Unit
) {
    val shouldLoadMore by remember(totalCount, visibleLimit) {
        derivedStateOf {
            if (visibleLimit >= totalCount) return@derivedStateOf false
            val layout = listState.layoutInfo
            val totalItems = layout.totalItemsCount
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            val userHasScrolled = listState.isScrollInProgress ||
                listState.firstVisibleItemIndex > 0 ||
                listState.firstVisibleItemScrollOffset > 36
            userHasScrolled && totalItems > 0 && lastVisible >= totalItems - 2
        }
    }
    LaunchedEffect(shouldLoadMore, visibleLimit, totalCount) {
        if (shouldLoadMore && visibleLimit < totalCount) {
            onLoadMore((visibleLimit + pageSize).coerceAtMost(totalCount))
        }
    }
}

/**
 * Emits a unified PassMark-style horizontal bar chart ranking table into a [LazyListScope]:
 * - Aligned header row (`应用` | `流量对比` | `用量`)
 * - Compact rows with rotating chevron, app icon + name, solid colorful rounded bar (NO grey track!),
 *   and right-aligned bold tabular metric
 * - Tapping any row expands inline details and quick stop/freeze actions
 * - Clean pagination footer when more items exist beyond the currently displayed slice
 */
fun LazyListScope.trafficBarRankingTable(
    keyPrefix: String,
    entries: List<TrafficRankEntry>,
    totalEntriesCount: Int,
    maxMetricValue: Long,
    metricColumnTitle: String,
    valueColumnTitle: String,
    expandedKey: String?,
    onToggleExpand: (String) -> Unit,
    onLoadMoreClick: () -> Unit
) {
    val safeMax = maxMetricValue.coerceAtLeast(1L)
    val hasMore = entries.size < totalEntriesCount

    item(key = "${keyPrefix}_table_header") {
        TrafficRankTableHeader(
            metricColumnTitle = metricColumnTitle,
            valueColumnTitle = valueColumnTitle
        )
    }

    items(entries.size, key = { idx -> "${keyPrefix}_${entries[idx].key}" }) { idx ->
        val entry = entries[idx]
        val isLastItem = idx == entries.lastIndex && !hasMore && totalEntriesCount <= 10
        TrafficRankBarRow(
            index = idx,
            entry = entry,
            maxMetricValue = safeMax,
            expanded = expandedKey == entry.key,
            isBottomRow = isLastItem,
            onToggleExpand = { onToggleExpand(entry.key) }
        )
    }

    if (hasMore) {
        item(key = "${keyPrefix}_load_more") {
            TrafficRankTableFooter(
                text = "已展示前 ${entries.size} / $totalEntriesCount 项 · 下滑或点击加载更多 (+10)",
                clickable = true,
                onClick = onLoadMoreClick
            )
        }
    } else if (totalEntriesCount > 10) {
        item(key = "${keyPrefix}_end_footer") {
            TrafficRankTableFooter(
                text = "已展示全部 $totalEntriesCount 项",
                clickable = false,
                onClick = {}
            )
        }
    }
}

@Composable
private fun TrafficRankTableHeader(
    metricColumnTitle: String,
    valueColumnTitle: String
) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val topShape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = topShape,
        color = cs.surfaceContainerHigh,
        border = BorderStroke(0.7.dp, ext.cardBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "应用",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = cs.onSurfaceVariant,
                modifier = Modifier.width(116.dp)
            )
            Text(
                text = metricColumnTitle,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = cs.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = valueColumnTitle,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.width(66.dp)
            )
        }
    }
}

@Composable
private fun TrafficRankBarRow(
    index: Int,
    entry: TrafficRankEntry,
    maxMetricValue: Long,
    expanded: Boolean,
    isBottomRow: Boolean,
    onToggleExpand: () -> Unit
) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val rawFrac = if (entry.metricValue <= 0L) {
        0f
    } else {
        (entry.metricValue.toFloat() / maxMetricValue.toFloat()).coerceIn(0.06f, 1f)
    }
    val animFrac by animateFloatAsState(
        targetValue = rawFrac,
        animationSpec = tween(durationMillis = 360),
        label = "rank_bar_frac"
    )
    val chevronRot by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 200),
        label = "rank_chevron_rot"
    )
    val barColor = TRAFFIC_RANK_BAR_PALETTE[index % TRAFFIC_RANK_BAR_PALETTE.size]
    val rowBg = if (index % 2 == 0) cs.surfaceContainerLow else cs.surfaceContainer.copy(alpha = 0.55f)
    val bottomShape = if (isBottomRow) {
        RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp)
    } else {
        RoundedCornerShape(0.dp)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(bottomShape)
            .background(rowBg)
            .border(0.6.dp, ext.cardBorder.copy(alpha = 0.65f), bottomShape)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleExpand)
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Left fixed column: chevron + icon + concise app name
            Row(
                modifier = Modifier.width(116.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.KeyboardArrowDown,
                    contentDescription = if (expanded) "收起" else "展开",
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier
                        .size(14.dp)
                        .graphicsLayer { rotationZ = chevronRot }
                )
                if (entry.isSystem) {
                    val sysIcon = when (entry.packageName) {
                        "android.proxy" -> Icons.Outlined.VpnKey
                        "android.tethering" -> Icons.Outlined.WifiTethering
                        "android.removed" -> Icons.Outlined.DeleteOutline
                        else -> Icons.Outlined.Android
                    }
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (entry.packageName == "android.proxy") ext.violet.copy(alpha = 0.16f)
                                else cs.surfaceContainerHighest
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = sysIcon,
                            contentDescription = null,
                            tint = if (entry.packageName == "android.proxy") ext.violet else cs.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                } else {
                    AppIconImage(
                        packageName = entry.packageName,
                        label = entry.label,
                        isFrozen = entry.isFrozen,
                        size = 22.dp
                    )
                }
                Text(
                    text = entry.label,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            // Center flexible column: solid categorical pill bar with NO background track!
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(11.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (animFrac > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(animFrac)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(50))
                            .background(barColor)
                    )
                }
            }

            // Right fixed column: bold tabular score/usage metric
            Text(
                text = entry.metricText,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                ),
                color = ext.frost,
                textAlign = TextAlign.End,
                maxLines = 1,
                modifier = Modifier.width(66.dp)
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(180)) + fadeIn(tween(150)),
            exit = shrinkVertically(tween(150)) + fadeOut(tween(120))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(cs.surfaceContainerHigh.copy(alpha = 0.55f))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "#${index + 1} " + if (entry.userId != 0) "${entry.label} (双开)" else entry.label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!entry.badgeText.isNullOrBlank()) {
                        NoctisPillBadge(
                            entry.badgeText,
                            if (entry.badgeAmber) ext.amber else ext.violet
                        )
                    }
                }
                entry.detailLines.forEach { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = cs.onSurfaceVariant
                    )
                }
                if (entry.canManage && (entry.onForceStop != null || entry.onFreezeAction != null)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        entry.onForceStop?.let { stop ->
                            FilledTonalButton(
                                onClick = stop,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = ext.rose.copy(alpha = 0.14f),
                                    contentColor = ext.rose
                                ),
                                modifier = Modifier.weight(1f).height(34.dp)
                            ) {
                                Icon(Icons.Outlined.StopCircle, null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("强行停止", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            }
                        }
                        entry.onFreezeAction?.let { freeze ->
                            FilledTonalButton(
                                onClick = freeze,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = ext.frost.copy(alpha = 0.14f),
                                    contentColor = ext.frost
                                ),
                                modifier = Modifier.weight(1f).height(34.dp)
                            ) {
                                Icon(Icons.Outlined.AcUnit, null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(entry.freezeActionLabel, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        if (!isBottomRow) {
            HorizontalDivider(thickness = 0.5.dp, color = ext.cardBorder.copy(alpha = 0.45f))
        }
    }
}

@Composable
private fun TrafficRankTableFooter(
    text: String,
    clickable: Boolean,
    onClick: () -> Unit
) {
    val ext = LocalNoctisColors.current
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .then(if (clickable) Modifier.clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = cs.surfaceContainerHigh.copy(alpha = 0.72f),
        border = BorderStroke(0.6.dp, ext.cardBorder)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = if (clickable) cs.primary else cs.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 11.dp, horizontal = 12.dp)
        )
    }
}
