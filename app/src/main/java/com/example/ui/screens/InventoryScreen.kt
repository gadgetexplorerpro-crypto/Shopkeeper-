package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.entity.ProductEntity
import com.example.data.local.entity.ProductVariantEntity
import com.example.data.local.entity.StockMovementEntity
import com.example.domain.accounting.MoneyUtils
import com.example.ui.components.*
import com.example.ui.localization.LocalAppStrings
import com.example.ui.theme.LocalFinancialColors
import com.example.ui.viewmodel.ShopKeeperUiState
import kotlinx.coroutines.flow.Flow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private val SUPPORTED_UNITS = listOf(
    "Piece", "Box", "Packet", "Kilogram", "Gram",
    "Liter", "Milliliter", "Meter", "Dozen", "Custom"
)

@Composable
fun InventoryScreen(
    state: ShopKeeperUiState,
    observeVariants: (String) -> Flow<List<ProductVariantEntity>>,
    observeMovements: (String) -> Flow<List<StockMovementEntity>>,
    onSaveProduct: (ProductEntity, Boolean, (Boolean) -> Unit) -> Unit,
    onDeleteProduct: (String) -> Unit,
    onAdjustStock: (String, Long, String) -> Unit,
    onSaveVariant: (ProductVariantEntity) -> Unit,
    onDeleteVariant: (String) -> Unit,
    onExportCsv: (android.content.Context, Uri) -> Unit,
    onImportCsv: (android.content.Context, Uri) -> Unit
) {
    val strings = LocalAppStrings.current
    val finColors = LocalFinancialColors.current
    val context = LocalContext.current
    val currency = state.business?.currencyCode ?: "PKR"
    val canEdit = state.activeStaff?.canEditProducts != false

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var filterMode by remember { mutableStateOf("ALL") } // ALL, LOW, EXPIRY
    var showSearchScanner by remember { mutableStateOf(false) }

    var editingProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var isCreatingNew by remember { mutableStateOf(false) }
    var detailProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var deletingProduct by remember { mutableStateOf<ProductEntity?>(null) }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri -> if (uri != null) onExportCsv(context, uri) }

    val importCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onImportCsv(context, uri) }

    val categories = remember(state.products, state.productCategories) {
        listOf("All") + (state.productCategories.map { it.name } + state.products.map { it.categoryName }).distinct().sorted()
    }

    val now = System.currentTimeMillis()
    val expiryThreshold = now + 30L * 24 * 60 * 60 * 1000

    val filteredProducts = remember(state.products, searchQuery, selectedCategory, filterMode) {
        state.products.filter { p ->
            val matchesQuery = searchQuery.isBlank() ||
                p.name.contains(searchQuery, ignoreCase = true) ||
                p.sku.contains(searchQuery, ignoreCase = true) ||
                (p.barcode?.contains(searchQuery, ignoreCase = true) == true)
            val matchesCat = selectedCategory == "All" || p.categoryName == selectedCategory
            val matchesMode = when (filterMode) {
                "LOW" -> p.quantityMilli <= p.minStockMilli
                "EXPIRY" -> p.expiryDateMillis != null && p.expiryDateMillis <= expiryThreshold
                else -> true
            }
            matchesQuery && matchesCat && matchesMode
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            if (canEdit) {
                FloatingActionButton(
                    onClick = {
                        isCreatingNew = true
                        editingProduct = ProductEntity(id = UUID.randomUUID().toString(), name = "")
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("add_product_fab")
                ) {
                    Icon(Icons.Default.Add, contentDescription = strings.addProduct)
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag("inventory_screen"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Inventory (${state.products.size})", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Valuation: ${MoneyUtils.formatMinor(state.totalInventoryValueMinor, currency)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = { importCsvLauncher.launch(arrayOf("text/*", "application/csv")) }) {
                        Icon(Icons.Default.UploadFile, contentDescription = strings.importCsv)
                    }
                    IconButton(onClick = { exportCsvLauncher.launch("shopkeeper_inventory.csv") }) {
                        Icon(Icons.Default.Download, contentDescription = strings.exportCsv)
                    }
                }
            }

            SearchInputBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = strings.searchProducts
            ) {
                IconButton(onClick = { showSearchScanner = true }) {
                    Icon(Icons.Default.QrCodeScanner, contentDescription = strings.scanBarcode)
                }
            }

            // Status & Category Filters
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = filterMode == "ALL",
                        onClick = { filterMode = "ALL" },
                        label = { Text("All") }
                    )
                }
                item {
                    FilterChip(
                        selected = filterMode == "LOW",
                        onClick = { filterMode = "LOW" },
                        label = { Text("Low Stock (${state.lowStockProducts.size})") }
                    )
                }
                item {
                    FilterChip(
                        selected = filterMode == "EXPIRY",
                        onClick = { filterMode = "EXPIRY" },
                        label = { Text("Expiring (${state.expiringProducts.size})") }
                    )
                }
                items(categories.drop(1)) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = if (selectedCategory == cat) "All" else cat },
                        label = { Text(cat) }
                    )
                }
            }

            if (filteredProducts.isEmpty()) {
                EmptyStateCard(
                    icon = Icons.Default.Inventory2,
                    title = "No Products Found",
                    description = "Add your shop items manually, scan barcodes, or bulk import via CSV.",
                    ctaLabel = if (canEdit) strings.addProduct else null,
                    onCtaClick = if (canEdit) {
                        {
                            isCreatingNew = true
                            editingProduct = ProductEntity(id = UUID.randomUUID().toString(), name = "")
                        }
                    } else null
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 76.dp)
                ) {
                    items(filteredProducts, key = { it.id }) { prod ->
                        val isLow = prod.quantityMilli <= prod.minStockMilli
                        BusinessCard(
                            modifier = Modifier.fillMaxWidth().testTag("product_card_${prod.id}"),
                            onClick = { detailProduct = prod }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (!prod.imageUri.isNullOrBlank()) {
                                        AsyncImage(
                                            model = prod.imageUri,
                                            contentDescription = prod.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(Icons.Default.Inventory2, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(prod.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${prod.categoryName}" +
                                            if (prod.sku.isNotBlank()) " • ${prod.sku}" else "" +
                                            if (!prod.barcode.isNullOrBlank()) " • ${prod.barcode}" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            "Cost: ${MoneyUtils.formatMinor(prod.purchasePriceMinor, currency)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            "Sell: ${MoneyUtils.formatMinor(prod.sellingPriceMinor, currency)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                StatusBadge(
                                    label = "${MoneyUtils.formatQtyMilli(prod.quantityMilli)} ${prod.unit}",
                                    textColor = if (isLow) finColors.negative else finColors.positive,
                                    bgColor = if (isLow) finColors.negativeContainer else finColors.positiveContainer
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSearchScanner) {
        BarcodeScannerDialog(
            onBarcodeDetected = { code ->
                showSearchScanner = false
                val existing = state.products.firstOrNull { it.barcode.equals(code, ignoreCase = true) }
                if (existing != null) {
                    detailProduct = existing
                } else if (canEdit) {
                    isCreatingNew = true
                    editingProduct = ProductEntity(id = UUID.randomUUID().toString(), name = "", barcode = code)
                } else {
                    searchQuery = code
                }
            },
            onDismiss = { showSearchScanner = false }
        )
    }

    // Add / Edit Product Dialog
    editingProduct?.let { draft ->
        ProductEditorDialog(
            initial = draft,
            isNew = isCreatingNew,
            currency = currency,
            categories = categories.drop(1),
            suppliers = state.suppliers.map { it.supplier.id to it.supplier.name },
            onSave = { updated ->
                onSaveProduct(updated, isCreatingNew) { ok ->
                    if (ok) editingProduct = null
                }
            },
            onDismiss = { editingProduct = null }
        )
    }

    // Product Detail, Stock Adjustment, Variants & History Dialog
    detailProduct?.let { prod ->
        val latestProd = state.products.firstOrNull { it.id == prod.id } ?: prod
        val variants by observeVariants(latestProd.id).collectAsState(initial = emptyList())
        val movements by observeMovements(latestProd.id).collectAsState(initial = emptyList())
        var adjustQtyText by remember { mutableStateOf("") }
        var adjustReason by remember { mutableStateOf("") }
        var variantName by remember { mutableStateOf("") }
        var variantSize by remember { mutableStateOf("") }
        var variantColor by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { detailProduct = null },
            title = { Text(latestProd.name) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Stock: ${MoneyUtils.formatQtyMilli(latestProd.quantityMilli)} ${latestProd.unit} • Min: ${MoneyUtils.formatQtyMilli(latestProd.minStockMilli)}",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        "Purchase: ${MoneyUtils.formatMinor(latestProd.purchasePriceMinor, currency)} | Selling: ${MoneyUtils.formatMinor(latestProd.sellingPriceMinor, currency)}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (!latestProd.barcode.isNullOrBlank()) {
                        Text("Barcode: ${latestProd.barcode}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (latestProd.warrantyInfo.isNotBlank()) {
                        Text("Warranty: ${latestProd.warrantyInfo}", style = MaterialTheme.typography.bodySmall)
                    }

                    if (canEdit) {
                        HorizontalDivider()
                        Text("Quick Stock Adjustment", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = adjustQtyText,
                                onValueChange = { adjustQtyText = it },
                                label = { Text("Qty") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = adjustReason,
                                onValueChange = { adjustReason = it },
                                label = { Text("Reason") },
                                singleLine = true,
                                modifier = Modifier.weight(1.4f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = {
                                    val qty = MoneyUtils.parseQtyToMilli(adjustQtyText) ?: 0L
                                    if (qty > 0L) {
                                        onAdjustStock(latestProd.id, qty, adjustReason.ifBlank { "Stock In" })
                                        adjustQtyText = ""
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("+ Add Stock") }
                            OutlinedButton(
                                onClick = {
                                    val qty = MoneyUtils.parseQtyToMilli(adjustQtyText) ?: 0L
                                    if (qty > 0L) {
                                        onAdjustStock(latestProd.id, -qty, adjustReason.ifBlank { "Damage / Loss" })
                                        adjustQtyText = ""
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("- Deduct") }
                        }

                        HorizontalDivider()
                        Text("Variants (Size / Color)", style = MaterialTheme.typography.titleSmall)
                        variants.forEach { v ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${v.variantName} (${listOf(v.size, v.color).filter { it.isNotBlank() }.joinToString("/")})",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                IconButton(onClick = { onDeleteVariant(v.id) }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove variant", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = variantName,
                                onValueChange = { variantName = it },
                                label = { Text("Variant") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = variantSize,
                                onValueChange = { variantSize = it },
                                label = { Text("Size") },
                                singleLine = true,
                                modifier = Modifier.weight(0.7f)
                            )
                            OutlinedTextField(
                                value = variantColor,
                                onValueChange = { variantColor = it },
                                label = { Text("Color") },
                                singleLine = true,
                                modifier = Modifier.weight(0.8f)
                            )
                        }
                        TextButton(
                            onClick = {
                                if (variantName.isNotBlank()) {
                                    onSaveVariant(
                                        ProductVariantEntity(
                                            id = UUID.randomUUID().toString(),
                                            productId = latestProd.id,
                                            variantName = variantName.trim(),
                                            size = variantSize.trim(),
                                            color = variantColor.trim()
                                        )
                                    )
                                    variantName = ""; variantSize = ""; variantColor = ""
                                }
                            }
                        ) { Text("+ Add Variant") }
                    }

                    HorizontalDivider()
                    Text("Stock History (${movements.size})", style = MaterialTheme.typography.titleSmall)
                    val fmt = SimpleDateFormat("dd MMM, HH:mm", Locale.US)
                    movements.take(8).forEach { m ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${m.movementType} • ${m.reason}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                            Text(
                                "${if (m.quantityDeltaMilli >= 0) "+" else ""}${MoneyUtils.formatQtyMilli(m.quantityDeltaMilli)} (${fmt.format(Date(m.createdAt))})",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (m.quantityDeltaMilli >= 0) finColors.positive else finColors.negative
                            )
                        }
                    }
                }
            },
            confirmButton = {
                if (canEdit) {
                    Button(onClick = {
                        detailProduct = null
                        isCreatingNew = false
                        editingProduct = latestProd
                    }) { Text(strings.edit) }
                }
            },
            dismissButton = {
                Row {
                    if (canEdit) {
                        TextButton(
                            onClick = {
                                detailProduct = null
                                deletingProduct = latestProd
                            },
                            colors = ButtonDefaults.textButtonColors(contentColor = finColors.negative)
                        ) { Text(strings.delete) }
                    }
                    TextButton(onClick = { detailProduct = null }) { Text("Close") }
                }
            }
        )
    }

    deletingProduct?.let { prod ->
        ConfirmDialog(
            title = "Remove Product?",
            message = "Remove '${prod.name}' from active inventory? Past sales and invoices will remain preserved.",
            confirmLabel = strings.delete,
            isDestructive = true,
            onConfirm = {
                onDeleteProduct(prod.id)
                deletingProduct = null
            },
            onDismiss = { deletingProduct = null }
        )
    }
}

@Composable
private fun ProductEditorDialog(
    initial: ProductEntity,
    isNew: Boolean,
    currency: String,
    categories: List<String>,
    suppliers: List<Pair<String, String>>,
    onSave: (ProductEntity) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial.name) }
    var sku by remember { mutableStateOf(initial.sku) }
    var barcode by remember { mutableStateOf(initial.barcode.orEmpty()) }
    var categoryName by remember { mutableStateOf(initial.categoryName) }
    var supplierId by remember { mutableStateOf(initial.supplierId) }
    var purchasePrice by remember { mutableStateOf(if (isNew && initial.purchasePriceMinor == 0L) "" else MoneyUtils.minorToMajorInput(initial.purchasePriceMinor)) }
    var sellingPrice by remember { mutableStateOf(if (isNew && initial.sellingPriceMinor == 0L) "" else MoneyUtils.minorToMajorInput(initial.sellingPriceMinor)) }
    var quantity by remember { mutableStateOf(if (isNew && initial.quantityMilli == 0L) "0" else MoneyUtils.formatQtyMilli(initial.quantityMilli)) }
    var unit by remember { mutableStateOf(initial.unit) }
    var customUnit by remember { mutableStateOf(if (initial.unit !in SUPPORTED_UNITS) initial.unit else "") }
    var minStock by remember { mutableStateOf(MoneyUtils.formatQtyMilli(initial.minStockMilli)) }
    var description by remember { mutableStateOf(initial.description) }
    var warranty by remember { mutableStateOf(initial.warrantyInfo) }
    var expiryText by remember {
        mutableStateOf(
            initial.expiryDateMillis?.let { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(it)) }.orEmpty()
        )
    }
    var imageUri by remember { mutableStateOf(initial.imageUri) }
    var showBarcodeScanner by remember { mutableStateOf(false) }
    var supplierDropdown by remember { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) imageUri = uri.toString()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Add Product" else "Edit Product") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = {
                        imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (imageUri == null) "Product Image" else "Change Image")
                    }
                    if (imageUri != null) {
                        TextButton(onClick = { imageUri = null }) { Text("Clear") }
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Product Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("product_name_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = sku,
                        onValueChange = { sku = it },
                        label = { Text("SKU") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = barcode,
                        onValueChange = { barcode = it },
                        label = { Text("Barcode") },
                        trailingIcon = {
                            IconButton(onClick = { showBarcodeScanner = true }) {
                                Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan")
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.weight(1.3f)
                    )
                }
                OutlinedTextField(
                    value = categoryName,
                    onValueChange = { categoryName = it },
                    label = { Text("Category") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(categories) { c ->
                        FilterChip(selected = categoryName == c, onClick = { categoryName = c }, label = { Text(c) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = purchasePrice,
                        onValueChange = { purchasePrice = it },
                        label = { Text("Purchase ($currency)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("product_purchase_price_input")
                    )
                    OutlinedTextField(
                        value = sellingPrice,
                        onValueChange = { sellingPrice = it },
                        label = { Text("Selling ($currency)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("product_selling_price_input")
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = quantity,
                        onValueChange = { quantity = it },
                        label = { Text("Quantity") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("product_quantity_input")
                    )
                    OutlinedTextField(
                        value = minStock,
                        onValueChange = { minStock = it },
                        label = { Text("Min Stock") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Text("Unit", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(SUPPORTED_UNITS) { u ->
                        val selected = if (u == "Custom") unit !in SUPPORTED_UNITS.dropLast(1) else unit == u
                        FilterChip(
                            selected = selected,
                            onClick = { unit = if (u == "Custom") customUnit.ifBlank { "Custom" } else u },
                            label = { Text(u) }
                        )
                    }
                }
                if (unit !in SUPPORTED_UNITS.dropLast(1)) {
                    OutlinedTextField(
                        value = customUnit,
                        onValueChange = { customUnit = it; unit = it.ifBlank { "Custom" } },
                        label = { Text("Custom Unit Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (suppliers.isNotEmpty()) {
                    Box {
                        val suppName = suppliers.firstOrNull { it.first == supplierId }?.second ?: "No Supplier Linked"
                        OutlinedButton(onClick = { supplierDropdown = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("Supplier: $suppName", modifier = Modifier.weight(1f))
                            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                        }
                        DropdownMenu(expanded = supplierDropdown, onDismissRequest = { supplierDropdown = false }) {
                            DropdownMenuItem(text = { Text("None") }, onClick = { supplierId = null; supplierDropdown = false })
                            suppliers.forEach { (id, sName) ->
                                DropdownMenuItem(text = { Text(sName) }, onClick = { supplierId = id; supplierDropdown = false })
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = expiryText,
                    onValueChange = { expiryText = it },
                    label = { Text("Expiry Date (YYYY-MM-DD, optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = warranty,
                    onValueChange = { warranty = it },
                    label = { Text("Warranty Info (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (optional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val expiryMillis = expiryText.trim().takeIf { it.length == 10 }?.let {
                        runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(it)?.time }.getOrNull()
                    }
                    onSave(
                        initial.copy(
                            name = name.trim(),
                            sku = sku.trim(),
                            barcode = barcode.trim().ifBlank { null },
                            categoryName = categoryName.trim().ifBlank { "General" },
                            supplierId = supplierId,
                            purchasePriceMinor = MoneyUtils.parseMajorToMinor(purchasePrice) ?: 0L,
                            sellingPriceMinor = MoneyUtils.parseMajorToMinor(sellingPrice) ?: 0L,
                            quantityMilli = MoneyUtils.parseQtyToMilli(quantity) ?: 0L,
                            unit = unit.trim().ifBlank { "Piece" },
                            minStockMilli = MoneyUtils.parseQtyToMilli(minStock) ?: 5000L,
                            description = description.trim(),
                            imageUri = imageUri,
                            expiryDateMillis = expiryMillis,
                            warrantyInfo = warranty.trim()
                        )
                    )
                },
                modifier = Modifier.testTag("save_product_btn")
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )

    if (showBarcodeScanner) {
        BarcodeScannerDialog(
            onBarcodeDetected = { barcode = it; showBarcodeScanner = false },
            onDismiss = { showBarcodeScanner = false }
        )
    }
}
