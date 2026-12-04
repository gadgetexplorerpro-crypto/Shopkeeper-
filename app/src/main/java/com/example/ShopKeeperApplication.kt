package com.example

import android.app.Application
import com.example.data.local.ShopKeeperDatabase
import com.example.data.repository.ShopKeeperRepository
import com.example.domain.backup.BackupManager
import com.example.domain.billing.PlayBillingManager
import com.example.domain.pdf.PdfDocumentManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ShopKeeperApplication : Application() {

    lateinit var database: ShopKeeperDatabase
        private set
    lateinit var repository: ShopKeeperRepository
        private set
    lateinit var backupManager: BackupManager
        private set
    lateinit var pdfManager: PdfDocumentManager
        private set
    lateinit var billingManager: PlayBillingManager
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        database = ShopKeeperDatabase.getInstance(this)
        repository = ShopKeeperRepository(database)
        backupManager = BackupManager(database)
        pdfManager = PdfDocumentManager(this)
        billingManager = PlayBillingManager(this, database.businessSettingsDao())

        appScope.launch {
            repository.ensureDefaultsInitialized()
            val settings = database.businessSettingsDao().getSettings()
            BackupManager.scheduleDailyBackup(this@ShopKeeperApplication, settings?.dailyBackupEnabled != false)
        }
    }
}
