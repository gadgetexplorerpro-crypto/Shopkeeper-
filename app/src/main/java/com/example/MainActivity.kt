package com.example

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.localization.LocalAppStrings
import com.example.ui.localization.ProvideAppStrings
import com.example.ui.screens.*
import com.example.ui.theme.ShopKeeperTheme
import com.example.ui.viewmodel.ShopKeeperViewModel

object Routes {
    const val DASHBOARD = "dashboard"
    const val POS = "pos"
    const val INVENTORY = "inventory"
    const val KHATA = "khata"
    const val MORE = "more"
    const val PURCHASES = "purchases"
    const val EXPENSES = "expenses"
    const val SERVICES = "services"
    const val REPORTS = "reports"
    const val STAFF = "staff"
    const val SUBSCRIPTION = "subscription"
    const val SETTINGS = "settings"
}

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as ShopKeeperApplication
        setContent {
            val vm: ShopKeeperViewModel = viewModel(
                factory = ShopKeeperViewModel.factory(
                    repository = app.repository,
                    backupManager = app.backupManager,
                    pdfManager = app.pdfManager,
                    billingManager = app.billingManager
                )
            )
            ShopKeeperRoot(viewModel = vm)
        }
    }
}

@Composable
fun ShopKeeperRoot(viewModel: ShopKeeperViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    ShopKeeperTheme(
        themeMode = state.settings.themeMode,
        languageCode = state.settings.languageCode
    ) {
        ProvideAppStrings(languageCode = state.settings.languageCode) {
            when {
                state.isLoading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                !state.settings.onboardingCompleted -> {
                    OnboardingScreen(
                        initialLanguage = state.settings.languageCode,
                        onLanguageChanged = { code ->
                            viewModel.updateSettings { it.copy(languageCode = code) }
                        },
                        onComplete = { business, lang, pin ->
                            viewModel.completeOnboarding(business, lang, pin)
                        }
                    )
                }
                !state.isUnlocked -> {
                    val context = androidx.compose.ui.platform.LocalContext.current
                    PinLockScreen(
                        businessName = state.business?.name ?: "ShopKeeper",
                        biometricEnabled = state.settings.biometricEnabled,
                        onVerifyPin = { pin, cb -> viewModel.verifyPinAndUnlock(pin, cb) },
                        onBiometricSuccess = { viewModel.unlockWithBiometric() },
                        onDeleteAccountAndData = { viewModel.deleteAccountAndAllData(context) }
                    )
                }
                else -> {
                    ShopKeeperMainShell(viewModel = viewModel)
                }
            }
        }
    }
}

private data class TopLevelNavItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

