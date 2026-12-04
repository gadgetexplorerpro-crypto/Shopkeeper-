package com.example.domain.backup

import android.content.Context
import androidx.room.withTransaction
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.local.ShopKeeperDatabase
import com.example.data.local.entity.*
import com.example.domain.accounting.MoneyUtils
import com.example.domain.security.SecurityCryptoManager
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class BackupDataSnapshot(
    val businesses: List<BusinessEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val customers: List<CustomerEntity> = emptyList(),
    val suppliers: List<SupplierEntity> = emptyList(),
    val products: List<ProductEntity> = emptyList(),
    val productVariants: List<ProductVariantEntity> = emptyList(),
    val sales: List<SaleEntity> = emptyList(),
    val saleItems: List<SaleItemEntity> = emptyList(),
    val purchases: List<PurchaseEntity> = emptyList(),
    val purchaseItems: List<PurchaseItemEntity> = emptyList(),
    val expenses: List<ExpenseEntity> = emptyList(),
    val payments: List<PaymentEntity> = emptyList(),
    val customerLedger: List<CustomerLedgerEntity> = emptyList(),
    val supplierLedger: List<SupplierLedgerEntity> = emptyList(),
    val stockMovements: List<StockMovementEntity> = emptyList(),
    val services: List<ServiceEntity> = emptyList(),
    val appointments: List<AppointmentEntity> = emptyList(),
    val staff: List<StaffEntity> = emptyList(),
    val auditLogs: List<AuditLogEntity> = emptyList(),
    val appSettings: List<AppSettingsEntity> = emptyList()
)

@JsonClass(generateAdapter = true)
data class BackupEnvelope(
    val schemaVersion: Int = 2,
    val exportedAtMillis: Long = System.currentTimeMillis(),
    val businessName: String = "",
    val checksumSha256: String,
    val snapshotJson: String
)

data class BackupValidationResult(
    val isValid: Boolean,
    val errorMessage: String? = null,
    val businessName: String = "",
    val exportedAtMillis: Long = 0L,
    val schemaVersion: Int = 0,
    val fileSizeBytes: Int = 0,
    val productCount: Int = 0,
    val saleCount: Int = 0,
    val customerCount: Int = 0,
    val supplierCount: Int = 0,
    val requiresPassphrase: Boolean = false
)

class BackupManager(private val db: ShopKeeperDatabase) {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val snapshotAdapter = moshi.adapter(BackupDataSnapshot::class.java)
    private val envelopeAdapter = moshi.adapter(BackupEnvelope::class.java)

    suspend fun createEncryptedBackupBytes(passphrase: String? = null): ByteArray {
        val bsDao = db.businessSettingsDao()
        val invDao = db.inventoryDao()
        val tradeDao = db.tradeDao()
        val partyDao = db.partyExpenseServiceDao()

        val business = bsDao.getBusiness()
        val settings = bsDao.getSettings()
        val snapshot = BackupDataSnapshot(
            businesses = listOfNotNull(business),
            categories = bsDao.getAllCategories(),
            customers = partyDao.getAllCustomers(),
            suppliers = partyDao.getAllSuppliers(),
            products = invDao.getAllProducts(),
            productVariants = invDao.getAllVariants(),
            sales = tradeDao.getAllSales(),
            saleItems = tradeDao.getAllSaleItems(),
            purchases = tradeDao.getAllPurchases(),
            purchaseItems = tradeDao.getAllPurchaseItems(),
            expenses = partyDao.getAllExpenses(),
            payments = tradeDao.getAllPayments(),
            customerLedger = partyDao.getAllCustomerLedger(),
            supplierLedger = partyDao.getAllSupplierLedger(),
            stockMovements = invDao.getAllStockMovements(),
            services = partyDao.getAllServices(),
            appointments = partyDao.getAllAppointments(),
            staff = bsDao.getAllStaff(),
            auditLogs = bsDao.getAllAuditLogs(),
            appSettings = listOfNotNull(settings)
        )
        val snapshotJson = snapshotAdapter.toJson(snapshot)
        val checksum = SecurityCryptoManager.sha256Hex(snapshotJson.toByteArray(Charsets.UTF_8))
        val envelope = BackupEnvelope(
            schemaVersion = 2,
            exportedAtMillis = System.currentTimeMillis(),
            businessName = business?.name ?: "ShopKeeper",
            checksumSha256 = checksum,
            snapshotJson = snapshotJson
        )
        val envelopeBytes = envelopeAdapter.toJson(envelope).toByteArray(Charsets.UTF_8)
        return SecurityCryptoManager.encryptBackup(envelopeBytes, passphrase)
    }

