package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.ShopKeeperDatabase
import com.example.data.local.entity.*
import com.example.domain.accounting.AccountingEngine
import com.example.domain.accounting.CartLineCalculation
import com.example.domain.accounting.MoneyUtils
import com.example.domain.accounting.SubscriptionPolicy
import com.example.domain.security.SecurityCryptoManager
import kotlinx.coroutines.flow.Flow
import java.util.Calendar
import java.util.UUID

data class PosCartLineInput(
    val productId: String? = null,
    val serviceId: String? = null,
    val itemType: String = "PRODUCT",
    val itemName: String,
    val unit: String = "Piece",
    val quantityMilli: Long,
    val unitCostMinor: Long,
    val unitPriceMinor: Long,
    val lineDiscountMinor: Long = 0L
)

data class SplitPaymentPart(
    val paymentMethod: String,
    val amountMinor: Long
)

data class PurchaseLineInput(
    val productId: String,
    val productName: String,
    val unit: String,
    val quantityMilli: Long,
    val unitCostMinor: Long
)

interface IShopKeeperRepository {
    val businessFlow: Flow<BusinessEntity?>
    val settingsFlow: Flow<AppSettingsEntity?>
    val entitlementFlow: Flow<SubscriptionEntitlementEntity?>
    val activeProductsFlow: Flow<List<ProductEntity>>
    val lowStockProductsFlow: Flow<List<ProductEntity>>
    val activeCustomersFlow: Flow<List<CustomerEntity>>
    val activeSuppliersFlow: Flow<List<SupplierEntity>>
    val salesFlow: Flow<List<SaleEntity>>
    val saleItemsFlow: Flow<List<SaleItemEntity>>
    val purchasesFlow: Flow<List<PurchaseEntity>>
    val expensesFlow: Flow<List<ExpenseEntity>>
    val paymentsFlow: Flow<List<PaymentEntity>>
    val customerLedgerFlow: Flow<List<CustomerLedgerEntity>>
    val supplierLedgerFlow: Flow<List<SupplierLedgerEntity>>
    val servicesFlow: Flow<List<ServiceEntity>>
    val appointmentsFlow: Flow<List<AppointmentEntity>>
    val staffFlow: Flow<List<StaffEntity>>
    val auditLogsFlow: Flow<List<AuditLogEntity>>
    val stockMovementsFlow: Flow<List<StockMovementEntity>>

    fun observeCategories(type: String): Flow<List<CategoryEntity>>
    fun observeExpiringProducts(withinDays: Int = 30): Flow<List<ProductEntity>>
    fun observeProductVariants(productId: String): Flow<List<ProductVariantEntity>>
    fun observeProductStockMovements(productId: String): Flow<List<StockMovementEntity>>
    fun observeCustomerLedger(customerId: String): Flow<List<CustomerLedgerEntity>>
    fun observeSupplierLedger(supplierId: String): Flow<List<SupplierLedgerEntity>>

    suspend fun ensureDefaultsInitialized()
    suspend fun completeOnboarding(
        business: BusinessEntity,
        languageCode: String,
        pin: String?
    )
    suspend fun updateBusiness(business: BusinessEntity)
    suspend fun updateSettings(transform: (AppSettingsEntity) -> AppSettingsEntity)
    suspend fun setPin(pin: String?)
    suspend fun verifyPin(pin: String): Boolean

    suspend fun addCategory(name: String, type: String): Result<Unit>
    suspend fun saveProduct(product: ProductEntity, isNew: Boolean): Result<ProductEntity>
    suspend fun deleteProduct(productId: String): Result<Unit>
    suspend fun adjustProductStock(productId: String, deltaMilli: Long, reason: String): Result<Unit>
    suspend fun saveProductVariant(variant: ProductVariantEntity): Result<Unit>
    suspend fun deleteProductVariant(variantId: String)
    suspend fun findProductByBarcode(barcode: String): ProductEntity?

    suspend fun completeSale(
        lines: List<PosCartLineInput>,
        customerId: String?,
        cartDiscountMinor: Long,
        taxRateBps: Int,
        isTaxInclusive: Boolean,
        paymentMethod: String,
        paidMinor: Long,
        splitParts: List<SplitPaymentPart> = emptyList(),
        notes: String = ""
    ): Result<SaleEntity>

    suspend fun returnSale(
        saleId: String,
        returnQtyBySaleItemId: Map<String, Long>,
        reason: String
    ): Result<SaleEntity>

    suspend fun cancelSale(saleId: String, reason: String): Result<SaleEntity>
    suspend fun getSaleItems(saleId: String): List<SaleItemEntity>

    suspend fun createPurchase(
        supplierId: String?,
        lines: List<PurchaseLineInput>,
        discountMinor: Long,
        taxMinor: Long,
        paidMinor: Long,
        paymentMethod: String,
        notes: String = ""
    ): Result<PurchaseEntity>

    suspend fun returnPurchase(
        purchaseId: String,
        returnQtyByPurchaseItemId: Map<String, Long>,
        reason: String
    ): Result<PurchaseEntity>

    suspend fun getPurchaseItems(purchaseId: String): List<PurchaseItemEntity>

    suspend fun saveCustomer(customer: CustomerEntity, isNew: Boolean): Result<CustomerEntity>
    suspend fun deleteCustomer(customerId: String): Result<Unit>
    suspend fun recordCustomerPayment(
        customerId: String,
        amountMinor: Long,
        paymentMethod: String,
        description: String
    ): Result<Unit>
    suspend fun recordCustomerManualAdjustment(
        customerId: String,
        amountMinor: Long,
        entryType: String,
        reason: String
    ): Result<Unit>

    suspend fun saveSupplier(supplier: SupplierEntity, isNew: Boolean): Result<SupplierEntity>
    suspend fun deleteSupplier(supplierId: String): Result<Unit>
    suspend fun recordSupplierPayment(
        supplierId: String,
        amountMinor: Long,
        paymentMethod: String,
        description: String
    ): Result<Unit>
    suspend fun recordSupplierManualAdjustment(
        supplierId: String,
        amountMinor: Long,
        entryType: String,
        reason: String
    ): Result<Unit>

    suspend fun saveExpense(expense: ExpenseEntity): Result<Unit>
    suspend fun deleteExpense(expenseId: String)

    suspend fun saveService(service: ServiceEntity): Result<Unit>
    suspend fun deleteService(serviceId: String)
    suspend fun saveAppointment(appointment: AppointmentEntity): Result<Unit>
    suspend fun completeAppointment(
        appointmentId: String,
        paymentMethod: String,
        paidMinor: Long
    ): Result<SaleEntity>
    suspend fun cancelAppointment(appointmentId: String)

