package com.example

import com.example.data.local.entity.*
import com.example.domain.accounting.*
import com.example.domain.security.SecurityCryptoManager
import org.junit.Assert.*
import org.junit.Test

class AccountingAndSubscriptionTest {

    @Test
    fun moneyUtils_parsesAndFormatsDecimalSafeWithoutFloatError() {
        // 0.1 + 0.2 in floating point fails; in integer minor units it is exact
        val a = MoneyUtils.parseMajorToMinor("0.10")!!
        val b = MoneyUtils.parseMajorToMinor("0.20")!!
        assertEquals(30L, a + b)
        assertEquals("PKR 1,250.50", MoneyUtils.formatMinor(125050L, "PKR"))
        assertEquals("PKR 500", MoneyUtils.formatMinor(50000L, "PKR"))
        assertEquals(1500L, MoneyUtils.parseQtyToMilli("1.5"))
        assertEquals("1.5", MoneyUtils.formatQtyMilli(1500L))
    }

    @Test
    fun saleCalculation_handlesLineAndCartDiscountsAndExclusiveTax() {
        // 2.5 kg at PKR 200/kg = 500.00 (50000 minor), line discount 20.00 (2000)
        // 1 piece at PKR 300 = 300.00 (30000 minor)
        // Subtotal = 800.00; total line disc = 20.00; cart disc = 30.00 => net before tax = 750.00
        // Tax 10% (1000 bps) => 75.00; Grand Total = 825.00
        val result = AccountingEngine.calculateSaleTotals(
            lines = listOf(
                CartLineCalculation(quantityMilli = 2500L, unitPriceMinor = 20000L, unitCostMinor = 15000L, lineDiscountMinor = 2000L),
                CartLineCalculation(quantityMilli = 1000L, unitPriceMinor = 30000L, unitCostMinor = 20000L, lineDiscountMinor = 0L)
            ),
            cartDiscountMinor = 3000L,
            taxRateBps = 1000,
            isTaxInclusive = false
        )
        assertEquals(80000L, result.subtotalMinor)
        assertEquals(5000L, result.totalDiscountMinor)
        assertEquals(75000L, result.taxableAmountMinor)
        assertEquals(7500L, result.taxMinor)
        assertEquals(82500L, result.grandTotalMinor)
        // COGS = 2.5 * 150 + 1 * 200 = 375 + 200 = 575.00 (57500 minor)
        assertEquals(57500L, result.estimatedCogsMinor)
    }

    @Test
    fun periodFinancials_computesStrictGrossAndNetProfitWithReturnsAndTax() {
        // Sale 1: Net excl tax = 1000.00, Tax = 170.00, Total = 1170.00; 2 units sold, unitCost = 300.00 (COGS = 600.00)
        val sale1 = SaleEntity(
            id = "s1", invoiceNumber = "INV-1001", subtotalMinor = 100000L, discountMinor = 0L,
            taxRateBps = 1700, taxMinor = 17000L, totalMinor = 117000L, paidMinor = 117000L, dueMinor = 0L,
            paymentMethod = "CASH"
        )
        val items1 = listOf(
            SaleItemEntity(
                id = "si1", saleId = "s1", productId = "p1", itemNameSnapshot = "Sugar",
                quantityMilli = 2000L, returnedQuantityMilli = 0L, unitCostMinor = 30000L,
                unitPriceMinor = 50000L, lineTotalMinor = 100000L
            )
        )
        // Sale 2: 2 units at 500 = 1000.00, 1 unit returned (returnedMinor = 500.00), COGS per unit = 300.00
        val sale2 = SaleEntity(
            id = "s2", invoiceNumber = "INV-1002", subtotalMinor = 100000L, discountMinor = 0L,
            taxRateBps = 0, taxMinor = 0L, totalMinor = 100000L, paidMinor = 100000L, dueMinor = 0L,
            returnedMinor = 50000L, paymentMethod = "CASH", status = "PARTIAL_RETURN"
        )
        val items2 = listOf(
            SaleItemEntity(
                id = "si2", saleId = "s2", productId = "p1", itemNameSnapshot = "Sugar",
                quantityMilli = 2000L, returnedQuantityMilli = 1000L, unitCostMinor = 30000L,
                unitPriceMinor = 50000L, lineTotalMinor = 100000L
            )
        )
        val expenses = listOf(
            ExpenseEntity(id = "e1", categoryName = "Rent", title = "Shop Rent", amountMinor = 25000L, paymentMethod = "CASH")
        )
        val purchases = listOf(
            PurchaseEntity(
                id = "pur1", invoiceNumber = "PUR-2001", subtotalMinor = 80000L, totalMinor = 80000L,
                paidMinor = 50000L, dueMinor = 30000L, returnedMinor = 10000L, paymentMethod = "CASH"
            )
        )

        val summary = AccountingEngine.calculatePeriodFinancials(
            sales = listOf(sale1, sale2),
            saleItemsBySaleId = mapOf("s1" to items1, "s2" to items2),
            purchases = purchases,
            expenses = expenses
        )

        // Net Sales Excl Tax = 1000.00 + 500.00 = 1500.00 (150000 minor)
        assertEquals(150000L, summary.netSalesExclTaxMinor)
        assertEquals(17000L, summary.taxCollectedMinor)
        // COGS = (2 * 300) + ((2 - 1) * 300) = 900.00 (90000 minor)
        assertEquals(90000L, summary.cogsMinor)
        // Gross Profit = 1500.00 - 900.00 = 600.00 (60000 minor)
        assertEquals(60000L, summary.grossProfitMinor)
        // Net Profit = 600.00 - 250.00 = 350.00 (35000 minor)
        assertEquals(35000L, summary.netProfitMinor)
        // Net Purchases = 800.00 - 100.00 = 700.00 (70000 minor)
        assertEquals(70000L, summary.netPurchasesMinor)
    }

