package com.example.domain.accounting

import com.example.data.local.entity.CustomerLedgerEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.ProductEntity
import com.example.data.local.entity.PurchaseEntity
import com.example.data.local.entity.SaleEntity
import com.example.data.local.entity.SaleItemEntity
import com.example.data.local.entity.SubscriptionEntitlementEntity
import com.example.data.local.entity.SupplierLedgerEntity
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

object MoneyUtils {
    private val HUNDRED = BigDecimal(100)
    private val THOUSAND = BigDecimal(1000)
    private val TEN_THOUSAND = BigDecimal(10000)

    /**
     * Parses a major currency string (e.g. "1250.50") into integer minor currency units (125050 paisa).
     * Uses BigDecimal exclusively — zero floating-point arithmetic.
     */
    fun parseMajorToMinor(input: String): Long? {
        val cleaned = input.trim().replace(",", "")
        if (cleaned.isEmpty()) return 0L
        return try {
            val bd = BigDecimal(cleaned)
            bd.multiply(HUNDRED).setScale(0, RoundingMode.HALF_UP).longValueExact()
        } catch (_: Exception) {
            null
        }
    }

    fun minorToMajorInput(minor: Long): String {
        val bd = BigDecimal(minor).divide(HUNDRED, 2, RoundingMode.HALF_UP).stripTrailingZeros()
        return if (bd.scale() < 0) bd.setScale(0).toPlainString() else bd.toPlainString()
    }

    fun formatMinor(minor: Long, currencyCode: String = "PKR"): String {
        val isNegative = minor < 0
        val absMinor = kotlin.math.abs(minor)
        val major = BigDecimal(absMinor).divide(HUNDRED, 2, RoundingMode.HALF_UP)
        val hasFraction = absMinor % 100L != 0L
        val symbols = DecimalFormatSymbols(Locale.US)
        val pattern = if (hasFraction) "#,##0.00" else "#,##0"
        val formatted = DecimalFormat(pattern, symbols).format(major)
        val sign = if (isNegative) "-" else ""
        return "$sign$currencyCode $formatted"
    }

    /**
     * Parses a decimal quantity (e.g. "1.5" kg) into integer milli-units (1500L).
     */
    fun parseQtyToMilli(input: String): Long? {
        val cleaned = input.trim().replace(",", "")
        if (cleaned.isEmpty()) return null
        return try {
            val bd = BigDecimal(cleaned)
            bd.multiply(THOUSAND).setScale(0, RoundingMode.HALF_UP).longValueExact()
        } catch (_: Exception) {
            null
        }
    }

    fun formatQtyMilli(qtyMilli: Long): String {
        val bd = BigDecimal(qtyMilli).divide(THOUSAND, 3, RoundingMode.HALF_UP).stripTrailingZeros()
        return if (bd.scale() < 0) bd.setScale(0).toPlainString() else bd.toPlainString()
    }

    fun calculateLineGrossMinor(quantityMilli: Long, unitPriceMinor: Long): Long {
        return BigDecimal(quantityMilli)
            .multiply(BigDecimal(unitPriceMinor))
            .divide(THOUSAND, 0, RoundingMode.HALF_UP)
            .longValueExact()
    }

    fun calculateLineTotalMinor(
        quantityMilli: Long,
        unitPriceMinor: Long,
        lineDiscountMinor: Long = 0L
    ): Long {
        val gross = calculateLineGrossMinor(quantityMilli, unitPriceMinor)
        return (gross - lineDiscountMinor).coerceAtLeast(0L)
    }

    fun calculateBpsAmount(baseMinor: Long, bps: Int): Long {
        if (baseMinor <= 0L || bps <= 0) return 0L
        return BigDecimal(baseMinor)
            .multiply(BigDecimal(bps))
            .divide(TEN_THOUSAND, 0, RoundingMode.HALF_UP)
            .longValueExact()
    }

    fun parsePercentToBps(input: String): Int? {
        val cleaned = input.trim().replace("%", "")
        if (cleaned.isEmpty()) return 0
        return try {
            BigDecimal(cleaned).multiply(HUNDRED).setScale(0, RoundingMode.HALF_UP).intValueExact()
        } catch (_: Exception) {
            null
        }
    }

    fun formatBpsAsPercent(bps: Int): String {
        val bd = BigDecimal(bps).divide(HUNDRED, 2, RoundingMode.HALF_UP).stripTrailingZeros()
        val text = if (bd.scale() < 0) bd.setScale(0).toPlainString() else bd.toPlainString()
        return "$text%"
    }
}

