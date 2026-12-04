package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
@Entity(tableName = "businesses")
data class BusinessEntity(
    @PrimaryKey val id: String = "primary",
    val name: String,
    val ownerName: String,
    val category: String,
    val businessType: String,
    val phone: String,
    val address: String,
    val currencyCode: String = "PKR",
    val logoUri: String? = null,
    val invoiceFooter: String = "Thank you for your business!",
    val enabledModulesCsv: String = "POS,INVENTORY,KHATA,PURCHASES,EXPENSES,REPORTS",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "categories",
    indices = [Index(value = ["name", "type"], unique = true)]
)
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String, // PRODUCT or EXPENSE
    val isCustom: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "customers",
    indices = [Index(value = ["name"]), Index(value = ["phone"])]
)
data class CustomerEntity(
    @PrimaryKey val id: String,
    val name: String,
    val phone: String = "",
    val address: String = "",
    val openingBalanceMinor: Long = 0L,
    val notes: String = "",
    val isArchived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "suppliers",
    indices = [Index(value = ["name"]), Index(value = ["phone"])]
)
data class SupplierEntity(
    @PrimaryKey val id: String,
    val name: String,
    val phone: String = "",
    val address: String = "",
    val openingBalanceMinor: Long = 0L,
    val notes: String = "",
    val isArchived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "products",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = SupplierEntity::class,
            parentColumns = ["id"],
            childColumns = ["supplierId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["name"]),
        Index(value = ["barcode"], unique = true),
        Index(value = ["sku"]),
        Index(value = ["categoryId"]),
        Index(value = ["supplierId"])
    ]
)
data class ProductEntity(
    @PrimaryKey val id: String,
    val name: String,
    val sku: String = "",
    val barcode: String? = null,
    val categoryId: String? = null,
    val categoryName: String = "General",
    val supplierId: String? = null,
    val purchasePriceMinor: Long = 0L,
    val sellingPriceMinor: Long = 0L,
    val quantityMilli: Long = 0L, // 1000L = 1.000 unit for decimal-safe stock
    val unit: String = "Piece",
    val minStockMilli: Long = 5000L, // 5.000 units default
    val description: String = "",
    val imageUri: String? = null,
    val expiryDateMillis: Long? = null,
    val warrantyInfo: String = "",
    val isArchived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "product_variants",
    foreignKeys = [
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["productId"]), Index(value = ["barcode"])]
)
data class ProductVariantEntity(
    @PrimaryKey val id: String,
    val productId: String,
    val variantName: String,
    val size: String = "",
    val color: String = "",
    val sku: String = "",
    val barcode: String? = null,
    val additionalPriceMinor: Long = 0L,
    val quantityMilli: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)
