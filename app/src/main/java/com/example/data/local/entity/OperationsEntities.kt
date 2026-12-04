package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "customer_ledger",
    foreignKeys = [
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["customerId"]), Index(value = ["entryDate"])]
)
data class CustomerLedgerEntity(
    @PrimaryKey val id: String,
    val customerId: String,
    val entryDate: Long = System.currentTimeMillis(),
    val description: String,
    val amountMinor: Long,
    val entryType: String, // DEBIT (increases receivable) or CREDIT (reduces receivable)
    val referenceInvoice: String = "",
    val paymentMethod: String = "",
    val isManualAdjustment: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "supplier_ledger",
    foreignKeys = [
        ForeignKey(
            entity = SupplierEntity::class,
            parentColumns = ["id"],
            childColumns = ["supplierId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["supplierId"]), Index(value = ["entryDate"])]
)
data class SupplierLedgerEntity(
    @PrimaryKey val id: String,
    val supplierId: String,
    val entryDate: Long = System.currentTimeMillis(),
    val description: String,
    val amountMinor: Long,
    val entryType: String, // CREDIT (increases payable) or DEBIT (reduces payable)
    val referenceInvoice: String = "",
    val paymentMethod: String = "",
    val isManualAdjustment: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "stock_movements",
    foreignKeys = [
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["productId"]), Index(value = ["createdAt"])]
)
data class StockMovementEntity(
    @PrimaryKey val id: String,
    val productId: String,
    val variantId: String? = null,
    val movementType: String, // OPENING, PURCHASE, SALE, SALE_RETURN, PURCHASE_RETURN, ADJUSTMENT_IN, ADJUSTMENT_OUT
    val quantityDeltaMilli: Long,
    val unitCostMinor: Long = 0L,
    val referenceInvoice: String = "",
    val reason: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "services",
    indices = [Index(value = ["name"])]
)
data class ServiceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val category: String = "General Service",
    val priceMinor: Long,
    val durationMinutes: Int = 30,
    val defaultCommissionBps: Int = 0, // basis points, e.g. 2000 = 20%
    val description: String = "",
    val isArchived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "appointments",
    foreignKeys = [
        ForeignKey(
            entity = ServiceEntity::class,
            parentColumns = ["id"],
            childColumns = ["serviceId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index(value = ["scheduledAt"]), Index(value = ["serviceId"]), Index(value = ["customerId"])]
)
data class AppointmentEntity(
    @PrimaryKey val id: String,
    val serviceId: String? = null,
    val serviceNameSnapshot: String,
    val customerId: String? = null,
    val customerNameSnapshot: String = "Walk-in Customer",
    val staffId: String? = null,
    val staffNameSnapshot: String = "Owner",
    val scheduledAt: Long,
    val status: String = "SCHEDULED", // SCHEDULED, COMPLETED, CANCELLED
    val priceMinor: Long,
    val commissionMinor: Long = 0L,
    val saleId: String? = null,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(tableName = "staff")
data class StaffEntity(
    @PrimaryKey val id: String,
    val name: String,
    val phone: String = "",
    val role: String, // OWNER, MANAGER, CASHIER
    val pinHash: String = "",
    val canViewDashboard: Boolean = true,
    val canCreateSales: Boolean = true,
    val canEditProducts: Boolean = false,
    val canViewProfit: Boolean = false,
    val canViewExpenses: Boolean = false,
    val canManageCustomers: Boolean = true,
    val canManageSuppliers: Boolean = false,
    val canAccessReports: Boolean = false,
    val canManageSettings: Boolean = false,
    val canEditSalePrice: Boolean = false,
    val canReturnSale: Boolean = false,
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "audit_logs",
    indices = [Index(value = ["createdAt"]), Index(value = ["entityType"])]
)
data class AuditLogEntity(
    @PrimaryKey val id: String,
    val staffId: String? = null,
    val staffName: String = "Owner",
    val action: String,
    val entityType: String,
    val entityId: String = "",
    val summary: String,
    val createdAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(tableName = "subscription_entitlements")
data class SubscriptionEntitlementEntity(
    @PrimaryKey val id: String = "primary",
    val isPro: Boolean = false,
    val productId: String = "",
    val purchaseTokenHash: String = "",
    val status: String = "FREE", // FREE, ACTIVE, PENDING, GRACE_OFFLINE, CANCELLED, EXPIRED
    val expiryTimeMillis: Long = 0L,
    val lastVerifiedMillis: Long = 0L,
    val autoRenewing: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(tableName = "app_settings")
data class AppSettingsEntity(
    @PrimaryKey val id: String = "primary",
    val onboardingCompleted: Boolean = false,
    val languageCode: String = "en", // en or ur
    val themeMode: String = "LIGHT", // SYSTEM, LIGHT, DARK
    val defaultTaxRateBps: Int = 0,
    val allowNegativeStock: Boolean = false,
    val pinEnabled: Boolean = false,
    val pinHash: String = "",
    val pinSalt: String = "",
    val biometricEnabled: Boolean = false,
    val lowStockAlertsEnabled: Boolean = true,
    val expiryAlertsEnabled: Boolean = true,
    val dailyBackupEnabled: Boolean = true,
    val lastBackupAtMillis: Long = 0L,
    val lastBackupSizeBytes: Long = 0L,
    val activeStaffId: String = "owner-default",
    val invoicePrefix: String = "INV",
    val nextInvoiceSeq: Int = 1001,
    val nextPurchaseSeq: Int = 2001,
    val isTaxInclusive: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)
