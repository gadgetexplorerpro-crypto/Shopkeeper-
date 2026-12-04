package com.example.ui.viewmodel

import android.app.Activity
import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.entity.*
import com.example.data.repository.IShopKeeperRepository
import com.example.data.repository.PosCartLineInput
import com.example.data.repository.PurchaseLineInput
import com.example.data.repository.SplitPaymentPart
import com.example.domain.accounting.AccountingEngine
import com.example.domain.accounting.PeriodFinancialSummary
import com.example.domain.accounting.SubscriptionPolicy
import com.example.domain.backup.BackupManager
import com.example.domain.backup.BackupValidationResult
import com.example.domain.billing.BillingUiState
import com.example.domain.billing.PlayBillingManager
import com.example.domain.pdf.PdfDocumentManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar

enum class TimeFilter { DAILY, WEEKLY, MONTHLY, YEARLY }

data class CustomerWithBalance(
    val customer: CustomerEntity,
    val balanceMinor: Long,
    val totalPurchasesMinor: Long,
    val totalPaymentsMinor: Long
)

data class SupplierWithBalance(
    val supplier: SupplierEntity,
    val balanceMinor: Long,
    val totalPurchasesMinor: Long,
    val totalPaymentsMinor: Long
)

data class ChartBarPoint(
    val label: String,
    val amountMinor: Long
)

