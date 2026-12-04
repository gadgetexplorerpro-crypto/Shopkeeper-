package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.CustomerEntity
import com.example.data.local.entity.CustomerLedgerEntity
import com.example.data.local.entity.SupplierEntity
import com.example.data.local.entity.SupplierLedgerEntity
import com.example.domain.accounting.MoneyUtils
import com.example.domain.contact.ContactActions
import com.example.ui.components.*
import com.example.ui.localization.LocalAppStrings
import com.example.ui.theme.LocalFinancialColors
import com.example.ui.viewmodel.CustomerWithBalance
import com.example.ui.viewmodel.ShopKeeperUiState
import com.example.ui.viewmodel.SupplierWithBalance
import kotlinx.coroutines.flow.Flow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
fun KhataScreen(
    state: ShopKeeperUiState,
    observeCustomerLedger: (String) -> Flow<List<CustomerLedgerEntity>>,
    observeSupplierLedger: (String) -> Flow<List<SupplierLedgerEntity>>,
    onSaveCustomer: (CustomerEntity, Boolean, (Boolean) -> Unit) -> Unit,
    onDeleteCustomer: (String) -> Unit,
    onRecordCustomerPayment: (String, Long, String, String) -> Unit,
    onAdjustCustomerKhata: (String, Long, String, String) -> Unit,
    onSaveSupplier: (SupplierEntity, Boolean, (Boolean) -> Unit) -> Unit,
    onDeleteSupplier: (String) -> Unit,
    onRecordSupplierPayment: (String, Long, String, String) -> Unit,
    onAdjustSupplierKhata: (String, Long, String, String) -> Unit,
    onExportStatementPdf: (String, Boolean) -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val strings = LocalAppStrings.current
    val finColors = LocalFinancialColors.current
    val context = LocalContext.current
    val businessName = state.business?.name.orEmpty()
    val currency = state.business?.currencyCode ?: "PKR"

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Customers, 1 = Suppliers
    var searchQuery by remember { mutableStateOf("") }
    var onlyWithBalance by remember { mutableStateOf(false) }

    var editingCustomer by remember { mutableStateOf<Pair<CustomerEntity, Boolean>?>(null) }
    var editingSupplier by remember { mutableStateOf<Pair<SupplierEntity, Boolean>?>(null) }
    var inspectingCustomer by remember { mutableStateOf<CustomerWithBalance?>(null) }
    var inspectingSupplier by remember { mutableStateOf<SupplierWithBalance?>(null) }
    var deletingParty by remember { mutableStateOf<Triple<String, String, Boolean>?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    if (selectedTab == 0) {
                        editingCustomer = CustomerEntity(id = UUID.randomUUID().toString(), name = "") to true
                    } else {
                        editingSupplier = SupplierEntity(id = UUID.randomUUID().toString(), name = "") to true
                    }
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("khata_add_party_fab")
            ) {
                Icon(Icons.Default.PersonAdd, contentDescription = "Add Party")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .testTag("khata_screen")
        ) {
            // Summary Banner
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                KpiMetricCard(
                    title = "You Will Receive",
                    amountMinor = state.totalCustomerCreditMinor,
                    currencyCode = currency,
                    icon = Icons.Default.ArrowDownward,
                    accentColor = finColors.positive,
                    accentBg = finColors.positiveContainer,
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    title = "You Will Pay",
                    amountMinor = state.totalSupplierPayableMinor,
                    currencyCode = currency,
                    icon = Icons.Default.ArrowUpward,
                    accentColor = finColors.negative,
                    accentBg = finColors.negativeContainer,
                    modifier = Modifier.weight(1f)
                )
            }

            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("${strings.customers} (${state.customers.size})") }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("${strings.suppliers} (${state.suppliers.size})") }
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SearchInputBar(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    placeholder = if (selectedTab == 0) "Search customer name or phone" else "Search supplier name or phone"
                )
                FilterChip(
                    selected = onlyWithBalance,
                    onClick = { onlyWithBalance = !onlyWithBalance },
                    label = { Text("Outstanding Balance Only") }
                )

                if (selectedTab == 0) {
                    val filtered = state.customers.filter { c ->
                        val qMatch = searchQuery.isBlank() ||
                            c.customer.name.contains(searchQuery, ignoreCase = true) ||
                            c.customer.phone.contains(searchQuery, ignoreCase = true)
                        val bMatch = !onlyWithBalance || c.balanceMinor != 0L
                        qMatch && bMatch
                    }
                    if (filtered.isEmpty()) {
                        EmptyStateCard(
                            icon = Icons.Default.People,
                            title = "No Customers Yet",
                            description = "Add customers to track credit sales, partial payments, and Khata ledgers.",
                            ctaLabel = strings.addCustomer,
                            onCtaClick = {
                                editingCustomer = CustomerEntity(id = UUID.randomUUID().toString(), name = "") to true
                            }
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 76.dp)
                        ) {
                            items(filtered, key = { it.customer.id }) { item ->
                                BusinessCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { inspectingCustomer = item }
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.customer.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                item.customer.phone.ifBlank { "No phone" },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (item.customer.phone.isNotBlank()) {
                                            PartyQuickContactButtons(
                                                phone = item.customer.phone,
                                                tagPrefix = "customer_${item.customer.id}",
                                                onCall = {
                                                    if (!ContactActions.dialPhone(context, item.customer.phone)) {
                                                        onShowMessage("Unable to open phone dialer")
                                                    }
                                                },
                                                onWhatsApp = {
                                                    val msg = ContactActions.buildKhataMessage(
                                                        businessName = businessName,
                                                        partyName = item.customer.name,
                                                        balanceMinor = item.balanceMinor,
                                                        currencyCode = currency,
                                                        isCustomer = true
                                                    )
                                                    if (!ContactActions.openWhatsApp(context, item.customer.phone, msg)) {
                                                        onShowMessage("Unable to open WhatsApp for this number")
                                                    }
                                                }
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            MoneyText(
                                                amountMinor = item.balanceMinor,
                                                currencyCode = currency,
                                                color = if (item.balanceMinor > 0L) finColors.negative else finColors.positive,
                                                fontSizeSp = 15
                                            )
                                            Text(
                                                if (item.balanceMinor > 0L) "Owes You" else if (item.balanceMinor < 0L) "Advance" else "Settled",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val filtered = state.suppliers.filter { s ->
                        val qMatch = searchQuery.isBlank() ||
                            s.supplier.name.contains(searchQuery, ignoreCase = true) ||
                            s.supplier.phone.contains(searchQuery, ignoreCase = true)
                        val bMatch = !onlyWithBalance || s.balanceMinor != 0L
                        qMatch && bMatch
                    }
                    if (filtered.isEmpty()) {
                        EmptyStateCard(
                            icon = Icons.Default.LocalShipping,
                            title = "No Suppliers Yet",
                            description = "Add suppliers to record purchases, partial payments, and payable balances.",
                            ctaLabel = "Add Supplier",
                            onCtaClick = {
                                editingSupplier = SupplierEntity(id = UUID.randomUUID().toString(), name = "") to true
                            }
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 76.dp)
                        ) {
                            items(filtered, key = { it.supplier.id }) { item ->
                                BusinessCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { inspectingSupplier = item }
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.supplier.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                item.supplier.phone.ifBlank { "No phone" },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (item.supplier.phone.isNotBlank()) {
                                            PartyQuickContactButtons(
                                                phone = item.supplier.phone,
                                                tagPrefix = "supplier_${item.supplier.id}",
                                                onCall = {
                                                    if (!ContactActions.dialPhone(context, item.supplier.phone)) {
                                                        onShowMessage("Unable to open phone dialer")
                                                    }
                                                },
                                                onWhatsApp = {
                                                    val msg = ContactActions.buildKhataMessage(
                                                        businessName = businessName,
                                                        partyName = item.supplier.name,
                                                        balanceMinor = item.balanceMinor,
                                                        currencyCode = currency,
                                                        isCustomer = false
                                                    )
                                                    if (!ContactActions.openWhatsApp(context, item.supplier.phone, msg)) {
                                                        onShowMessage("Unable to open WhatsApp for this number")
                                                    }
                                                }
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            MoneyText(
                                                amountMinor = item.balanceMinor,
                                                currencyCode = currency,
                                                color = if (item.balanceMinor > 0L) finColors.negative else finColors.positive,
                                                fontSizeSp = 15
                                            )
                                            Text(
                                                if (item.balanceMinor > 0L) "You Owe" else "Settled",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Add / Edit Customer Dialog
    editingCustomer?.let { (draft, isNew) ->
        PartyEditorDialog(
            title = if (isNew) "Add Customer" else "Edit Customer",
            initialName = draft.name,
            initialPhone = draft.phone,
            initialAddress = draft.address,
            initialOpeningMinor = draft.openingBalanceMinor,
            currency = currency,
            onSave = { name, phone, address, opening ->
                onSaveCustomer(
                    draft.copy(name = name, phone = phone, address = address, openingBalanceMinor = opening),
                    isNew
                ) { ok -> if (ok) editingCustomer = null }
            },
            onDismiss = { editingCustomer = null }
        )
    }

    // Add / Edit Supplier Dialog
    editingSupplier?.let { (draft, isNew) ->
        PartyEditorDialog(
            title = if (isNew) "Add Supplier" else "Edit Supplier",
            initialName = draft.name,
            initialPhone = draft.phone,
            initialAddress = draft.address,
            initialOpeningMinor = draft.openingBalanceMinor,
            currency = currency,
            onSave = { name, phone, address, opening ->
                onSaveSupplier(
                    draft.copy(name = name, phone = phone, address = address, openingBalanceMinor = opening),
                    isNew
                ) { ok -> if (ok) editingSupplier = null }
            },
            onDismiss = { editingSupplier = null }
        )
    }

    // Customer Ledger Detail Dialog
    inspectingCustomer?.let { cwb ->
        val latest = state.customers.firstOrNull { it.customer.id == cwb.customer.id } ?: cwb
        val entries by observeCustomerLedger(latest.customer.id).collectAsState(initial = emptyList())
        PartyLedgerDialog(
            businessName = businessName,
            partyName = latest.customer.name,
            partyPhone = latest.customer.phone,
            openingBalanceMinor = latest.customer.openingBalanceMinor,
            closingBalanceMinor = latest.balanceMinor,
            currency = currency,
            isCustomer = true,
            entries = entries.map {
                LedgerRowUi(it.entryDate, it.description, it.amountMinor, it.entryType, it.referenceInvoice, it.paymentMethod)
            },
            onRecordPayment = { amount, method, note ->
                onRecordCustomerPayment(latest.customer.id, amount, method, note)
            },
            onManualAdjustment = { amount, type, reason ->
                onAdjustCustomerKhata(latest.customer.id, amount, type, reason)
            },
            onExportPdf = { onExportStatementPdf(latest.customer.id, true) },
            onShowMessage = onShowMessage,
            onEdit = {
                inspectingCustomer = null
                editingCustomer = latest.customer to false
            },
            onDelete = {
                inspectingCustomer = null
                deletingParty = Triple(latest.customer.id, latest.customer.name, true)
            },
            onDismiss = { inspectingCustomer = null }
        )
    }

    // Supplier Ledger Detail Dialog
    inspectingSupplier?.let { swb ->
        val latest = state.suppliers.firstOrNull { it.supplier.id == swb.supplier.id } ?: swb
        val entries by observeSupplierLedger(latest.supplier.id).collectAsState(initial = emptyList())
        PartyLedgerDialog(
            businessName = businessName,
            partyName = latest.supplier.name,
            partyPhone = latest.supplier.phone,
            openingBalanceMinor = latest.supplier.openingBalanceMinor,
            closingBalanceMinor = latest.balanceMinor,
            currency = currency,
            isCustomer = false,
            entries = entries.map {
                LedgerRowUi(it.entryDate, it.description, it.amountMinor, it.entryType, it.referenceInvoice, it.paymentMethod)
            },
            onRecordPayment = { amount, method, note ->
                onRecordSupplierPayment(latest.supplier.id, amount, method, note)
            },
            onManualAdjustment = { amount, type, reason ->
                onAdjustSupplierKhata(latest.supplier.id, amount, type, reason)
            },
            onExportPdf = { onExportStatementPdf(latest.supplier.id, false) },
            onShowMessage = onShowMessage,
            onEdit = {
                inspectingSupplier = null
                editingSupplier = latest.supplier to false
            },
            onDelete = {
                inspectingSupplier = null
                deletingParty = Triple(latest.supplier.id, latest.supplier.name, false)
            },
            onDismiss = { inspectingSupplier = null }
        )
    }

    deletingParty?.let { (id, name, isCustomer) ->
        ConfirmDialog(
            title = "Remove ${if (isCustomer) "Customer" else "Supplier"}?",
            message = "Archive '$name'? Past invoices and ledger entries remain preserved.",
            confirmLabel = strings.delete,
            isDestructive = true,
            onConfirm = {
                if (isCustomer) onDeleteCustomer(id) else onDeleteSupplier(id)
                deletingParty = null
            },
            onDismiss = { deletingParty = null }
        )
    }
}

private data class LedgerRowUi(
    val dateMillis: Long,
    val description: String,
    val amountMinor: Long,
    val type: String,
    val referenceInvoice: String,
    val paymentMethod: String
)

@Composable
private fun PartyEditorDialog(
    title: String,
    initialName: String,
    initialPhone: String,
    initialAddress: String,
    initialOpeningMinor: Long,
    currency: String,
    onSave: (String, String, String, Long) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var phone by remember { mutableStateOf(initialPhone) }
    var address by remember { mutableStateOf(initialAddress) }
    var openingText by remember {
        mutableStateOf(if (initialOpeningMinor == 0L) "0" else MoneyUtils.minorToMajorInput(initialOpeningMinor))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Address") }, maxLines = 2, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    value = openingText,
                    onValueChange = { openingText = it },
                    label = { Text("Opening Balance ($currency)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(name, phone, address, MoneyUtils.parseMajorToMinor(openingText) ?: 0L)
            }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun PartyQuickContactButtons(
    phone: String,
    tagPrefix: String,
    onCall: () -> Unit,
    onWhatsApp: () -> Unit
) {
    val finColors = LocalFinancialColors.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(horizontal = 4.dp)
    ) {
        IconButton(
            onClick = onCall,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("${tagPrefix}_call_btn")
        ) {
            Icon(
                imageVector = Icons.Default.Call,
                contentDescription = "Call $phone",
                tint = MaterialTheme.colorScheme.primary
            )
        }
        IconButton(
            onClick = onWhatsApp,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("${tagPrefix}_whatsapp_btn")
        ) {
            Icon(
                imageVector = Icons.Default.Chat,
                contentDescription = "WhatsApp $phone",
                tint = finColors.positive
            )
        }
    }
}

@Composable
private fun PartyLedgerDialog(
    businessName: String,
    partyName: String,
    partyPhone: String,
    openingBalanceMinor: Long,
    closingBalanceMinor: Long,
    currency: String,
    isCustomer: Boolean,
    entries: List<LedgerRowUi>,
    onRecordPayment: (Long, String, String) -> Unit,
    onManualAdjustment: (Long, String, String) -> Unit,
    onExportPdf: () -> Unit,
    onShowMessage: (String) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val finColors = LocalFinancialColors.current
    val fmt = SimpleDateFormat("dd MMM yyyy", Locale.US)
    var payAmountText by remember { mutableStateOf("") }
    var payMethod by remember { mutableStateOf("CASH") }
    var payNote by remember { mutableStateOf("") }
    var showAdjust by remember { mutableStateOf(false) }
    var adjustAmount by remember { mutableStateOf("") }
    var adjustType by remember { mutableStateOf("DEBIT") }
    var adjustReason by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(partyName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (partyPhone.isNotBlank()) Text(partyPhone, style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = onExportPdf) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = "Export Statement PDF")
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (partyPhone.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (!ContactActions.dialPhone(context, partyPhone)) {
                                    onShowMessage("Unable to open phone dialer")
                                }
                            },
                            modifier = Modifier.weight(1f).testTag("ledger_call_btn")
                        ) {
                            Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Call")
                        }
                        Button(
                            onClick = {
                                val msg = ContactActions.buildKhataMessage(
                                    businessName = businessName,
                                    partyName = partyName,
                                    balanceMinor = closingBalanceMinor,
                                    currencyCode = currency,
                                    isCustomer = isCustomer
                                )
                                if (!ContactActions.openWhatsApp(context, partyPhone, msg)) {
                                    onShowMessage("Unable to open WhatsApp for this number")
                                }
                            },
                            modifier = Modifier.weight(1f).testTag("ledger_whatsapp_btn")
                        ) {
                            Icon(Icons.Default.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("WhatsApp")
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Opening: ${MoneyUtils.formatMinor(openingBalanceMinor, currency)}", style = MaterialTheme.typography.bodySmall)
                    MoneyText(
                        amountMinor = closingBalanceMinor,
                        currencyCode = currency,
                        color = if (closingBalanceMinor > 0L) finColors.negative else finColors.positive,
                        fontSizeSp = 16
                    )
                }

                HorizontalDivider()
                Text(if (isCustomer) "Receive Payment / Settle" else "Pay Supplier / Settle", style = MaterialTheme.typography.titleSmall)
                PaymentMethodChips(selectedMethod = payMethod, onSelect = { payMethod = it }, includeCredit = false, includeSplit = false)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = payAmountText,
                        onValueChange = { payAmountText = it },
                        label = { Text("Amount ($currency)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    if (closingBalanceMinor > 0L) {
                        OutlinedButton(
                            onClick = { payAmountText = MoneyUtils.minorToMajorInput(closingBalanceMinor) },
                            modifier = Modifier.align(Alignment.CenterVertically)
                        ) { Text("Full") }
                    }
                }
                OutlinedTextField(
                    value = payNote,
                    onValueChange = { payNote = it },
                    label = { Text("Reference / Note") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        val amt = MoneyUtils.parseMajorToMinor(payAmountText) ?: 0L
                        if (amt > 0L) {
                            onRecordPayment(amt, payMethod, payNote.ifBlank { "Khata Payment" })
                            payAmountText = ""; payNote = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isCustomer) "Record Payment Received" else "Record Payment to Supplier")
                }

                TextButton(onClick = { showAdjust = !showAdjust }) {
                    Text(if (showAdjust) "Hide Manual Adjustment" else "+ Manual Adjustment (Audited)")
                }
                if (showAdjust) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = adjustType == "DEBIT", onClick = { adjustType = "DEBIT" }, label = { Text("Debit") })
                        FilterChip(selected = adjustType == "CREDIT", onClick = { adjustType = "CREDIT" }, label = { Text("Credit") })
                    }
                    OutlinedTextField(
                        value = adjustAmount,
                        onValueChange = { adjustAmount = it },
                        label = { Text("Adjustment Amount ($currency)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = adjustReason,
                        onValueChange = { adjustReason = it },
                        label = { Text("Audit Reason *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    FilledTonalButton(
                        onClick = {
                            val amt = MoneyUtils.parseMajorToMinor(adjustAmount) ?: 0L
                            if (amt > 0L && adjustReason.isNotBlank()) {
                                onManualAdjustment(amt, adjustType, adjustReason)
                                adjustAmount = ""; adjustReason = ""; showAdjust = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Post Adjustment") }
                }

                HorizontalDivider()
                Text("Ledger Entries (${entries.size})", style = MaterialTheme.typography.titleSmall)
                if (entries.isEmpty()) {
                    Text("No ledger entries yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    entries.take(25).forEach { e ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(e.description, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${fmt.format(Date(e.dateMillis))}" +
                                        if (e.referenceInvoice.isNotBlank()) " • ${e.referenceInvoice}" else "" +
                                        if (e.paymentMethod.isNotBlank()) " • ${paymentMethodLabel(e.paymentMethod)}" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                MoneyText(
                                    amountMinor = e.amountMinor,
                                    currencyCode = currency,
                                    color = if ((isCustomer && e.type == "DEBIT") || (!isCustomer && e.type == "CREDIT")) finColors.negative else finColors.positive,
                                    fontSizeSp = 12
                                )
                                Text(e.type, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onEdit) { Text("Edit") }
                TextButton(onClick = onDelete, colors = ButtonDefaults.textButtonColors(contentColor = finColors.negative)) {
                    Text("Delete")
                }
            }
        }
    )
}
