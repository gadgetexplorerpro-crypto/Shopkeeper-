package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.ProductEntity
import com.example.data.local.entity.ProductVariantEntity
import com.example.data.local.entity.StockMovementEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface InventoryDao {
    @Query("SELECT * FROM products WHERE isArchived = 0 ORDER BY name ASC")
    fun observeActiveProducts(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products ORDER BY name ASC")
    suspend fun getAllProducts(): List<ProductEntity>

    @Query("SELECT * FROM products WHERE isArchived = 0 ORDER BY name ASC")
    suspend fun getActiveProducts(): List<ProductEntity>

    @Query("SELECT COUNT(*) FROM products WHERE isArchived = 0")
    suspend fun countActiveProducts(): Int

    @Query("SELECT * FROM products WHERE id = :id LIMIT 1")
    suspend fun getProductById(id: String): ProductEntity?

    @Query("SELECT * FROM products WHERE barcode = :barcode AND isArchived = 0 LIMIT 1")
    suspend fun getProductByBarcode(barcode: String): ProductEntity?

    @Query("SELECT * FROM products WHERE barcode = :barcode AND id != :excludeId AND isArchived = 0 LIMIT 1")
    suspend fun findDuplicateBarcode(barcode: String, excludeId: String): ProductEntity?

    @Query("SELECT * FROM products WHERE isArchived = 0 AND quantityMilli <= minStockMilli ORDER BY quantityMilli ASC")
    fun observeLowStockProducts(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE isArchived = 0 AND expiryDateMillis IS NOT NULL AND expiryDateMillis <= :thresholdMillis ORDER BY expiryDateMillis ASC")
    fun observeExpiringProducts(thresholdMillis: Long): Flow<List<ProductEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProduct(product: ProductEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProducts(products: List<ProductEntity>)

    @Update
    suspend fun updateProduct(product: ProductEntity)

    @Query("UPDATE products SET quantityMilli = quantityMilli + :deltaMilli, updatedAt = :updatedAt WHERE id = :productId")
    suspend fun adjustStock(productId: String, deltaMilli: Long, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE products SET purchasePriceMinor = :newCostMinor, updatedAt = :updatedAt WHERE id = :productId")
    suspend fun updatePurchasePrice(productId: String, newCostMinor: Long, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE products SET isArchived = 1, barcode = NULL, updatedAt = :updatedAt WHERE id = :productId")
    suspend fun archiveProduct(productId: String, updatedAt: Long = System.currentTimeMillis())

    @Query("SELECT * FROM product_variants WHERE productId = :productId ORDER BY variantName ASC")
    fun observeVariantsForProduct(productId: String): Flow<List<ProductVariantEntity>>

    @Query("SELECT * FROM product_variants ORDER BY createdAt ASC")
    suspend fun getAllVariants(): List<ProductVariantEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVariant(variant: ProductVariantEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVariants(variants: List<ProductVariantEntity>)

    @Query("DELETE FROM product_variants WHERE id = :variantId")
    suspend fun deleteVariant(variantId: String)

    @Query("SELECT * FROM stock_movements WHERE productId = :productId ORDER BY createdAt DESC LIMIT 100")
    fun observeStockMovements(productId: String): Flow<List<StockMovementEntity>>

    @Query("SELECT * FROM stock_movements ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecentStockMovements(limit: Int = 100): Flow<List<StockMovementEntity>>

    @Query("SELECT * FROM stock_movements ORDER BY createdAt DESC")
    suspend fun getAllStockMovements(): List<StockMovementEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStockMovement(movement: StockMovementEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStockMovements(movements: List<StockMovementEntity>)
}
