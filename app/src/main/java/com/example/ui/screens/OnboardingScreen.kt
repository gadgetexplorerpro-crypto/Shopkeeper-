package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.entity.BusinessEntity
import com.example.ui.components.BusinessCard
import com.example.ui.components.LoginLegalFooterLinks

private val BUSINESS_TYPES = listOf(
    "Grocery", "General store", "Clothing", "Electronics", "Mobile shop",
    "Pharmacy", "Barber shop", "Beauty salon", "Hardware", "Wholesale", "Other"
)

private val CURRENCY_OPTIONS = listOf("PKR", "USD", "AED", "SAR", "GBP")

private val FEATURE_MODULES = listOf(
    "POS" to "Point of Sale & Invoices",
    "INVENTORY" to "Inventory & Low-Stock Alerts",
    "KHATA" to "Khata (Customer & Supplier Credit)",
    "PURCHASES" to "Supplier Purchases & Stock-In",
    "EXPENSES" to "Daily Business Expense Tracking",
    "SERVICES" to "Service Business & Appointments",
    "REPORTS" to "Profit, Loss & Financial Reports",
    "STAFF" to "Staff Profiles & Audit Logs"
)

@Composable
fun OnboardingScreen(
    initialLanguage: String,
    onLanguageChanged: (String) -> Unit,
    onComplete: (BusinessEntity, String, String?) -> Unit
) {
    var step by remember { mutableIntStateOf(0) }
    var languageCode by remember { mutableStateOf(initialLanguage) }
    var businessName by remember { mutableStateOf("") }
    var ownerName by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Retail") }
    var phone by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("PKR") }
    var logoUri by remember { mutableStateOf<String?>(null) }
    var businessType by remember { mutableStateOf("General store") }
    var selectedModules by remember {
        mutableStateOf(setOf("POS", "INVENTORY", "KHATA", "PURCHASES", "EXPENSES", "REPORTS"))
    }
    var pinInput by remember { mutableStateOf("") }
    var pinConfirm by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) logoUri = uri.toString()
    }

    val isUrdu = languageCode == "ur"

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Surface(
                tonalElevation = 2.dp,
                shadowElevation = 4.dp,
                color = MaterialTheme.colorScheme.surface
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (step > 0) {
                        OutlinedButton(
                            onClick = {
                                validationError = null
                                step--
                            },
                            modifier = Modifier.testTag("onboarding_back_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isUrdu) "واپس" else "Back")
                        }
                    } else {
                        Spacer(Modifier.width(8.dp))
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (step == 5) {
                            TextButton(
                                onClick = {
                                    onComplete(
                                        BusinessEntity(
                                            id = "primary",
                                            name = businessName.trim().ifBlank { "My Shop" },
                                            ownerName = ownerName.trim().ifBlank { "Owner" },
                                            category = category.trim().ifBlank { businessType },
                                            businessType = businessType,
                                            phone = phone.trim(),
                                            address = address.trim(),
                                            currencyCode = currency,
                                            logoUri = logoUri,
                                            enabledModulesCsv = selectedModules.joinToString(",")
                                        ),
                                        languageCode,
                                        null
                                    )
                                },
                                modifier = Modifier.testTag("onboarding_skip_pin_btn")
                            ) {
                                Text(if (isUrdu) "چھوڑیں" else "Skip PIN")
                            }
                        }

                        Button(
                            onClick = {
                                validationError = null
                                when (step) {
                                    2 -> {
                                        if (businessName.isBlank()) {
                                            validationError = if (isUrdu) "کاروبار کا نام ضروری ہے" else "Business name is required"
                                            return@Button
                                        }
                                        step++
                                    }
                                    5 -> {
                                        if (pinInput.isNotEmpty() && (pinInput.length != 4 || pinInput != pinConfirm)) {
                                            validationError = if (isUrdu) "4 ہندسوں کا درست پن درج کریں" else "Enter and confirm a 4-digit numeric PIN"
                                            return@Button
                                        }
                                        onComplete(
                                            BusinessEntity(
                                                id = "primary",
                                                name = businessName.trim(),
                                                ownerName = ownerName.trim().ifBlank { "Owner" },
                                                category = category.trim().ifBlank { businessType },
                                                businessType = businessType,
                                                phone = phone.trim(),
                                                address = address.trim(),
                                                currencyCode = currency,
                                                logoUri = logoUri,
                                                enabledModulesCsv = selectedModules.joinToString(",")
                                            ),
                                            languageCode,
                                            pinInput.takeIf { it.length == 4 }
                                        )
                                    }
                                    else -> step++
                                }
                            },
                            modifier = Modifier.testTag("onboarding_next_btn")
                        ) {
                            Text(
                                when {
                                    step == 5 -> if (isUrdu) "ڈیش بورڈ کھولیں" else "Launch Dashboard"
                                    else -> if (isUrdu) "جاری رکھیں" else "Continue"
                                }
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Next", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Step Progress Bar (6 steps)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(6) { idx ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(
                                if (idx <= step) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                            )
                    )
                }
            }
            Text(
                text = if (isUrdu) "مرحلہ ${step + 1} از 6" else "Step ${step + 1} of 6",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (validationError != null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = validationError!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            when (step) {
                0 -> {
                    // Screen 1: Welcome
                    Spacer(Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Storefront,
                            contentDescription = "ShopKeeper",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(38.dp)
                        )
                    }
                    Text(
                        text = if (isUrdu) "شاپ کیپر میں خوش آمدید" else "Welcome to ShopKeeper",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = if (isUrdu)
                            "پاکستان کے دکانداروں، تھوک فروشوں اور سروس کاروبار کے لیے مکمل آف لائن کاروباری مینجمنٹ ایپ۔"
                        else
                            "Your complete offline business manager built for small shops, wholesalers, pharmacies, and service businesses across Pakistan.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    val highlights = listOf(
                        Icons.Default.PointOfSale to (if (isUrdu) "فوری پی او ایس اور پی ڈی ایف رسیدیں" else "Fast POS Billing, Barcode Scanner & PDF Invoices"),
                        Icons.Default.AccountBalanceWallet to (if (isUrdu) "مکمل کھاتہ، گاہک اور سپلائر حساب" else "Dedicated Khata Ledger for Customer & Supplier Credit"),
                        Icons.Default.WifiOff to (if (isUrdu) "100% آف لائن اور محفوظ لوکل بیک اپ" else "100% Offline Operation with Encrypted Local Backups"),
                        Icons.Default.Analytics to (if (isUrdu) "درست منافع، نقصان اور اسٹاک رپورٹس" else "Accurate Gross/Net Profit & Stock Valuation Accounting")
                    )
                    highlights.forEach { (icon, text) ->
                        BusinessCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text(text, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }

                1 -> {
                    // Screen 2: Language Selection
                    Text(
                        text = if (isUrdu) "اپنی زبان منتخب کریں" else "Select Language",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = if (isUrdu) "آپ بعد میں کسی بھی وقت سیٹنگز سے زبان تبدیل کر سکتے ہیں۔"
                        else "ShopKeeper supports full English and Urdu right-to-left layouts. You can switch anytime in Settings.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    listOf(
                        Triple("en", "English", "Left-to-Right business interface"),
                        Triple("ur", "اردو (Urdu)", "دائیں سے بائیں مکمل اردو انٹرفیس")
                    ).forEach { (code, title, subtitle) ->
                        val selected = languageCode == code
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("lang_option_$code")
                                .clickable {
                                    languageCode = code
                                    onLanguageChanged(code)
                                },
                            border = BorderStroke(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                            ),
                            colors = CardDefaults.cardColors(
                                containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.surface
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(title, style = MaterialTheme.typography.titleLarge)
                                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                RadioButton(selected = selected, onClick = {
                                    languageCode = code
                                    onLanguageChanged(code)
                                })
                            }
                        }
                    }
                }

                2 -> {
                    // Screen 3: Business Information
                    Text(
                        text = if (isUrdu) "کاروبار کی معلومات" else "Business Information",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .clickable {
                                    photoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (logoUri != null) {
                                AsyncImage(
                                    model = logoUri,
                                    contentDescription = "Business Logo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(Icons.Default.AddAPhoto, contentDescription = "Add Logo", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        Column {
                            Text(if (isUrdu) "کاروبار کا لوگو (اختیاری)" else "Business Logo (Optional)", style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (isUrdu) "انوائس پر ظاہر ہوگا" else "Appears on PDF invoices and header",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedTextField(
                        value = businessName,
                        onValueChange = { businessName = it },
                        label = { Text(if (isUrdu) "کاروبار کا نام *" else "Business Name *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("onboarding_business_name")
                    )
                    OutlinedTextField(
                        value = ownerName,
                        onValueChange = { ownerName = it },
                        label = { Text(if (isUrdu) "مالک کا نام" else "Owner Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("onboarding_owner_name")
                    )
                    OutlinedTextField(
                        value = category,
                        onValueChange = { category = it },
                        label = { Text(if (isUrdu) "کاروبار کی کیٹیگری" else "Business Category") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text(if (isUrdu) "فون نمبر" else "Phone Number") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        label = { Text(if (isUrdu) "کاروبار کا پتہ" else "Business Address") },
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(if (isUrdu) "کرنسی" else "Currency", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CURRENCY_OPTIONS.forEach { curr ->
                            FilterChip(
                                selected = currency == curr,
                                onClick = { currency = curr },
                                label = { Text(curr) }
                            )
                        }
                    }
                }

                3 -> {
                    // Screen 4: Select Business Type
                    Text(
                        text = if (isUrdu) "کاروبار کی قسم منتخب کریں" else "Select Business Type",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = if (isUrdu) "اس سے آپ کے لیے مناسب ماڈیولز ترتیب دینے میں مدد ملے گی۔"
                        else "We tailor default options (like Service Mode for salons & barbers) to your shop.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        BUSINESS_TYPES.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                pair.forEach { type ->
                                    val selected = businessType == type
                                    Card(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable {
                                                businessType = type
                                                if (type == "Barber shop" || type == "Beauty salon") {
                                                    selectedModules = selectedModules + "SERVICES"
                                                }
                                            },
                                        border = BorderStroke(
                                            if (selected) 2.dp else 1.dp,
                                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                        ),
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                            else MaterialTheme.colorScheme.surface
                                        )
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(type, style = MaterialTheme.typography.labelLarge)
                                            if (selected) {
                                                Icon(
                                                    Icons.Default.CheckCircle,
                                                    contentDescription = "Selected",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }

                4 -> {
                    // Screen 5: Preferred Features
                    Text(
                        text = if (isUrdu) "پسندیدہ خصوصیات" else "Preferred Features",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = if (isUrdu) "اپنے کاروبار کے مطابق فیچرز منتخب کریں۔"
                        else "Choose which modules to highlight. All core modules remain accessible anytime.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FEATURE_MODULES.forEach { (key, label) ->
                        val checked = key in selectedModules
                        BusinessCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                selectedModules = if (checked) selectedModules - key else selectedModules + key
                            }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        selectedModules = if (it) selectedModules + key else selectedModules - key
                                    }
                                )
                            }
                        }
                    }
                }

                5 -> {
                    // Screen 6: Optional PIN
                    Text(
                        text = if (isUrdu) "ایپ سیکیورٹی پن (اختیاری)" else "Set Optional App PIN",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = if (isUrdu)
                            "اپنے مالی ریکارڈ کی حفاظت کے لیے 4 ہندسوں کا پن سیٹ کریں۔ آپ اسے چھوڑ کر بعد میں بھی سیٹ کر سکتے ہیں۔"
                        else
                            "Protect your business ledger with a salted, securely hashed 4-digit PIN. Leave blank or tap Skip to open immediately.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) pinInput = it },
                        label = { Text(if (isUrdu) "4 ہندسوں کا پن" else "4-Digit PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("onboarding_pin_input")
                    )
                    OutlinedTextField(
                        value = pinConfirm,
                        onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) pinConfirm = it },
                        label = { Text(if (isUrdu) "پن کی تصدیق کریں" else "Confirm 4-Digit PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("onboarding_pin_confirm")
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            LoginLegalFooterLinks(isUrdu = isUrdu)
        }
    }
}
