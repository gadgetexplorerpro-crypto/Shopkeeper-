package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.AppointmentEntity
import com.example.data.local.entity.ServiceEntity
import com.example.data.local.entity.StaffEntity
import com.example.domain.accounting.MoneyUtils
import com.example.ui.components.*
import com.example.ui.theme.LocalFinancialColors
import com.example.ui.viewmodel.ShopKeeperUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServicesScreen(
    state: ShopKeeperUiState,
    onSaveService: (ServiceEntity, () -> Unit) -> Unit,
    onDeleteService: (String) -> Unit,
    onSaveAppointment: (AppointmentEntity, () -> Unit) -> Unit,
    onCompleteAppointment: (String, String, Long) -> Unit,
    onCancelAppointment: (String) -> Unit,
    onBack: () -> Unit
) {
    val finColors = LocalFinancialColors.current
    val currency = state.business?.currencyCode ?: "PKR"
    val fmt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US)

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Appointments, 1 = Services
    var editingService by remember { mutableStateOf<ServiceEntity?>(null) }
    var showNewAppointment by remember { mutableStateOf(false) }
    var completingAppointment by remember { mutableStateOf<AppointmentEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Services & Appointments") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    if (selectedTab == 0) showNewAppointment = true
                    else editingService = ServiceEntity(id = UUID.randomUUID().toString(), name = "", priceMinor = 0L)
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add")
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Appointments (${state.appointments.size})") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Services (${state.services.size})") })
            }

            if (selectedTab == 0) {
                val totalCommission = state.appointments.filter { it.status == "COMPLETED" }.sumOf { it.commissionMinor }
                val totalServiceIncome = state.appointments.filter { it.status == "COMPLETED" }.sumOf { it.priceMinor }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            KpiMetricCard("Service Income", totalServiceIncome, currency, Icons.Default.ContentCut, finColors.positive, finColors.positiveContainer, Modifier.weight(1f))
                            KpiMetricCard("Staff Commissions", totalCommission, currency, Icons.Default.Badge, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer, Modifier.weight(1f))
                        }
                    }
                    if (state.appointments.isEmpty()) {
                        item {
                            EmptyStateCard(
                                icon = Icons.Default.Event,
                                title = "No Appointments Booked",
                                description = "Ideal for barber shops, beauty salons, and service providers. Book appointments, bill services, and calculate staff commissions.",
                                ctaLabel = "Book Appointment",
                                onCtaClick = { showNewAppointment = true }
                            )
                        }
                    } else {
                        items(state.appointments, key = { it.id }) { appt ->
                            BusinessCard(modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(appt.serviceNameSnapshot, style = MaterialTheme.typography.titleSmall)
                                        StatusBadge(
                                            label = appt.status,
                                            textColor = when (appt.status) {
                                                "COMPLETED" -> finColors.positive
                                                "CANCELLED" -> finColors.negative
                                                else -> finColors.warning
                                            },
                                            bgColor = when (appt.status) {
                                                "COMPLETED" -> finColors.positiveContainer
                                                "CANCELLED" -> finColors.negativeContainer
                                                else -> finColors.warningContainer
                                            }
                                        )
                                    }
                                    Text(
                                        "${appt.customerNameSnapshot} • Staff: ${appt.staffNameSnapshot} • ${fmt.format(Date(appt.scheduledAt))}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column {
                                            MoneyText(appt.priceMinor, currency, fontSizeSp = 14)
                                            if (appt.commissionMinor > 0L) {
                                                Text(
                                                    "Commission: ${MoneyUtils.formatMinor(appt.commissionMinor, currency)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        if (appt.status == "SCHEDULED") {
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                TextButton(onClick = { onCancelAppointment(appt.id) }) { Text("Cancel") }
                                                Button(onClick = { completingAppointment = appt }) { Text("Complete & Bill") }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                if (state.services.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(16.dp)) {
                        EmptyStateCard(
                            icon = Icons.Default.ContentCut,
                            title = "No Services Configured",
                            description = "Add your services with pricing, duration, and staff commission rates.",
                            ctaLabel = "Add Service",
                            onCtaClick = {
                                editingService = ServiceEntity(id = UUID.randomUUID().toString(), name = "", priceMinor = 0L)
                            }
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(state.services, key = { it.id }) { svc ->
                            BusinessCard(modifier = Modifier.fillMaxWidth(), onClick = { editingService = svc }) {
                                Row(
                                    Modifier.fillMaxWidth().padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(svc.name, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "${svc.category} • ${svc.durationMinutes} min • Comm: ${MoneyUtils.formatBpsAsPercent(svc.defaultCommissionBps)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        MoneyText(svc.priceMinor, currency, color = MaterialTheme.colorScheme.primary, fontSizeSp = 15)
                                        IconButton(onClick = { onDeleteService(svc.id) }) {
                                            Icon(Icons.Default.DeleteOutline, contentDescription = "Delete service")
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

    editingService?.let { draft ->
        var name by remember(draft) { mutableStateOf(draft.name) }
        var category by remember(draft) { mutableStateOf(draft.category) }
        var priceText by remember(draft) { mutableStateOf(if (draft.priceMinor == 0L) "" else MoneyUtils.minorToMajorInput(draft.priceMinor)) }
        var duration by remember(draft) { mutableStateOf(draft.durationMinutes.toString()) }
        var commPct by remember(draft) { mutableStateOf((draft.defaultCommissionBps / 100.0).let { if (it == 0.0) "0" else it.toString() }) }

        AlertDialog(
            onDismissRequest = { editingService = null },
            title = { Text(if (draft.name.isBlank()) "Add Service" else "Edit Service") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Service Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = priceText, onValueChange = { priceText = it }, label = { Text("Price ($currency)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = duration, onValueChange = { duration = it.filter(Char::isDigit) }, label = { Text("Minutes") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = commPct, onValueChange = { commPct = it }, label = { Text("Commission %") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSaveService(
                        draft.copy(
                            name = name.trim(),
                            category = category.trim().ifBlank { "General Service" },
                            priceMinor = MoneyUtils.parseMajorToMinor(priceText) ?: 0L,
                            durationMinutes = duration.toIntOrNull() ?: 30,
                            defaultCommissionBps = MoneyUtils.parsePercentToBps(commPct) ?: 0
                        )
                    ) { editingService = null }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editingService = null }) { Text("Cancel") } }
        )
    }

    if (showNewAppointment) {
        var selectedService by remember { mutableStateOf(state.services.firstOrNull()) }
        var selectedCustomer by remember { mutableStateOf(state.customers.firstOrNull()?.customer) }
        var selectedStaff by remember { mutableStateOf(state.staffList.firstOrNull()) }
        var notes by remember { mutableStateOf("") }
        var svcMenu by remember { mutableStateOf(false) }
        var custMenu by remember { mutableStateOf(false) }
        var staffMenu by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showNewAppointment = false },
            title = { Text("Book Appointment") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (state.services.isEmpty()) {
                        Text("Create a service in the Services tab first.")
                    } else {
                        Box {
                            OutlinedButton(onClick = { svcMenu = true }, modifier = Modifier.fillMaxWidth()) {
                                Text("Service: ${selectedService?.name ?: "Select"}", modifier = Modifier.weight(1f))
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                            }
                            DropdownMenu(expanded = svcMenu, onDismissRequest = { svcMenu = false }) {
                                state.services.forEach { s ->
                                    DropdownMenuItem(text = { Text("${s.name} (${MoneyUtils.formatMinor(s.priceMinor, currency)})") }, onClick = { selectedService = s; svcMenu = false })
                                }
                            }
                        }
                        Box {
                            OutlinedButton(onClick = { custMenu = true }, modifier = Modifier.fillMaxWidth()) {
                                Text("Customer: ${selectedCustomer?.name ?: "Walk-in"}", modifier = Modifier.weight(1f))
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                            }
                            DropdownMenu(expanded = custMenu, onDismissRequest = { custMenu = false }) {
                                DropdownMenuItem(text = { Text("Walk-in") }, onClick = { selectedCustomer = null; custMenu = false })
                                state.customers.forEach { c ->
                                    DropdownMenuItem(text = { Text(c.customer.name) }, onClick = { selectedCustomer = c.customer; custMenu = false })
                                }
                            }
                        }
                        Box {
                            OutlinedButton(onClick = { staffMenu = true }, modifier = Modifier.fillMaxWidth()) {
                                Text("Staff: ${selectedStaff?.name ?: "Owner"}", modifier = Modifier.weight(1f))
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                            }
                            DropdownMenu(expanded = staffMenu, onDismissRequest = { staffMenu = false }) {
                                state.staffList.forEach { st ->
                                    DropdownMenuItem(text = { Text("${st.name} (${st.role})") }, onClick = { selectedStaff = st; staffMenu = false })
                                }
                            }
                        }
                        OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val svc = selectedService ?: return@Button
                        val comm = MoneyUtils.calculateBpsAmount(svc.priceMinor, svc.defaultCommissionBps)
                        onSaveAppointment(
                            AppointmentEntity(
                                id = UUID.randomUUID().toString(),
                                serviceId = svc.id,
                                serviceNameSnapshot = svc.name,
                                customerId = selectedCustomer?.id,
                                customerNameSnapshot = selectedCustomer?.name ?: "Walk-in Customer",
                                staffId = selectedStaff?.id,
                                staffNameSnapshot = selectedStaff?.name ?: "Owner",
                                scheduledAt = System.currentTimeMillis(),
                                priceMinor = svc.priceMinor,
                                commissionMinor = comm,
                                notes = notes.trim()
                            )
                        ) { showNewAppointment = false }
                    },
                    enabled = selectedService != null
                ) { Text("Book") }
            },
            dismissButton = { TextButton(onClick = { showNewAppointment = false }) { Text("Cancel") } }
        )
    }

    completingAppointment?.let { appt ->
        var method by remember { mutableStateOf("CASH") }
        AlertDialog(
            onDismissRequest = { completingAppointment = null },
            title = { Text("Complete & Bill Service") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${appt.serviceNameSnapshot} — ${MoneyUtils.formatMinor(appt.priceMinor, currency)}")
                    PaymentMethodChips(selectedMethod = method, onSelect = { method = it }, includeSplit = false)
                }
            },
            confirmButton = {
                Button(onClick = {
                    onCompleteAppointment(appt.id, method, if (method == "CREDIT") 0L else appt.priceMinor)
                    completingAppointment = null
                }) { Text("Complete Sale") }
            },
            dismissButton = { TextButton(onClick = { completingAppointment = null }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StaffAuditScreen(
    state: ShopKeeperUiState,
    onSaveStaff: (StaffEntity) -> Unit,
    onSwitchActiveStaff: (String) -> Unit,
    onOpenUpgrade: () -> Unit,
    onBack: () -> Unit
) {
    val fmt = SimpleDateFormat("dd MMM, hh:mm a", Locale.US)
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Staff, 1 = Audit Log
    var editingStaff by remember { mutableStateOf<StaffEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Staff & Audit Log") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        floatingActionButton = {
            if (selectedTab == 0) {
                FloatingActionButton(
                    onClick = {
                        if (!state.isProEffective && state.staffList.size >= 1) {
                            onOpenUpgrade()
                        } else {
                            editingStaff = StaffEntity(id = UUID.randomUUID().toString(), name = "", role = "CASHIER")
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Icon(Icons.Default.PersonAdd, contentDescription = "Add Staff")
                }
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Staff (${state.staffList.size})") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Audit Log (${state.auditLogs.size})") })
            }

            if (selectedTab == 0) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium) {
                            Text(
                                "Local device profiles: Staff roles restrict permissions on this device and stamp audit logs. They do not provide remote multi-device access.",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                    if (!state.isProEffective) {
                        item {
                            BusinessCard(modifier = Modifier.fillMaxWidth(), onClick = onOpenUpgrade) {
                                Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Upgrade to ShopKeeper Pro to add Manager & Cashier profiles.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                    StatusBadge("PRO", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                                }
                            }
                        }
                    }
                    items(state.staffList, key = { it.id }) { staff ->
                        val isCurrent = staff.id == state.settings.activeStaffId
                        BusinessCard(modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column {
                                        Text(staff.name, style = MaterialTheme.typography.titleMedium)
                                        Text(staff.role, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (isCurrent) {
                                            StatusBadge("ACTIVE", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                                        } else {
                                            OutlinedButton(onClick = { onSwitchActiveStaff(staff.id) }) { Text("Switch") }
                                        }
                                        IconButton(onClick = { editingStaff = staff }) {
                                            Icon(Icons.Default.Edit, contentDescription = "Edit staff")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state.auditLogs.isEmpty()) {
                        item {
                            EmptyStateCard(
                                icon = Icons.Default.History,
                                title = "No Audit Entries Yet",
                                description = "Important staff actions, sales, returns, and Khata adjustments are recorded here."
                            )
                        }
                    } else {
                        items(state.auditLogs, key = { it.id }) { log ->
                            BusinessCard(modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(log.action, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                        Text(fmt.format(Date(log.createdAt)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(log.summary, style = MaterialTheme.typography.bodySmall)
                                    Text("By: ${log.staffName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingStaff?.let { draft ->
        var name by remember(draft) { mutableStateOf(draft.name) }
        var role by remember(draft) { mutableStateOf(draft.role) }
        var canViewProfit by remember(draft) { mutableStateOf(draft.canViewProfit) }
        var canEditProducts by remember(draft) { mutableStateOf(draft.canEditProducts) }
        var canEditSalePrice by remember(draft) { mutableStateOf(draft.canEditSalePrice) }
        var canReturnSale by remember(draft) { mutableStateOf(draft.canReturnSale) }
        var canAccessReports by remember(draft) { mutableStateOf(draft.canAccessReports) }
        var canManageSettings by remember(draft) { mutableStateOf(draft.canManageSettings) }

        AlertDialog(
            onDismissRequest = { editingStaff = null },
            title = { Text("Staff Profile") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("OWNER", "MANAGER", "CASHIER").forEach { r ->
                            FilterChip(
                                selected = role == r,
                                onClick = {
                                    role = r
                                    if (r == "OWNER") {
                                        canViewProfit = true; canEditProducts = true; canEditSalePrice = true; canReturnSale = true; canAccessReports = true; canManageSettings = true
                                    } else if (r == "MANAGER") {
                                        canViewProfit = true; canEditProducts = true; canEditSalePrice = true; canReturnSale = true; canAccessReports = true; canManageSettings = false
                                    } else {
                                        canViewProfit = false; canEditProducts = false; canEditSalePrice = false; canReturnSale = false; canAccessReports = false; canManageSettings = false
                                    }
                                },
                                label = { Text(r) }
                            )
                        }
                    }
                    PermissionToggleRow("View Profit", canViewProfit) { canViewProfit = it }
                    PermissionToggleRow("Edit Products", canEditProducts) { canEditProducts = it }
                    PermissionToggleRow("Edit POS Sale Price", canEditSalePrice) { canEditSalePrice = it }
                    PermissionToggleRow("Return / Cancel Sales", canReturnSale) { canReturnSale = it }
                    PermissionToggleRow("Access Reports", canAccessReports) { canAccessReports = it }
                    PermissionToggleRow("Manage Settings", canManageSettings) { canManageSettings = it }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSaveStaff(
                        draft.copy(
                            name = name.trim(),
                            role = role,
                            canViewProfit = canViewProfit,
                            canEditProducts = canEditProducts,
                            canEditSalePrice = canEditSalePrice,
                            canReturnSale = canReturnSale,
                            canAccessReports = canAccessReports,
                            canManageSettings = canManageSettings
                        )
                    )
                    editingStaff = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editingStaff = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun PermissionToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