data class CartLineCalculation(
    val quantityMilli: Long,
    val unitPriceMinor: Long,
    val unitCostMinor: Long,
    val lineDiscountMinor: Long = 0L
)

data class SaleCalculationResult(
    val subtotalMinor: Long,
    val totalDiscountMinor: Long,
    val taxableAmountMinor: Long,
    val taxMinor: Long,
    val grandTotalMinor: Long,
    val estimatedCogsMinor: Long
)

data class PeriodFinancialSummary(
    val grossSalesMinor: Long,
    val salesReturnsMinor: Long,
    val netSalesExclTaxMinor: Long,
    val taxCollectedMinor: Long,
    val cogsMinor: Long,
    val grossProfitMinor: Long,
    val operatingExpensesMinor: Long,
    val netProfitMinor: Long,
    val purchasesMinor: Long,
    val purchaseReturnsMinor: Long,
    val netPurchasesMinor: Long
)

object AccountingEngine {

    fun calculateSaleTotals(
        lines: List<CartLineCalculation>,
        cartDiscountMinor: Long = 0L,
        taxRateBps: Int = 0,
        isTaxInclusive: Boolean = false
    ): SaleCalculationResult {
        var subtotal = 0L
        var lineDiscounts = 0L
        var cogs = 0L
        for (line in lines) {
            val gross = MoneyUtils.calculateLineGrossMinor(line.quantityMilli, line.unitPriceMinor)
            subtotal += gross
            lineDiscounts += line.lineDiscountMinor.coerceAtMost(gross)
            cogs += MoneyUtils.calculateLineGrossMinor(line.quantityMilli, line.unitCostMinor)
        }
        val afterLineDiscounts = (subtotal - lineDiscounts).coerceAtLeast(0L)
        val clampedCartDiscount = cartDiscountMinor.coerceIn(0L, afterLineDiscounts)
        val totalDiscount = lineDiscounts + clampedCartDiscount
        val netBeforeTax = (subtotal - totalDiscount).coerceAtLeast(0L)

        val taxMinor: Long
        val grandTotal: Long
        val taxableAmount: Long
        if (taxRateBps <= 0) {
            taxMinor = 0L
            taxableAmount = netBeforeTax
            grandTotal = netBeforeTax
        } else if (isTaxInclusive) {
            val divisor = BigDecimal(10000 + taxRateBps)
            taxableAmount = BigDecimal(netBeforeTax)
                .multiply(BigDecimal(10000))
                .divide(divisor, 0, RoundingMode.HALF_UP)
                .longValueExact()
            taxMinor = netBeforeTax - taxableAmount
            grandTotal = netBeforeTax
        } else {
            taxableAmount = netBeforeTax
            taxMinor = MoneyUtils.calculateBpsAmount(netBeforeTax, taxRateBps)
            grandTotal = netBeforeTax + taxMinor
        }

        return SaleCalculationResult(
            subtotalMinor = subtotal,
            totalDiscountMinor = totalDiscount,
            taxableAmountMinor = taxableAmount,
            taxMinor = taxMinor,
            grandTotalMinor = grandTotal,
            estimatedCogsMinor = cogs
        )
    }

