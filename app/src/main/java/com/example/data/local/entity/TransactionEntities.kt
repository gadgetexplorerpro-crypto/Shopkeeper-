package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "sales",
    foreignKeys = [
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["invoiceNumber"], unique = true),
        Index(value = ["customerId"]),
        Index(value = ["createdAt"])
    ]
)
data class SaleEntity(
    @PrimaryKey val id: String,
    val invoiceNumber: String,
    val customerId: String? = null,
    val customerNameSnapshot: String = "Walk-in Customer",
    val staffId: String? = null,
    val staffNameSnapshot: String = "Owner",
    val subtotalMinor: Long,
    val discountMinor: Long = 0L,
    val taxRateBps: Int = 0, // basis points: 1700 = 17.00%
    val taxMinor: Long = 0L,
    val totalMinor: Long,
    val paidMinor: Long,
    val dueMinor: Long,
    val returnedMinor: Long = 0L,
    val paymentMethod: String, // CASH, BANK_TRANSFER, EASYPAISA, JAZZCASH, CARD, CREDIT, SPLIT
    val status: String = "COMPLETED", // COMPLETED, PARTIAL_RETURN, RETURNED, CANCELLED
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "sale_items",
    foreignKeys = [
        ForeignKey(
            entity = SaleEntity::class,
            parentColumns = ["id"],
            childColumns = ["saleId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index(value = ["saleId"]), Index(value = ["productId"])]
)
data class SaleItemEntity(
    @PrimaryKey val id: String,
    val saleId: String,
    val productId: String? = null,
    val serviceId: String? = null,
    val itemType: String = "PRODUCT", // PRODUCT or SERVICE
    val itemNameSnapshot: String,
    val unitSnapshot: String = "Piece",
    val quantityMilli: Long,
    val returnedQuantityMilli: Long = 0L,
    val unitCostMinor: Long, // COGS recorded at sale time
    val unitPriceMinor: Long,
    val discountMinor: Long = 0L,
    val lineTotalMinor: Long
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "purchases",
    foreignKeys = [
        ForeignKey(
            entity = SupplierEntity::class,
            parentColumns = ["id"],
            childColumns = ["supplierId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["invoiceNumber"], unique = true),
        Index(value = ["supplierId"]),
        Index(value = ["createdAt"])
    ]
)
data class PurchaseEntity(
    @PrimaryKey val id: String,
    val invoiceNumber: String,
    val supplierId: String? = null,
    val supplierNameSnapshot: String = "Cash Supplier",
    val subtotalMinor: Long,
    val discountMinor: Long = 0L,
    val taxMinor: Long = 0L,
    val totalMinor: Long,
    val paidMinor: Long,
    val dueMinor: Long,
    val returnedMinor: Long = 0L,
    val paymentMethod: String,
    val status: String = "COMPLETED", // COMPLETED, PARTIAL_RETURN, RETURNED
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "purchase_items",
    foreignKeys = [
        ForeignKey(
            entity = PurchaseEntity::class,
            parentColumns = ["id"],
            childColumns = ["purchaseId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index(value = ["purchaseId"]), Index(value = ["productId"])]
)
data class PurchaseItemEntity(
    @PrimaryKey val id: String,
    val purchaseId: String,
    val productId: String? = null,
    val productNameSnapshot: String,
    val unitSnapshot: String = "Piece",
    val quantityMilli: Long,
    val returnedQuantityMilli: Long = 0L,
    val unitCostMinor: Long,
    val lineTotalMinor: Long
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "expenses",
    indices = [Index(value = ["expenseDate"]), Index(value = ["categoryName"])]
)
data class ExpenseEntity(
    @PrimaryKey val id: String,
    val categoryName: String,
    val title: String,
    val amountMinor: Long,
    val paymentMethod: String,
    val receiptUri: String? = null,
    val notes: String = "",
    val expenseDate: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "payments",
    indices = [Index(value = ["referenceId"]), Index(value = ["partyId"]), Index(value = ["createdAt"])]
)
data class PaymentEntity(
    @PrimaryKey val id: String,
    val referenceId: String,
    val referenceType: String, // SALE, PURCHASE, CUSTOMER_PAYMENT, SUPPLIER_PAYMENT, SERVICE
    val partyId: String? = null,
    val partyType: String = "NONE", // CUSTOMER, SUPPLIER, NONE
    val direction: String, // IN or OUT
    val amountMinor: Long,
    val paymentMethod: String,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