@Composable
private fun ShopKeeperMainShell(viewModel: ShopKeeperViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val strings = LocalAppStrings.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    val navItems = listOf(
        TopLevelNavItem(Routes.DASHBOARD, strings.navHome, Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
        TopLevelNavItem(Routes.POS, strings.navPos, Icons.Filled.PointOfSale, Icons.Outlined.PointOfSale),
        TopLevelNavItem(Routes.INVENTORY, strings.navStock, Icons.Filled.Inventory2, Icons.Outlined.Inventory2),
        TopLevelNavItem(Routes.KHATA, strings.navKhata, Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet),
        TopLevelNavItem(Routes.MORE, strings.navMore, Icons.Filled.GridView, Icons.Outlined.GridView)
    )

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Routes.DASHBOARD
    val topLevelRoutes = navItems.map { it.route }.toSet()
    val showTopLevelNav = currentRoute in topLevelRoutes

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 700.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (useNavigationRail && showTopLevelNav) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.statusBarsPadding()
                ) {
                    navItems.forEach { item ->
                        val selected = currentRoute == item.route
                        NavigationRailItem(
                            selected = selected,
                            onClick = { navigateTopLevel(item.route) },
                            icon = { Icon(if (selected) item.selectedIcon else item.unselectedIcon, contentDescription = item.label) },
                            label = { Text(item.label) }
                        )
                    }
                }
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    if (!useNavigationRail && showTopLevelNav) {
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                            navItems.forEach { item ->
                                val selected = currentRoute == item.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(item.route) },
                                    icon = { Icon(if (selected) item.selectedIcon else item.unselectedIcon, contentDescription = item.label) },
                                    label = { Text(item.label) },
                                    modifier = Modifier.testTag("nav_${item.route}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                NavHost(
                    navController = navController,
                    startDestination = Routes.DASHBOARD,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    composable(Routes.DASHBOARD) {
                        DashboardScreen(
                            state = state,
                            onSelectPeriod = viewModel::setTimeFilter,
                            onNavigateToPos = { navigateTopLevel(Routes.POS) },
                            onNavigateToInventory = { navigateTopLevel(Routes.INVENTORY) },
                            onNavigateToPurchases = { navController.navigate(Routes.PURCHASES) },
                            onNavigateToKhata = { navigateTopLevel(Routes.KHATA) },
                            onNavigateToExpenses = { navController.navigate(Routes.EXPENSES) },
                            onNavigateToReports = { navController.navigate(Routes.REPORTS) },
                            onNavigateToSettings = { navController.navigate(Routes.SETTINGS) }
                        )
                    }
                    composable(Routes.POS) {
                        PosScreen(
                            state = state,
                            onCompleteSale = viewModel::completeSale,
                            onReturnSale = viewModel::returnSale,
                            onCancelSale = viewModel::cancelSale,
                            onLoadSaleItems = viewModel::loadSaleItems,
                            onShareInvoicePdf = { viewModel.exportAndShareInvoice(it, null) },
                            onPrintInvoicePdf = { sale, ctx -> viewModel.exportAndShareInvoice(sale, ctx) },
                            onShowMessage = viewModel::showMessage
                        )
                    }
                    composable(Routes.INVENTORY) {
                        InventoryScreen(
                            state = state,
                            observeVariants = viewModel::observeVariants,
                            observeMovements = viewModel::observeProductMovements,
                            onSaveProduct = viewModel::saveProduct,
                            onDeleteProduct = viewModel::deleteProduct,
                            onAdjustStock = viewModel::adjustStock,
                            onSaveVariant = viewModel::saveVariant,
                            onDeleteVariant = viewModel::deleteVariant,
                            onExportCsv = viewModel::exportInventoryCsvToUri,
                            onImportCsv = viewModel::importInventoryCsvFromUri
                        )
                    }
                    composable(Routes.KHATA) {
                        KhataScreen(
                            state = state,
                            observeCustomerLedger = viewModel::observeCustomerLedger,
                            observeSupplierLedger = viewModel::observeSupplierLedger,
                            onSaveCustomer = viewModel::saveCustomer,
                            onDeleteCustomer = viewModel::deleteCustomer,
                            onRecordCustomerPayment = viewModel::recordCustomerPayment,
                            onAdjustCustomerKhata = viewModel::adjustCustomerKhata,
                            onSaveSupplier = viewModel::saveSupplier,
                            onDeleteSupplier = viewModel::deleteSupplier,
                            onRecordSupplierPayment = viewModel::recordSupplierPayment,
                            onAdjustSupplierKhata = viewModel::adjustSupplierKhata,
                            onExportStatementPdf = viewModel::exportKhataStatementPdf,
                            onShowMessage = viewModel::showMessage
                        )
                    }
                    composable(Routes.MORE) {
                        MoreHubScreen(
                            state = state,
                            onNavigate = { route -> navController.navigate(route) }
                        )
                    }
                    composable(Routes.PURCHASES) {
                        PurchasesScreen(
                            state = state,
                            onCreatePurchase = viewModel::createPurchase,
                            onReturnPurchase = viewModel::returnPurchase,
                            onLoadPurchaseItems = viewModel::loadPurchaseItems,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(Routes.EXPENSES) {
                        ExpensesScreen(
                            state = state,
                            onSaveExpense = viewModel::saveExpense,
                            onDeleteExpense = viewModel::deleteExpense,
                            onAddCustomCategory = { viewModel.addCategory(it, "EXPENSE") },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(Routes.SERVICES) {
                        ServicesScreen(
                            state = state,
                            onSaveService = viewModel::saveService,
                            onDeleteService = viewModel::deleteService,
                            onSaveAppointment = viewModel::saveAppointment,
                            onCompleteAppointment = viewModel::completeAppointment,
                            onCancelAppointment = viewModel::cancelAppointment,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(Routes.REPORTS) {
                        ReportsScreen(
                            state = state,
                            onExportPdf = viewModel::exportFinancialReportPdf,
                            onExportCsv = viewModel::exportCsvToUri,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(Routes.STAFF) {
                        StaffAuditScreen(
                            state = state,
                            onSaveStaff = viewModel::saveStaff,
                            onSwitchActiveStaff = viewModel::setActiveStaff,
                            onOpenUpgrade = { navController.navigate(Routes.SUBSCRIPTION) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(Routes.SUBSCRIPTION) {
                        SubscriptionScreen(
                            state = state,
                            onLaunchPurchase = viewModel::launchProPurchase,
                            onRestorePurchases = viewModel::restoreProPurchases,
                            onManageSubscription = viewModel::openManageSubscriptions,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(Routes.SETTINGS) {
                        val context = androidx.compose.ui.platform.LocalContext.current
                        SettingsScreen(
                            state = state,
                            onUpdateBusiness = viewModel::updateBusiness,
                            onUpdateSettings = viewModel::updateSettings,
                            onUpdateDailyBackup = viewModel::updateDailyBackup,
                            onSetPin = viewModel::setAppPin,
                            onExportBackup = viewModel::exportEncryptedBackupToUri,
                            onValidateBackup = viewModel::validateBackupFromUri,
                            onRestoreBackup = viewModel::restoreValidatedBackup,
                            onExportInventoryCsv = viewModel::exportInventoryCsvToUri,
                            onOpenSubscription = { navController.navigate(Routes.SUBSCRIPTION) },
                            onDeleteAccountAndData = { viewModel.deleteAccountAndAllData(context) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}
