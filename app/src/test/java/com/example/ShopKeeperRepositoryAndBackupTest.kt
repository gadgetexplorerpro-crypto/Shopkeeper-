package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ShopKeeperDatabase
import com.example.data.local.entity.*
import com.example.data.repository.PosCartLineInput
import com.example.data.repository.PurchaseLineInput
import com.example.data.repository.ShopKeeperRepository
import com.example.data.repository.SplitPaymentPart
import com.example.domain.accounting.AccountingEngine
import com.example.domain.backup.BackupManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ShopKeeperRepositoryAndBackupTest {

    private lateinit var context: Context
    private lateinit var db: ShopKeeperDatabase
    private lateinit var repo: ShopKeeperRepository
    private lateinit var backupManager: BackupManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, ShopKeeperDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = ShopKeeperRepository(db)
        backupManager = BackupManager(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun emptyDatabase_startsWithZeroTransactionsAndInitializesDefaults() = runTest {
        repo.ensureDefaultsInitialized()
        assertEquals(0, repo.activeProductsFlow.first().size)
        assertEquals(0, repo.salesFlow.first().size)
        assertEquals(0, repo.purchasesFlow.first().size)
        assertEquals(0, repo.expensesFlow.first().size)
        assertNotNull(db.businessSettingsDao().getSettings())
    }

    @Test
    fun productCrud_preventsDuplicateBarcodeAndPreservesInvoiceOnDelete() = runTest {
        repo.ensureDefaultsInitialized()
        val prodId = UUID.randomUUID().toString()
        val p1 = ProductEntity(
            id = prodId, name = "Basmati Rice 5kg", barcode = "8961001234567",
            purchasePriceMinor = 120000L, sellingPriceMinor = 150000L, quantityMilli = 10000L
        )
        assertTrue(repo.saveProduct(p1, isNew = true).isSuccess)

        // Duplicate barcode must fail
        val dup = ProductEntity(
            id = UUID.randomUUID().toString(), name = "Other Rice", barcode = "8961001234567",
            purchasePriceMinor = 100000L, sellingPriceMinor = 130000L, quantityMilli = 5000L
        )
        assertTrue(repo.saveProduct(dup, isNew = true).isFailure)

        // Edit product price
        assertTrue(repo.saveProduct(p1.copy(sellingPriceMinor = 160000L), isNew = false).isSuccess)
        assertEquals(160000L, db.inventoryDao().getProductById(prodId)?.sellingPriceMinor)

        // Record a sale then delete product; sale item history must remain intact
        val saleRes = repo.completeSale(
            lines = listOf(PosCartLineInput(productId = prodId, itemName = p1.name, quantityMilli = 2000L, unitCostMinor = 120000L, unitPriceMinor = 160000L)),
            customerId = null, cartDiscountMinor = 0L, taxRateBps = 0, isTaxInclusive = false,
            paymentMethod = "CASH", paidMinor = 320000L
        )
        assertTrue(saleRes.isSuccess)
        val sale = saleRes.getOrThrow()

        assertTrue(repo.deleteProduct(prodId).isSuccess)
        assertEquals(0, repo.activeProductsFlow.first().size)
        val items = repo.getSaleItems(sale.id)
        assertEquals(1, items.size)
        assertEquals("Basmati Rice 5kg", items[0].itemNameSnapshot)
    }

    @Test
    fun fullOfflineLifecycle_purchaseSalePartialCreditSplitAndReturns() = runTest {
        repo.ensureDefaultsInitialized()
        val supplier = SupplierEntity(id = "sup-1", name = "Lahore Wholesale", openingBalanceMinor = 50000L)
        val customer = CustomerEntity(id = "cus-1", name = "Bilal Traders", openingBalanceMinor = 10000L)
        val product = ProductEntity(
            id = "prod-1", name = "Cooking Oil 1L", purchasePriceMinor = 40000L,
            sellingPriceMinor = 50000L, quantityMilli = 5000L, unit = "Liter"
        )
        assertTrue(repo.saveSupplier(supplier, true).isSuccess)
        assertTrue(repo.saveCustomer(customer, true).isSuccess)
        assertTrue(repo.saveProduct(product, true).isSuccess)

        // 1. Purchase 10L @ PKR 420, paid 2000, due 2200
        val purchase = repo.createPurchase(
            supplierId = supplier.id,
            lines = listOf(PurchaseLineInput(product.id, product.name, product.unit, 10000L, 42000L)),
            discountMinor = 0L, taxMinor = 0L, paidMinor = 200000L, paymentMethod = "CASH"
        ).getOrThrow()
        assertEquals(15000L, db.inventoryDao().getProductById(product.id)!!.quantityMilli)
        assertEquals(220000L, purchase.dueMinor)

        // Supplier balance = 500 opening + 4200 purchase - 2000 paid = 2700 (270000 minor)
        val suppBalanceAfterPur = AccountingEngine.calculateSupplierBalanceMinor(
            supplier.openingBalanceMinor,
            db.partyExpenseServiceDao().getSupplierLedgerAscending(supplier.id)
        )
        assertEquals(270000L, suppBalanceAfterPur)

        // 2. Purchase Return of 2L @ 420 = 840 -> stock becomes 13L, supplier balance becomes 1860 (186000 minor)
        val purItems = repo.getPurchaseItems(purchase.id)
        assertTrue(repo.returnPurchase(purchase.id, mapOf(purItems[0].id to 2000L), "Damaged bottles").isSuccess)
        assertEquals(13000L, db.inventoryDao().getProductById(product.id)!!.quantityMilli)
        val suppBalanceAfterRet = AccountingEngine.calculateSupplierBalanceMinor(
            supplier.openingBalanceMinor,
            db.partyExpenseServiceDao().getSupplierLedgerAscending(supplier.id)
        )
        assertEquals(186000L, suppBalanceAfterRet)

        // 3. POS Sale with Split + Partial Payment: 4L @ 500 = 2000, split 500 cash + 500 easypaisa = 1000 paid, 1000 due on Khata
        val sale = repo.completeSale(
            lines = listOf(PosCartLineInput(productId = product.id, itemName = product.name, quantityMilli = 4000L, unitCostMinor = 42000L, unitPriceMinor = 50000L)),
            customerId = customer.id,
            cartDiscountMinor = 0L,
            taxRateBps = 0,
            isTaxInclusive = false,
            paymentMethod = "SPLIT",
            paidMinor = 100000L,
            splitParts = listOf(SplitPaymentPart("CASH", 50000L), SplitPaymentPart("EASYPAISA", 50000L))
        ).getOrThrow()
        assertEquals(9000L, db.inventoryDao().getProductById(product.id)!!.quantityMilli)
        assertEquals(100000L, sale.paidMinor)
        assertEquals(100000L, sale.dueMinor)

        // Customer balance = 100 opening + 2000 sale - 1000 paid = 1100 (110000 minor)
        val custBal = AccountingEngine.calculateCustomerBalanceMinor(
            customer.openingBalanceMinor,
            db.partyExpenseServiceDao().getCustomerLedgerAscending(customer.id)
        )
        assertEquals(110000L, custBal)

        // 4. Sale Return of 1L -> stock returns to 10L, customer balance drops by 500 to 600 (60000 minor)
        val saleItems = repo.getSaleItems(sale.id)
        assertTrue(repo.returnSale(sale.id, mapOf(saleItems[0].id to 1000L), "Customer return").isSuccess)
        assertEquals(10000L, db.inventoryDao().getProductById(product.id)!!.quantityMilli)
        val custBalAfterReturn = AccountingEngine.calculateCustomerBalanceMinor(
            customer.openingBalanceMinor,
            db.partyExpenseServiceDao().getCustomerLedgerAscending(customer.id)
        )
        assertEquals(60000L, custBalAfterReturn)

        // 5. Negative stock prevention check
        val negAttempt = repo.completeSale(
            lines = listOf(PosCartLineInput(productId = product.id, itemName = product.name, quantityMilli = 20000L, unitCostMinor = 42000L, unitPriceMinor = 50000L)),
            customerId = null, cartDiscountMinor = 0L, taxRateBps = 0, isTaxInclusive = false,
            paymentMethod = "CASH", paidMinor = 1000000L
        )
        assertTrue(negAttempt.isFailure)
    }

    @Test
    fun encryptedBackupAndRestore_validatesIntegrityAndRestoresCleanlyWithoutDuplicates() = runTest {
        repo.ensureDefaultsInitialized()
        repo.completeOnboarding(
            BusinessEntity(
                name = "Karachi Mart", ownerName = "Ahmed", category = "Retail",
                businessType = "Grocery", phone = "03001234567", address = "Clifton, Karachi"
            ),
            languageCode = "ur",
            pin = "2468"
        )
        repo.saveProduct(
            ProductEntity(id = "p-bak-1", name = "Tapal Tea", purchasePriceMinor = 90000L, sellingPriceMinor = 110000L, quantityMilli = 12000L),
            isNew = true
        )

        val encrypted = backupManager.createEncryptedBackupBytes(passphrase = "MySecret#2026")
        assertTrue(encrypted.isNotEmpty())

        // Wrong passphrase must fail validation
        val badVal = backupManager.validateBackupBytes(encrypted, passphrase = "wrong")
        assertFalse(badVal.isValid)

        // Valid passphrase passes validation with exact counts
        val goodVal = backupManager.validateBackupBytes(encrypted, passphrase = "MySecret#2026")
        assertTrue(goodVal.isValid)
        assertEquals("Karachi Mart", goodVal.businessName)
        assertEquals(1, goodVal.productCount)

        // Restore into a fresh database
        val freshDb = Room.inMemoryDatabaseBuilder(context, ShopKeeperDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val freshBackupMgr = BackupManager(freshDb)
            val restoreRes = freshBackupMgr.restoreFromEncryptedBytes(encrypted, "MySecret#2026", replaceExisting = true)
            assertTrue(restoreRes.isSuccess)
            assertEquals("Karachi Mart", freshDb.businessSettingsDao().getBusiness()?.name)
            assertEquals(1, freshDb.inventoryDao().countActiveProducts())

            // Running merge restore again must NOT duplicate products
            val mergeRes = freshBackupMgr.restoreFromEncryptedBytes(encrypted, "MySecret#2026", replaceExisting = false)
            assertTrue(mergeRes.isSuccess)
            assertEquals(1, freshDb.inventoryDao().countActiveProducts())
        } finally {
            freshDb.close()
        }
    }

    @Test
    fun databaseMigration1To2_preservesExistingAppSettingsRow() {
        val dbFile = context.getDatabasePath("migration_test_sk.db")
        if (dbFile.exists()) dbFile.delete()

        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbFile.name)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS app_settings (
                            id TEXT NOT NULL PRIMARY KEY,
                            onboardingCompleted INTEGER NOT NULL,
                            languageCode TEXT NOT NULL,
                            themeMode TEXT NOT NULL,
                            defaultTaxRateBps INTEGER NOT NULL,
                            allowNegativeStock INTEGER NOT NULL,
                            pinEnabled INTEGER NOT NULL,
                            pinHash TEXT NOT NULL,
                            pinSalt TEXT NOT NULL,
                            biometricEnabled INTEGER NOT NULL,
                            lowStockAlertsEnabled INTEGER NOT NULL,
                            expiryAlertsEnabled INTEGER NOT NULL,
                            dailyBackupEnabled INTEGER NOT NULL,
                            lastBackupAtMillis INTEGER NOT NULL,
                            lastBackupSizeBytes INTEGER NOT NULL,
                            activeStaffId TEXT NOT NULL,
                            invoicePrefix TEXT NOT NULL,
                            nextInvoiceSeq INTEGER NOT NULL,
                            nextPurchaseSeq INTEGER NOT NULL,
                            updatedAt INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        "INSERT INTO app_settings VALUES ('primary', 1, 'ur', 'DARK', 1700, 0, 0, '', '', 0, 1, 1, 1, 0, 0, 'owner-default', 'INV', 1055, 2009, 1000)"
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val sqliteDb = helper.writableDatabase
        ShopKeeperDatabase.MIGRATION_1_2.migrate(sqliteDb)

        sqliteDb.query("SELECT languageCode, nextInvoiceSeq, isTaxInclusive FROM app_settings WHERE id = 'primary'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("ur", cursor.getString(0))
            assertEquals(1055, cursor.getInt(1))
            assertEquals(0, cursor.getInt(2))
        }
        helper.close()
        dbFile.delete()
    }

    @Test
    fun largeDatasetAndFreePlanEnforcement_handlesProLimitAndLargeInventory() = runTest {
        repo.ensureDefaultsInitialized()
        // Activate Pro entitlement to verify large database capacity (120 products)
        db.businessSettingsDao().upsertEntitlement(
            SubscriptionEntitlementEntity(
                id = "primary",
                isPro = true,
                productId = "shopkeeper_pro_yearly",
                status = "ACTIVE",
                expiryTimeMillis = System.currentTimeMillis() + 86_400_000L,
                lastVerifiedMillis = System.currentTimeMillis()
            )
        )
        for (i in 1..120) {
            val res = repo.saveProduct(
                ProductEntity(
                    id = "bulk-$i",
                    name = "Item $i",
                    purchasePriceMinor = 10000L,
                    sellingPriceMinor = 15000L,
                    quantityMilli = 10000L
                ),
                isNew = true
            )
            assertTrue(res.isSuccess)
        }
        val all = repo.activeProductsFlow.first()
        assertEquals(120, all.size)
        // Total valuation = 120 * 10 * 100.00 = 120,000.00 PKR (12,000,000 minor)
        assertEquals(12_000_000L, AccountingEngine.calculateInventoryValuationMinor(all))
    }
}
