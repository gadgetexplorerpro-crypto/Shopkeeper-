package com.example.ui.screens

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.accounting.AccountingEngine
import com.example.domain.accounting.MoneyUtils
import com.example.domain.accounting.PeriodFinancialSummary
import com.example.domain.accounting.SubscriptionPolicy
import com.example.ui.components.*
import com.example.ui.theme.LocalFinancialColors
import com.example.ui.viewmodel.ShopKeeperUiState
import com.example.ui.viewmodel.ShopKeeperViewModel
import com.example.ui.viewmodel.TimeFilter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(
    state: ShopKeeperUiState,
    onExportPdf: (String, PeriodFinancialSummary) -> Unit,
    onExportCsv: (android.content.Context, android.net.Uri, String, String) -> Unit,
    onBack: () -> Unit
) {
    val finColors = LocalFinancialColors.current
    val context = LocalContext.current
    val currency = state.business?.currencyCode ?: "PKR"
    var filter by remember { mutableStateOf(TimeFilter.MONTHLY) }

    val rangeStart = ShopKeeperViewModel.periodStartMillis(filter)
    val rangeSales = remember(state.sales, filter) { state.sales.filter { it.createdAt >= rangeStart } }
    val rangePurchases = remember(state.purchases, filter) { state.purchases.filter { it.createdAt >= rangeStart } }
    val rangeExpenses = remember(state.expenses, filter) { state.expenses.filter { it.expenseDate >= rangeStart } }
    val itemsBySale = remember(state.saleItems) { state.saleItems.groupBy { it.saleId } }

    val summary = remember(rangeSales, itemsBySale, rangePurchases, rangeExpenses) {
        AccountingEngine.calculatePeriodFinancials(rangeSales, itemsBySale, rangePurchases, rangeExpenses)
    }

    val paymentBreakdown = remember(state.payments, filter) {
        state.payments
            .filter { it.createdAt >= rangeStart && it.direction == "IN" }
            .groupBy { it.paymentMethod }
            .mapValues { (_, list) -> list.sumOf { it.amountMinor } }
            .toList()
            .sortedByDescending { it.second }
    }

    val bestSellers = remember(rangeSales, itemsBySale) {
        val validIds = rangeSales.filter { it.status != "CANCELLED" }.map { it.id }.toSet()
        state.saleItems
            .filter { it.saleId in validIds }
            .groupBy { it.itemNameSnapshot }
            .map { (name, items) ->
                Triple(
                    name,
                    items.sumOf { (it.quantityMilli - it.returnedQuantityMilli).coerceAtLeast(0L) },
                    items.sumOf { it.lineTotalMinor }
                )
            }
            .filter { it.second > 0L }
            .sortedByDescending { it.third }
            .take(8)
    }

    val csvExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            val csv = buildString {
                appendLine("Metric,Amount($currency)")
                appendLine("Gross Sales,${MoneyUtils.minorToMajorInput(summary.grossSalesMinor)}")
                appendLine("Sales Returns,${MoneyUtils.minorToMajorInput(summary.salesReturnsMinor)}")
                appendLine("Net Sales (Excl Tax),${MoneyUtils.minorToMajorInput(summary.netSalesExclTaxMinor)}")
                appendLine("Tax Collected,${MoneyUtils.minorToMajorInput(summary.taxCollectedMinor)}")
                appendLine("COGS,${MoneyUtils.minorToMajorInput(summary.cogsMinor)}")
                appendLine("Gross Profit,${MoneyUtils.minorToMajorInput(summary.grossProfitMinor)}")
                appendLine("Operating Expenses,${MoneyUtils.minorToMajorInput(summary.operatingExpensesMinor)}")
                appendLine("Net Profit,${MoneyUtils.minorToMajorInput(summary.netProfitMinor)}")
                appendLine("Net Purchases,${MoneyUtils.minorToMajorInput(summary.netPurchasesMinor)}")
                appendLine("Inventory Valuation,${MoneyUtils.minorToMajorInput(state.totalInventoryValueMinor)}")
                appendLine("Customer Receivable,${MoneyUtils.minorToMajorInput(state.totalCustomerCreditMinor)}")
                appendLine("Supplier Payable,${MoneyUtils.minorToMajorInput(state.totalSupplierPayableMinor)}")
            }
            onExportCsv(context, uri, csv, "Financial Report CSV")
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Reports & Analytics") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { onExportPdf(filter.name, summary) }) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = "Export PDF")
                    }
                    IconButton(onClick = { csvExportLauncher.launch("shopkeeper_report_${filter.name.lowercase()}.csv") }) {
                        Icon(Icons.Default.Download, contentDescription = "Export CSV")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimeFilter.entries.forEach { f ->
                        FilterChip(
                            selected = filter == f,
                            onClick = { filter = f },
                            label = { Text(f.name.lowercase().replaceFirstChar(Char::uppercase)) }
                        )
                    }
                }
            }

            // Profit & Loss Statement
            item {
                SectionHeader("Profit & Loss Statement")
                Spacer(Modifier.height(6.dp))
                BusinessCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReportLine("Gross Sales", summary.grossSalesMinor, currency)
                        ReportLine("Sales Returns", -summary.salesReturnsMinor, currency, finColors.negative)
                        ReportLine("Net Sales (Excl. Tax)", summary.netSalesExclTaxMinor, currency, emphasis = true)
                        ReportLine("Tax Collected", summary.taxCollectedMinor, currency)
                        ReportLine("Cost of Goods Sold (COGS)", -summary.cogsMinor, currency)
                        HorizontalDivider()
                        ReportLine(
                            "Gross Profit (Net Sales - COGS)",
                            summary.grossProfitMinor,
                            currency,
                            if (summary.grossProfitMinor >= 0L) finColors.positive else finColors.negative,
                            emphasis = true
                        )
                        ReportLine("Operating Expenses", -summary.operatingExpensesMinor, currency, finColors.negative)
                        HorizontalDivider()
                        ReportLine(
                            "Net Profit (Gross - Expenses)",
                            summary.netProfitMinor,
                            currency,
                            if (summary.netProfitMinor >= 0L) finColors.positive else finColors.negative,
                            emphasis = true
                        )
                    }
                }
            }

            // Balance Sheet Snapshot
            item {
                SectionHeader("Purchases, Inventory & Balances")
                Spacer(Modifier.height(6.dp))
                BusinessCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReportLine("Net Purchases", summary.netPurchasesMinor, currency)
                        ReportLine("Inventory Valuation (at Cost)", state.totalInventoryValueMinor, currency, emphasis = true)
                        ReportLine("Customer Outstanding Credit", state.totalCustomerCreditMinor, currency, finColors.warning)
                        ReportLine("Supplier Outstanding Payable", state.totalSupplierPayableMinor, currency, finColors.negative)
                        ReportLine("Low-Stock Products", state.lowStockProducts.size.toLong(), "", isCount = true)
                    }
                }
            }

            // Payment Method Breakdown
            item {
                SectionHeader("Payment Method Breakdown")
                Spacer(Modifier.height(6.dp))
                BusinessCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (paymentBreakdown.isEmpty()) {
                            Text("No incoming payments recorded in this period.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            paymentBreakdown.forEach { (method, total) ->
                                ReportLine(paymentMethodLabel(method), total, currency)
                            }
                        }
                    }
                }
            }

            // Best Selling Products
            item {
                SectionHeader("Best-Selling Products")
                Spacer(Modifier.height(6.dp))
                BusinessCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (bestSellers.isEmpty()) {
                            Text("No product sales recorded in this period.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            bestSellers.forEach { (name, qtyMilli, rev) ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("$name (${MoneyUtils.formatQtyMilli(qtyMilli)} sold)", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                    MoneyText(rev, currency, fontSizeSp = 13)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportLine(
    label: String,
    amountMinor: Long,
    currency: String,
    color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
    emphasis: Boolean = false,
    isCount: Boolean = false
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = if (emphasis) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        if (isCount) {
            Text(amountMinor.toString(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        } else {
            MoneyText(
                amountMinor = amountMinor,
                currencyCode = currency,
                color = color,
                fontSizeSp = if (emphasis) 15 else 13,
                fontWeight = if (emphasis) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionScreen(
    state: ShopKeeperUiState,
    onLaunchPurchase: (Activity, String) -> Unit,
    onRestorePurchases: () -> Unit,
    onManageSubscription: (android.content.Context) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val finColors = LocalFinancialColors.current

    val monthStart = ShopKeeperViewModel.periodStartMillis(TimeFilter.MONTHLY)
    val monthlySalesCount = state.sales.count { it.createdAt >= monthStart }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("ShopKeeper Pro") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                BusinessCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Current Plan", style = MaterialTheme.typography.titleMedium)
                            StatusBadge(
                                label = if (state.isProEffective) "PRO (${state.entitlement.status})" else "FREE PLAN",
                                textColor = if (state.isProEffective) finColors.positive else MaterialTheme.colorScheme.primary,
                                bgColor = if (state.isProEffective) finColors.positiveContainer else MaterialTheme.colorScheme.primaryContainer
                            )
                        }
                        if (!state.isProEffective) {
                            Text(
                                "Free Usage: ${state.products.size}/${SubscriptionPolicy.MAX_FREE_PRODUCTS} products • " +
                                    "${state.customers.size}/${SubscriptionPolicy.MAX_FREE_CUSTOMERS} customers • " +
                                    "$monthlySalesCount/${SubscriptionPolicy.MAX_FREE_MONTHLY_SALES} sales this month",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Text(
                                "Unlimited products, customers, sales, staff profiles, and advanced reports are active.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            state.billingState.statusMessage?.let { msg ->
                item {
                    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                        Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                    }
                }
            }
            state.billingState.errorMessage?.let { err ->
                item {
                    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                        Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp))
                    }
                }
            }

            item {
                SectionHeader("Google Play Subscription Plans")
            }

            state.billingState.offers.forEach { offer ->
                item(key = offer.productId) {
                    BusinessCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.fillMaxWidth().padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(offer.title, style = MaterialTheme.typography.titleMedium)
                                Text(offer.formattedPrice, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                Text("SKU: ${offer.productId}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Button(
                                onClick = {
                                    if (activity != null) onLaunchPurchase(activity, offer.productId)
                                },
                                enabled = !state.isProEffective
                            ) {
                                Text(if (state.isProEffective) "Active" else "Subscribe")
                            }
                        }
                    }
                }
            }

            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onRestorePurchases, modifier = Modifier.weight(1f)) {
                        Text("Restore Purchases")
                    }
                    OutlinedButton(onClick = { onManageSubscription(context) }, modifier = Modifier.weight(1f)) {
                        Text("Manage in Play")
                    }
                }
            }

            item {
                Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Subscriptions are processed exclusively via Google Play Billing. Verified Pro status is cached locally for up to 7 days of offline access so your shop operations never stop without internet. For tamper-resistant enterprise verification, pair Google Play Billing with a backend Play Developer API receipt verifier.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
    }
}
