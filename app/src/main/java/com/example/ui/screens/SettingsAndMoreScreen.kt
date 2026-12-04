package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.AppSettingsEntity
import com.example.data.local.entity.BusinessEntity
import com.example.domain.accounting.MoneyUtils
import com.example.domain.backup.BackupValidationResult
import com.example.ui.components.BusinessCard
import com.example.ui.components.LegalComplianceUrls
import com.example.ui.components.LegalDocumentDialog
import com.example.ui.components.LegalDocumentTab
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.localization.LocalAppStrings
import com.example.ui.viewmodel.ShopKeeperUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MoreHubScreen(
    state: ShopKeeperUiState,
    onNavigate: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val items = listOf(
        Triple("purchases", strings.purchases to "Supplier invoices, stock-in & returns", Icons.Default.LocalShipping),
        Triple("expenses", strings.expenses to "Daily & monthly operating expenses", Icons.Default.ReceiptLong),
        Triple("services", strings.services to "Services, appointments & staff commissions", Icons.Default.ContentCut),
        Triple("reports", strings.reports to "Gross/Net Profit, COGS, PDF & CSV exports", Icons.Default.Analytics),
        Triple("staff", strings.staffAndAudit to "Roles, local permissions & audit history", Icons.Default.Badge),
        Triple("subscription", strings.subscriptionPro to if (state.isProEffective) "Pro Active" else "Upgrade for unlimited records", Icons.Default.WorkspacePremium),
        Triple("settings", strings.settings to "Profile, Language (UR/EN), PIN, Encrypted Backup", Icons.Default.Settings)
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("more_hub_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("Business Modules", style = MaterialTheme.typography.headlineSmall)
        }
        items.forEach { (route, titles, icon) ->
            item(key = route) {
                BusinessCard(
                    modifier = Modifier.fillMaxWidth().testTag("more_item_$route"),
                    onClick = { onNavigate(route) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(icon, contentDescription = titles.first, tint = MaterialTheme.colorScheme.primary)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(titles.first, style = MaterialTheme.typography.titleMedium)
                            Text(titles.second, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (route == "subscription" && state.isProEffective) {
                            StatusBadge("PRO", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: ShopKeeperUiState,
    onUpdateBusiness: (BusinessEntity) -> Unit,
    onUpdateSettings: ((AppSettingsEntity) -> AppSettingsEntity) -> Unit,
    onUpdateDailyBackup: (Context, Boolean) -> Unit,
    onSetPin: (String?) -> Unit,
    onExportBackup: (Context, Uri, String?) -> Unit,
    onValidateBackup: (Context, Uri, String?, (BackupValidationResult, ByteArray?) -> Unit) -> Unit,
    onRestoreBackup: (ByteArray, String?, Boolean) -> Unit,
    onExportInventoryCsv: (Context, Uri) -> Unit,
    onOpenSubscription: () -> Unit,
    onDeleteAccountAndData: (() -> Unit)? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val fmt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US)

    var showProfileDialog by remember { mutableStateOf(false) }
    var showTaxDialog by remember { mutableStateOf(false) }
    var showPinDialog by remember { mutableStateOf(false) }
    var showBackupExportPassphrase by remember { mutableStateOf(false) }
    var exportPassphrase by remember { mutableStateOf("") }
    var pendingRestoreBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingRestoreValidation by remember { mutableStateOf<BackupValidationResult?>(null) }
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
    var restorePassphrase by remember { mutableStateOf("") }
    var legalDialogTitleAndBody by remember { mutableStateOf<Pair<String, String>?>(null) }
    var activeLegalTab by remember { mutableStateOf<LegalDocumentTab?>(null) }

    val backupExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            onExportBackup(context, uri, exportPassphrase.takeIf { it.isNotBlank() })
            exportPassphrase = ""
        }
    }

    val backupImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingRestoreUri = uri
            restorePassphrase = ""
            onValidateBackup(context, uri, null) { result, bytes ->
                pendingRestoreValidation = result
                pendingRestoreBytes = bytes
            }
        }
    }

    val csvExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri -> if (uri != null) onExportInventoryCsv(context, uri) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).testTag("settings_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Business & Invoice Profile
            item {
                SectionHeader("Business & Invoice")
                Spacer(Modifier.height(6.dp))
                BusinessCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SettingsActionRow(
                            icon = Icons.Default.Store,
                            title = "Business Profile & Invoice Footer",
                            subtitle = "${state.business?.name ?: "Set up business"} • ${state.business?.currencyCode ?: "PKR"}",
                            onClick = { showProfileDialog = true }
                        )
                        HorizontalDivider()
                        SettingsActionRow(
                            icon = Icons.Default.Percent,
                            title = "Tax & Inventory Rules",
                            subtitle = "Default Tax: ${MoneyUtils.formatBpsAsPercent(state.settings.defaultTaxRateBps)} • Negative stock: ${if (state.settings.allowNegativeStock) "Allowed" else "Blocked"}",
                            onClick = { showTaxDialog = true }
                        )
                    }
                }
            }

            // Language & Theme
            item {
                SectionHeader("Appearance & Language")
                Spacer(Modifier.height(6.dp))
                BusinessCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Language (Live RTL Switch)", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = state.settings.languageCode == "en",
                                onClick = { onUpdateSettings { it.copy(languageCode = "en") } },
                                label = { Text("English") }
                            )
                            FilterChip(
                                selected = state.settings.languageCode == "ur",
                                onClick = { onUpdateSettings { it.copy(languageCode = "ur") } },
                                label = { Text("اردو (Urdu RTL)") }
                            )
                        }
                        Text("Theme", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("LIGHT" to "Light", "DARK" to "Dark", "SYSTEM" to "System").forEach { (mode, label) ->
                                FilterChip(
                                    selected = state.settings.themeMode == mode,
                                    onClick = { onUpdateSettings { it.copy(themeMode = mode) } },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                }
            }

            // Security & Alerts
            item {
                SectionHeader("Security & Alerts")
                Spacer(Modifier.height(6.dp))
                BusinessCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SettingsActionRow(
                            icon = Icons.Default.Pin,
                            title = "Application PIN Lock",
                            subtitle = if (state.settings.pinEnabled) "PIN protection enabled" else "Disabled",
                            onClick = { showPinDialog = true }
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Biometric Unlock", style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = state.settings.biometricEnabled,
                                enabled = state.settings.pinEnabled,
                                onCheckedChange = { enabled -> onUpdateSettings { it.copy(biometricEnabled = enabled) } }
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Low-Stock Alerts", style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = state.settings.lowStockAlertsEnabled,
                                onCheckedChange = { enabled -> onUpdateSettings { it.copy(lowStockAlertsEnabled = enabled) } }
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Expiry Alerts", style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = state.settings.expiryAlertsEnabled,
                                onCheckedChange = { enabled -> onUpdateSettings { it.copy(expiryAlertsEnabled = enabled) } }
                            )
                        }
                    }
                }
            }

            // Encrypted Backup & Data Export
            item {
                SectionHeader("Encrypted Backup & Data Export")
                Spacer(Modifier.height(6.dp))
                BusinessCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Automated Daily Encrypted Backup", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    if (state.settings.lastBackupAtMillis > 0L)
                                        "Last backup: ${fmt.format(Date(state.settings.lastBackupAtMillis))} (${(state.settings.lastBackupSizeBytes / 1024).coerceAtLeast(1)} KB)"
                                    else "Uses Android Keystore AES-256-GCM encryption",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = state.settings.dailyBackupEnabled,
                                onCheckedChange = { onUpdateDailyBackup(context, it) }
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { showBackupExportPassphrase = true }, modifier = Modifier.weight(1f)) {
                                Text("Export Backup")
                            }
                            OutlinedButton(
                                onClick = { backupImportLauncher.launch(arrayOf("*/*")) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Restore Backup")
                            }
                        }
                        OutlinedButton(
                            onClick = { csvExportLauncher.launch("shopkeeper_inventory.csv") },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Export Inventory CSV")
                        }
                    }
                }
            }

            // Subscription & Legal
            item {
                SectionHeader("Subscription, Legal & Data Deletion URLs")
                Spacer(Modifier.height(6.dp))
                BusinessCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SettingsActionRow(
                            icon = Icons.Default.WorkspacePremium,
                            title = "Subscription Management",
                            subtitle = if (state.isProEffective) "ShopKeeper Pro Active" else "Free Plan",
                            onClick = onOpenSubscription
                        )
                        HorizontalDivider()
                        SettingsActionRow(
                            icon = Icons.Default.PrivacyTip,
                            title = "Privacy Policy (GitHub URL)",
                            subtitle = LegalComplianceUrls.PRIVACY_POLICY_URL,
                            onClick = { activeLegalTab = LegalDocumentTab.PRIVACY }
                        )
                        SettingsActionRow(
                            icon = Icons.Default.Description,
                            title = "Terms & Conditions (GitHub URL)",
                            subtitle = LegalComplianceUrls.TERMS_CONDITIONS_URL,
                            onClick = { activeLegalTab = LegalDocumentTab.TERMS }
                        )
                        SettingsActionRow(
                            icon = Icons.Default.PersonRemove,
                            title = "Delete Account URL (Play Console)",
                            subtitle = LegalComplianceUrls.DELETE_ACCOUNT_URL,
                            onClick = { activeLegalTab = LegalDocumentTab.DELETE_ACCOUNT_DATA }
                        )
                        SettingsActionRow(
                            icon = Icons.Default.DeleteForever,
                            title = "Delete Data URL & Instant Wipe",
                            subtitle = LegalComplianceUrls.DELETE_DATA_URL,
                            onClick = { activeLegalTab = LegalDocumentTab.DELETE_ACCOUNT_DATA }
                        )
                        HorizontalDivider()
                        SettingsActionRow(
                            icon = Icons.Default.Info,
                            title = "About ShopKeeper",
                            subtitle = "ShopKeeper v1.0",
                            onClick = {
                                legalDialogTitleAndBody = "About ShopKeeper" to
                                    "ShopKeeper\nVersion 1.0\n\nBuilt for Pakistani retailers, wholesalers, pharmacies, and service businesses with offline-first Room SQLite persistence, decimal-safe accounting, bilingual English/Urdu RTL interface, encrypted backups, and PDF invoicing."
                            }
                        )
                        SettingsActionRow(
                            icon = Icons.Default.SupportAgent,
                            title = "Contact Support",
                            subtitle = LegalComplianceUrls.SUPPORT_EMAIL,
                            onClick = {
                                val intent = Intent(Intent.ACTION_SENDTO).apply {
                                    data = Uri.parse("mailto:${LegalComplianceUrls.SUPPORT_EMAIL}")
                                    putExtra(Intent.EXTRA_SUBJECT, "ShopKeeper Support Request")
                                }
                                runCatching { context.startActivity(intent) }
                            }
                        )
                    }
                }
            }
        }
    }

    // Business Profile Editor Dialog
    if (showProfileDialog) {
        val current = state.business ?: BusinessEntity(
            name = "", ownerName = "", category = "", businessType = "General store", phone = "", address = ""
        )
        var name by remember { mutableStateOf(current.name) }
        var owner by remember { mutableStateOf(current.ownerName) }
        var phone by remember { mutableStateOf(current.phone) }
        var address by remember { mutableStateOf(current.address) }
        var currency by remember { mutableStateOf(current.currencyCode) }
        var footer by remember { mutableStateOf(current.invoiceFooter) }
        var logoUri by remember { mutableStateOf(current.logoUri) }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) logoUri = uri.toString()
        }

        AlertDialog(
            onDismissRequest = { showProfileDialog = false },
            title = { Text("Edit Business Profile") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Business Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = owner, onValueChange = { owner = it }, label = { Text("Owner Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Address") }, maxLines = 2, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = currency, onValueChange = { currency = it.uppercase().take(4) }, label = { Text("Currency Code (e.g. PKR)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = footer, onValueChange = { footer = it }, label = { Text("Custom Invoice Footer") }, maxLines = 2, modifier = Modifier.fillMaxWidth())
                    OutlinedButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                        Text(if (logoUri == null) "Select Business Logo" else "Change Business Logo")
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateBusiness(
                        current.copy(
                            name = name.trim(),
                            ownerName = owner.trim(),
                            phone = phone.trim(),
                            address = address.trim(),
                            currencyCode = currency.trim().ifBlank { "PKR" },
                            invoiceFooter = footer.trim(),
                            logoUri = logoUri
                        )
                    )
                    showProfileDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showProfileDialog = false }) { Text("Cancel") } }
        )
    }

    // Tax & Stock Rules Dialog
    if (showTaxDialog) {
        var taxPct by remember { mutableStateOf((state.settings.defaultTaxRateBps / 100.0).toString()) }
        var taxInclusive by remember { mutableStateOf(state.settings.isTaxInclusive) }
        var allowNegStock by remember { mutableStateOf(state.settings.allowNegativeStock) }
        var invoicePrefix by remember { mutableStateOf(state.settings.invoicePrefix) }

        AlertDialog(
            onDismissRequest = { showTaxDialog = false },
            title = { Text("Tax & Stock Settings") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = taxPct,
                        onValueChange = { taxPct = it },
                        label = { Text("Default Sales Tax %") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = invoicePrefix,
                        onValueChange = { invoicePrefix = it.uppercase().take(6) },
                        label = { Text("Invoice Number Prefix") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Tax-Inclusive Prices")
                        Switch(checked = taxInclusive, onCheckedChange = { taxInclusive = it })
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Allow Negative Inventory")
                        Switch(checked = allowNegStock, onCheckedChange = { allowNegStock = it })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateSettings {
                        it.copy(
                            defaultTaxRateBps = MoneyUtils.parsePercentToBps(taxPct) ?: 0,
                            isTaxInclusive = taxInclusive,
                            allowNegativeStock = allowNegStock,
                            invoicePrefix = invoicePrefix.ifBlank { "INV" }
                        )
                    }
                    showTaxDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showTaxDialog = false }) { Text("Cancel") } }
        )
    }

    // PIN Dialog
    if (showPinDialog) {
        var newPin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { Text("App Security PIN") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) newPin = it },
                        label = { Text("New 4-Digit PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (state.settings.pinEnabled) {
                        TextButton(onClick = { onSetPin(null); showPinDialog = false }) {
                            Text("Disable PIN Lock", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { onSetPin(newPin); showPinDialog = false },
                    enabled = newPin.length == 4
                ) { Text("Save PIN") }
            },
            dismissButton = { TextButton(onClick = { showPinDialog = false }) { Text("Cancel") } }
        )
    }

    // Backup Export Passphrase Dialog
    if (showBackupExportPassphrase) {
        AlertDialog(
            onDismissRequest = { showBackupExportPassphrase = false },
            title = { Text("Export Encrypted Backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Leave passphrase blank to encrypt with this device's Android Keystore, or enter a passphrase for a portable encrypted backup you can restore on another phone.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = exportPassphrase,
                        onValueChange = { exportPassphrase = it },
                        label = { Text("Optional Passphrase") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    showBackupExportPassphrase = false
                    backupExportLauncher.launch("shopkeeper_backup_${System.currentTimeMillis()}.skb")
                }) { Text("Choose Location") }
            },
            dismissButton = { TextButton(onClick = { showBackupExportPassphrase = false }) { Text("Cancel") } }
        )
    }

    // Restore Backup Validation & Explicit Confirmation Dialog
    pendingRestoreValidation?.let { validation ->
        AlertDialog(
            onDismissRequest = {
                pendingRestoreValidation = null
                pendingRestoreBytes = null
            },
            title = { Text(if (validation.isValid) "Confirm Backup Restore" else "Backup Validation") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (validation.requiresPassphrase) {
                        Text("Enter the passphrase used when exporting this backup:")
                        OutlinedTextField(
                            value = restorePassphrase,
                            onValueChange = { restorePassphrase = it },
                            label = { Text("Backup Passphrase") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(onClick = {
                            val uri = pendingRestoreUri ?: return@Button
                            onValidateBackup(context, uri, restorePassphrase) { res, bytes ->
                                pendingRestoreValidation = res
                                pendingRestoreBytes = bytes
                            }
                        }) { Text("Verify Backup") }
                    } else if (!validation.isValid) {
                        Text(validation.errorMessage ?: "Invalid backup file", color = MaterialTheme.colorScheme.error)
                    } else {
                        Text("Business: ${validation.businessName}", style = MaterialTheme.typography.titleSmall)
                        Text("Exported: ${fmt.format(Date(validation.exportedAtMillis))}", style = MaterialTheme.typography.bodySmall)
                        Text("File Size: ${(validation.fileSizeBytes / 1024).coerceAtLeast(1)} KB", style = MaterialTheme.typography.bodySmall)
                        Text(
                            "Contains: ${validation.productCount} products, ${validation.saleCount} sales, ${validation.customerCount} customers, ${validation.supplierCount} suppliers",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "Choose Merge to keep existing records without duplicates, or Replace to overwrite current data.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                if (validation.isValid && pendingRestoreBytes != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            onRestoreBackup(pendingRestoreBytes!!, restorePassphrase.ifBlank { null }, false)
                            pendingRestoreValidation = null
                            pendingRestoreBytes = null
                        }) { Text("Merge") }
                        Button(
                            onClick = {
                                onRestoreBackup(pendingRestoreBytes!!, restorePassphrase.ifBlank { null }, true)
                                pendingRestoreValidation = null
                                pendingRestoreBytes = null
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                        ) { Text("Replace All") }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingRestoreValidation = null
                    pendingRestoreBytes = null
                }) { Text("Cancel") }
            }
        )
    }

    legalDialogTitleAndBody?.let { (title, body) ->
        AlertDialog(
            onDismissRequest = { legalDialogTitleAndBody = null },
            title = { Text(title) },
            text = { Text(body, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = { TextButton(onClick = { legalDialogTitleAndBody = null }) { Text("Close") } }
        )
    }

    activeLegalTab?.let { tab ->
        LegalDocumentDialog(
            initialTab = tab,
            onDismiss = { activeLegalTab = null },
            onDeleteAccountAndData = onDeleteAccountAndData
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = title, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
}
