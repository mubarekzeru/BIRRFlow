package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.TransactionEntity
import com.example.domain.BalanceHistoryPoint
import com.example.domain.CategoryBreakdown
import com.example.domain.TimeSeriesPoint
import com.example.ui.theme.ChartPalette
import com.example.ui.theme.CoralExpense
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ElectricBlueBright
import com.example.ui.theme.EmeraldIncome
import com.example.ui.theme.MonoFontFamily
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max

/**
 * Interactive grouped bar chart comparing Income (Emerald) vs Expenses (Coral).
 * Tap any period column to inspect exact Income, Expense, Net flow, and drill down into transactions.
 */
@Composable
fun IncomeExpenseBarChart(
    points: List<TimeSeriesPoint>,
    currencyCode: String = "ETB",
    onDrillDown: ((title: String, transactions: List<TransactionEntity>) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (points.isEmpty()) {
        ChartEmptyPlaceholder("No cash flow data for this period")
        return
    }
    val visible = remember(points) { points.takeLast(6) }
    var selectedIdx by remember(visible) { mutableStateOf<Int?>(null) }
    val maxVal = max(1.0, visible.maxOf { max(it.income, it.expense) })
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val selectedBg = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LegendDot(color = EmeraldIncome, label = "Income / ገቢ")
                LegendDot(color = CoralExpense, label = "Expenses / ወጪ")
            }
            Text(
                text = "Tap bars to inspect",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        selectedIdx?.let { idx ->
            visible.getOrNull(idx)?.let { pt ->
                ChartInspectionTooltip(
                    title = pt.label,
                    primaryLine = "In: ${formatCurrency(pt.income, currencyCode)}  •  Out: ${formatCurrency(pt.expense, currencyCode)}",
                    secondaryLine = "Net: ${formatCurrency(pt.net, currencyCode)} (${pt.transactions.size} txn)",
                    transactionCount = pt.transactions.size,
                    onInspectTransactions = if (onDrillDown != null && pt.transactions.isNotEmpty()) {
                        { onDrillDown(pt.label, pt.transactions) }
                    } else null
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(164.dp)
                .testTag("chart_income_expense")
                .pointerInput(visible) {
                    detectTapGestures { offset ->
                        if (size.width > 0 && visible.isNotEmpty()) {
                            val groupWidth = size.width.toFloat() / visible.size
                            val idx = (offset.x / groupWidth).toInt().coerceIn(0, visible.lastIndex)
                            selectedIdx = if (selectedIdx == idx) null else idx
                        }
                    }
                }
        ) {
            val h = size.height
            val w = size.width
            for (i in 0..3) {
                val y = h * (i / 3f)
                drawLine(
                    color = gridColor.copy(alpha = 0.45f),
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            val groupWidth = w / visible.size
            val barWidth = (groupWidth * 0.28f).coerceIn(8.dp.toPx(), 20.dp.toPx())
            val gap = 4.dp.toPx()

            visible.forEachIndexed { idx, pt ->
                val isSelected = selectedIdx == idx
                val alpha = if (selectedIdx == null || isSelected) 1f else 0.38f
                val centerX = groupWidth * idx + groupWidth / 2f

                if (isSelected) {
                    drawRoundRect(
                        color = selectedBg,
                        topLeft = Offset(groupWidth * idx + 2.dp.toPx(), 0f),
                        size = Size(groupWidth - 4.dp.toPx(), h),
                        cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                    )
                }

                val incH = ((pt.income / maxVal) * (h - 8.dp.toPx())).toFloat()
                    .coerceAtLeast(if (pt.income > 0) 4.dp.toPx() else 0f)
                val expH = ((pt.expense / maxVal) * (h - 8.dp.toPx())).toFloat()
                    .coerceAtLeast(if (pt.expense > 0) 4.dp.toPx() else 0f)

                if (incH > 0f) {
                    drawRoundRect(
                        color = EmeraldIncome.copy(alpha = alpha),
                        topLeft = Offset(centerX - barWidth - gap / 2f, h - incH),
                        size = Size(barWidth, incH),
                        cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                    )
                }
                if (expH > 0f) {
                    drawRoundRect(
                        color = CoralExpense.copy(alpha = alpha),
                        topLeft = Offset(centerX + gap / 2f, h - expH),
                        size = Size(barWidth, expH),
                        cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
            visible.forEachIndexed { idx, pt ->
                val isSelected = selectedIdx == idx
                Text(
                    text = pt.label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { selectedIdx = if (selectedIdx == idx) null else idx }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
        }
    }
}

/**
 * Interactive Daily Spending vertical bar chart. Tap any bar to inspect that day's spending and drill down.
 */
@Composable
fun DailySpendingBarChart(
    points: List<TimeSeriesPoint>,
    currencyCode: String = "ETB",
    onDrillDown: ((title: String, transactions: List<TransactionEntity>) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val visible = remember(points) { points.takeLast(10) }
    if (visible.isEmpty() || visible.all { it.expense <= 0.0 }) {
        ChartEmptyPlaceholder("No daily expense activity yet")
        return
    }
    var selectedIdx by remember(visible) { mutableStateOf<Int?>(null) }
    val maxExp = max(1.0, visible.maxOf { it.expense })
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    Column(modifier = modifier.fillMaxWidth()) {
        selectedIdx?.let { idx ->
            visible.getOrNull(idx)?.let { pt ->
                val expenseTx = pt.transactions.filter { it.type == com.example.data.db.TransactionType.EXPENSE }
                ChartInspectionTooltip(
                    title = "Daily Spending • ${pt.label}",
                    primaryLine = formatCurrency(pt.expense, currencyCode),
                    secondaryLine = "${expenseTx.size} outgoing transaction(s)",
                    transactionCount = expenseTx.size,
                    onInspectTransactions = if (onDrillDown != null && expenseTx.isNotEmpty()) {
                        { onDrillDown("Spending on ${pt.label}", expenseTx) }
                    } else null
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(136.dp)
                .testTag("chart_daily_spending")
                .pointerInput(visible) {
                    detectTapGestures { offset ->
                        if (size.width > 0 && visible.isNotEmpty()) {
                            val slot = size.width.toFloat() / visible.size
                            val idx = (offset.x / slot).toInt().coerceIn(0, visible.lastIndex)
                            selectedIdx = if (selectedIdx == idx) null else idx
                        }
                    }
                }
        ) {
            val h = size.height
            val w = size.width
            for (i in 0..2) {
                val y = h * (i / 2f)
                drawLine(
                    color = gridColor.copy(alpha = 0.4f),
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1.dp.toPx()
                )
            }
            val slot = w / visible.size
            val barW = (slot * 0.52f).coerceIn(8.dp.toPx(), 24.dp.toPx())
            visible.forEachIndexed { i, pt ->
                val isSelected = selectedIdx == i
                val alpha = if (selectedIdx == null || isSelected) 1f else 0.35f
                val barH = ((pt.expense / maxExp) * (h - 6.dp.toPx())).toFloat()
                if (barH > 0f) {
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            if (isSelected) listOf(CoralExpense, ElectricBlueBright)
                            else listOf(CyanAccent.copy(alpha = alpha), ElectricBlueBright.copy(alpha = alpha))
                        ),
                        topLeft = Offset(slot * i + (slot - barW) / 2f, h - barH),
                        size = Size(barW, barH.coerceAtLeast(4.dp.toPx())),
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(visible.first().label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (visible.size > 2) {
                Text(visible[visible.size / 2].label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(visible.last().label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Interactive Donut ring chart for Expense or Income Category breakdown.
 * Tap any arc slice OR legend row to inspect exact spend/share and drill down into matching transactions.
 */
@Composable
fun CategoryDonutChart(
    items: List<CategoryBreakdown>,
    currencyCode: String,
    centerLabel: String,
    onDrillDown: ((title: String, transactions: List<TransactionEntity>) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) {
        ChartEmptyPlaceholder("No categorized transactions in this period")
        return
    }
    val total = items.sumOf { it.amount }.coerceAtLeast(1.0)
    val topItems = remember(items) { items.take(6) }
    var selectedIdx by remember(topItems) { mutableStateOf<Int?>(null) }
    val trackBg = MaterialTheme.colorScheme.surfaceVariant

    val selectedItem = selectedIdx?.let { topItems.getOrNull(it) }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (selectedItem != null) {
            ChartInspectionTooltip(
                title = selectedItem.name,
                primaryLine = "${formatCurrency(selectedItem.amount, currencyCode)} (${String.format(Locale.US, "%.1f", selectedItem.percentage)}%)",
                secondaryLine = "${selectedItem.count} transaction(s) in category",
                transactionCount = selectedItem.transactions.size,
                onInspectTransactions = if (onDrillDown != null && selectedItem.transactions.isNotEmpty()) {
                    { onDrillDown(selectedItem.name, selectedItem.transactions) }
                } else null
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier.size(132.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(
                    modifier = Modifier
                        .size(132.dp)
                        .testTag("chart_category_donut")
                        .pointerInput(topItems, total) {
                            detectTapGestures { offset ->
                                val cx = size.width / 2f
                                val cy = size.height / 2f
                                val dx = offset.x - cx
                                val dy = offset.y - cy
                                val dist = hypot(dx, dy)
                                val outerR = size.width / 2f
                                val innerR = outerR * 0.42f
                                if (dist in innerR..outerR) {
                                    var angle = (atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI + 90.0)
                                    if (angle < 0) angle += 360.0
                                    var acc = 0.0
                                    topItems.forEachIndexed { idx, item ->
                                        val sweep = (item.amount / total) * 360.0
                                        if (angle >= acc && angle <= acc + sweep) {
                                            selectedIdx = if (selectedIdx == idx) null else idx
                                            return@detectTapGestures
                                        }
                                        acc += sweep
                                    }
                                } else {
                                    selectedIdx = null
                                }
                            }
                        }
                ) {
                    val baseStroke = 18.dp.toPx()
                    val selectedStroke = 23.dp.toPx()
                    val arcSize = Size(size.width - selectedStroke, size.height - selectedStroke)
                    val topLeft = Offset(selectedStroke / 2f, selectedStroke / 2f)

                    drawArc(
                        color = trackBg,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = baseStroke)
                    )

                    var startAngle = -90f
                    topItems.forEachIndexed { idx, item ->
                        val isSelected = selectedIdx == idx
                        val alpha = if (selectedIdx == null || isSelected) 1f else 0.35f
                        val sweep = ((item.amount / total) * 360.0).toFloat()
                        drawArc(
                            color = ChartPalette[idx % ChartPalette.size].copy(alpha = alpha),
                            startAngle = startAngle,
                            sweepAngle = (sweep - 2f).coerceAtLeast(2f),
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = if (isSelected) selectedStroke else baseStroke, cap = StrokeCap.Butt)
                        )
                        startAngle += sweep
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = selectedItem?.name?.take(10) ?: centerLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = formatCompactAmount(selectedItem?.amount ?: total),
                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily),
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                topItems.forEachIndexed { idx, item ->
                    val color = ChartPalette[idx % ChartPalette.size]
                    val isSelected = selectedIdx == idx
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) color.copy(alpha = 0.12f) else Color.Transparent)
                            .clickable { selectedIdx = if (selectedIdx == idx) null else idx }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(color)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${String.format(Locale.US, "%.0f", item.percentage)}%",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = if (isSelected) color else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
        }
    }
}

/**
 * Interactive Horizontal proportion bars for Income Sources or Subcategory spending.
 * Tap any row to drill down into the underlying transactions.
 */
@Composable
fun HorizontalBreakdownBars(
    items: List<CategoryBreakdown>,
    currencyCode: String,
    accentColor: Color = ElectricBlueBright,
    onDrillDown: ((title: String, transactions: List<TransactionEntity>) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) {
        ChartEmptyPlaceholder("No records available yet")
        return
    }
    val maxAmt = items.maxOf { it.amount }.coerceAtLeast(1.0)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.take(8).forEachIndexed { idx, item ->
            val barColor = if (accentColor == ElectricBlueBright) {
                ChartPalette[idx % ChartPalette.size]
            } else {
                accentColor
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = onDrillDown != null && item.transactions.isNotEmpty()) {
                        onDrillDown?.invoke(item.name, item.transactions)
                    }
                    .padding(vertical = 4.dp, horizontal = 2.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${item.name} (${item.count})",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = formatCurrency(item.amount, currencyCode),
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                        fontWeight = FontWeight.SemiBold
                    )
                }
                LinearProgressIndicator(
                    progress = { (item.amount / maxAmt).toFloat().coerceIn(0.03f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = barColor,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }
        }
    }
}

/**
 * Interactive Bank/Wallet Reported Balance History Line Chart.
 * Plots real bank/wallet SMS reported balances chronologically; tap any point to inspect
 * exact balance, institution, timestamp, and triggering transaction.
 */
@Composable
fun BalanceHistoryInteractiveChart(
    points: List<BalanceHistoryPoint>,
    onInspectTransaction: ((TransactionEntity) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (points.size < 2) {
        ChartEmptyPlaceholder("Sync at least 2 bank or wallet SMS alerts with balances to view balance history")
        return
    }
    var selectedIdx by remember(points) { mutableStateOf<Int?>(points.lastIndex) }
    val minVal = points.minOf { it.balance }
    val maxVal = points.maxOf { it.balance }
    val span = (maxVal - minVal).takeIf { it > 0.0 } ?: 1.0
    val lineColor = ElectricBlueBright
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    Column(modifier = modifier.fillMaxWidth()) {
        selectedIdx?.let { idx ->
            points.getOrNull(idx)?.let { pt ->
                ChartInspectionTooltip(
                    title = "${pt.institutionName} • ${pt.dateLabel} ${pt.timeLabel}".trim(),
                    primaryLine = formatCurrency(pt.balance, pt.currency),
                    secondaryLine = "After: ${pt.transaction.displayCounterpartyName}",
                    transactionCount = 1,
                    actionLabel = "View Tx",
                    onInspectTransactions = onInspectTransaction?.let { { it(pt.transaction) } }
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(144.dp)
                .testTag("chart_balance_history")
                .pointerInput(points) {
                    detectTapGestures { offset ->
                        if (size.width > 0 && points.size >= 2) {
                            val step = size.width.toFloat() / (points.size - 1)
                            var nearest = 0
                            var bestDist = Float.MAX_VALUE
                            for (i in points.indices) {
                                val dist = abs(offset.x - i * step)
                                if (dist < bestDist) {
                                    bestDist = dist
                                    nearest = i
                                }
                            }
                            selectedIdx = nearest
                        }
                    }
                }
        ) {
            val h = size.height
            val w = size.width
            val padY = 14.dp.toPx()
            val usableH = h - padY * 2

            for (i in 0..2) {
                val y = padY + usableH * (i / 2f)
                drawLine(
                    color = gridColor.copy(alpha = 0.4f),
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            val coords = points.mapIndexed { idx, pt ->
                val x = (idx.toFloat() / (points.size - 1).coerceAtLeast(1)) * w
                val norm = ((pt.balance - minVal) / span).toFloat()
                val y = padY + usableH * (1f - norm)
                Offset(x, y)
            }

            val fillPath = Path().apply {
                moveTo(coords.first().x, h)
                coords.forEach { lineTo(it.x, it.y) }
                lineTo(coords.last().x, h)
                close()
            }
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(lineColor.copy(alpha = 0.28f), Color.Transparent)
                )
            )

            val strokePath = Path().apply {
                moveTo(coords.first().x, coords.first().y)
                coords.drop(1).forEach { lineTo(it.x, it.y) }
            }
            drawPath(
                path = strokePath,
                color = lineColor,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
            )

            coords.forEachIndexed { idx, pt ->
                val isSelected = selectedIdx == idx
                if (isSelected) {
                    drawLine(
                        color = lineColor.copy(alpha = 0.4f),
                        start = Offset(pt.x, padY),
                        end = Offset(pt.x, h),
                        strokeWidth = 1.5.dp.toPx()
                    )
                    drawCircle(color = lineColor.copy(alpha = 0.22f), radius = 10.dp.toPx(), center = pt)
                }
                drawCircle(
                    color = if (isSelected) CyanAccent else lineColor,
                    radius = if (isSelected) 5.5.dp.toPx() else 3.5.dp.toPx(),
                    center = pt
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(points.first().dateLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(points.last().dateLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Interactive line chart with vertical gradient fill showing cumulative savings trend.
 */
@Composable
fun SavingsTrendLineChart(
    points: List<Pair<String, Double>>,
    currencyCode: String = "ETB",
    modifier: Modifier = Modifier
) {
    if (points.size < 2) {
        ChartEmptyPlaceholder("Add transactions across multiple months to view savings trend")
        return
    }
    var selectedIdx by remember(points) { mutableStateOf<Int?>(null) }
    val minVal = points.minOf { it.second }
    val maxVal = points.maxOf { it.second }
    val span = (maxVal - minVal).takeIf { it > 0.0 } ?: 1.0
    val lineColor = if (points.last().second >= 0.0) EmeraldIncome else CoralExpense
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    Column(modifier = modifier.fillMaxWidth()) {
        selectedIdx?.let { idx ->
            points.getOrNull(idx)?.let { (lbl, value) ->
                ChartInspectionTooltip(
                    title = "Cumulative Net • $lbl",
                    primaryLine = formatCurrency(value, currencyCode),
                    secondaryLine = "Running cumulative cash flow",
                    transactionCount = 0,
                    onInspectTransactions = null
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(136.dp)
                .pointerInput(points) {
                    detectTapGestures { offset ->
                        if (size.width > 0 && points.size >= 2) {
                            val step = size.width.toFloat() / (points.size - 1)
                            var nearest = 0
                            var best = Float.MAX_VALUE
                            for (i in points.indices) {
                                val d = abs(offset.x - i * step)
                                if (d < best) {
                                    best = d
                                    nearest = i
                                }
                            }
                            selectedIdx = if (selectedIdx == nearest) null else nearest
                        }
                    }
                }
        ) {
            val h = size.height
            val w = size.width
            val padY = 12.dp.toPx()
            val usableH = h - padY * 2

            for (i in 0..2) {
                val y = padY + usableH * (i / 2f)
                drawLine(
                    color = gridColor.copy(alpha = 0.4f),
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            val coords = points.mapIndexed { idx, (_, value) ->
                val x = (idx.toFloat() / (points.size - 1).coerceAtLeast(1)) * w
                val norm = ((value - minVal) / span).toFloat()
                val y = padY + usableH * (1f - norm)
                Offset(x, y)
            }

            val fillPath = Path().apply {
                moveTo(coords.first().x, h)
                coords.forEach { lineTo(it.x, it.y) }
                lineTo(coords.last().x, h)
                close()
            }
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(lineColor.copy(alpha = 0.30f), Color.Transparent)
                )
            )

            val strokePath = Path().apply {
                moveTo(coords.first().x, coords.first().y)
                coords.drop(1).forEach { lineTo(it.x, it.y) }
            }
            drawPath(
                path = strokePath,
                color = lineColor,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
            )

            coords.forEachIndexed { idx, pt ->
                val isSelected = selectedIdx == idx
                drawCircle(
                    color = lineColor,
                    radius = if (isSelected) 6.dp.toPx() else 4.dp.toPx(),
                    center = pt
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(points.first().first, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(points.last().first, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ChartInspectionTooltip(
    title: String,
    primaryLine: String,
    secondaryLine: String,
    transactionCount: Int,
    actionLabel: String? = null,
    onInspectTransactions: (() -> Unit)?
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = primaryLine,
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = secondaryLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (onInspectTransactions != null) {
                TextButton(onClick = onInspectTransactions) {
                    Text(
                        text = actionLabel ?: "View ($transactionCount)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun ChartEmptyPlaceholder(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(92.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
    }
}