    fun validateBackupBytes(bytes: ByteArray, passphrase: String? = null): BackupValidationResult {
        if (bytes.isEmpty()) {
            return BackupValidationResult(isValid = false, errorMessage = "Backup file is empty")
        }
        if (SecurityCryptoManager.requiresPassphrase(bytes) && passphrase.isNullOrBlank()) {
            return BackupValidationResult(
                isValid = false,
                errorMessage = "This backup is protected with a passphrase.",
                fileSizeBytes = bytes.size,
                requiresPassphrase = true
            )
        }
        return try {
            val decrypted = SecurityCryptoManager.decryptBackup(bytes, passphrase)
            val envelope = envelopeAdapter.fromJson(decrypted.toString(Charsets.UTF_8))
                ?: return BackupValidationResult(isValid = false, errorMessage = "Malformed backup structure")
            if (envelope.schemaVersion > 2) {
                return BackupValidationResult(
                    isValid = false,
                    errorMessage = "Backup requires a newer version of ShopKeeper"
                )
            }
            val computed = SecurityCryptoManager.sha256Hex(envelope.snapshotJson.toByteArray(Charsets.UTF_8))
            if (computed != envelope.checksumSha256) {
                return BackupValidationResult(isValid = false, errorMessage = "Backup checksum verification failed")
            }
            val snapshot = snapshotAdapter.fromJson(envelope.snapshotJson)
                ?: return BackupValidationResult(isValid = false, errorMessage = "Unable to decode backup records")
            BackupValidationResult(
                isValid = true,
                businessName = envelope.businessName,
                exportedAtMillis = envelope.exportedAtMillis,
                schemaVersion = envelope.schemaVersion,
                fileSizeBytes = bytes.size,
                productCount = snapshot.products.size,
                saleCount = snapshot.sales.size,
                customerCount = snapshot.customers.size,
                supplierCount = snapshot.suppliers.size
            )
        } catch (e: Exception) {
            BackupValidationResult(
                isValid = false,
                errorMessage = e.message ?: "Unable to decrypt or verify backup",
                fileSizeBytes = bytes.size
            )
        }
    }