    @Test
    fun inventoryValuation_ignoresArchivedAndNegativeStock() {
        val products = listOf(
            ProductEntity(id = "1", name = "Tea", purchasePriceMinor = 10000L, quantityMilli = 5000L), // 500.00
            ProductEntity(id = "2", name = "Oil", purchasePriceMinor = 40000L, quantityMilli = 1500L), // 600.00
            ProductEntity(id = "3", name = "Archived", purchasePriceMinor = 90000L, quantityMilli = 10000L, isArchived = true),
            ProductEntity(id = "4", name = "Negative", purchasePriceMinor = 5000L, quantityMilli = -2000L)
        )
        assertEquals(110000L, AccountingEngine.calculateInventoryValuationMinor(products))
    }

    @Test
    fun khataBalances_reconcileCustomerAndSupplierLedgers() {
        val custEntries = listOf(
            CustomerLedgerEntity(id = "1", customerId = "c1", description = "Sale", amountMinor = 50000L, entryType = "DEBIT"),
            CustomerLedgerEntity(id = "2", customerId = "c1", description = "Part Pay", amountMinor = 20000L, entryType = "CREDIT")
        )
        assertEquals(40000L, AccountingEngine.calculateCustomerBalanceMinor(10000L, custEntries))

        val suppEntries = listOf(
            SupplierLedgerEntity(id = "1", supplierId = "s1", description = "Purchase", amountMinor = 100000L, entryType = "CREDIT"),
            SupplierLedgerEntity(id = "2", supplierId = "s1", description = "Paid", amountMinor = 35000L, entryType = "DEBIT")
        )
        assertEquals(70000L, AccountingEngine.calculateSupplierBalanceMinor(5000L, suppEntries))
    }

    @Test
    fun subscriptionPolicy_handlesActivePendingOfflineGraceAndExpired() {
        val now = 1_700_000_000_000L
        val active = SubscriptionEntitlementEntity(
            isPro = true, status = "ACTIVE",
            expiryTimeMillis = now + 86_400_000L,
            lastVerifiedMillis = now
        )
        assertTrue(SubscriptionPolicy.isEffectivelyPro(active, now))

        val offlineWithinGrace = SubscriptionEntitlementEntity(
            isPro = true, status = "GRACE_OFFLINE",
            expiryTimeMillis = now - 86_400_000L,
            lastVerifiedMillis = now - 3L * 24 * 60 * 60 * 1000
        )
        assertTrue(SubscriptionPolicy.isEffectivelyPro(offlineWithinGrace, now))

        val offlinePastGrace = offlineWithinGrace.copy(
            lastVerifiedMillis = now - 10L * 24 * 60 * 60 * 1000
        )
        assertFalse(SubscriptionPolicy.isEffectivelyPro(offlinePastGrace, now))

        val pending = SubscriptionEntitlementEntity(isPro = false, status = "PENDING")
        assertFalse(SubscriptionPolicy.isEffectivelyPro(pending, now))

        val expired = SubscriptionEntitlementEntity(isPro = false, status = "EXPIRED")
        assertFalse(SubscriptionPolicy.isEffectivelyPro(expired, now))
    }

    @Test
    fun securityPinHashing_verifiesValidPinAndRejectsWrongPin() {
        val hashed = SecurityCryptoManager.hashPin("4829")
        assertTrue(SecurityCryptoManager.verifyPin("4829", hashed.hashBase64, hashed.saltBase64))
        assertFalse(SecurityCryptoManager.verifyPin("1234", hashed.hashBase64, hashed.saltBase64))
    }
}
