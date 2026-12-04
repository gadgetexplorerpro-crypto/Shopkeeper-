package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp

object LegalComplianceUrls {
    const val GITHUB_PAGES_BASE = "https://gadgetexplorerpro.github.io/shopkeeper"
    const val PRIVACY_POLICY_URL = "$GITHUB_PAGES_BASE/privacy-policy.html"
    const val TERMS_CONDITIONS_URL = "$GITHUB_PAGES_BASE/terms.html"
    const val DELETE_ACCOUNT_URL = "$GITHUB_PAGES_BASE/delete-account.html"
    const val DELETE_DATA_URL = "$GITHUB_PAGES_BASE/delete-data.html"
    const val SUPPORT_EMAIL = "gadgetexplorerpro@gmail.com"

    fun copyUrlToClipboard(context: Context, label: String, url: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, url))
        Toast.makeText(context, "$label URL copied", Toast.LENGTH_SHORT).show()
    }

    fun openExternalUrl(context: Context, url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}

enum class LegalDocumentTab {
    PRIVACY, TERMS, DELETE_ACCOUNT_DATA
}

/**
 * Compact footer links shown on Login (PIN Lock) and Onboarding screens so users can view
 * Privacy Policy, Terms & Conditions, and Delete Account / Delete Data instructions before signing in.
 */
@Composable
fun LoginLegalFooterLinks(
    isUrdu: Boolean = false,
    onDeleteAccountAndData: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var activeTab by remember { mutableStateOf<LegalDocumentTab?>(null) }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = if (isUrdu) "جاری رکھ کر آپ ہماری شرائط اور پرائیویسی پالیسی سے اتفاق کرتے ہیں"
            else "By continuing, you agree to our Privacy Policy & Terms",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = { activeTab = LegalDocumentTab.PRIVACY },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.testTag("login_privacy_policy_btn")
            ) {
                Text(
                    text = if (isUrdu) "پرائیویسی پالیسی" else "Privacy Policy",
                    style = MaterialTheme.typography.labelMedium,
                    textDecoration = TextDecoration.Underline
                )
            }
            Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(
                onClick = { activeTab = LegalDocumentTab.TERMS },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.testTag("login_terms_btn")
            ) {
                Text(
                    text = if (isUrdu) "شرائط و ضوابط" else "Terms & Conditions",
                    style = MaterialTheme.typography.labelMedium,
                    textDecoration = TextDecoration.Underline
                )
            }
            Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(
                onClick = { activeTab = LegalDocumentTab.DELETE_ACCOUNT_DATA },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.testTag("login_delete_data_btn")
            ) {
                Text(
                    text = if (isUrdu) "ڈیٹا حذف کریں" else "Delete Data",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                    textDecoration = TextDecoration.Underline
                )
            }
        }
    }

    activeTab?.let { tab ->
        LegalDocumentDialog(
            initialTab = tab,
            onDismiss = { activeTab = null },
            onDeleteAccountAndData = onDeleteAccountAndData
        )
    }
}

