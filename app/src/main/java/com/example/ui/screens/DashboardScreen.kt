package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.accounting.MoneyUtils
import com.example.ui.components.*
import com.example.ui.localization.LocalAppStrings
import com.example.ui.theme.LocalFinancialColors
import com.example.ui.viewmodel.ChartBarPoint
import com.example.ui.viewmodel.ShopKeeperUiState
import com.example.ui.viewmodel.TimeFilter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    state: ShopKeeperUiState,
    onSelectPeriod: (TimeFilter) -> Unit,
    onNavigateToPos: () -> Unit,
    onNavigateToInventory: () -> Unit,
    onNavigateToPurchases: () -> Unit,
    onNavigateToKhata: () -> Unit,
    onNavigateToExpenses: () -> Unit,
    onNavigateToReports: () -> Unit,
    onNavigateToSettings: () -> Unit
) {
    val strings = LocalAppStrings.current
    val finColors = LocalFinancialColors.current
    val currency = state.business?.currencyCode ?: "PKR"
    val canViewProfit = state.activeStaff?.canViewProfit != false
    val hasAnyActivity = state.sales.isNotEmpty() || state.purchases.isNotEmpty() || state.expenses.isNotEmpty()
    val dateFmt = SimpleDateFormat("dd MMM, hh:mm a", Locale.US)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("dashboard_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Business Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.business?.name ?: strings.appName,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        state.business?.businessType?.takeIf { it.isNotBlank() }?.let { bizType ->
                            Text(
                                text = bizType,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (state.isProEffective) {
                            StatusBadge("PRO", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                        }
                        state.activeStaff?.let { staff ->
                            StatusBadge(staff.role, MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceVariant)
                        }
                    }
                }
                IconButton(onClick = onNavigateToSettings, modifier = Modifier.testTag("dashboard_settings_btn")) {
                    Icon(Icons.Default.Settings, contentDescription = strings.settings)
                }
            }
        }

        // Daily / Weekly / Monthly Period Filter
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    TimeFilter.DAILY to strings.daily,
                    TimeFilter.WEEKLY to strings.weekly,
                    TimeFilter.MONTHLY to strings.monthly
                ).forEach { (filter, label) ->
                    FilterChip(
                        selected = state.selectedPeriod == filter,
                        onClick = { onSelectPeriod(filter) },
                        label = { Text(label) },
                        modifier = Modifier.testTag("period_filter_${filter.name.lowercase()}")
                    )
                }
            }
        }

        // Quick Actions
        item {
            SectionHeader(title = strings.quickActions)
            Spacer(Modifier.height(8.dp))
            val quickActions = listOf(
                Triple(strings.newSale, Icons.Default.PointOfSale, onNavigateToPos),
                Triple(strings.addProduct, Icons.Default.AddBox, onNavigateToInventory),
                Triple(strings.addPurchase, Icons.Default.LocalShipping, onNavigateToPurchases),
                Triple(strings.addCustomer, Icons.Default.PersonAdd, onNavigateToKhata),
                Triple(strings.addExpense, Icons.Default.ReceiptLong, onNavigateToExpenses),
                Triple(strings.receivePayment, Icons.Default.Payments, onNavigateToKhata)
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(quickActions) { (label, icon, onClick) ->
                    QuickActionTile(label = label, icon = icon, onClick = onClick)
                }
            }
        }

        // Genuine Empty State if no records exist yet
        if (!hasAnyActivity && state.products.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.Storefront,
                    title = strings.emptyDashboardTitle,
                    description = strings.emptyDashboardSubtitle,
                    ctaLabel = strings.recordFirstSale,
                    onCtaClick = onNavigateToPos
                )
            }
        }

        // 8 Real Calculated KPI Cards (Adaptive 2-column / 4-column grid)
        item {
            val fin = state.periodFinancials
            val periodLabel = when (state.selectedPeriod) {
                TimeFilter.DAILY -> strings.daily
                TimeFilter.WEEKLY -> strings.weekly
                TimeFilter.MONTHLY -> strings.monthly
                TimeFilter.YEARLY -> strings.yearly
            }
            val cards = buildList {
                add(KpiItem(strings.sales, fin.netSalesExclTaxMinor + fin.taxCollectedMinor, Icons.Default.TrendingUp, finColors.positive, finColors.positiveContainer, periodLabel))
                add(KpiItem(strings.purchases, fin.netPurchasesMinor, Icons.Default.ShoppingBag, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer, periodLabel))
                add(KpiItem(strings.expenses, fin.operatingExpensesMinor, Icons.Default.MoneyOff, finColors.negative, finColors.negativeContainer, periodLabel))
                if (canViewProfit) {
                    add(
                        KpiItem(
                            strings.grossProfit,
                            fin.grossProfitMinor,
                            Icons.Default.ShowChart,
                            if (fin.grossProfitMinor >= 0) finColors.positive else finColors.negative,
                            if (fin.grossProfitMinor >= 0) finColors.positiveContainer else finColors.negativeContainer,
                            "Sales - COGS"
                        )
                    )
                    add(
                        KpiItem(
                            strings.netProfit,
                            fin.netProfitMinor,
                            Icons.Default.AccountBalance,
                            if (fin.netProfitMinor >= 0) finColors.positive else finColors.negative,
                            if (fin.netProfitMinor >= 0) finColors.positiveContainer else finColors.negativeContainer,
                            "Gross - Expenses"
                        )
                    )
                }
                add(KpiItem(strings.customerCredit, state.totalCustomerCreditMinor, Icons.Default.AccountBalanceWallet, finColors.warning, finColors.warningContainer, "Receivable"))
                add(KpiItem(strings.supplierPayable, state.totalSupplierPayableMinor, Icons.Default.Payments, finColors.negative, finColors.negativeContainer, "Payable"))
                add(KpiItem(strings.inventoryValue, state.totalInventoryValueMinor, Icons.Default.Inventory2, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer, "${state.products.size} items"))
            }

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val cols = if (maxWidth > 680.dp) 4 else 2
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    cards.chunked(cols).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowItems.forEach { item ->
                                KpiMetricCard(
                                    title = item.title,
                                    amountMinor = item.amountMinor,
                                    currencyCode = currency,
                                    icon = item.icon,
                                    accentColor = item.accent,
                                    accentBg = item.accentBg,
                                    subtitle = item.subtitle,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(cols - rowItems.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // Sales Trend Chart (real database records only)
        item {
            SectionHeader(
                title = "${strings.sales} Trend",
                actionLabel = strings.reports,
                onActionClick = onNavigateToReports
            )
            Spacer(Modifier.height(8.dp))
            SalesBarChartCard(points = state.salesChartPoints, currencyCode = currency)
        }

        // Low-Stock Alerts
        if (state.settings.lowStockAlertsEnabled && state.lowStockProducts.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "${strings.lowStockAlerts} (${state.lowStockProducts.size})",
                    actionLabel = strings.navStock,
                    onActionClick = onNavigateToInventory
                )
                Spacer(Modifier.height(8.dp))
                BusinessCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        state.lowStockProducts.take(4).forEach { prod ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(prod.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "Min: ${MoneyUtils.formatQtyMilli(prod.minStockMilli)} ${prod.unit}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                StatusBadge(
                                    label = "${MoneyUtils.formatQtyMilli(prod.quantityMilli)} ${prod.unit}",
                                    textColor = finColors.negative,
                                    bgColor = finColors.negativeContainer
                                )
                            }
                        }
                    }
                }
            }
        }

        // Upcoming Expiry Alerts
        if (state.settings.expiryAlertsEnabled && state.expiringProducts.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "${strings.expiryAlerts} (${state.expiringProducts.size})",
                    actionLabel = strings.navStock,
                    onActionClick = onNavigateToInventory
                )
                Spacer(Modifier.height(8.dp))
                BusinessCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val expFmt = SimpleDateFormat("dd MMM yyyy", Locale.US)
                        state.expiringProducts.take(4).forEach { prod ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(prod.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                StatusBadge(
                                    label = prod.expiryDateMillis?.let { expFmt.format(Date(it)) } ?: "",
                                    textColor = finColors.warning,
                                    bgColor = finColors.warningContainer
                                )
                            }
                        }
                    }
                }
            }
        }

        // Recent Transactions
        item {
            SectionHeader(
                title = strings.recentTransactions,
                actionLabel = strings.navPos,
                onActionClick = onNavigateToPos
            )
            Spacer(Modifier.height(8.dp))
            if (state.sales.isEmpty()) {
                BusinessCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "No sales transactions recorded yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.sales.take(6).forEach { sale ->
                        BusinessCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = onNavigateToPos
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${sale.invoiceNumber} • ${sale.customerNameSnapshot}",
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${dateFmt.format(Date(sale.createdAt))} • ${paymentMethodLabel(sale.paymentMethod)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    MoneyText(
                                        amountMinor = sale.totalMinor,
                                        currencyCode = currency,
                                        color = if (sale.status == "RETURNED" || sale.status == "CANCELLED") finColors.negative else finColors.positive,
                                        fontSizeSp = 14
                                    )
                                    if (sale.dueMinor > 0L) {
                                        Text(
                                            text = "Due ${MoneyUtils.formatMinor(sale.dueMinor, currency)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = finColors.negative
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class KpiItem(
    val title: String,
    val amountMinor: Long,
    val icon: ImageVector,
    val accent: androidx.compose.ui.graphics.Color,
    val accentBg: androidx.compose.ui.graphics.Color,
    val subtitle: String
)

@Composable
private fun QuickActionTile(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    BusinessCard(
        modifier = Modifier
            .width(104.dp)
            .testTag("quick_action_${label.lowercase().replace(" ", "_")}"),
        onClick = onClick
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun SalesBarChartCard(
    points: List<ChartBarPoint>,
    currencyCode: String
) {
    val maxVal = points.maxOfOrNull { it.amountMinor } ?: 0L
    val barColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    BusinessCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (maxVal <= 0L) {
                Text(
                    text = "Sales chart will appear automatically once you record sales.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Peak day", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MoneyText(amountMinor = maxVal, currencyCode = currencyCode, fontSizeSp = 13)
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                ) {
                    val count = points.size.coerceAtLeast(1)
                    val slotW = size.width / count
                    val barW = (slotW * 0.52f).coerceAtMost(36.dp.toPx())
                    val maxH = size.height - 8.dp.toPx()

                    points.forEachIndexed { idx, pt ->
                        val left = idx * slotW + (slotW - barW) / 2f
                        drawRoundRect(
                            color = trackColor,
                            topLeft = Offset(left, 4.dp.toPx()),
                            size = Size(barW, maxH),
                            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                        )
                        val ratio = (pt.amountMinor.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
                        val barH = (maxH * ratio).coerceAtLeast(if (pt.amountMinor > 0L) 6.dp.toPx() else 0f)
                        if (barH > 0f) {
                            drawRoundRect(
                                color = barColor,
                                topLeft = Offset(left, 4.dp.toPx() + (maxH - barH)),
                                size = Size(barW, barH),
                                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                            )
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth()) {
                    points.forEach { pt ->
                        Text(
                            text = pt.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