    suspend fun saveStaff(staff: StaffEntity): Result<Unit>
    suspend fun setActiveStaff(staffId: String)
    suspend fun deleteAccountAndAllLocalData()
}

class ShopKeeperRepository(
    private val db: ShopKeeperDatabase
) : IShopKeeperRepository {

    private val bsDao = db.businessSettingsDao()
    private val invDao = db.inventoryDao()
    private val tradeDao = db.tradeDao()
    private val partyDao = db.partyExpenseServiceDao()

    override val businessFlow = bsDao.observeBusiness()
    override val settingsFlow = bsDao.observeSettings()
    override val entitlementFlow = bsDao.observeEntitlement()
    override val activeProductsFlow = invDao.observeActiveProducts()
    override val lowStockProductsFlow = invDao.observeLowStockProducts()
    override val activeCustomersFlow = partyDao.observeActiveCustomers()
    override val activeSuppliersFlow = partyDao.observeActiveSuppliers()
    override val salesFlow = tradeDao.observeAllSales()
    override val saleItemsFlow = tradeDao.observeAllSaleItems()
    override val purchasesFlow = tradeDao.observeAllPurchases()
    override val expensesFlow = partyDao.observeAllExpenses()
    override val paymentsFlow = tradeDao.observeAllPayments()
    override val customerLedgerFlow = partyDao.observeAllCustomerLedger()
    override val supplierLedgerFlow = partyDao.observeAllSupplierLedger()
    override val servicesFlow = partyDao.observeActiveServices()
    override val appointmentsFlow = partyDao.observeAllAppointments()
    override val staffFlow = bsDao.observeActiveStaff()
    override val auditLogsFlow = bsDao.observeAuditLogs(250)
    override val stockMovementsFlow = invDao.observeRecentStockMovements(150)

    override fun observeCategories(type: String) = bsDao.observeCategoriesByType(type)

    override fun observeExpiringProducts(withinDays: Int): Flow<List<ProductEntity>> {
        val threshold = System.currentTimeMillis() + withinDays.toLong() * 24 * 60 * 60 * 1000
        return invDao.observeExpiringProducts(threshold)
    }

    override fun observeProductVariants(productId: String) = invDao.observeVariantsForProduct(productId)
    override fun observeProductStockMovements(productId: String) = invDao.observeStockMovements(productId)
    override fun observeCustomerLedger(customerId: String) = partyDao.observeCustomerLedger(customerId)
    override fun observeSupplierLedger(supplierId: String) = partyDao.observeSupplierLedger(supplierId)

    override suspend fun ensureDefaultsInitialized() {
        db.withTransaction {
            if (bsDao.getSettings() == null) {
                bsDao.upsertSettings(AppSettingsEntity())
            }
            if (bsDao.getEntitlement() == null) {
                bsDao.upsertEntitlement(SubscriptionEntitlementEntity())
            }
            val existingStaff = bsDao.getAllStaff()
            if (existingStaff.isEmpty()) {
                bsDao.upsertStaff(
                    StaffEntity(
                        id = "owner-default",
                        name = "Owner",
                        role = "OWNER",
                        canViewDashboard = true,
                        canCreateSales = true,
                        canEditProducts = true,
                        canViewProfit = true,
                        canViewExpenses = true,
                        canManageCustomers = true,
                        canManageSuppliers = true,
                        canAccessReports = true,
                        canManageSettings = true,
                        canEditSalePrice = true,
                        canReturnSale = true
                    )
                )
            }
            val defaultProductCategories = listOf(
                "General", "Groceries", "Beverages", "Clothing", "Electronics",
                "Mobile Accessories", "Medicines", "Hardware", "Cosmetics"
            )
            val defaultExpenseCategories = listOf(
                "Rent", "Electricity", "Water", "Internet", "Salaries",
                "Transport", "Maintenance", "Marketing", "Other"
            )
            val existingCats = bsDao.getAllCategories()
            if (existingCats.isEmpty()) {
                val cats = defaultProductCategories.map {
                    CategoryEntity(id = "cat-prod-${it.lowercase().replace(" ", "_")}", name = it, type = "PRODUCT")
                } + defaultExpenseCategories.map {
                    CategoryEntity(id = "cat-exp-${it.lowercase().replace(" ", "_")}", name = it, type = "EXPENSE")
                }
                bsDao.insertCategories(cats)
            }
        }
    }

    override suspend fun completeOnboarding(
        business: BusinessEntity,
        languageCode: String,
        pin: String?
    ) {
        db.withTransaction {
            bsDao.upsertBusiness(business.copy(id = "primary", updatedAt = System.currentTimeMillis()))
            val currentSettings = bsDao.getSettings() ?: AppSettingsEntity()
            val pinHashResult = if (!pin.isNullOrBlank()) SecurityCryptoManager.hashPin(pin) else null
            bsDao.upsertSettings(
                currentSettings.copy(
                    onboardingCompleted = true,
                    languageCode = languageCode,
                    pinEnabled = pinHashResult != null,
                    pinHash = pinHashResult?.hashBase64.orEmpty(),
                    pinSalt = pinHashResult?.saltBase64.orEmpty(),
                    updatedAt = System.currentTimeMillis()
                )
            )
            val owner = bsDao.getStaffById("owner-default")
            if (owner != null && business.ownerName.isNotBlank()) {
                bsDao.upsertStaff(owner.copy(name = business.ownerName))
            }
            logAudit("ONBOARDING_COMPLETE", "BUSINESS", business.id, "Initialized business profile: ${business.name}")
        }
    }

    override suspend fun updateBusiness(business: BusinessEntity) {
        db.withTransaction {
            bsDao.upsertBusiness(business.copy(id = "primary", updatedAt = System.currentTimeMillis()))
            logAudit("UPDATE_BUSINESS", "BUSINESS", business.id, "Updated business profile")
        }
    }

    override suspend fun updateSettings(transform: (AppSettingsEntity) -> AppSettingsEntity) {
        db.withTransaction {
            val current = bsDao.getSettings() ?: AppSettingsEntity()
            val updated = transform(current).copy(updatedAt = System.currentTimeMillis())
            bsDao.upsertSettings(updated)
        }
    }

    override suspend fun setPin(pin: String?) {
        updateSettings { current ->
            if (pin.isNullOrBlank()) {
                current.copy(pinEnabled = false, pinHash = "", pinSalt = "", biometricEnabled = false)
            } else {
                val hashed = SecurityCryptoManager.hashPin(pin)
                current.copy(pinEnabled = true, pinHash = hashed.hashBase64, pinSalt = hashed.saltBase64)
            }
        }
    }

    override suspend fun verifyPin(pin: String): Boolean {
        val settings = bsDao.getSettings() ?: return false
        if (!settings.pinEnabled) return true
        return SecurityCryptoManager.verifyPin(pin, settings.pinHash, settings.pinSalt)
    }

    override suspend fun addCategory(name: String, type: String): Result<Unit> {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("Category name is required"))
        return try {
            bsDao.insertCategory(
                CategoryEntity(
                    id = UUID.randomUUID().toString(),
                    name = trimmed,
                    type = type,
                    isCustom = true
                )
            )
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun saveProduct(product: ProductEntity, isNew: Boolean): Result<ProductEntity> {
        if (product.name.isBlank()) {
            return Result.failure(IllegalArgumentException("Product name is required"))
        }
        if (product.purchasePriceMinor < 0L || product.sellingPriceMinor < 0L) {
            return Result.failure(IllegalArgumentException("Prices cannot be negative"))
        }
        val cleanBarcode = product.barcode?.trim()?.ifBlank { null }
        val normalized = product.copy(
            name = product.name.trim(),
            sku = product.sku.trim(),
            barcode = cleanBarcode,
            updatedAt = System.currentTimeMillis()
        )

        return try {
            db.withTransaction {
                if (isNew && !isProActive()) {
                    val count = invDao.countActiveProducts()
                    if (count >= SubscriptionPolicy.MAX_FREE_PRODUCTS) {
                        throw IllegalStateException("Free plan supports up to ${SubscriptionPolicy.MAX_FREE_PRODUCTS} products. Upgrade to ShopKeeper Pro for unlimited products.")
                    }
                }
                if (cleanBarcode != null) {
                    val duplicate = invDao.findDuplicateBarcode(cleanBarcode, normalized.id)
                    if (duplicate != null) {
                        throw IllegalArgumentException("Barcode $cleanBarcode is already assigned to ${duplicate.name}")
                    }
                }
                val previous = invDao.getProductById(normalized.id)
                invDao.upsertProduct(normalized)

                if (isNew && normalized.quantityMilli != 0L) {
                    invDao.insertStockMovement(
                        StockMovementEntity(
                            id = UUID.randomUUID().toString(),
                            productId = normalized.id,
                            movementType = "OPENING",
                            quantityDeltaMilli = normalized.quantityMilli,
                            unitCostMinor = normalized.purchasePriceMinor,
                            reason = "Opening Stock"
                        )
                    )
                } else if (previous != null && previous.quantityMilli != normalized.quantityMilli) {
                    val delta = normalized.quantityMilli - previous.quantityMilli
                    invDao.insertStockMovement(
                        StockMovementEntity(
                            id = UUID.randomUUID().toString(),
                            productId = normalized.id,
                            movementType = if (delta >= 0) "ADJUSTMENT_IN" else "ADJUSTMENT_OUT",
                            quantityDeltaMilli = delta,
                            unitCostMinor = normalized.purchasePriceMinor,
                            reason = "Manual Edit"
                        )
                    )
                }
                logAudit(
                    action = if (isNew) "CREATE_PRODUCT" else "UPDATE_PRODUCT",
                    entityType = "PRODUCT",
                    entityId = normalized.id,
                    summary = "${if (isNew) "Added" else "Updated"} product: ${normalized.name}"
                )
            }
            Result.success(normalized)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteProduct(productId: String): Result<Unit> {
        return try {
            db.withTransaction {
                val product = invDao.getProductById(productId) ?: return@withTransaction
                // Archive instead of hard-delete so historical sales & invoices remain intact
                invDao.archiveProduct(productId)
                logAudit("ARCHIVE_PRODUCT", "PRODUCT", productId, "Archived product: ${product.name}")
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun adjustProductStock(
        productId: String,
        deltaMilli: Long,
        reason: String
    ): Result<Unit> {
        if (deltaMilli == 0L) return Result.failure(IllegalArgumentException("Adjustment quantity cannot be zero"))
        return try {
            db.withTransaction {
                val settings = bsDao.getSettings() ?: AppSettingsEntity()
                val product = invDao.getProductById(productId)
                    ?: throw IllegalArgumentException("Product not found")
                val newQty = product.quantityMilli + deltaMilli
                if (newQty < 0L && !settings.allowNegativeStock) {
                    throw IllegalStateException("Negative stock is disabled. Available: ${MoneyUtils.formatQtyMilli(product.quantityMilli)}")
                }
                invDao.adjustStock(productId, deltaMilli)
                invDao.insertStockMovement(
                    StockMovementEntity(
                        id = UUID.randomUUID().toString(),
                        productId = productId,
                        movementType = if (deltaMilli > 0L) "ADJUSTMENT_IN" else "ADJUSTMENT_OUT",
                        quantityDeltaMilli = deltaMilli,
                        unitCostMinor = product.purchasePriceMinor,
                        reason = reason.ifBlank { "Stock Adjustment" }
                    )
                )
                logAudit("STOCK_ADJUST", "PRODUCT", productId, "Adjusted ${product.name} by ${MoneyUtils.formatQtyMilli(deltaMilli)} ($reason)")
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun saveProductVariant(variant: ProductVariantEntity): Result<Unit> {
        if (variant.variantName.isBlank()) return Result.failure(IllegalArgumentException("Variant name required"))
        invDao.upsertVariant(variant)
        return Result.success(Unit)
    }

    override suspend fun deleteProductVariant(variantId: String) {
        invDao.deleteVariant(variantId)
    }

    override suspend fun findProductByBarcode(barcode: String): ProductEntity? {
        return invDao.getProductByBarcode(barcode.trim())
    }

    override suspend fun completeSale(
        lines: List<PosCartLineInput>,
        customerId: String?,
        cartDiscountMinor: Long,
        taxRateBps: Int,
        isTaxInclusive: Boolean,
        paymentMethod: String,
        paidMinor: Long,
        splitParts: List<SplitPaymentPart>,
        notes: String
    ): Result<SaleEntity> {
        if (lines.isEmpty()) {
            return Result.failure(IllegalArgumentException("Cart is empty"))
        }
        return try {
            var createdSale: SaleEntity? = null
            db.withTransaction {
                val settings = bsDao.getSettings() ?: AppSettingsEntity()
                if (!isProActive()) {
                    val monthStart = startOfCurrentMonthMillis()
                    val monthlyCount = tradeDao.countSalesSince(monthStart)
                    if (monthlyCount >= SubscriptionPolicy.MAX_FREE_MONTHLY_SALES) {
                        throw IllegalStateException("Free plan supports up to ${SubscriptionPolicy.MAX_FREE_MONTHLY_SALES} sales per month. Upgrade to ShopKeeper Pro for unlimited sales.")
                    }
                }

                // Validate stock for all product lines before writing
                for (line in lines) {
                    if (line.quantityMilli <= 0L) throw IllegalArgumentException("Invalid quantity for ${line.itemName}")
                    if (line.itemType == "PRODUCT" && line.productId != null) {
                        val product = invDao.getProductById(line.productId)
                            ?: throw IllegalArgumentException("Product not found: ${line.itemName}")
                        if (!settings.allowNegativeStock && product.quantityMilli < line.quantityMilli) {
                            throw IllegalStateException(
                                "Insufficient stock for ${product.name}. Available: ${MoneyUtils.formatQtyMilli(product.quantityMilli)} ${product.unit}"
                            )
                        }
                    }
                }

                val calc = AccountingEngine.calculateSaleTotals(
                    lines = lines.map {
                        CartLineCalculation(
                            quantityMilli = it.quantityMilli,
                            unitPriceMinor = it.unitPriceMinor,
                            unitCostMinor = it.unitCostMinor,
                            lineDiscountMinor = it.lineDiscountMinor
                        )
                    },
                    cartDiscountMinor = cartDiscountMinor,
                    taxRateBps = taxRateBps,
                    isTaxInclusive = isTaxInclusive
                )

                val effectivePaid = if (paymentMethod == "CREDIT") {
                    0L
                } else if (paymentMethod == "SPLIT" && splitParts.isNotEmpty()) {
                    splitParts.sumOf { it.amountMinor.coerceAtLeast(0L) }.coerceAtMost(calc.grandTotalMinor)
                } else {
                    paidMinor.coerceIn(0L, calc.grandTotalMinor)
                }
                val dueMinor = (calc.grandTotalMinor - effectivePaid).coerceAtLeast(0L)

                if (dueMinor > 0L && customerId == null) {
                    throw IllegalArgumentException("Select a customer to record credit or partial payment balance")
                }

                val customer = customerId?.let { partyDao.getCustomerById(it) }
                val activeStaff = bsDao.getStaffById(settings.activeStaffId)
                val invoiceNumber = "${settings.invoicePrefix}-${settings.nextInvoiceSeq}"
                val now = System.currentTimeMillis()
                val saleId = UUID.randomUUID().toString()

                val sale = SaleEntity(
                    id = saleId,
                    invoiceNumber = invoiceNumber,
                    customerId = customer?.id,
                    customerNameSnapshot = customer?.name ?: "Walk-in Customer",
                    staffId = activeStaff?.id,
                    staffNameSnapshot = activeStaff?.name ?: "Owner",
                    subtotalMinor = calc.subtotalMinor,
                    discountMinor = calc.totalDiscountMinor,
                    taxRateBps = taxRateBps,
                    taxMinor = calc.taxMinor,
                    totalMinor = calc.grandTotalMinor,
                    paidMinor = effectivePaid,
                    dueMinor = dueMinor,
                    paymentMethod = paymentMethod,
                    status = "COMPLETED",
                    notes = notes.trim(),
                    createdAt = now,
                    updatedAt = now
                )

                val saleItems = lines.map { line ->
                    SaleItemEntity(
                        id = UUID.randomUUID().toString(),
                        saleId = saleId,
                        productId = line.productId,
                        serviceId = line.serviceId,
                        itemType = line.itemType,
                        itemNameSnapshot = line.itemName,
                        unitSnapshot = line.unit,
                        quantityMilli = line.quantityMilli,
                        unitCostMinor = line.unitCostMinor,
                        unitPriceMinor = line.unitPriceMinor,
                        discountMinor = line.lineDiscountMinor,
                        lineTotalMinor = MoneyUtils.calculateLineTotalMinor(
                            line.quantityMilli,
                            line.unitPriceMinor,
                            line.lineDiscountMinor
                        )
                    )
                }

                tradeDao.insertSale(sale)
                tradeDao.insertSaleItems(saleItems)

                // Update inventory & stock movements atomically
                for (item in saleItems) {
                    if (item.itemType == "PRODUCT" && item.productId != null) {
                        invDao.adjustStock(item.productId, -item.quantityMilli, now)
                        invDao.insertStockMovement(
                            StockMovementEntity(
                                id = UUID.randomUUID().toString(),
                                productId = item.productId,
                                movementType = "SALE",
                                quantityDeltaMilli = -item.quantityMilli,
                                unitCostMinor = item.unitCostMinor,
                                referenceInvoice = invoiceNumber,
                                reason = "Sale $invoiceNumber",
                                createdAt = now
                            )
                        )
                    }
                }

                // Record payment(s)
                if (paymentMethod == "SPLIT" && splitParts.isNotEmpty()) {
                    for (part in splitParts.filter { it.amountMinor > 0L }) {
                        tradeDao.insertPayment(
                            PaymentEntity(
                                id = UUID.randomUUID().toString(),
                                referenceId = saleId,
                                referenceType = "SALE",
                                partyId = customer?.id,
                                partyType = if (customer != null) "CUSTOMER" else "NONE",
                                direction = "IN",
                                amountMinor = part.amountMinor,
                                paymentMethod = part.paymentMethod,
                                note = "Split payment for $invoiceNumber",
                                createdAt = now
                            )
                        )
                    }
                } else if (effectivePaid > 0L) {
                    tradeDao.insertPayment(
                        PaymentEntity(
                            id = UUID.randomUUID().toString(),
                            referenceId = saleId,
                            referenceType = "SALE",
                            partyId = customer?.id,
                            partyType = if (customer != null) "CUSTOMER" else "NONE",
                            direction = "IN",
                            amountMinor = effectivePaid,
                            paymentMethod = paymentMethod,
                            note = "Payment for $invoiceNumber",
                            createdAt = now
                        )
                    )
                }

                // Reconcile Customer Khata Ledger
                if (customer != null) {
                    partyDao.insertCustomerLedgerEntry(
                        CustomerLedgerEntity(
                            id = UUID.randomUUID().toString(),
                            customerId = customer.id,
                            entryDate = now,
                            description = "Sale Invoice $invoiceNumber",
                            amountMinor = sale.totalMinor,
                            entryType = "DEBIT",
                            referenceInvoice = invoiceNumber,
                            paymentMethod = paymentMethod,
                            createdAt = now
                        )
                    )
                    if (effectivePaid > 0L) {
                        partyDao.insertCustomerLedgerEntry(
                            CustomerLedgerEntity(
                                id = UUID.randomUUID().toString(),
                                customerId = customer.id,
                                entryDate = now,
                                description = "Payment Received ($invoiceNumber)",
                                amountMinor = effectivePaid,
                                entryType = "CREDIT",
                                referenceInvoice = invoiceNumber,
                                paymentMethod = paymentMethod,
                                createdAt = now + 1
                            )
                        )
                    }
                }

                bsDao.upsertSettings(settings.copy(nextInvoiceSeq = settings.nextInvoiceSeq + 1, updatedAt = now))
                logAudit("CREATE_SALE", "SALE", saleId, "Completed sale $invoiceNumber")
                createdSale = sale
            }
            Result.success(createdSale!!)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun returnSale(
        saleId: String,
        returnQtyBySaleItemId: Map<String, Long>,
        reason: String
    ): Result<SaleEntity> {
        return try {
            var updatedSale: SaleEntity? = null
            db.withTransaction {
                val sale = tradeDao.getSaleById(saleId) ?: throw IllegalArgumentException("Sale not found")
                if (sale.status == "CANCELLED" || sale.status == "RETURNED") {
                    throw IllegalStateException("Sale is already returned or cancelled")
                }
                val items = tradeDao.getSaleItems(saleId)
                val now = System.currentTimeMillis()
                var returnAmountTotal = 0L
                var allFullyReturned = true

                for (item in items) {
                    val reqReturn = returnQtyBySaleItemId[item.id] ?: 0L
                    val remainingQty = (item.quantityMilli - item.returnedQuantityMilli).coerceAtLeast(0L)
                    val clampedReturn = reqReturn.coerceIn(0L, remainingQty)
                    if (clampedReturn > 0L) {
                        val lineRatioReturn = if (item.quantityMilli > 0L) {
                            java.math.BigDecimal(item.lineTotalMinor)
                                .multiply(java.math.BigDecimal(clampedReturn))
                                .divide(java.math.BigDecimal(item.quantityMilli), 0, java.math.RoundingMode.HALF_UP)
                                .longValueExact()
                        } else 0L
                        // Proportional tax portion on returned item
                        val taxShare = if (sale.subtotalMinor > 0L && sale.taxMinor > 0L) {
                            java.math.BigDecimal(sale.taxMinor)
                                .multiply(java.math.BigDecimal(lineRatioReturn))
                                .divide(java.math.BigDecimal(sale.subtotalMinor), 0, java.math.RoundingMode.HALF_UP)
                                .longValueExact()
                        } else 0L
                        returnAmountTotal += lineRatioReturn + taxShare

                        tradeDao.updateSaleItem(item.copy(returnedQuantityMilli = item.returnedQuantityMilli + clampedReturn))

                        if (item.itemType == "PRODUCT" && item.productId != null) {
                            invDao.adjustStock(item.productId, clampedReturn, now)
                            invDao.insertStockMovement(
                                StockMovementEntity(
                                    id = UUID.randomUUID().toString(),
                                    productId = item.productId,
                                    movementType = "SALE_RETURN",
                                    quantityDeltaMilli = clampedReturn,
                                    unitCostMinor = item.unitCostMinor,
                                    referenceInvoice = sale.invoiceNumber,
                                    reason = reason.ifBlank { "Sale Return ${sale.invoiceNumber}" },
                                    createdAt = now
                                )
                            )
                        }
                    }
                    if (item.returnedQuantityMilli + clampedReturn < item.quantityMilli) {
                        allFullyReturned = false
                    }
                }

                if (returnAmountTotal <= 0L) {
                    throw IllegalArgumentException("Select at least one item quantity to return")
                }

                val newReturned = (sale.returnedMinor + returnAmountTotal).coerceAtMost(sale.totalMinor)
                val newDue = (sale.dueMinor - returnAmountTotal).coerceAtLeast(0L)
                val newStatus = if (allFullyReturned || newReturned >= sale.totalMinor) "RETURNED" else "PARTIAL_RETURN"

                val saved = sale.copy(
                    returnedMinor = newReturned,
                    dueMinor = newDue,
                    status = newStatus,
                    updatedAt = now
                )
                tradeDao.updateSale(saved)

                if (sale.customerId != null) {
                    partyDao.insertCustomerLedgerEntry(
                        CustomerLedgerEntity(
                            id = UUID.randomUUID().toString(),
                            customerId = sale.customerId,
                            entryDate = now,
                            description = "Sale Return (${sale.invoiceNumber}): ${reason.ifBlank { "Goods returned" }}",
                            amountMinor = returnAmountTotal,
                            entryType = "CREDIT",
                            referenceInvoice = sale.invoiceNumber,
                            createdAt = now
                        )
                    )
                }

                logAudit("SALE_RETURN", "SALE", saleId, "Recorded return on ${sale.invoiceNumber}")
                updatedSale = saved
            }
            Result.success(updatedSale!!)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun cancelSale(saleId: String, reason: String): Result<SaleEntity> {
        val items = tradeDao.getSaleItems(saleId)
        val fullMap = items.associate { it.id to (it.quantityMilli - it.returnedQuantityMilli).coerceAtLeast(0L) }
        return returnSale(saleId, fullMap, reason.ifBlank { "Sale Cancelled" })
    }

    override suspend fun getSaleItems(saleId: String): List<SaleItemEntity> = tradeDao.getSaleItems(saleId)

    override suspend fun createPurchase(
        supplierId: String?,
        lines: List<PurchaseLineInput>,
        discountMinor: Long,
        taxMinor: Long,
        paidMinor: Long,
        paymentMethod: String,
        notes: String
    ): Result<PurchaseEntity> {
        if (lines.isEmpty()) return Result.failure(IllegalArgumentException("Add at least one product to purchase"))
        return try {
            var created: PurchaseEntity? = null
            db.withTransaction {
                val settings = bsDao.getSettings() ?: AppSettingsEntity()
                val supplier = supplierId?.let { partyDao.getSupplierById(it) }
                val now = System.currentTimeMillis()
                val invoiceNumber = "PUR-${settings.nextPurchaseSeq}"
                val purchaseId = UUID.randomUUID().toString()

                var subtotal = 0L
                val purchaseItems = lines.map { line ->
                    val lineTotal = MoneyUtils.calculateLineGrossMinor(line.quantityMilli, line.unitCostMinor)
                    subtotal += lineTotal
                    PurchaseItemEntity(
                        id = UUID.randomUUID().toString(),
                        purchaseId = purchaseId,
                        productId = line.productId,
                        productNameSnapshot = line.productName,
                        unitSnapshot = line.unit,
                        quantityMilli = line.quantityMilli,
                        unitCostMinor = line.unitCostMinor,
                        lineTotalMinor = lineTotal
                    )
                }

                val clampedDiscount = discountMinor.coerceIn(0L, subtotal)
                val totalMinor = (subtotal - clampedDiscount + taxMinor.coerceAtLeast(0L)).coerceAtLeast(0L)
                val effectivePaid = if (paymentMethod == "CREDIT") 0L else paidMinor.coerceIn(0L, totalMinor)
                val dueMinor = (totalMinor - effectivePaid).coerceAtLeast(0L)

                if (dueMinor > 0L && supplier == null) {
                    throw IllegalArgumentException("Select a supplier to record unpaid balance")
                }

                val purchase = PurchaseEntity(
                    id = purchaseId,
                    invoiceNumber = invoiceNumber,
                    supplierId = supplier?.id,
                    supplierNameSnapshot = supplier?.name ?: "Cash Supplier",
                    subtotalMinor = subtotal,
                    discountMinor = clampedDiscount,
                    taxMinor = taxMinor.coerceAtLeast(0L),
                    totalMinor = totalMinor,
                    paidMinor = effectivePaid,
                    dueMinor = dueMinor,
                    paymentMethod = paymentMethod,
                    status = "COMPLETED",
                    notes = notes.trim(),
                    createdAt = now,
                    updatedAt = now
                )

                tradeDao.insertPurchase(purchase)
                tradeDao.insertPurchaseItems(purchaseItems)

                // Increase inventory & update product purchase cost atomically
                for (item in purchaseItems) {
                    val productId = item.productId ?: continue
                    invDao.adjustStock(productId, item.quantityMilli, now)
                    invDao.updatePurchasePrice(productId, item.unitCostMinor, now)
                    invDao.insertStockMovement(
                        StockMovementEntity(
                            id = UUID.randomUUID().toString(),
                            productId = productId,
                            movementType = "PURCHASE",
                            quantityDeltaMilli = item.quantityMilli,
                            unitCostMinor = item.unitCostMinor,
                            referenceInvoice = invoiceNumber,
                            reason = "Purchase $invoiceNumber",
                            createdAt = now
                        )
                    )
                }

                if (effectivePaid > 0L) {
                    tradeDao.insertPayment(
                        PaymentEntity(
                            id = UUID.randomUUID().toString(),
                            referenceId = purchaseId,
                            referenceType = "PURCHASE",
                            partyId = supplier?.id,
                            partyType = if (supplier != null) "SUPPLIER" else "NONE",
                            direction = "OUT",
                            amountMinor = effectivePaid,
                            paymentMethod = paymentMethod,
                            note = "Purchase payment $invoiceNumber",
                            createdAt = now
                        )
                    )
                }

                if (supplier != null) {
                    partyDao.insertSupplierLedgerEntry(
                        SupplierLedgerEntity(
                            id = UUID.randomUUID().toString(),
                            supplierId = supplier.id,
                            entryDate = now,
                            description = "Purchase Invoice $invoiceNumber",
                            amountMinor = totalMinor,
                            entryType = "CREDIT",
                            referenceInvoice = invoiceNumber,
                            paymentMethod = paymentMethod,
                            createdAt = now
                        )
                    )
                    if (effectivePaid > 0L) {
                        partyDao.insertSupplierLedgerEntry(
                            SupplierLedgerEntity(
                                id = UUID.randomUUID().toString(),
                                supplierId = supplier.id,
                                entryDate = now,
                                description = "Payment to Supplier ($invoiceNumber)",
                                amountMinor = effectivePaid,
                                entryType = "DEBIT",
                                referenceInvoice = invoiceNumber,
                                paymentMethod = paymentMethod,
                                createdAt = now + 1
                            )
                        )
                    }
                }

                bsDao.upsertSettings(settings.copy(nextPurchaseSeq = settings.nextPurchaseSeq + 1, updatedAt = now))
                logAudit("CREATE_PURCHASE", "PURCHASE", purchaseId, "Recorded purchase $invoiceNumber")
                created = purchase
            }
            Result.success(created!!)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun returnPurchase(
        purchaseId: String,
        returnQtyByPurchaseItemId: Map<String, Long>,
        reason: String
    ): Result<PurchaseEntity> {
        return try {
            var updated: PurchaseEntity? = null
            db.withTransaction {
                val purchase = tradeDao.getPurchaseById(purchaseId)
                    ?: throw IllegalArgumentException("Purchase not found")
                val items = tradeDao.getPurchaseItems(purchaseId)
                val now = System.currentTimeMillis()
                var returnTotal = 0L
                var allReturned = true

                for (item in items) {
                    val req = returnQtyByPurchaseItemId[item.id] ?: 0L
                    val remaining = (item.quantityMilli - item.returnedQuantityMilli).coerceAtLeast(0L)
                    val clamped = req.coerceIn(0L, remaining)
                    if (clamped > 0L) {
                        val amount = MoneyUtils.calculateLineGrossMinor(clamped, item.unitCostMinor)
                        returnTotal += amount
                        tradeDao.updatePurchaseItem(item.copy(returnedQuantityMilli = item.returnedQuantityMilli + clamped))
                        if (item.productId != null) {
                            invDao.adjustStock(item.productId, -clamped, now)
                            invDao.insertStockMovement(
                                StockMovementEntity(
                                    id = UUID.randomUUID().toString(),
                                    productId = item.productId,
                                    movementType = "PURCHASE_RETURN",
                                    quantityDeltaMilli = -clamped,
                                    unitCostMinor = item.unitCostMinor,
                                    referenceInvoice = purchase.invoiceNumber,
                                    reason = reason.ifBlank { "Purchase Return ${purchase.invoiceNumber}" },
                                    createdAt = now
                                )
                            )
                        }
                    }
                    if (item.returnedQuantityMilli + clamped < item.quantityMilli) {
                        allReturned = false
                    }
                }
                if (returnTotal <= 0L) throw IllegalArgumentException("No quantity selected for return")

                val newReturned = (purchase.returnedMinor + returnTotal).coerceAtMost(purchase.totalMinor)
                val newDue = (purchase.dueMinor - returnTotal).coerceAtLeast(0L)
                val saved = purchase.copy(
                    returnedMinor = newReturned,
                    dueMinor = newDue,
                    status = if (allReturned || newReturned >= purchase.totalMinor) "RETURNED" else "PARTIAL_RETURN",
                    updatedAt = now
                )
                tradeDao.updatePurchase(saved)

                if (purchase.supplierId != null) {
                    partyDao.insertSupplierLedgerEntry(
                        SupplierLedgerEntity(
                            id = UUID.randomUUID().toString(),
                            supplierId = purchase.supplierId,
                            entryDate = now,
                            description = "Purchase Return (${purchase.invoiceNumber}): ${reason.ifBlank { "Returned to supplier" }}",
                            amountMinor = returnTotal,
                            entryType = "DEBIT",
                            referenceInvoice = purchase.invoiceNumber,
                            createdAt = now
                        )
                    )
                }
                logAudit("PURCHASE_RETURN", "PURCHASE", purchaseId, "Recorded return on ${purchase.invoiceNumber}")
                updated = saved
            }
            Result.success(updated!!)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getPurchaseItems(purchaseId: String) = tradeDao.getPurchaseItems(purchaseId)

    override suspend fun saveCustomer(customer: CustomerEntity, isNew: Boolean): Result<CustomerEntity> {
        if (customer.name.isBlank()) return Result.failure(IllegalArgumentException("Customer name is required"))
        return try {
            val saved = customer.copy(name = customer.name.trim(), phone = customer.phone.trim(), updatedAt = System.currentTimeMillis())
            db.withTransaction {
                if (isNew && !isProActive()) {
                    val count = partyDao.countActiveCustomers()
                    if (count >= SubscriptionPolicy.MAX_FREE_CUSTOMERS) {
                        throw IllegalStateException("Free plan supports up to ${SubscriptionPolicy.MAX_FREE_CUSTOMERS} customers. Upgrade to ShopKeeper Pro for unlimited customers.")
                    }
                }
                partyDao.upsertCustomer(saved)
                logAudit(if (isNew) "CREATE_CUSTOMER" else "UPDATE_CUSTOMER", "CUSTOMER", saved.id, saved.name)
            }
            Result.success(saved)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteCustomer(customerId: String): Result<Unit> {
        return try {
            db.withTransaction {
                partyDao.archiveCustomer(customerId)
                logAudit("ARCHIVE_CUSTOMER", "CUSTOMER", customerId, "Archived customer")
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun recordCustomerPayment(
        customerId: String,
        amountMinor: Long,
        paymentMethod: String,
        description: String
    ): Result<Unit> {
        if (amountMinor <= 0L) return Result.failure(IllegalArgumentException("Amount must be greater than zero"))
        return try {
            db.withTransaction {
                val now = System.currentTimeMillis()
                val refId = UUID.randomUUID().toString()
                tradeDao.insertPayment(
                    PaymentEntity(
                        id = refId,
                        referenceId = customerId,
                        referenceType = "CUSTOMER_PAYMENT",
                        partyId = customerId,
                        partyType = "CUSTOMER",
                        direction = "IN",
                        amountMinor = amountMinor,
                        paymentMethod = paymentMethod,
                        note = description,
                        createdAt = now
                    )
                )
                partyDao.insertCustomerLedgerEntry(
                    CustomerLedgerEntity(
                        id = UUID.randomUUID().toString(),
                        customerId = customerId,
                        entryDate = now,
                        description = description.ifBlank { "Payment Received" },
                        amountMinor = amountMinor,
                        entryType = "CREDIT",
                        paymentMethod = paymentMethod,
                        createdAt = now
                    )
                )
                logAudit("CUSTOMER_PAYMENT", "CUSTOMER", customerId, "Recorded customer payment")
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun recordCustomerManualAdjustment(
        customerId: String,
        amountMinor: Long,
        entryType: String,
        reason: String
    ): Result<Unit> {
        if (amountMinor <= 0L) return Result.failure(IllegalArgumentException("Amount must be greater than zero"))
        if (reason.isBlank()) return Result.failure(IllegalArgumentException("Reason is required for audit trail"))
        return try {
            db.withTransaction {
                val now = System.currentTimeMillis()
                partyDao.insertCustomerLedgerEntry(
                    CustomerLedgerEntity(
                        id = UUID.randomUUID().toString(),
                        customerId = customerId,
                        entryDate = now,
                        description = "Adjustment: ${reason.trim()}",
                        amountMinor = amountMinor,
                        entryType = entryType,
                        isManualAdjustment = true,
                        createdAt = now
                    )
                )
                logAudit("CUSTOMER_KHATA_ADJUST", "CUSTOMER", customerId, "Manual $entryType adjustment: $reason")
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun saveSupplier(supplier: SupplierEntity, isNew: Boolean): Result<SupplierEntity> {
        if (supplier.name.isBlank()) return Result.failure(IllegalArgumentException("Supplier name is required"))
        return try {
            val saved = supplier.copy(name = supplier.name.trim(), phone = supplier.phone.trim(), updatedAt = System.currentTimeMillis())
            db.withTransaction {
                partyDao.upsertSupplier(saved)
                logAudit(if (isNew) "CREATE_SUPPLIER" else "UPDATE_SUPPLIER", "SUPPLIER", saved.id, saved.name)
            }
            Result.success(saved)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteSupplier(supplierId: String): Result<Unit> {
        return try {
            db.withTransaction {
                partyDao.archiveSupplier(supplierId)
                logAudit("ARCHIVE_SUPPLIER", "SUPPLIER", supplierId, "Archived supplier")
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun recordSupplierPayment(
        supplierId: String,
        amountMinor: Long,
        paymentMethod: String,
        description: String
    ): Result<Unit> {
        if (amountMinor <= 0L) return Result.failure(IllegalArgumentException("Amount must be greater than zero"))
        return try {
            db.withTransaction {
                val now = System.currentTimeMillis()
                tradeDao.insertPayment(
                    PaymentEntity(
                        id = UUID.randomUUID().toString(),
                        referenceId = supplierId,
                        referenceType = "SUPPLIER_PAYMENT",
                        partyId = supplierId,
                        partyType = "SUPPLIER",
                        direction = "OUT",
                        amountMinor = amountMinor,
                        paymentMethod = paymentMethod,
                        note = description,
                        createdAt = now
                    )
                )
                partyDao.insertSupplierLedgerEntry(
                    SupplierLedgerEntity(
                        id = UUID.randomUUID().toString(),
                        supplierId = supplierId,
                        entryDate = now,
                        description = description.ifBlank { "Payment to Supplier" },
                        amountMinor = amountMinor,
                        entryType = "DEBIT",
                        paymentMethod = paymentMethod,
                        createdAt = now
                    )
                )
                logAudit("SUPPLIER_PAYMENT", "SUPPLIER", supplierId, "Recorded supplier payment")
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun recordSupplierManualAdjustment(
        supplierId: String,
        amountMinor: Long,
        entryType: String,
        reason: String
    ): Result<Unit> {
        if (amountMinor <= 0L) return Result.failure(IllegalArgumentException("Amount must be greater than zero"))
        if (reason.isBlank()) return Result.failure(IllegalArgumentException("Reason is required for audit trail"))
        return try {
            db.withTransaction {
                val now = System.currentTimeMillis()
                partyDao.insertSupplierLedgerEntry(
                    SupplierLedgerEntity(
                        id = UUID.randomUUID().toString(),
                        supplierId = supplierId,
                        entryDate = now,
                        description = "Adjustment: ${reason.trim()}",
                        amountMinor = amountMinor,
                        entryType = entryType,
                        isManualAdjustment = true,
                        createdAt = now
                    )
                )
                logAudit("SUPPLIER_KHATA_ADJUST", "SUPPLIER", supplierId, "Manual $entryType adjustment: $reason")
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun saveExpense(expense: ExpenseEntity): Result<Unit> {
        if (expense.title.isBlank()) return Result.failure(IllegalArgumentException("Expense title is required"))
        if (expense.amountMinor <= 0L) return Result.failure(IllegalArgumentException("Expense amount must be positive"))
        return try {
            db.withTransaction {
                partyDao.upsertExpense(expense.copy(updatedAt = System.currentTimeMillis()))
                logAudit("SAVE_EXPENSE", "EXPENSE", expense.id, "${expense.categoryName}: ${expense.title}")
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteExpense(expenseId: String) {
        db.withTransaction {
            partyDao.deleteExpense(expenseId)
            logAudit("DELETE_EXPENSE", "EXPENSE", expenseId, "Deleted expense record")
        }
    }

    override suspend fun saveService(service: ServiceEntity): Result<Unit> {
        if (service.name.isBlank()) return Result.failure(IllegalArgumentException("Service name required"))
        if (service.priceMinor < 0L) return Result.failure(IllegalArgumentException("Price cannot be negative"))
        partyDao.upsertService(service.copy(name = service.name.trim(), updatedAt = System.currentTimeMillis()))
        return Result.success(Unit)
    }

    override suspend fun deleteService(serviceId: String) {
        partyDao.archiveService(serviceId)
    }

    override suspend fun saveAppointment(appointment: AppointmentEntity): Result<Unit> {
        if (appointment.serviceNameSnapshot.isBlank()) {
            return Result.failure(IllegalArgumentException("Service is required"))
        }
        partyDao.upsertAppointment(appointment.copy(updatedAt = System.currentTimeMillis()))
        return Result.success(Unit)
    }

    override suspend fun completeAppointment(
        appointmentId: String,
        paymentMethod: String,
        paidMinor: Long
    ): Result<SaleEntity> {
        val appt = partyDao.getAppointmentById(appointmentId)
            ?: return Result.failure(IllegalArgumentException("Appointment not found"))
        if (appt.status == "COMPLETED") {
            return Result.failure(IllegalStateException("Appointment is already completed"))
        }
        val settings = bsDao.getSettings() ?: AppSettingsEntity()
        val saleResult = completeSale(
            lines = listOf(
                PosCartLineInput(
                    serviceId = appt.serviceId,
                    itemType = "SERVICE",
                    itemName = appt.serviceNameSnapshot,
                    unit = "Service",
                    quantityMilli = 1000L,
                    unitCostMinor = appt.commissionMinor,
                    unitPriceMinor = appt.priceMinor
                )
            ),
            customerId = appt.customerId,
            cartDiscountMinor = 0L,
            taxRateBps = settings.defaultTaxRateBps,
            isTaxInclusive = settings.isTaxInclusive,
            paymentMethod = paymentMethod,
            paidMinor = paidMinor,
            notes = "Service appointment (${appt.staffNameSnapshot})"
        )
        saleResult.onSuccess { sale ->
            partyDao.updateAppointment(
                appt.copy(
                    status = "COMPLETED",
                    saleId = sale.id,
                    updatedAt = System.currentTimeMillis()
                )
            )
            logAudit("COMPLETE_APPOINTMENT", "APPOINTMENT", appointmentId, "Completed service: ${appt.serviceNameSnapshot}")
        }
        return saleResult
    }

    override suspend fun cancelAppointment(appointmentId: String) {
        val appt = partyDao.getAppointmentById(appointmentId) ?: return
        partyDao.updateAppointment(appt.copy(status = "CANCELLED", updatedAt = System.currentTimeMillis()))
    }

    override suspend fun saveStaff(staff: StaffEntity): Result<Unit> {
        if (staff.name.isBlank()) return Result.failure(IllegalArgumentException("Staff name is required"))
        db.withTransaction {
            bsDao.upsertStaff(staff)
            logAudit("SAVE_STAFF", "STAFF", staff.id, "Updated staff profile: ${staff.name} (${staff.role})")
        }
        return Result.success(Unit)
    }

    override suspend fun setActiveStaff(staffId: String) {
        updateSettings { it.copy(activeStaffId = staffId) }
    }

    override suspend fun deleteAccountAndAllLocalData() {
        db.withTransaction {
            db.clearAllTables()
        }
        ensureDefaultsInitialized()
    }

    private suspend fun isProActive(): Boolean {
        return SubscriptionPolicy.isEffectivelyPro(bsDao.getEntitlement())
    }

    private suspend fun logAudit(action: String, entityType: String, entityId: String, summary: String) {
        val settings = bsDao.getSettings()
        val staff = settings?.activeStaffId?.let { bsDao.getStaffById(it) }
        bsDao.insertAuditLog(
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                staffId = staff?.id,
                staffName = staff?.name ?: "Owner",
                action = action,
                entityType = entityType,
                entityId = entityId,
                summary = summary
            )
        )
    }

    private fun startOfCurrentMonthMillis(): Long {
        return Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
}