@Composable
fun LegalDocumentDialog(
    initialTab: LegalDocumentTab,
    onDismiss: () -> Unit,
    onDeleteAccountAndData: (() -> Unit)? = null
) {
    val context = LocalContext.current
    var selectedTab by remember(initialTab) { mutableStateOf(initialTab) }
    var deleteConfirmationText by remember { mutableStateOf("") }
    var showConfirmWipeStep by remember { mutableStateOf(false) }

    val activeUrl = when (selectedTab) {
        LegalDocumentTab.PRIVACY -> LegalComplianceUrls.PRIVACY_POLICY_URL
        LegalDocumentTab.TERMS -> LegalComplianceUrls.TERMS_CONDITIONS_URL
        LegalDocumentTab.DELETE_ACCOUNT_DATA -> LegalComplianceUrls.DELETE_ACCOUNT_URL
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    when (selectedTab) {
                        LegalDocumentTab.PRIVACY -> "Privacy Policy"
                        LegalDocumentTab.TERMS -> "Terms & Conditions"
                        LegalDocumentTab.DELETE_ACCOUNT_DATA -> "Delete Account & Data"
                    },
                    style = MaterialTheme.typography.titleLarge
                )
                ScrollableTabRow(
                    selectedTabIndex = selectedTab.ordinal,
                    edgePadding = 0.dp
                ) {
                    Tab(
                        selected = selectedTab == LegalDocumentTab.PRIVACY,
                        onClick = { selectedTab = LegalDocumentTab.PRIVACY },
                        text = { Text("Privacy Policy") }
                    )
                    Tab(
                        selected = selectedTab == LegalDocumentTab.TERMS,
                        onClick = { selectedTab = LegalDocumentTab.TERMS },
                        text = { Text("Terms") }
                    )
                    Tab(
                        selected = selectedTab == LegalDocumentTab.DELETE_ACCOUNT_DATA,
                        onClick = { selectedTab = LegalDocumentTab.DELETE_ACCOUNT_DATA },
                        text = { Text("Delete Account/Data") }
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "GitHub Pages URL (Play Console):",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(activeUrl, style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { LegalComplianceUrls.copyUrlToClipboard(context, selectedTab.name, activeUrl) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Copy URL", style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = { LegalComplianceUrls.openExternalUrl(context, activeUrl) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Open Web URL", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }

                when (selectedTab) {
                    LegalDocumentTab.PRIVACY -> {
                        Text("Effective Date: December 4, 2026", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("1. 100% Local Offline Storage", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "ShopKeeper stores all business profiles, inventory, POS sales, purchases, expenses, customer/supplier Khata ledgers, and security PIN hashes exclusively on your device inside a local SQLite database. We never collect, upload, or sell your business records to external servers.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text("2. Permissions Used", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "• Camera (Optional): Used locally only when scanning product barcodes.\n• Biometrics (Optional): Used only if you enable biometric unlock for your 4-digit PIN.\n• Google Play Billing: Used strictly when you purchase or restore a ShopKeeper Pro subscription.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text("3. Backups & Data Control", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Encrypted backups (.skb), PDFs, and CSV exports are saved only to locations you choose. You can permanently wipe your business profile and all local data anytime in the Delete Account/Data tab.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    LegalDocumentTab.TERMS -> {
                        Text("Effective Date: December 4, 2026", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("1. Commercial Use & Offline Backups", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "ShopKeeper is provided as an offline small business management and bookkeeping tool. Because all data resides locally on your device, you are responsible for exporting and safeguarding regular encrypted backups.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text("2. Tax & Bookkeeping Verification", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Calculations for POS invoices, discounts, tax rates, Cost of Goods Sold (COGS), and Khata balances are provided to assist daily operations. Business owners remain responsible for verifying local tax compliance.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text("3. ShopKeeper Pro Subscriptions", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Optional ShopKeeper Pro subscriptions are billed through Google Play and auto-renew unless canceled at least 24 hours before the renewal date in Google Play Account Subscriptions.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    LegalDocumentTab.DELETE_ACCOUNT_DATA -> {
                        Text("Delete Account URL:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text(LegalComplianceUrls.DELETE_ACCOUNT_URL, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            IconButton(onClick = {
                                LegalComplianceUrls.copyUrlToClipboard(context, "Delete Account", LegalComplianceUrls.DELETE_ACCOUNT_URL)
                            }) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "Copy Delete Account URL", modifier = Modifier.size(18.dp))
                            }
                        }

                        Text("Delete Data URL:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text(LegalComplianceUrls.DELETE_DATA_URL, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            IconButton(onClick = {
                                LegalComplianceUrls.copyUrlToClipboard(context, "Delete Data", LegalComplianceUrls.DELETE_DATA_URL)
                            }) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "Copy Delete Data URL", modifier = Modifier.size(18.dp))
                            }
                        }

                        HorizontalDivider()
                        Text("Instant In-App Account & Data Deletion", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
                        Text(
                            "Deleting your account & data immediately and permanently erases your Business Profile, Staff Profiles, Security PIN, Products, POS Sales, Purchases, Expenses, and Customer/Supplier Khata Ledgers from this device (0-day retention).",
                            style = MaterialTheme.typography.bodySmall
                        )

                        if (onDeleteAccountAndData != null) {
                            if (!showConfirmWipeStep) {
                                Button(
                                    onClick = { showConfirmWipeStep = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                    modifier = Modifier.fillMaxWidth().testTag("initiate_delete_account_btn")
                                ) {
                                    Icon(Icons.Default.DeleteForever, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Delete Account & All Local Data")
                                }
                            } else {
                                OutlinedTextField(
                                    value = deleteConfirmationText,
                                    onValueChange = { deleteConfirmationText = it },
                                    label = { Text("Type DELETE to confirm permanent wipe") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("confirm_delete_input")
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = {
                                            showConfirmWipeStep = false
                                            deleteConfirmationText = ""
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Cancel")
                                    }
                                    Button(
                                        onClick = {
                                            onDeleteAccountAndData()
                                            onDismiss()
                                        },
                                        enabled = deleteConfirmationText.trim().equals("DELETE", ignoreCase = true),
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                        modifier = Modifier.weight(1f).testTag("execute_delete_account_btn")
                                    ) {
                                        Text("Wipe Now")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}