    /**
     * Strict commercial accounting calculation:
     * Gross Profit = Net Sales (excluding applicable tax, net of discounts and sales returns) - COGS
     * Net Profit = Gross Profit - Operating Expenses
     */
    fun calculatePeriodFinancials(
        sales: List<SaleEntity>,
        saleItemsBySaleId: Map<String, List<SaleItemEntity>>,
        purchases: List<PurchaseEntity>,
        expenses: List<ExpenseEntity>
    ): PeriodFinancialSummary {
        var grossSales = 0L
        var salesReturns = 0L
        var netSalesExclTax = 0L
        var taxCollected = 0L
        var totalCogs = 0L

        for (sale in sales) {
            if (sale.status == "CANCELLED") continue
            val saleGross = sale.subtotalMinor
            grossSales += saleGross
            salesReturns += sale.returnedMinor

            // Net billed excluding tax before returns
            val saleNetExclTaxFull = (sale.totalMinor - sale.taxMinor).coerceAtLeast(0L)
            // Proportionally adjust net sales and tax when partial/full returns occur
            if (sale.totalMinor > 0L && sale.returnedMinor > 0L) {
                val keptTotal = (sale.totalMinor - sale.returnedMinor).coerceAtLeast(0L)
                val keptNetExclTax = BigDecimal(saleNetExclTaxFull)
                    .multiply(BigDecimal(keptTotal))
                    .divide(BigDecimal(sale.totalMinor), 0, RoundingMode.HALF_UP)
                    .longValueExact()
                val keptTax = (keptTotal - keptNetExclTax).coerceAtLeast(0L)
                netSalesExclTax += keptNetExclTax
                taxCollected += keptTax
            } else {
                netSalesExclTax += saleNetExclTaxFull
                taxCollected += sale.taxMinor
            }

            val items = saleItemsBySaleId[sale.id].orEmpty()
            for (item in items) {
                val netQtyMilli = (item.quantityMilli - item.returnedQuantityMilli).coerceAtLeast(0L)
                if (item.itemType == "PRODUCT" && netQtyMilli > 0L) {
                    totalCogs += MoneyUtils.calculateLineGrossMinor(netQtyMilli, item.unitCostMinor)
                }
            }
        }

        var purchasesGross = 0L
        var purchaseReturns = 0L
        for (p in purchases) {
            purchasesGross += p.totalMinor
            purchaseReturns += p.returnedMinor
        }
        val netPurchases = (purchasesGross - purchaseReturns).coerceAtLeast(0L)

        val operatingExpenses = expenses.sumOf { it.amountMinor }
        val grossProfit = netSalesExclTax - totalCogs
        val netProfit = grossProfit - operatingExpenses

        return PeriodFinancialSummary(
            grossSalesMinor = grossSales,
            salesReturnsMinor = salesReturns,
            netSalesExclTaxMinor = netSalesExclTax,
            taxCollectedMinor = taxCollected,
            cogsMinor = totalCogs,
            grossProfitMinor = grossProfit,
            operatingExpensesMinor = operatingExpenses,
            netProfitMinor = netProfit,
            purchasesMinor = purchasesGross,
            purchaseReturnsMinor = purchaseReturns,
            netPurchasesMinor = netPurchases
        )
    }

    /**
     * Inventory Valuation = sum of positive on-hand stock * purchase cost.
     */
    fun calculateInventoryValuationMinor(products: List<ProductEntity>): Long {
        return products
            .filter { !it.isArchived && it.quantityMilli > 0L }
            .sumOf { MoneyUtils.calculateLineGrossMinor(it.quantityMilli, it.purchasePriceMinor) }
    }

    /**
     * Reconciled Customer Balance:
     * Positive value = customer owes business money (Receivable).
     */
    fun calculateCustomerBalanceMinor(
        openingBalanceMinor: Long,
        ledgerEntries: List<CustomerLedgerEntity>
    ): Long {
        var balance = openingBalanceMinor
        for (entry in ledgerEntries) {
            balance += when (entry.entryType) {
                "DEBIT" -> entry.amountMinor
                "CREDIT" -> -entry.amountMinor
                else -> 0L
            }
        }
        return balance
    }

    /**
     * Reconciled Supplier Balance:
     * Positive value = business owes supplier money (Payable).
     */
    fun calculateSupplierBalanceMinor(
        openingBalanceMinor: Long,
        ledgerEntries: List<SupplierLedgerEntity>
    ): Long {
        var balance = openingBalanceMinor
        for (entry in ledgerEntries) {
            balance += when (entry.entryType) {
                "CREDIT" -> entry.amountMinor
                "DEBIT" -> -entry.amountMinor
                else -> 0L
            }
        }
        return balance
    }
}

object SubscriptionPolicy {
    const val PRODUCT_ID_MONTHLY = "shopkeeper_pro_monthly"
    const val PRODUCT_ID_YEARLY = "shopkeeper_pro_yearly"
    const val MAX_FREE_PRODUCTS = 50
    const val MAX_FREE_CUSTOMERS = 50
    const val MAX_FREE_MONTHLY_SALES = 100
    const val OFFLINE_GRACE_WINDOW_MILLIS = 7L * 24L * 60L * 60L * 1000L // 7 days

    fun isEffectivelyPro(
        entitlement: SubscriptionEntitlementEntity?,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (entitlement == null || !entitlement.isPro) return false
        return when (entitlement.status) {
            "ACTIVE" -> {
                if (entitlement.expiryTimeMillis > 0L) {
                    nowMillis <= entitlement.expiryTimeMillis + OFFLINE_GRACE_WINDOW_MILLIS
                } else {
                    (nowMillis - entitlement.lastVerifiedMillis) <= OFFLINE_GRACE_WINDOW_MILLIS
                }
            }
            "GRACE_OFFLINE" -> {
                (nowMillis - entitlement.lastVerifiedMillis) <= OFFLINE_GRACE_WINDOW_MILLIS
            }
            else -> false
        }
    }
}