    /**
     * Restores validated backup data inside a single atomic Room transaction.
     * Never deletes existing data unless replaceExisting is explicitly confirmed by the user.
     * Primary keys prevent accidental duplicate records during merge restores.
     */
    suspend fun restoreFromEncryptedBytes(
        bytes: ByteArray,
        passphrase: String? = null,
        replaceExisting: Boolean
    ): Result<BackupValidationResult> {
        val validation = validateBackupBytes(bytes, passphrase)
        if (!validation.isValid) {
            return Result.failure(IllegalArgumentException(validation.errorMessage ?: "Invalid backup"))
        }
        return try {
            val decrypted = SecurityCryptoManager.decryptBackup(bytes, passphrase)
            val envelope = envelopeAdapter.fromJson(decrypted.toString(Charsets.UTF_8))!!
            val snapshot = snapshotAdapter.fromJson(envelope.snapshotJson)!!

            db.withTransaction {
                if (replaceExisting) {
                    db.clearAllTables()
                }
                val bsDao = db.businessSettingsDao()
                val invDao = db.inventoryDao()
                val tradeDao = db.tradeDao()
                val partyDao = db.partyExpenseServiceDao()

                // Insert parent tables before child tables to satisfy foreign key constraints
                snapshot.businesses.forEach { bsDao.upsertBusiness(it) }
                if (snapshot.categories.isNotEmpty()) bsDao.insertCategories(snapshot.categories)
                if (snapshot.customers.isNotEmpty()) partyDao.upsertCustomers(snapshot.customers)
                if (snapshot.suppliers.isNotEmpty()) partyDao.upsertSuppliers(snapshot.suppliers)
                if (snapshot.staff.isNotEmpty()) bsDao.upsertStaffList(snapshot.staff)
                if (snapshot.products.isNotEmpty()) invDao.upsertProducts(snapshot.products)
                if (snapshot.productVariants.isNotEmpty()) invDao.upsertVariants(snapshot.productVariants)
                if (snapshot.services.isNotEmpty()) partyDao.upsertServices(snapshot.services)
                if (snapshot.sales.isNotEmpty()) tradeDao.insertSales(snapshot.sales)
                if (snapshot.saleItems.isNotEmpty()) tradeDao.insertSaleItems(snapshot.saleItems)
                if (snapshot.purchases.isNotEmpty()) tradeDao.insertPurchases(snapshot.purchases)
                if (snapshot.purchaseItems.isNotEmpty()) tradeDao.insertPurchaseItems(snapshot.purchaseItems)
                if (snapshot.expenses.isNotEmpty()) partyDao.upsertExpenses(snapshot.expenses)
                if (snapshot.payments.isNotEmpty()) tradeDao.insertPayments(snapshot.payments)
                if (snapshot.customerLedger.isNotEmpty()) partyDao.insertCustomerLedgerEntries(snapshot.customerLedger)
                if (snapshot.supplierLedger.isNotEmpty()) partyDao.insertSupplierLedgerEntries(snapshot.supplierLedger)
                if (snapshot.stockMovements.isNotEmpty()) invDao.insertStockMovements(snapshot.stockMovements)
                if (snapshot.appointments.isNotEmpty()) partyDao.upsertAppointments(snapshot.appointments)
                if (snapshot.auditLogs.isNotEmpty()) bsDao.insertAuditLogs(snapshot.auditLogs)
                snapshot.appSettings.forEach { bsDao.upsertSettings(it) }
            }
            Result.success(validation)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun exportInventoryCsv(): String {
        val products = db.inventoryDao().getActiveProducts()
        val sb = StringBuilder()
        sb.appendLine("Name,SKU,Barcode,Category,PurchasePrice,SellingPrice,Quantity,Unit,MinStock,Warranty,Description")
        for (p in products) {
            sb.appendLine(
                listOf(
                    csvEscape(p.name),
                    csvEscape(p.sku),
                    csvEscape(p.barcode ?: ""),
                    csvEscape(p.categoryName),
                    MoneyUtils.minorToMajorInput(p.purchasePriceMinor),
                    MoneyUtils.minorToMajorInput(p.sellingPriceMinor),
                    MoneyUtils.formatQtyMilli(p.quantityMilli),
                    csvEscape(p.unit),
                    MoneyUtils.formatQtyMilli(p.minStockMilli),
                    csvEscape(p.warrantyInfo),
                    csvEscape(p.description)
                ).joinToString(",")
            )
        }
        return sb.toString()
    }

    suspend fun importInventoryCsv(csvText: String): Result<Int> {
        return try {
            val lines = csvText.lines().filter { it.isNotBlank() }
            if (lines.size <= 1) return Result.success(0)
            var imported = 0
            val invDao = db.inventoryDao()
            db.withTransaction {
                for (i in 1 until lines.size) {
                    val cols = parseCsvLine(lines[i])
                    if (cols.isEmpty() || cols[0].isBlank()) continue
                    val name = cols[0].trim()
                    val sku = cols.getOrNull(1)?.trim().orEmpty()
                    val barcode = cols.getOrNull(2)?.trim()?.ifBlank { null }
                    if (barcode != null && invDao.getProductByBarcode(barcode) != null) {
                        continue // Prevent duplicate barcode assignment
                    }
                    val category = cols.getOrNull(3)?.trim()?.ifBlank { "General" } ?: "General"
                    val purchasePrice = MoneyUtils.parseMajorToMinor(cols.getOrNull(4) ?: "0") ?: 0L
                    val sellingPrice = MoneyUtils.parseMajorToMinor(cols.getOrNull(5) ?: "0") ?: 0L
                    val qtyMilli = MoneyUtils.parseQtyToMilli(cols.getOrNull(6) ?: "0") ?: 0L
                    val unit = cols.getOrNull(7)?.trim()?.ifBlank { "Piece" } ?: "Piece"
                    val minStockMilli = MoneyUtils.parseQtyToMilli(cols.getOrNull(8) ?: "5") ?: 5000L
                    val warranty = cols.getOrNull(9)?.trim().orEmpty()
                    val description = cols.getOrNull(10)?.trim().orEmpty()

                    val productId = UUID.randomUUID().toString()
                    val now = System.currentTimeMillis()
                    invDao.upsertProduct(
                        ProductEntity(
                            id = productId,
                            name = name,
                            sku = sku,
                            barcode = barcode,
                            categoryName = category,
                            purchasePriceMinor = purchasePrice,
                            sellingPriceMinor = sellingPrice,
                            quantityMilli = qtyMilli,
                            unit = unit,
                            minStockMilli = minStockMilli,
                            warrantyInfo = warranty,
                            description = description,
                            createdAt = now,
                            updatedAt = now
                        )
                    )
                    if (qtyMilli > 0L) {
                        invDao.insertStockMovement(
                            StockMovementEntity(
                                id = UUID.randomUUID().toString(),
                                productId = productId,
                                movementType = "OPENING",
                                quantityDeltaMilli = qtyMilli,
                                unitCostMinor = purchasePrice,
                                reason = "CSV Import",
                                createdAt = now
                            )
                        )
                    }
                    imported++
                }
            }
            Result.success(imported)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun csvEscape(value: String): String {
        val escaped = value.replace("\"", "\"\"")
        return if (escaped.contains(',') || escaped.contains('"') || escaped.contains('\n')) {
            "\"$escaped\""
        } else {
            escaped
        }
    }

    private fun parseCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> {
                    current.append('"')
                    i++
                }
                c == '"' -> inQuotes = !inQuotes
                c == ',' && !inQuotes -> {
                    result.add(current.toString())
                    current.clear()
                }
                else -> current.append(c)
            }
            i++
        }
        result.add(current.toString())
        return result
    }

    companion object {
        const val DAILY_BACKUP_WORK_NAME = "shopkeeper_daily_encrypted_backup"

        fun scheduleDailyBackup(context: Context, enabled: Boolean) {
            runCatching {
                val wm = WorkManager.getInstance(context)
                if (!enabled) {
                    wm.cancelUniqueWork(DAILY_BACKUP_WORK_NAME)
                    return
                }
                val request = PeriodicWorkRequestBuilder<DailyBackupWorker>(24, TimeUnit.HOURS)
                    .build()
                wm.enqueueUniquePeriodicWork(
                    DAILY_BACKUP_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
            }
        }
    }
}

class DailyBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        return try {
            val db = ShopKeeperDatabase.getInstance(applicationContext)
            val settings = db.businessSettingsDao().getSettings() ?: return Result.success()
            if (!settings.dailyBackupEnabled) return Result.success()

            val backupManager = BackupManager(db)
            val encryptedBytes = backupManager.createEncryptedBackupBytes(passphrase = null)
            val dir = File(applicationContext.filesDir, "backups").apply { mkdirs() }
            val file = File(dir, "auto_backup_${System.currentTimeMillis()}.skb")
            file.writeBytes(encryptedBytes)

            // Retain only the 7 most recent automated local backups
            dir.listFiles()
                ?.filter { it.name.startsWith("auto_backup_") && it.name.endsWith(".skb") }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(7)
                ?.forEach { it.delete() }

            db.businessSettingsDao().upsertSettings(
                settings.copy(
                    lastBackupAtMillis = System.currentTimeMillis(),
                    lastBackupSizeBytes = encryptedBytes.size.toLong(),
                    updatedAt = System.currentTimeMillis()
                )
            )
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
