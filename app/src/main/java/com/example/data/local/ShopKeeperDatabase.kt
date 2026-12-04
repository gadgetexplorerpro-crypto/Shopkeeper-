package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.local.dao.BusinessSettingsDao
import com.example.data.local.dao.InventoryDao
import com.example.data.local.dao.PartyExpenseServiceDao
import com.example.data.local.dao.TradeDao
import com.example.data.local.entity.AppSettingsEntity
import com.example.data.local.entity.AppointmentEntity
import com.example.data.local.entity.AuditLogEntity
import com.example.data.local.entity.BusinessEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.CustomerEntity
import com.example.data.local.entity.CustomerLedgerEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.PaymentEntity
import com.example.data.local.entity.ProductEntity
import com.example.data.local.entity.ProductVariantEntity
import com.example.data.local.entity.PurchaseEntity
import com.example.data.local.entity.PurchaseItemEntity
import com.example.data.local.entity.SaleEntity
import com.example.data.local.entity.SaleItemEntity
import com.example.data.local.entity.ServiceEntity
import com.example.data.local.entity.StaffEntity
import com.example.data.local.entity.StockMovementEntity
import com.example.data.local.entity.SubscriptionEntitlementEntity
import com.example.data.local.entity.SupplierEntity
import com.example.data.local.entity.SupplierLedgerEntity

@Database(
    entities = [
        BusinessEntity::class,
        ProductEntity::class,
        ProductVariantEntity::class,
        CategoryEntity::class,
        CustomerEntity::class,
        SupplierEntity::class,
        SaleEntity::class,
        SaleItemEntity::class,
        PurchaseEntity::class,
        PurchaseItemEntity::class,
        ExpenseEntity::class,
        PaymentEntity::class,
        CustomerLedgerEntity::class,
        SupplierLedgerEntity::class,
        StockMovementEntity::class,
        ServiceEntity::class,
        AppointmentEntity::class,
        StaffEntity::class,
        AuditLogEntity::class,
        SubscriptionEntitlementEntity::class,
        AppSettingsEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class ShopKeeperDatabase : RoomDatabase() {
    abstract fun businessSettingsDao(): BusinessSettingsDao
    abstract fun inventoryDao(): InventoryDao
    abstract fun tradeDao(): TradeDao
    abstract fun partyExpenseServiceDao(): PartyExpenseServiceDao

    companion object {
        const val DATABASE_NAME = "shopkeeper_business.db"

        /**
         * Explicit non-destructive migration from version 1 to version 2.
         * Adds isTaxInclusive setting to app_settings without touching any user data.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE app_settings ADD COLUMN isTaxInclusive INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        @Volatile
        private var INSTANCE: ShopKeeperDatabase? = null

        fun getInstance(context: Context): ShopKeeperDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ShopKeeperDatabase::class.java,
                    DATABASE_NAME
                )
                    .addMigrations(MIGRATION_1_2)
                    // Never use fallbackToDestructiveMigration in production to preserve user data
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
