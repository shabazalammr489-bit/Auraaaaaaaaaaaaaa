package Shabaz.aura.ai.ui.chat

import Shabaz.aura.ai.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import Shabaz.aura.ai.data.db.UsageEventEntity
import Shabaz.aura.ai.llm.ModelsDev
import Shabaz.aura.ai.ui.theme.LocalStatusColors
import java.util.Locale

internal data class CacheUsageSummary(
    val input: Long,
    val cached: Long,
    val hits: Int,
    val misses: Int,
    val unknown: Int,
) {
    val rate: Double? get() = if (input > 0) cached * 100.0 / input else null
    val label: String get() = when {
        rate == null -> "Cache unavailable"
        cached == 0L -> "Cache missed"
        else -> "Cache hit · ${cachePercentage(cached, input)}%"
    } + if (unknown > 0 && rate != null) " · partial" else ""
}

/** Two decimals, reserving 100% for a fully cached prompt and 0% for a true miss. */
internal fun cachePercentage(cached: Long, input: Long): String = when {
    cached == input -> "100"
    cached * 100.0 / input < 0.01 -> "<0.01"
    else -> java.math.BigDecimal.valueOf(cached).multiply(java.math.BigDecimal.valueOf(100))
        .divide(java.math.BigDecimal.valueOf(input), 2, java.math.RoundingMode.HALF_UP)
        .min(java.math.BigDecimal("99.99"))
        .stripTrailingZeros().toPlainString()
}

internal fun validCacheUsage(row: UsageEventEntity): Boolean = row.cacheReported &&
    row.inputTokens > 0 && row.cachedTokens in 0..row.inputTokens &&
    row.cacheWriteTokens in 0..(row.inputTokens - row.cachedTokens)

internal fun cacheUsageSummary(rows: List<UsageEventEntity>): CacheUsageSummary {
    val known = rows.filter(::validCacheUsage)
    return CacheUsageSummary(
        input = known.sumOf { it.inputTokens },
        cached = known.sumOf { it.cachedTokens.coerceIn(0, it.inputTokens) },
        hits = known.count { it.cachedTokens > 0 },
        misses = known.count { it.cachedTokens <= 0 },
        unknown = rows.size - known.size,
    )
}

/** Rows arrive in recorded request order; unknown latest usage must not reuse an older hit. */
internal fun cacheIndicatorSummary(rows: List<UsageEventEntity>, running: Boolean): CacheUsageSummary =
    cacheUsageSummary(if (running) rows.takeLast(1) else rows)

/** Cache reads only; cache writes and uncached input are separate charges. */
internal fun cacheReadCost(row: UsageEventEntity, price: ModelsDev.CachePrices?): Double? =
    if (!validCacheUsage(row)) null
    else if (row.cachedTokens <= 0) 0.0
    else price?.takeIf { it.read != null }?.let { row.cachedTokens.coerceIn(0, row.inputTokens.coerceAtLeast(0)) / 1_000_000.0 * it.read!! }

/** Input charges on a miss include any cache creation premium, never output. */
internal fun cacheMissCost(row: UsageEventEntity, price: ModelsDev.CachePrices?): Double? {
    if (!validCacheUsage(row)) return null
    val cached = row.cachedTokens.coerceIn(0, row.inputTokens)
    val writes = row.cacheWriteTokens.coerceIn(0, row.inputTokens - cached)
    val uncached = row.inputTokens - cached - writes
    if (writes > 0 && price?.write == null) return null
    return price?.let { (uncached * it.input + writes * (it.write ?: 0.0)) / 1_000_000.0 }
}

/**
 * The price saved with the request when its endpoint matched the catalog exactly; otherwise the
 * catalog's list price for the model (custom endpoints and proxies never match exactly), and
 * nothing at all when the catalog does not know the model. Local models are free.
 */
internal fun cachePricesFor(row: UsageEventEntity): ModelsDev.CachePrices? {
    row.inputPrice?.let { return ModelsDev.CachePrices(it, row.cacheReadPrice, row.cacheWritePrice) }
    if (Shabaz.aura.ai.local.LocalModelCatalog.isLocal(row.model)) return ModelsDev.CachePrices(0.0, 0.0, 0.0)
    val cost = ModelsDev.findCost(null, row.model) ?: return null
    return ModelsDev.CachePrices(cost.input, cost.cacheRead, cost.cacheWrite)
}

private fun cacheMoney(cost: Double): String = when {
    cost == 0.0 -> "$0"
    cost < 0.0001 -> "<$0.0001"
    else -> String.format(Locale.US, "$%.4f", cost)
}

/**
 * Turn footer for ChatView: displays only the refined generation speed badge
 * when available. Cache hit/missed pills and expandable cache panels are omitted
 * from ChatView UI while background cache tracking remains active.
 */
@Composable
internal fun CacheUsageFooter(
    @Suppress("UNUSED_PARAMETER") rows: List<UsageEventEntity>,
    @Suppress("UNUSED_PARAMETER") running: Boolean = false,
    speed: TurnSpeed? = null,
) {
    val speedLabel = turnPerformanceLabel(null, speed?.copy(firstTokenMs = null))
    if (speedLabel.isBlank()) return
    val palette = Shabaz.aura.ai.ui.chat.components.rememberAuraChatPalette()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = CircleShape,
            color = palette.secondarySurface,
            border = androidx.compose.foundation.BorderStroke(1.dp, palette.border),
        ) {
            Row(
                Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    androidx.compose.ui.res.painterResource(R.drawable.ic_cv_gauge),
                    contentDescription = null,
                    modifier = Modifier.size(13.dp),
                    tint = palette.cyanAccent,
                )
                Text(
                    text = speedLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = palette.textSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}

