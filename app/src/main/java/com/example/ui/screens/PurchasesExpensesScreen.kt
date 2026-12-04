package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.PurchaseEntity
import com.example.data.local.entity.PurchaseItemEntity
import com.example.data.repository.PurchaseLineInput
import com.example.domain.accounting.MoneyUtils
import com.example.ui.components.*
import com.example.ui.theme.LocalFinancialColors
import com.example.ui.viewmodel.ShopKeeperUiState
import com.example.ui.viewmodel.ShopKeeperViewModel
import com.example.ui.viewmodel.TimeFilter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PurchasesScreen(
    state: ShopKeeperUiState,
    onCreatePurchase: (String?, List<PurchaseLineInput>, Long, Long, Long, String, String, () -> Unit) -> Unit,
    onReturnPurchase: (String, Map<String, Long>, String) -> Unit,
    onLoadPurchaseItems: (String, (List<PurchaseItemEntity>) -> Unit) -> Unit,
    onBack: () -> Unit
) {
    val finColors = LocalFinancialColors.current
    val currency = state.business?.currencyCode ?: "PKR"
    val fmt = SimpleDateFormat("dd MMM yyyy", Locale.US)

    var showNewPurchase by remember { mutableStateOf(false) }
    var inspectingPurchase by remember { mutableStateOf<PurchaseEntity?>(null) }
    var inspectingItems by remember { mutableStateOf<List<PurchaseItemEntity>>(emptyList()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Purchases (${state.purchases.size})") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showNewPurchase = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("add_purchase_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "New Purchase")
            }
        }
    ) { padding ->
        if (state.purchases.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
                EmptyStateCard(
                    icon = Icons.Default.LocalShipping,
                    title = "No Purchases Recorded",
                    description = "Create a supplier purchase invoice to increase product inventory and update supplier Khata balances.",
                    ctaLabel = "Create Purchase",
                    onCtaClick = { showNewPurchase = true }
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(state.purchases, key = { it.id }) { purchase ->
                    BusinessCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            inspectingPurchase = purchase
                            onLoadPurchaseItems(purchase.id) { inspectingItems = it }
                        }
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("${purchase.invoiceNumber} • ${purchase.supplierNameSnapshot}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                StatusBadge(
                                    label = purchase.status,
                                    textColor = if (purchase.status == "COMPLETED") finColors.positive else finColors.warning,
                                    bgColor = if (purchase.status == "COMPLETED") finColors.positiveContainer else finColors.warningContainer
                                )
                            }
                            Text(
                                "${fmt.format(Date(purchase.createdAt))} • ${paymentMethodLabel(purchase.paymentMethod)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                MoneyText(purchase.totalMinor, currency, fontSizeSp = 15)
                                if (purchase.dueMinor > 0L) {
                                    Text("Payable: ${MoneyUtils.formatMinor(purchase.dueMinor, currency)}", style = MaterialTheme.typography.labelMedium, color = finColors.negative)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewPurchase) {
        var selectedSupplierId by remember { mutableStateOf<String?>(null) }
        var supplierDropdown by remember { mutableStateOf(false) }
        var lines by remember { mutableStateOf<List<PurchaseLineInput>>(emptyList()) }
        var selectedProductId by remember { mutableStateOf(state.products.firstOrNull()?.id) }
        var productDropdown by remember { mutableStateOf(false) }
        var qtyText by remember { mutableStateOf("1") }
        var costText by remember {
            mutableStateOf(
                state.products.firstOrNull()?.let { MoneyUtils.minorToMajorInput(it.purchasePriceMinor) }.orEmpty()
            )
        }
        var discountText by remember { mutableStateOf("0") }
        var taxText by remember { mutableStateOf("0") }
        var paymentMethod by remember { mutableStateOf("CASH") }
        var notes by remember { mutableStateOf("") }

        val subtotal = lines.sumOf { MoneyUtils.calculateLineGrossMinor(it.quantityMilli, it.unitCostMinor) }
        val discount = MoneyUtils.parseMajorToMinor(discountText) ?: 0L
        val tax = MoneyUtils.parseMajorToMinor(taxText) ?: 0L
        val grandTotal = (subtotal - discount.coerceAtMost(subtotal) + tax).coerceAtLeast(0L)
        var paidText by remember(grandTotal, paymentMethod) {
            mutableStateOf(if (paymentMethod == "CREDIT") "0" else MoneyUtils.minorToMajorInput(grandTotal))
        }

        AlertDialog(
            onDismissRequest = { showNewPurchase = false },
            title = { Text("New Purchase Invoice") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box {
                        val sName = state.suppliers.firstOrNull { it.supplier.id == selectedSupplierId }?.supplier?.name ?: "Cash Supplier"
                        OutlinedButton(onClick = { supplierDropdown = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("Supplier: $sName", modifier = Modifier.weight(1f))
                            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                        }
                        DropdownMenu(expanded = supplierDropdown, onDismissRequest = { supplierDropdown = false }) {
                            DropdownMenuItem(text = { Text("Cash Supplier") }, onClick = { selectedSupplierId = null; supplierDropdown = false })
                            state.suppliers.forEach { s ->
                                DropdownMenuItem(text = { Text(s.supplier.name) }, onClick = { selectedSupplierId = s.supplier.id; supplierDropdown = false })
                            }
                        }
                    }

                    if (state.products.isEmpty()) {
                        Text("Add products in Inventory first before recording a purchase.", color = finColors.negative)
                    } else {
                        Box {
                            val prod = state.products.firstOrNull { it.id == selectedProductId } ?: state.products.first()
                            OutlinedButton(onClick = { productDropdown = true }, modifier = Modifier.fillMaxWidth()) {
                                Text("Product: ${prod.name}", modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                            }
                            DropdownMenu(expanded = productDropdown, onDismissRequest = { productDropdown = false }) {
                                state.products.forEach { p ->
                                    DropdownMenuItem(text = { Text(p.name) }, onClick = {
                                        selectedProductId = p.id
                                        costText = MoneyUtils.minorToMajorInput(p.purchasePriceMinor)
                                        productDropdown = false
                                    })
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = qtyText,
                                onValueChange = { qtyText = it },
                                label = { Text("Qty") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = costText,
                                onValueChange = { costText = it },
                                label = { Text("Unit Cost") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1.2f)
                            )
                        }
                        FilledTonalButton(
                            onClick = {
                                val prod = state.products.firstOrNull { it.id == selectedProductId } ?: return@FilledTonalButton
                                val q = MoneyUtils.parseQtyToMilli(qtyText) ?: 0L
                                val c = MoneyUtils.parseMajorToMinor(costText) ?: 0L
                                if (q > 0L) {
                                    lines = lines + PurchaseLineInput(prod.id, prod.name, prod.unit, q, c)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("+ Add Product to Invoice") }
                    }

                    lines.forEachIndexed { idx, line ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${line.productName} (${MoneyUtils.formatQtyMilli(line.quantityMilli)} × ${MoneyUtils.formatMinor(line.unitCostMinor, currency)})",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { lines = lines.filterIndexed { i, _ -> i != idx } }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Remove line", modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = discountText, onValueChange = { discountText = it }, label = { Text("Discount") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = taxText, onValueChange = { taxText = it }, label = { Text("Tax") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                    }
                    PaymentMethodChips(selectedMethod = paymentMethod, onSelect = { paymentMethod = it }, includeSplit = false)
                    if (paymentMethod != "CREDIT") {
                        OutlinedTextField(value = paidText, onValueChange = { paidText = it }, label = { Text("Paid Amount ($currency)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Total", style = MaterialTheme.typography.titleSmall)
                        MoneyText(grandTotal, currency, fontSizeSp = 16)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreatePurchase(
                            selectedSupplierId,
                            lines,
                            discount,
                            tax,
                            if (paymentMethod == "CREDIT") 0L else (MoneyUtils.parseMajorToMinor(paidText) ?: 0L),
                            paymentMethod,
                            notes
                        ) { showNewPurchase = false }
                    },
                    enabled = lines.isNotEmpty()
                ) { Text("Save Purchase") }
            },
            dismissButton = {
                TextButton(onClick = { showNewPurchase = false }) { Text("Cancel") }
            }
        )
    }

    inspectingPurchase?.let { pur ->
        var returnReason by remember(pur.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { inspectingPurchase = null },
            title = { Text("Purchase ${pur.invoiceNumber}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Supplier: ${pur.supplierNameSnapshot} • Status: ${pur.status}")
                    inspectingItems.forEach { item ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${item.productNameSnapshot} (${MoneyUtils.formatQtyMilli(item.quantityMilli)} ${item.unitSnapshot})", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            MoneyText(item.lineTotalMinor, currency, fontSizeSp = 13)
                        }
                    }
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Total")
                        MoneyText(pur.totalMinor, currency, fontSizeSp = 14)
                    }
                    if (pur.status == "COMPLETED") {
                        OutlinedTextField(value = returnReason, onValueChange = { returnReason = it }, label = { Text("Return Reason") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedButton(
                            onClick = {
                                val fullMap = inspectingItems.associate { it.id to (it.quantityMilli - it.returnedQuantityMilli).coerceAtLeast(0L) }
                                onReturnPurchase(pur.id, fullMap, returnReason.ifBlank { "Returned to supplier" })
                                inspectingPurchase = null
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = finColors.negative),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Return Full Purchase & Adjust Stock") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { inspectingPurchase = null }) { Text("Close") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpensesScreen(
    state: ShopKeeperUiState,
    onSaveExpense: (ExpenseEntity, () -> Unit) -> Unit,
    onDeleteExpense: (String) -> Unit,
    onAddCustomCategory: (String) -> Unit,
    onBack: () -> Unit
) {
    val finColors = LocalFinancialColors.current
    val currency = state.business?.currencyCode ?: "PKR"
    val fmt = SimpleDateFormat("dd MMM yyyy", Locale.US)

    var selectedCategory by remember { mutableStateOf("All") }
    var editingExpense by remember { mutableStateOf<ExpenseEntity?>(null) }
    var deletingExpense by remember { mutableStateOf<ExpenseEntity?>(null) }
    var showAddCatDialog by remember { mutableStateOf(false) }

    val dailyStart = ShopKeeperViewModel.periodStartMillis(TimeFilter.DAILY)
    val monthlyStart = ShopKeeperViewModel.periodStartMillis(TimeFilter.MONTHLY)
    val dailyTotal = state.expenses.filter { it.expenseDate >= dailyStart }.sumOf { it.amountMinor }
    val monthlyTotal = state.expenses.filter { it.expenseDate >= monthlyStart }.sumOf { it.amountMinor }

    val categories = remember(state.expenseCategories) {
        listOf("All") + state.expenseCategories.map { it.name }.ifEmpty {
            listOf("Rent", "Electricity", "Water", "Internet", "Salaries", "Transport", "Maintenance", "Marketing", "Other")
        }
    }

    val filtered = state.expenses.filter { selectedCategory == "All" || it.categoryName == selectedCategory }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Expenses") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(onClick = { showAddCatDialog = true }) { Text("+ Category") }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingExpense = ExpenseEntity(
                        id = UUID.randomUUID().toString(),
                        categoryName = "Other",
                        title = "",
                        amountMinor = 0L,
                        paymentMethod = "CASH"
                    )
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("add_expense_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add Expense")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiMetricCard(
                    title = "Today's Expenses",
                    amountMinor = dailyTotal,
                    currencyCode = currency,
                    icon = Icons.Default.Today,
                    accentColor = finColors.negative,
                    accentBg = finColors.negativeContainer,
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    title = "This Month",
                    amountMinor = monthlyTotal,
                    currencyCode = currency,
                    icon = Icons.Default.CalendarMonth,
                    accentColor = finColors.negative,
                    accentBg = finColors.negativeContainer,
                    modifier = Modifier.weight(1f)
                )
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(categories) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat) }
                    )
                }
            }

            if (filtered.isEmpty()) {
                EmptyStateCard(
                    icon = Icons.Default.ReceiptLong,
                    title = "No Expenses Logged",
                    description = "Track rent, electricity, salaries, transport, and attach receipt photos.",
                    ctaLabel = "Add Expense",
                    onCtaClick = {
                        editingExpense = ExpenseEntity(
                            id = UUID.randomUUID().toString(),
                            categoryName = "Other",
                            title = "",
                            amountMinor = 0L,
                            paymentMethod = "CASH"
                        )
                    }
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 76.dp)
                ) {
                    items(filtered, key = { it.id }) { exp ->
                        BusinessCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { editingExpense = exp }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(exp.title, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${exp.categoryName} • ${fmt.format(Date(exp.expenseDate))} • ${paymentMethodLabel(exp.paymentMethod)}" +
                                            if (!exp.receiptUri.isNullOrBlank()) " • Receipt" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    MoneyText(exp.amountMinor, currency, color = finColors.negative, fontSizeSp = 15)
                                    IconButton(onClick = { deletingExpense = exp }) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete expense", tint = finColors.negative)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingExpense?.let { draft ->
        var title by remember(draft) { mutableStateOf(draft.title) }
        var category by remember(draft) { mutableStateOf(draft.categoryName) }
        var amountText by remember(draft) {
            mutableStateOf(if (draft.amountMinor == 0L) "" else MoneyUtils.minorToMajorInput(draft.amountMinor))
        }
        var method by remember(draft) { mutableStateOf(draft.paymentMethod) }
        var notes by remember(draft) { mutableStateOf(draft.notes) }
        var receiptUri by remember(draft) { mutableStateOf(draft.receiptUri) }

        val receiptPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
            if (uri != null) receiptUri = uri.toString()
        }

        AlertDialog(
            onDismissRequest = { editingExpense = null },
            title = { Text(if (draft.title.isBlank()) "Add Expense" else "Edit Expense") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Expense Title *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = amountText, onValueChange = { amountText = it }, label = { Text("Amount ($currency) *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("Category", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(categories.drop(1)) { cat ->
                            FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(cat) })
                        }
                    }
                    Text("Payment Method", style = MaterialTheme.typography.labelLarge)
                    PaymentMethodChips(selectedMethod = method, onSelect = { method = it }, includeCredit = false, includeSplit = false)
                    OutlinedButton(onClick = {
                        receiptPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) {
                        Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (receiptUri == null) "Attach Receipt Photo" else "Receipt Attached (Change)")
                    }
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, maxLines = 2, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSaveExpense(
                        draft.copy(
                            title = title.trim(),
                            categoryName = category,
                            amountMinor = MoneyUtils.parseMajorToMinor(amountText) ?: 0L,
                            paymentMethod = method,
                            notes = notes.trim(),
                            receiptUri = receiptUri
                        )
                    ) { editingExpense = null }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editingExpense = null }) { Text("Cancel") } }
        )
    }

    deletingExpense?.let { exp ->
        ConfirmDialog(
            title = "Delete Expense?",
            message = "Permanently delete '${exp.title}'?",
            confirmLabel = "Delete",
            isDestructive = true,
            onConfirm = {
                onDeleteExpense(exp.id)
                deletingExpense = null
            },
            onDismiss = { deletingExpense = null }
        )
    }

    if (showAddCatDialog) {
        var newCat by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddCatDialog = false },
            title = { Text("New Expense Category") },
            text = {
                OutlinedTextField(value = newCat, onValueChange = { newCat = it }, label = { Text("Category Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                Button(onClick = {
                    if (newCat.isNotBlank()) {
                        onAddCustomCategory(newCat)
                        showAddCatDialog = false
                    }
                }) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showAddCatDialog = false }) { Text("Cancel") } }
        )
    }
}