data class ShopKeeperUiState(
    val isLoading: Boolean = true,
    val business: BusinessEntity? = null,
    val settings: AppSettingsEntity = AppSettingsEntity(),
    val entitlement: SubscriptionEntitlementEntity = SubscriptionEntitlementEntity(),
    val isProEffective: Boolean = false,
    val activeStaff: StaffEntity? = null,
    val staffList: List<StaffEntity> = emptyList(),
    val products: List<ProductEntity> = emptyList(),
    val lowStockProducts: List<ProductEntity> = emptyList(),
    val expiringProducts: List<ProductEntity> = emptyList(),
    val productCategories: List<CategoryEntity> = emptyList(),
    val expenseCategories: List<CategoryEntity> = emptyList(),
    val customers: List<CustomerWithBalance> = emptyList(),
    val suppliers: List<SupplierWithBalance> = emptyList(),
    val sales: List<SaleEntity> = emptyList(),
    val saleItems: List<SaleItemEntity> = emptyList(),
    val purchases: List<PurchaseEntity> = emptyList(),
    val expenses: List<ExpenseEntity> = emptyList(),
    val payments: List<PaymentEntity> = emptyList(),
    val customerLedger: List<CustomerLedgerEntity> = emptyList(),
    val supplierLedger: List<SupplierLedgerEntity> = emptyList(),
    val services: List<ServiceEntity> = emptyList(),
    val appointments: List<AppointmentEntity> = emptyList(),
    val auditLogs: List<AuditLogEntity> = emptyList(),
    val stockMovements: List<StockMovementEntity> = emptyList(),
    val selectedPeriod: TimeFilter = TimeFilter.DAILY,
    val periodFinancials: PeriodFinancialSummary = PeriodFinancialSummary(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
    val totalInventoryValueMinor: Long = 0L,
    val totalCustomerCreditMinor: Long = 0L,
    val totalSupplierPayableMinor: Long = 0L,
    val salesChartPoints: List<ChartBarPoint> = emptyList(),
    val billingState: BillingUiState = BillingUiState(),
    val isUnlocked: Boolean = true,
    val snackbarMessage: String? = null
)

class ShopKeeperViewModel(
    private val repository: IShopKeeperRepository,
    private val backupManager: BackupManager,
    private val pdfManager: PdfDocumentManager,
    private val billingManager: PlayBillingManager
) : ViewModel() {

    private val selectedPeriod = MutableStateFlow(TimeFilter.DAILY)
    private val unlockedState = MutableStateFlow(false)
    private val snackbarFlow = MutableStateFlow<String?>(null)
    private var initialLockEvaluated = false

    private val coreBundleFlow = combine(
        repository.businessFlow,
        repository.settingsFlow,
        repository.entitlementFlow,
        repository.staffFlow,
        repository.activeProductsFlow
    ) { business, settings, entitlement, staff, products ->
        CoreBundle(business, settings, entitlement, staff, products)
    }

    private val tradeBundleFlow = combine(
        repository.salesFlow,
        repository.saleItemsFlow,
        repository.purchasesFlow,
        repository.expensesFlow,
        repository.paymentsFlow
    ) { sales, saleItems, purchases, expenses, payments ->
        TradeBundle(sales, saleItems, purchases, expenses, payments)
    }

    private val partyBundleFlow = combine(
        repository.activeCustomersFlow,
        repository.activeSuppliersFlow,
        repository.customerLedgerFlow,
        repository.supplierLedgerFlow,
        repository.lowStockProductsFlow
    ) { customers, suppliers, custLedger, suppLedger, lowStock ->
        PartyBundle(customers, suppliers, custLedger, suppLedger, lowStock)
    }

    private val opsBundleFlow = combine(
        repository.servicesFlow,
        repository.appointmentsFlow,
        repository.auditLogsFlow,
        repository.stockMovementsFlow,
        repository.observeExpiringProducts(30)
    ) { services, appointments, logs, movements, expiring ->
        OpsBundle(services, appointments, logs, movements, expiring)
    }

    private val categoriesAndUiFlow = combine(
        repository.observeCategories("PRODUCT"),
        repository.observeCategories("EXPENSE"),
        selectedPeriod,
        billingManager.billingState,
        combine(unlockedState, snackbarFlow) { u, m -> u to m }
    ) { prodCats, expCats, period, billing, (unlocked, msg) ->
        CategoriesUiBundle(prodCats, expCats, period, billing, unlocked, msg)
    }

    val uiState: StateFlow<ShopKeeperUiState> = combine(
        coreBundleFlow,
        tradeBundleFlow,
        partyBundleFlow,
        opsBundleFlow,
        categoriesAndUiFlow
    ) { core, trade, party, ops, catUi ->
        val settings = core.settings ?: AppSettingsEntity()
        if (!initialLockEvaluated && core.settings != null) {
            initialLockEvaluated = true
            unlockedState.value = !settings.pinEnabled
        }
        val effectiveUnlocked = !settings.pinEnabled || catUi.unlocked
        val entitlement = core.entitlement ?: SubscriptionEntitlementEntity()
        val isPro = SubscriptionPolicy.isEffectivelyPro(entitlement)
        val activeStaff = core.staff.firstOrNull { it.id == settings.activeStaffId }
            ?: core.staff.firstOrNull { it.role == "OWNER" }
            ?: core.staff.firstOrNull()

        val customerLedgerGrouped = party.customerLedger.groupBy { it.customerId }
        val customersWithBalances = party.customers.map { c ->
            val entries = customerLedgerGrouped[c.id].orEmpty()
            val bal = AccountingEngine.calculateCustomerBalanceMinor(c.openingBalanceMinor, entries)
            val totalPurch = entries.filter { it.entryType == "DEBIT" }.sumOf { it.amountMinor }
            val totalPay = entries.filter { it.entryType == "CREDIT" }.sumOf { it.amountMinor }
            CustomerWithBalance(c, bal, totalPurch, totalPay)
        }

        val supplierLedgerGrouped = party.supplierLedger.groupBy { it.supplierId }
        val suppliersWithBalances = party.suppliers.map { s ->
            val entries = supplierLedgerGrouped[s.id].orEmpty()
            val bal = AccountingEngine.calculateSupplierBalanceMinor(s.openingBalanceMinor, entries)
            val totalPurch = entries.filter { it.entryType == "CREDIT" }.sumOf { it.amountMinor }
            val totalPay = entries.filter { it.entryType == "DEBIT" }.sumOf { it.amountMinor }
            SupplierWithBalance(s, bal, totalPurch, totalPay)
        }

        val rangeStart = periodStartMillis(catUi.period)
        val rangeSales = trade.sales.filter { it.createdAt >= rangeStart }
        val rangePurchases = trade.purchases.filter { it.createdAt >= rangeStart }
        val rangeExpenses = trade.expenses.filter { it.expenseDate >= rangeStart }
        val itemsBySale = trade.saleItems.groupBy { it.saleId }

        val financials = AccountingEngine.calculatePeriodFinancials(
            sales = rangeSales,
            saleItemsBySaleId = itemsBySale,
            purchases = rangePurchases,
            expenses = rangeExpenses
        )

        val invVal = AccountingEngine.calculateInventoryValuationMinor(core.products)
        val totalCustCredit = customersWithBalances.filter { it.balanceMinor > 0L }.sumOf { it.balanceMinor }
        val totalSuppPayable = suppliersWithBalances.filter { it.balanceMinor > 0L }.sumOf { it.balanceMinor }
        val chartPoints = buildSalesChartPoints(trade.sales, catUi.period)

        ShopKeeperUiState(
            isLoading = core.settings == null,
            business = core.business,
            settings = settings,
            entitlement = entitlement,
            isProEffective = isPro,
            activeStaff = activeStaff,
            staffList = core.staff,
            products = core.products,
            lowStockProducts = party.lowStock,
            expiringProducts = ops.expiring,
            productCategories = catUi.prodCats,
            expenseCategories = catUi.expCats,
            customers = customersWithBalances,
            suppliers = suppliersWithBalances,
            sales = trade.sales,
            saleItems = trade.saleItems,
            purchases = trade.purchases,
            expenses = trade.expenses,
            payments = trade.payments,
            customerLedger = party.customerLedger,
            supplierLedger = party.supplierLedger,
            services = ops.services,
            appointments = ops.appointments,
            auditLogs = ops.auditLogs,
            stockMovements = ops.movements,
            selectedPeriod = catUi.period,
            periodFinancials = financials,
            totalInventoryValueMinor = invVal,
            totalCustomerCreditMinor = totalCustCredit,
            totalSupplierPayableMinor = totalSuppPayable,
            salesChartPoints = chartPoints,
            billingState = catUi.billing,
            isUnlocked = effectiveUnlocked,
            snackbarMessage = catUi.snackbarMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ShopKeeperUiState()
    )

    init {
        viewModelScope.launch {
            repository.ensureDefaultsInitialized()
        }
        billingManager.startConnection()
    }

    fun clearSnackbar() {
        snackbarFlow.value = null
    }

    fun showMessage(msg: String) {
        snackbarFlow.value = msg
    }

    fun setTimeFilter(filter: TimeFilter) {
        selectedPeriod.value = filter
    }

    fun unlockWithBiometric() {
        unlockedState.value = true
    }

    fun verifyPinAndUnlock(pin: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = repository.verifyPin(pin)
            if (ok) unlockedState.value = true
            onResult(ok)
        }
    }

    fun completeOnboarding(business: BusinessEntity, languageCode: String, pin: String?) {
        viewModelScope.launch {
            repository.completeOnboarding(business, languageCode, pin)
            unlockedState.value = true
        }
    }

    fun updateBusiness(business: BusinessEntity) {
        viewModelScope.launch {
            repository.updateBusiness(business)
            showMessage("Business profile saved")
        }
    }

    fun updateSettings(transform: (AppSettingsEntity) -> AppSettingsEntity) {
        viewModelScope.launch {
            repository.updateSettings(transform)
        }
    }

    fun updateDailyBackup(context: Context, enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(dailyBackupEnabled = enabled) }
            BackupManager.scheduleDailyBackup(context, enabled)
            showMessage(if (enabled) "Daily encrypted backup enabled" else "Daily automated backup disabled")
        }
    }

    fun setAppPin(pin: String?) {
        viewModelScope.launch {
            repository.setPin(pin)
            unlockedState.value = true
            showMessage(if (pin.isNullOrBlank()) "App PIN disabled" else "App PIN updated securely")
        }
    }

    fun addCategory(name: String, type: String) {
        viewModelScope.launch {
            repository.addCategory(name, type)
                .onSuccess { showMessage("Category added") }
                .onFailure { showMessage(it.message ?: "Failed to add category") }
        }
    }

    fun saveProduct(product: ProductEntity, isNew: Boolean, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            repository.saveProduct(product, isNew)
                .onSuccess {
                    showMessage(if (isNew) "Product added" else "Product updated")
                    onDone(true)
                }
                .onFailure {
                    showMessage(it.message ?: "Could not save product")
                    onDone(false)
                }
        }
    }

    fun deleteProduct(productId: String) {
        viewModelScope.launch {
            repository.deleteProduct(productId)
                .onSuccess { showMessage("Product removed (invoice history preserved)") }
                .onFailure { showMessage(it.message ?: "Failed to remove product") }
        }
    }

    fun adjustStock(productId: String, deltaMilli: Long, reason: String) {
        viewModelScope.launch {
            repository.adjustProductStock(productId, deltaMilli, reason)
                .onSuccess { showMessage("Stock updated") }
                .onFailure { showMessage(it.message ?: "Stock adjustment failed") }
        }
    }

    fun saveVariant(variant: ProductVariantEntity) {
        viewModelScope.launch {
            repository.saveProductVariant(variant)
                .onSuccess { showMessage("Variant saved") }
                .onFailure { showMessage(it.message ?: "Failed to save variant") }
        }
    }

    fun deleteVariant(variantId: String) {
        viewModelScope.launch { repository.deleteProductVariant(variantId) }
    }

    fun observeVariants(productId: String) = repository.observeProductVariants(productId)
    fun observeProductMovements(productId: String) = repository.observeProductStockMovements(productId)
    fun observeCustomerLedger(customerId: String) = repository.observeCustomerLedger(customerId)
    fun observeSupplierLedger(supplierId: String) = repository.observeSupplierLedger(supplierId)

    fun completeSale(
        lines: List<PosCartLineInput>,
        customerId: String?,
        cartDiscountMinor: Long,
        taxRateBps: Int,
        isTaxInclusive: Boolean,
        paymentMethod: String,
        paidMinor: Long,
        splitParts: List<SplitPaymentPart> = emptyList(),
        notes: String = "",
        onSuccess: (SaleEntity) -> Unit
    ) {
        viewModelScope.launch {
            repository.completeSale(
                lines = lines,
                customerId = customerId,
                cartDiscountMinor = cartDiscountMinor,
                taxRateBps = taxRateBps,
                isTaxInclusive = isTaxInclusive,
                paymentMethod = paymentMethod,
                paidMinor = paidMinor,
                splitParts = splitParts,
                notes = notes
            ).onSuccess { sale ->
                showMessage("Sale ${sale.invoiceNumber} completed")
                onSuccess(sale)
            }.onFailure {
                showMessage(it.message ?: "Could not complete sale")
            }
        }
    }

    fun returnSale(saleId: String, returnQtyByItem: Map<String, Long>, reason: String) {
        viewModelScope.launch {
            repository.returnSale(saleId, returnQtyByItem, reason)
                .onSuccess { showMessage("Return recorded for ${it.invoiceNumber}") }
                .onFailure { showMessage(it.message ?: "Return failed") }
        }
    }

    fun cancelSale(saleId: String, reason: String) {
        viewModelScope.launch {
            repository.cancelSale(saleId, reason)
                .onSuccess { showMessage("Sale ${it.invoiceNumber} cancelled and stock restored") }
                .onFailure { showMessage(it.message ?: "Could not cancel sale") }
        }
    }

    fun loadSaleItems(saleId: String, onLoaded: (List<SaleItemEntity>) -> Unit) {
        viewModelScope.launch {
            onLoaded(repository.getSaleItems(saleId))
        }
    }

    fun loadPurchaseItems(purchaseId: String, onLoaded: (List<PurchaseItemEntity>) -> Unit) {
        viewModelScope.launch {
            onLoaded(repository.getPurchaseItems(purchaseId))
        }
    }

    fun createPurchase(
        supplierId: String?,
        lines: List<PurchaseLineInput>,
        discountMinor: Long,
        taxMinor: Long,
        paidMinor: Long,
        paymentMethod: String,
        notes: String,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.createPurchase(supplierId, lines, discountMinor, taxMinor, paidMinor, paymentMethod, notes)
                .onSuccess {
                    showMessage("Purchase ${it.invoiceNumber} saved & stock updated")
                    onSuccess()
                }
                .onFailure { showMessage(it.message ?: "Purchase failed") }
        }
    }

    fun returnPurchase(purchaseId: String, returnQtyByItem: Map<String, Long>, reason: String) {
        viewModelScope.launch {
            repository.returnPurchase(purchaseId, returnQtyByItem, reason)
                .onSuccess { showMessage("Purchase return recorded") }
                .onFailure { showMessage(it.message ?: "Purchase return failed") }
        }
    }

    fun saveCustomer(customer: CustomerEntity, isNew: Boolean, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            repository.saveCustomer(customer, isNew)
                .onSuccess {
                    showMessage(if (isNew) "Customer added" else "Customer updated")
                    onDone(true)
                }
                .onFailure {
                    showMessage(it.message ?: "Failed to save customer")
                    onDone(false)
                }
        }
    }

    fun deleteCustomer(customerId: String) {
        viewModelScope.launch {
            repository.deleteCustomer(customerId)
            showMessage("Customer removed")
        }
    }

    fun recordCustomerPayment(customerId: String, amountMinor: Long, method: String, note: String) {
        viewModelScope.launch {
            repository.recordCustomerPayment(customerId, amountMinor, method, note)
                .onSuccess { showMessage("Customer payment recorded") }
                .onFailure { showMessage(it.message ?: "Failed to record payment") }
        }
    }

    fun adjustCustomerKhata(customerId: String, amountMinor: Long, entryType: String, reason: String) {
        viewModelScope.launch {
            repository.recordCustomerManualAdjustment(customerId, amountMinor, entryType, reason)
                .onSuccess { showMessage("Khata adjustment logged") }
                .onFailure { showMessage(it.message ?: "Adjustment failed") }
        }
    }

    fun saveSupplier(supplier: SupplierEntity, isNew: Boolean, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            repository.saveSupplier(supplier, isNew)
                .onSuccess {
                    showMessage(if (isNew) "Supplier added" else "Supplier updated")
                    onDone(true)
                }
                .onFailure {
                    showMessage(it.message ?: "Failed to save supplier")
                    onDone(false)
                }
        }
    }

    fun deleteSupplier(supplierId: String) {
        viewModelScope.launch {
            repository.deleteSupplier(supplierId)
            showMessage("Supplier removed")
        }
    }

    fun recordSupplierPayment(supplierId: String, amountMinor: Long, method: String, note: String) {
        viewModelScope.launch {
            repository.recordSupplierPayment(supplierId, amountMinor, method, note)
                .onSuccess { showMessage("Supplier payment recorded") }
                .onFailure { showMessage(it.message ?: "Failed to record payment") }
        }
    }

    fun adjustSupplierKhata(supplierId: String, amountMinor: Long, entryType: String, reason: String) {
        viewModelScope.launch {
            repository.recordSupplierManualAdjustment(supplierId, amountMinor, entryType, reason)
                .onSuccess { showMessage("Supplier adjustment logged") }
                .onFailure { showMessage(it.message ?: "Adjustment failed") }
        }
    }

    fun saveExpense(expense: ExpenseEntity, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.saveExpense(expense)
                .onSuccess {
                    showMessage("Expense saved")
                    onDone()
                }
                .onFailure { showMessage(it.message ?: "Failed to save expense") }
        }
    }

    fun deleteExpense(expenseId: String) {
        viewModelScope.launch {
            repository.deleteExpense(expenseId)
            showMessage("Expense deleted")
        }
    }

    fun saveService(service: ServiceEntity, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.saveService(service)
                .onSuccess {
                    showMessage("Service saved")
                    onDone()
                }
                .onFailure { showMessage(it.message ?: "Failed to save service") }
        }
    }

    fun deleteService(serviceId: String) {
        viewModelScope.launch {
            repository.deleteService(serviceId)
            showMessage("Service removed")
        }
    }

    fun saveAppointment(appointment: AppointmentEntity, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.saveAppointment(appointment)
                .onSuccess {
                    showMessage("Appointment saved")
                    onDone()
                }
                .onFailure { showMessage(it.message ?: "Failed to save appointment") }
        }
    }

    fun completeAppointment(appointmentId: String, paymentMethod: String, paidMinor: Long) {
        viewModelScope.launch {
            repository.completeAppointment(appointmentId, paymentMethod, paidMinor)
                .onSuccess { showMessage("Service completed & billed (${it.invoiceNumber})") }
                .onFailure { showMessage(it.message ?: "Could not complete appointment") }
        }
    }

    fun cancelAppointment(appointmentId: String) {
        viewModelScope.launch {
            repository.cancelAppointment(appointmentId)
            showMessage("Appointment cancelled")
        }
    }

    fun saveStaff(staff: StaffEntity) {
        viewModelScope.launch {
            repository.saveStaff(staff)
                .onSuccess { showMessage("Staff profile saved") }
                .onFailure { showMessage(it.message ?: "Failed to save staff") }
        }
    }

    fun setActiveStaff(staffId: String) {
        viewModelScope.launch {
            repository.setActiveStaff(staffId)
            showMessage("Switched active staff profile")
        }
    }

    fun deleteAccountAndAllData(context: Context) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repository.deleteAccountAndAllLocalData()
                runCatching {
                    File(context.filesDir, "backups").deleteRecursively()
                    File(context.cacheDir, "pdfs").deleteRecursively()
                }
            }
            unlockedState.value = true
            showMessage("Business account and all local data permanently deleted")
        }
    }

    // --- PDF, Print, Share ---
    fun exportAndShareInvoice(sale: SaleEntity, printActivityContext: Context? = null) {
        viewModelScope.launch {
            val business = uiState.value.business ?: BusinessEntity(
                name = "ShopKeeper",
                ownerName = "Owner",
                category = "General",
                businessType = "General store",
                phone = "",
                address = ""
            )
            val items = repository.getSaleItems(sale.id)
            val customer = uiState.value.customers.firstOrNull { it.customer.id == sale.customerId }?.customer
            val file = withContext(Dispatchers.IO) {
                pdfManager.generateSaleInvoicePdf(
                    business = business,
                    sale = sale,
                    items = items,
                    customerPhone = customer?.phone.orEmpty(),
                    customerAddress = customer?.address.orEmpty()
                )
            }
            if (printActivityContext != null) {
                pdfManager.printPdfFile(printActivityContext, file, "Invoice ${sale.invoiceNumber}")
            } else {
                pdfManager.shareFile(file, "application/pdf", "Invoice ${sale.invoiceNumber}")
            }
        }
    }

    fun exportKhataStatementPdf(partyId: String, isCustomer: Boolean) {
        viewModelScope.launch {
            val state = uiState.value
            val business = state.business ?: return@launch
            val file: File = withContext(Dispatchers.IO) {
                if (isCustomer) {
                    val c = state.customers.first { it.customer.id == partyId }
                    val entries = state.customerLedger.filter { it.customerId == partyId }.sortedBy { it.entryDate }
                    pdfManager.generateKhataStatementPdf(
                        business = business,
                        partyName = c.customer.name,
                        partyType = "Customer",
                        openingBalanceMinor = c.customer.openingBalanceMinor,
                        closingBalanceMinor = c.balanceMinor,
                        customerEntries = entries
                    )
                } else {
                    val s = state.suppliers.first { it.supplier.id == partyId }
                    val entries = state.supplierLedger.filter { it.supplierId == partyId }.sortedBy { it.entryDate }
                    pdfManager.generateKhataStatementPdf(
                        business = business,
                        partyName = s.supplier.name,
                        partyType = "Supplier",
                        openingBalanceMinor = s.supplier.openingBalanceMinor,
                        closingBalanceMinor = s.balanceMinor,
                        supplierEntries = entries
                    )
                }
            }
            pdfManager.shareFile(file, "application/pdf", "Khata Statement")
        }
    }

    fun exportFinancialReportPdf(periodLabel: String, summary: PeriodFinancialSummary) {
        viewModelScope.launch {
            val state = uiState.value
            val business = state.business ?: return@launch
            val file = withContext(Dispatchers.IO) {
                pdfManager.generateFinancialReportPdf(
                    business = business,
                    periodLabel = periodLabel,
                    summary = summary,
                    inventoryValuationMinor = state.totalInventoryValueMinor,
                    customerReceivableMinor = state.totalCustomerCreditMinor,
                    supplierPayableMinor = state.totalSupplierPayableMinor
                )
            }
            pdfManager.shareFile(file, "application/pdf", "ShopKeeper Financial Report")
        }
    }

    fun exportCsvToUri(context: Context, uri: Uri, contentText: String, label: String) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(contentText.toByteArray(Charsets.UTF_8))
                    }
                }
            }.onSuccess {
                showMessage("$label exported successfully")
            }.onFailure {
                showMessage("Export failed: ${it.message}")
            }
        }
    }

    fun exportInventoryCsvToUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val csv = withContext(Dispatchers.IO) { backupManager.exportInventoryCsv() }
            exportCsvToUri(context, uri, csv, "Inventory CSV")
        }
    }

    fun importInventoryCsvFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                backupManager.importInventoryCsv(text)
            }
            result.onSuccess { count ->
                showMessage("Imported $count products from CSV")
            }.onFailure {
                showMessage("CSV import failed: ${it.message}")
            }
        }
    }

    // --- Encrypted Backup & Restore (SAF) ---
    fun exportEncryptedBackupToUri(context: Context, uri: Uri, passphrase: String?) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val bytes = backupManager.createEncryptedBackupBytes(passphrase)
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                        ?: throw IllegalStateException("Cannot open destination file")
                    repository.updateSettings {
                        it.copy(
                            lastBackupAtMillis = System.currentTimeMillis(),
                            lastBackupSizeBytes = bytes.size.toLong()
                        )
                    }
                    bytes.size
                }
            }.onSuccess { size ->
                showMessage("Encrypted backup saved (${size / 1024} KB)")
            }.onFailure {
                showMessage("Backup export failed: ${it.message}")
            }
        }
    }

    fun validateBackupFromUri(
        context: Context,
        uri: Uri,
        passphrase: String?,
        onResult: (BackupValidationResult, ByteArray?) -> Unit
    ) {
        viewModelScope.launch {
            val (result, bytes) = withContext(Dispatchers.IO) {
                val data = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
                backupManager.validateBackupBytes(data, passphrase) to data
            }
            onResult(result, bytes)
        }
    }

    fun restoreValidatedBackup(bytes: ByteArray, passphrase: String?, replaceExisting: Boolean) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                backupManager.restoreFromEncryptedBytes(bytes, passphrase, replaceExisting)
            }
            res.onSuccess { info ->
                showMessage("Backup restored: ${info.productCount} products, ${info.saleCount} sales")
            }.onFailure {
                showMessage("Restore failed: ${it.message}")
            }
        }
    }

    // --- Google Play Billing ---
    fun launchProPurchase(activity: Activity, productId: String) {
        billingManager.launchSubscriptionPurchase(activity, productId)
    }

    fun restoreProPurchases() {
        billingManager.startConnection()
        billingManager.queryExistingPurchases()
    }

    fun openManageSubscriptions(context: Context) {
        billingManager.openPlaySubscriptionManagement(context, uiState.value.entitlement.productId.ifBlank { null })
    }

    override fun onCleared() {
        super.onCleared()
        billingManager.endConnection()
    }

    companion object {
        fun periodStartMillis(filter: TimeFilter): Long {
            val cal = Calendar.getInstance()
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            when (filter) {
                TimeFilter.DAILY -> Unit
                TimeFilter.WEEKLY -> cal.add(Calendar.DAY_OF_YEAR, -6)
                TimeFilter.MONTHLY -> cal.set(Calendar.DAY_OF_MONTH, 1)
                TimeFilter.YEARLY -> cal.set(Calendar.DAY_OF_YEAR, 1)
            }
            return cal.timeInMillis
        }

        private fun buildSalesChartPoints(sales: List<SaleEntity>, filter: TimeFilter): List<ChartBarPoint> {
            val validSales = sales.filter { it.status != "CANCELLED" }
            val dayFmt = java.text.SimpleDateFormat("EEE", java.util.Locale.US)
            val dateFmt = java.text.SimpleDateFormat("dd", java.util.Locale.US)
            val cal = Calendar.getInstance()
            val bucketCount = when (filter) {
                TimeFilter.DAILY -> 7
                TimeFilter.WEEKLY -> 7
                TimeFilter.MONTHLY -> 7
                TimeFilter.YEARLY -> 6
            }
            val points = mutableListOf<ChartBarPoint>()
            for (i in (bucketCount - 1) downTo 0) {
                val start = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                    if (filter == TimeFilter.YEARLY) {
                        add(Calendar.MONTH, -i)
                        set(Calendar.DAY_OF_MONTH, 1)
                    } else {
                        add(Calendar.DAY_OF_YEAR, -i)
                    }
                }
                val end = (start.clone() as Calendar).apply {
                    if (filter == TimeFilter.YEARLY) add(Calendar.MONTH, 1) else add(Calendar.DAY_OF_YEAR, 1)
                }
                val sum = validSales
                    .filter { it.createdAt in start.timeInMillis until end.timeInMillis }
                    .sumOf { (it.totalMinor - it.returnedMinor).coerceAtLeast(0L) }
                val label = if (filter == TimeFilter.YEARLY) {
                    java.text.SimpleDateFormat("MMM", java.util.Locale.US).format(start.time)
                } else if (filter == TimeFilter.MONTHLY) {
                    dateFmt.format(start.time)
                } else {
                    dayFmt.format(start.time)
                }
                points.add(ChartBarPoint(label, sum))
            }
            return points
        }

        fun factory(
            repository: IShopKeeperRepository,
            backupManager: BackupManager,
            pdfManager: PdfDocumentManager,
            billingManager: PlayBillingManager
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ShopKeeperViewModel(repository, backupManager, pdfManager, billingManager) as T
            }
        }
    }

    private data class CoreBundle(
        val business: BusinessEntity?,
        val settings: AppSettingsEntity?,
        val entitlement: SubscriptionEntitlementEntity?,
        val staff: List<StaffEntity>,
        val products: List<ProductEntity>
    )

    private data class TradeBundle(
        val sales: List<SaleEntity>,
        val saleItems: List<SaleItemEntity>,
        val purchases: List<PurchaseEntity>,
        val expenses: List<ExpenseEntity>,
        val payments: List<PaymentEntity>
    )

    private data class PartyBundle(
        val customers: List<CustomerEntity>,
        val suppliers: List<SupplierEntity>,
        val customerLedger: List<CustomerLedgerEntity>,
        val supplierLedger: List<SupplierLedgerEntity>,
        val lowStock: List<ProductEntity>
    )

    private data class OpsBundle(
        val services: List<ServiceEntity>,
        val appointments: List<AppointmentEntity>,
        val auditLogs: List<AuditLogEntity>,
        val movements: List<StockMovementEntity>,
        val expiring: List<ProductEntity>
    )

    private data class CategoriesUiBundle(
        val prodCats: List<CategoryEntity>,
        val expCats: List<CategoryEntity>,
        val period: TimeFilter,
        val billing: BillingUiState,
        val unlocked: Boolean,
        val snackbarMessage: String?
    )
}
