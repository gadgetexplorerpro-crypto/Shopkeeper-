package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.SaleEntity
import com.example.data.local.entity.SaleItemEntity
import com.example.data.repository.PosCartLineInput
import com.example.data.repository.SplitPaymentPart
import com.example.domain.accounting.AccountingEngine
import com.example.domain.accounting.CartLineCalculation
import com.example.domain.accounting.MoneyUtils
import com.example.ui.components.*
import com.example.ui.localization.LocalAppStrings
import com.example.ui.theme.LocalFinancialColors
import com.example.ui.viewmodel.ShopKeeperUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class CartItemUi(
    val key: String,
    val productId: String? = null,
    val serviceId: String? = null,
    val itemType: String = "PRODUCT",
    val name: String,
    val unit: String,
    val quantityMilli: Long,
    val unitCostMinor: Long,
    val unitPriceMinor: Long,
    val lineDiscountMinor: Long = 0L
)

@Composable
fun PosScreen(
    state: ShopKeeperUiState,
    onCompleteSale: (
        lines: List<PosCartLineInput>,
        customerId: String?,
        cartDiscountMinor: Long,
        taxRateBps: Int,
        isTaxInclusive: Boolean,
        paymentMethod: String,
        paidMinor: Long,
        splitParts: List<SplitPaymentPart>,
        notes: String,
        onSuccess: (SaleEntity) -> Unit
    ) -> Unit,
    onReturnSale: (String, Map<String, Long>, String) -> Unit,
    onCancelSale: (String, String) -> Unit,
    onLoadSaleItems: (String, (List<SaleItemEntity>) -> Unit) -> Unit,
    onShareInvoicePdf: (SaleEntity) -> Unit,
    onPrintInvoicePdf: (SaleEntity, android.content.Context) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val finColors = LocalFinancialColors.current
    val context = LocalContext.current
    val currency = state.business?.currencyCode ?: "PKR"
    val canEditPrice = state.activeStaff?.canEditSalePrice != false
    val canReturnSale = state.activeStaff?.canReturnSale != false

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = New Sale, 1 = Sales History
    var catalogMode by remember { mutableIntStateOf(0) } // 0 = Products, 1 = Services
    var searchQuery by remember { mutableStateOf("") }
    var showScanner by remember { mutableStateOf(false) }

    var cart by remember { mutableStateOf<List<CartItemUi>>(emptyList()) }
    var showCheckoutDialog by remember { mutableStateOf(false) }
    var editingCartItem by remember { mutableStateOf<CartItemUi?>(null) }
    var completedSaleForReceipt by remember { mutableStateOf<SaleEntity?>(null) }
    var inspectingSale by remember { mutableStateOf<SaleEntity?>(null) }
    var inspectingSaleItems by remember { mutableStateOf<List<SaleItemEntity>>(emptyList()) }

    val cartSummary = remember(cart, state.settings.defaultTaxRateBps, state.settings.isTaxInclusive) {
        AccountingEngine.calculateSaleTotals(
            lines = cart.map {
                CartLineCalculation(it.quantityMilli, it.unitPriceMinor, it.unitCostMinor, it.lineDiscountMinor)
            },
            cartDiscountMinor = 0L,
            taxRateBps = state.settings.defaultTaxRateBps,
            isTaxInclusive = state.settings.isTaxInclusive
        )
    }

    fun addProductToCart(productId: String) {
        val prod = state.products.firstOrNull { it.id == productId } ?: return
        val key = "P:${prod.id}"
        val existing = cart.firstOrNull { it.key == key }
        cart = if (existing != null) {
            cart.map { if (it.key == key) it.copy(quantityMilli = it.quantityMilli + 1000L) else it }
        } else {
            cart + CartItemUi(
                key = key,
                productId = prod.id,
                itemType = "PRODUCT",
                name = prod.name,
                unit = prod.unit,
                quantityMilli = 1000L,
                unitCostMinor = prod.purchasePriceMinor,
                unitPriceMinor = prod.sellingPriceMinor
            )
        }
    }

    fun addServiceToCart(serviceId: String) {
        val svc = state.services.firstOrNull { it.id == serviceId } ?: return
        val key = "S:${svc.id}"
        val existing = cart.firstOrNull { it.key == key }
        cart = if (existing != null) {
            cart.map { if (it.key == key) it.copy(quantityMilli = it.quantityMilli + 1000L) else it }
        } else {
            val commCost = MoneyUtils.calculateBpsAmount(svc.priceMinor, svc.defaultCommissionBps)
            cart + CartItemUi(
                key = key,
                serviceId = svc.id,
                itemType = "SERVICE",
                name = svc.name,
                unit = "Service",
                quantityMilli = 1000L,
                unitCostMinor = commCost,
                unitPriceMinor = svc.priceMinor
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("pos_screen")
    ) {
        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("${strings.newSale} (${cart.size})") }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Invoices (${state.sales.size})") }
            )
        }

        if (selectedTab == 0) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Search + Barcode Scanner
                SearchInputBar(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    placeholder = strings.searchProducts,
                    modifier = Modifier.testTag("pos_search_input")
                ) {
                    IconButton(
                        onClick = { showScanner = true },
                        modifier = Modifier.testTag("pos_scan_barcode_btn")
                    ) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = strings.scanBarcode)
                    }
                }

                // Product vs Service Switcher
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = catalogMode == 0,
                        onClick = { catalogMode = 0 },
                        label = { Text("Products (${state.products.size})") }
                    )
                    FilterChip(
                        selected = catalogMode == 1,
                        onClick = { catalogMode = 1 },
                        label = { Text("Services (${state.services.size})") }
                    )
                }

                // Catalog + Active Cart
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (cart.isNotEmpty()) {
                        item {
                            BusinessCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("${strings.cart} (${cart.size})", style = MaterialTheme.typography.titleMedium)
                                        TextButton(onClick = { cart = emptyList() }) { Text("Clear") }
                                    }
                                    cart.forEach { item ->
                                        val lineTotal = MoneyUtils.calculateLineTotalMinor(
                                            item.quantityMilli,
                                            item.unitPriceMinor,
                                            item.lineDiscountMinor
                                        )
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { editingCartItem = item },
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(
                                                    "${MoneyUtils.formatMinor(item.unitPriceMinor, currency)} / ${item.unit}" +
                                                        if (item.lineDiscountMinor > 0L) " • -${MoneyUtils.formatMinor(item.lineDiscountMinor, currency)}" else "",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                IconButton(
                                                    onClick = {
                                                        val nextQty = item.quantityMilli - 1000L
                                                        cart = if (nextQty <= 0L) cart.filterNot { it.key == item.key }
                                                        else cart.map { if (it.key == item.key) it.copy(quantityMilli = nextQty) else it }
                                                    },
                                                    modifier = Modifier.size(36.dp)
                                                ) {
                                                    Icon(Icons.Default.RemoveCircleOutline, contentDescription = "Decrease")
                                                }
                                                Text(
                                                    MoneyUtils.formatQtyMilli(item.quantityMilli),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    modifier = Modifier.padding(horizontal = 4.dp)
                                                )
                                                IconButton(
                                                    onClick = {
                                                        cart = cart.map {
                                                            if (it.key == item.key) it.copy(quantityMilli = it.quantityMilli + 1000L) else it
                                                        }
                                                    },
                                                    modifier = Modifier.size(36.dp)
                                                ) {
                                                    Icon(Icons.Default.AddCircleOutline, contentDescription = "Increase")
                                                }
                                            }
                                            MoneyText(amountMinor = lineTotal, currencyCode = currency, fontSizeSp = 13)
                                        }
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                                    }
                                    Text(
                                        "Tap any cart line to edit quantity, discount" + if (canEditPrice) ", or selling price." else ".",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    if (catalogMode == 0) {
                        val filtered = state.products.filter { p ->
                            searchQuery.isBlank() ||
                                p.name.contains(searchQuery, ignoreCase = true) ||
                                p.sku.contains(searchQuery, ignoreCase = true) ||
                                (p.barcode?.contains(searchQuery, ignoreCase = true) == true)
                        }
                        if (filtered.isEmpty()) {
                            item {
                                EmptyStateCard(
                                    icon = Icons.Default.Inventory2,
                                    title = "No matching products",
                                    description = "Add products in the Stock tab to start ringing up sales."
                                )
                            }
                        } else {
                            items(filtered, key = { it.id }) { prod ->
                                val outOfStock = prod.quantityMilli <= 0L && !state.settings.allowNegativeStock
                                BusinessCard(
                                    modifier = Modifier.fillMaxWidth().testTag("pos_product_${prod.id}"),
                                    onClick = {
                                        if (outOfStock) {
                                            onShowMessage("${prod.name} is out of stock.")
                                        } else {
                                            addProductToCart(prod.id)
                                        }
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(prod.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                "Stock: ${MoneyUtils.formatQtyMilli(prod.quantityMilli)} ${prod.unit}" +
                                                    if (!prod.barcode.isNullOrBlank()) " • ${prod.barcode}" else "",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (prod.quantityMilli <= prod.minStockMilli) finColors.negative else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        MoneyText(
                                            amountMinor = prod.sellingPriceMinor,
                                            currencyCode = currency,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontSizeSp = 15
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        val filteredServices = state.services.filter {
                            searchQuery.isBlank() || it.name.contains(searchQuery, ignoreCase = true)
                        }
                        if (filteredServices.isEmpty()) {
                            item {
                                EmptyStateCard(
                                    icon = Icons.Default.ContentCut,
                                    title = "No services configured",
                                    description = "Add services in More → Services & Appointments to bill services directly in POS."
                                )
                            }
                        } else {
                            items(filteredServices, key = { it.id }) { svc ->
                                BusinessCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { addServiceToCart(svc.id) }
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(svc.name, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                "${svc.category} • ${svc.durationMinutes} min",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        MoneyText(
                                            amountMinor = svc.priceMinor,
                                            currencyCode = currency,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontSizeSp = 15
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Checkout Strip
            if (cart.isNotEmpty()) {
                Surface(
                    tonalElevation = 3.dp,
                    shadowElevation = 6.dp,
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(strings.grandTotal, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            MoneyText(
                                amountMinor = cartSummary.grandTotalMinor,
                                currencyCode = currency,
                                color = MaterialTheme.colorScheme.primary,
                                fontSizeSp = 19
                            )
                        }
                        Button(
                            onClick = { showCheckoutDialog = true },
                            modifier = Modifier.testTag("pos_checkout_btn")
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.checkout)
                        }
                    }
                }
            }
        } else {
            // Sales History Tab
            val dateFmt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US)
            if (state.sales.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                    EmptyStateCard(
                        icon = Icons.Default.Receipt,
                        title = "No Sales Invoices Yet",
                        description = "Completed sales and receipts will appear here for PDF export, printing, sharing, and returns.",
                        ctaLabel = strings.newSale,
                        onCtaClick = { selectedTab = 0 }
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(state.sales, key = { it.id }) { sale ->
                        BusinessCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                inspectingSale = sale
                                onLoadSaleItems(sale.id) { inspectingSaleItems = it }
                            }
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(sale.invoiceNumber, style = MaterialTheme.typography.titleMedium)
                                    StatusBadge(
                                        label = sale.status,
                                        textColor = if (sale.status == "COMPLETED") finColors.positive else finColors.negative,
                                        bgColor = if (sale.status == "COMPLETED") finColors.positiveContainer else finColors.negativeContainer
                                    )
                                }
                                Text(
                                    "${sale.customerNameSnapshot} • ${dateFmt.format(Date(sale.createdAt))} • ${paymentMethodLabel(sale.paymentMethod)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    MoneyText(amountMinor = sale.totalMinor, currencyCode = currency, fontSizeSp = 15)
                                    if (sale.dueMinor > 0L) {
                                        Text(
                                            "Due: ${MoneyUtils.formatMinor(sale.dueMinor, currency)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = finColors.negative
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

    // Barcode Scanner Dialog
    if (showScanner) {
        BarcodeScannerDialog(
            onBarcodeDetected = { code ->
                showScanner = false
                val match = state.products.firstOrNull { it.barcode.equals(code, ignoreCase = true) }
                if (match != null) {
                    addProductToCart(match.id)
                    onShowMessage("Added ${match.name}")
                } else {
                    searchQuery = code
                    onShowMessage("No product matched barcode $code")
                }
            },
            onDismiss = { showScanner = false }
        )
    }

    // Edit Cart Line Dialog (Quantity, Line Discount, Permission-Gated Price Edit)
    editingCartItem?.let { item ->
        var qtyText by remember(item) { mutableStateOf(MoneyUtils.formatQtyMilli(item.quantityMilli)) }
        var priceText by remember(item) { mutableStateOf(MoneyUtils.minorToMajorInput(item.unitPriceMinor)) }
        var discText by remember(item) { mutableStateOf(MoneyUtils.minorToMajorInput(item.lineDiscountMinor)) }

        AlertDialog(
            onDismissRequest = { editingCartItem = null },
            title = { Text(item.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = qtyText,
                        onValueChange = { qtyText = it },
                        label = { Text("Quantity (${item.unit})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { priceText = it },
                        label = { Text("Selling Price ($currency)") },
                        enabled = canEditPrice,
                        supportingText = if (!canEditPrice) {
                            { Text("Requires owner/manager price-edit permission") }
                        } else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = discText,
                        onValueChange = { discText = it },
                        label = { Text("Line Discount ($currency)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val q = MoneyUtils.parseQtyToMilli(qtyText) ?: item.quantityMilli
                    val p = if (canEditPrice) (MoneyUtils.parseMajorToMinor(priceText) ?: item.unitPriceMinor) else item.unitPriceMinor
                    val d = MoneyUtils.parseMajorToMinor(discText) ?: 0L
                    cart = if (q <= 0L) cart.filterNot { it.key == item.key }
                    else cart.map {
                        if (it.key == item.key) it.copy(quantityMilli = q, unitPriceMinor = p, lineDiscountMinor = d)
                        else it
                    }
                    editingCartItem = null
                }) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { editingCartItem = null }) { Text(strings.cancel) }
            }
        )
    }

    // Checkout Dialog
    if (showCheckoutDialog) {
        var selectedCustomerId by remember { mutableStateOf<String?>(null) }
        var discountText by remember { mutableStateOf("0") }
        var paymentMethod by remember { mutableStateOf("CASH") }
        var taxBpsText by remember {
            mutableStateOf((state.settings.defaultTaxRateBps / 100.0).let { if (it == 0.0) "0" else it.toString() })
        }
        val parsedDiscount = MoneyUtils.parseMajorToMinor(discountText) ?: 0L
        val parsedTaxBps = MoneyUtils.parsePercentToBps(taxBpsText) ?: state.settings.defaultTaxRateBps

        val finalCalc = AccountingEngine.calculateSaleTotals(
            lines = cart.map { CartLineCalculation(it.quantityMilli, it.unitPriceMinor, it.unitCostMinor, it.lineDiscountMinor) },
            cartDiscountMinor = parsedDiscount,
            taxRateBps = parsedTaxBps,
            isTaxInclusive = state.settings.isTaxInclusive
        )
        var paidText by remember(finalCalc.grandTotalMinor, paymentMethod) {
            mutableStateOf(
                if (paymentMethod == "CREDIT") "0"
                else MoneyUtils.minorToMajorInput(finalCalc.grandTotalMinor)
            )
        }
        var splitCashText by remember { mutableStateOf("") }
        var splitDigitalMethod by remember { mutableStateOf("EASYPAISA") }
        var splitDigitalText by remember { mutableStateOf("") }
        var notes by remember { mutableStateOf("") }
        var customerMenuExpanded by remember { mutableStateOf(false) }

        val paidMinor = if (paymentMethod == "CREDIT") {
            0L
        } else if (paymentMethod == "SPLIT") {
            (MoneyUtils.parseMajorToMinor(splitCashText) ?: 0L) +
                (MoneyUtils.parseMajorToMinor(splitDigitalText) ?: 0L)
        } else {
            MoneyUtils.parseMajorToMinor(paidText) ?: 0L
        }
        val dueMinor = (finalCalc.grandTotalMinor - paidMinor).coerceAtLeast(0L)

        AlertDialog(
            onDismissRequest = { showCheckoutDialog = false },
            title = { Text(strings.checkout) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Customer Dropdown
                    Box {
                        val customerLabel = state.customers.firstOrNull { it.customer.id == selectedCustomerId }?.customer?.name
                            ?: "Walk-in Customer"
                        OutlinedButton(
                            onClick = { customerMenuExpanded = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Customer: $customerLabel", modifier = Modifier.weight(1f))
                            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                        }
                        DropdownMenu(expanded = customerMenuExpanded, onDismissRequest = { customerMenuExpanded = false }) {
                            DropdownMenuItem(
                                text = { Text("Walk-in Customer") },
                                onClick = { selectedCustomerId = null; customerMenuExpanded = false }
                            )
                            state.customers.forEach { c ->
                                DropdownMenuItem(
                                    text = { Text("${c.customer.name} (${c.customer.phone})") },
                                    onClick = { selectedCustomerId = c.customer.id; customerMenuExpanded = false }
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = discountText,
                            onValueChange = { discountText = it },
                            label = { Text("Cart Disc ($currency)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = taxBpsText,
                            onValueChange = { taxBpsText = it },
                            label = { Text("Tax %") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Text(strings.paymentMethod, style = MaterialTheme.typography.titleSmall)
                    PaymentMethodChips(
                        selectedMethod = paymentMethod,
                        onSelect = { paymentMethod = it }
                    )
                    Text(
                        "Payment methods record local bookkeeping only; no external payment gateway is charged.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (paymentMethod == "SPLIT") {
                        OutlinedTextField(
                            value = splitCashText,
                            onValueChange = { splitCashText = it },
                            label = { Text("Cash Portion ($currency)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("EASYPAISA", "JAZZCASH", "BANK_TRANSFER", "CARD").forEach { m ->
                                FilterChip(
                                    selected = splitDigitalMethod == m,
                                    onClick = { splitDigitalMethod = m },
                                    label = { Text(paymentMethodLabel(m)) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = splitDigitalText,
                            onValueChange = { splitDigitalText = it },
                            label = { Text("${paymentMethodLabel(splitDigitalMethod)} Portion ($currency)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else if (paymentMethod != "CREDIT") {
                        OutlinedTextField(
                            value = paidText,
                            onValueChange = { paidText = it },
                            label = { Text("${strings.paidAmount} ($currency)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Invoice Notes (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(strings.subtotal, style = MaterialTheme.typography.bodySmall)
                        MoneyText(finalCalc.subtotalMinor, currency, fontSizeSp = 13, fontWeight = FontWeight.Medium)
                    }
                    if (finalCalc.totalDiscountMinor > 0L) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(strings.discount, style = MaterialTheme.typography.bodySmall)
                            MoneyText(-finalCalc.totalDiscountMinor, currency, fontSizeSp = 13, fontWeight = FontWeight.Medium)
                        }
                    }
                    if (finalCalc.taxMinor > 0L) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(strings.tax, style = MaterialTheme.typography.bodySmall)
                            MoneyText(finalCalc.taxMinor, currency, fontSizeSp = 13, fontWeight = FontWeight.Medium)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(strings.grandTotal, style = MaterialTheme.typography.titleSmall)
                        MoneyText(finalCalc.grandTotalMinor, currency, color = MaterialTheme.colorScheme.primary, fontSizeSp = 16)
                    }
                    if (dueMinor > 0L) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(strings.balanceDue, style = MaterialTheme.typography.titleSmall, color = finColors.negative)
                            MoneyText(dueMinor, currency, color = finColors.negative, fontSizeSp = 14)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val splitParts = if (paymentMethod == "SPLIT") {
                            listOfNotNull(
                                (MoneyUtils.parseMajorToMinor(splitCashText) ?: 0L)
                                    .takeIf { it > 0L }?.let { SplitPaymentPart("CASH", it) },
                                (MoneyUtils.parseMajorToMinor(splitDigitalText) ?: 0L)
                                    .takeIf { it > 0L }?.let { SplitPaymentPart(splitDigitalMethod, it) }
                            )
                        } else emptyList()

                        onCompleteSale(
                            cart.map {
                                PosCartLineInput(
                                    productId = it.productId,
                                    serviceId = it.serviceId,
                                    itemType = it.itemType,
                                    itemName = it.name,
                                    unit = it.unit,
                                    quantityMilli = it.quantityMilli,
                                    unitCostMinor = it.unitCostMinor,
                                    unitPriceMinor = it.unitPriceMinor,
                                    lineDiscountMinor = it.lineDiscountMinor
                                )
                            },
                            selectedCustomerId,
                            parsedDiscount,
                            parsedTaxBps,
                            state.settings.isTaxInclusive,
                            paymentMethod,
                            paidMinor,
                            splitParts,
                            notes
                        ) { sale ->
                            cart = emptyList()
                            showCheckoutDialog = false
                            completedSaleForReceipt = sale
                        }
                    },
                    modifier = Modifier.testTag("pos_complete_sale_btn")
                ) {
                    Text(strings.completeSale)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCheckoutDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    // Completed Receipt Actions Dialog
    completedSaleForReceipt?.let { sale ->
        AlertDialog(
            onDismissRequest = { completedSaleForReceipt = null },
            title = { Text("Invoice ${sale.invoiceNumber}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Sale saved and inventory updated atomically.")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Total")
                        MoneyText(sale.totalMinor, currency, fontSizeSp = 15)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Paid")
                        MoneyText(sale.paidMinor, currency, fontSizeSp = 14)
                    }
                    if (sale.dueMinor > 0L) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Due (Khata)", color = finColors.negative)
                            MoneyText(sale.dueMinor, currency, color = finColors.negative, fontSizeSp = 14)
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { onShareInvoicePdf(sale) }) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("PDF / Share")
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { onPrintInvoicePdf(sale, context) }) {
                        Text(strings.print)
                    }
                    TextButton(onClick = { completedSaleForReceipt = null }) {
                        Text("Done")
                    }
                }
            }
        )
    }

    // Inspect Past Sale + Return / Cancel Dialog
    inspectingSale?.let { sale ->
        var returnReason by remember(sale.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { inspectingSale = null },
            title = { Text("Invoice ${sale.invoiceNumber}") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("${sale.customerNameSnapshot} • ${paymentMethodLabel(sale.paymentMethod)} • ${sale.status}")
                    HorizontalDivider()
                    inspectingSaleItems.forEach { item ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                "${item.itemNameSnapshot} (${MoneyUtils.formatQtyMilli(item.quantityMilli)} ${item.unitSnapshot})",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            MoneyText(item.lineTotalMinor, currency, fontSizeSp = 13)
                        }
                    }
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Total", style = MaterialTheme.typography.titleSmall)
                        MoneyText(sale.totalMinor, currency, fontSizeSp = 15)
                    }
                    if (sale.returnedMinor > 0L) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Returned", color = finColors.negative)
                            MoneyText(sale.returnedMinor, currency, color = finColors.negative, fontSizeSp = 13)
                        }
                    }
                    if (canReturnSale && sale.status == "COMPLETED") {
                        OutlinedTextField(
                            value = returnReason,
                            onValueChange = { returnReason = it },
                            label = { Text("Return / Cancel Reason") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedButton(
                            onClick = {
                                onCancelSale(sale.id, returnReason.ifBlank { "Customer return" })
                                inspectingSale = null
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = finColors.negative),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Return Full Sale & Restore Stock")
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { onShareInvoicePdf(sale) }) { Text("Share PDF") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { onPrintInvoicePdf(sale, context) }) { Text(strings.print) }
                    TextButton(onClick = { inspectingSale = null }) { Text("Close") }
                }
            }
        )
    }
}
