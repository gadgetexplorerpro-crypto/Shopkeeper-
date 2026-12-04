package com.example.domain.billing

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.example.data.local.dao.BusinessSettingsDao
import com.example.data.local.entity.SubscriptionEntitlementEntity
import com.example.domain.accounting.SubscriptionPolicy
import com.example.domain.security.SecurityCryptoManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SubscriptionPlanOffer(
    val productId: String,
    val title: String,
    val formattedPrice: String,
    val billingPeriodLabel: String,
    val productDetails: ProductDetails?,
    val offerToken: String?
)

data class BillingUiState(
    val isConnected: Boolean = false,
    val isLoading: Boolean = false,
    val offers: List<SubscriptionPlanOffer> = defaultCatalogPlaceholders(),
    val statusMessage: String? = null,
    val errorMessage: String? = null
) {
    companion object {
        fun defaultCatalogPlaceholders(): List<SubscriptionPlanOffer> = listOf(
            SubscriptionPlanOffer(
                productId = SubscriptionPolicy.PRODUCT_ID_MONTHLY,
                title = "ShopKeeper Pro Monthly",
                formattedPrice = "PKR 499 / month",
                billingPeriodLabel = "Monthly",
                productDetails = null,
                offerToken = null
            ),
            SubscriptionPlanOffer(
                productId = SubscriptionPolicy.PRODUCT_ID_YEARLY,
                title = "ShopKeeper Pro Yearly",
                formattedPrice = "PKR 4,999 / year",
                billingPeriodLabel = "Yearly (Save 16%)",
                productDetails = null,
                offerToken = null
            )
        )
    }
}

/**
 * Real Google Play Billing integration for ShopKeeper Pro subscriptions.
 * - Never unlocks Pro without an authentic PURCHASED state returned by Google Play.
 * - Acknowledges purchases properly.
 * - Handles pending, canceled, expired, offline, and billing error states.
 * - Caches verified entitlement locally with a 7-day offline grace window so core operations never break offline.
 * - Note: Client-only Play Billing verification is not tamper-proof; production releases should add server-side Play Developer API receipt validation.
 */
class PlayBillingManager(
    private val context: Context,
    private val dao: BusinessSettingsDao
) : PurchasesUpdatedListener {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _billingState = MutableStateFlow(BillingUiState())
    val billingState: StateFlow<BillingUiState> = _billingState.asStateFlow()

    private val billingClient: BillingClient = BillingClient.newBuilder(context.applicationContext)
        .setListener(this)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder().enableOneTimeProducts().enablePrepaidPlans().build()
        )
        .build()

    fun startConnection() {
        if (billingClient.isReady) {
            queryProductDetails()
            queryExistingPurchases()
            return
        }
        _billingState.value = _billingState.value.copy(isLoading = true, errorMessage = null)
        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    _billingState.value = _billingState.value.copy(
                        isConnected = true,
                        isLoading = false,
                        errorMessage = null
                    )
                    queryProductDetails()
                    queryExistingPurchases()
                } else {
                    _billingState.value = _billingState.value.copy(
                        isConnected = false,
                        isLoading = false,
                        errorMessage = mapBillingError(result.responseCode)
                    )
                    markOfflineGraceIfApplicable()
                }
            }

            override fun onBillingServiceDisconnected() {
                _billingState.value = _billingState.value.copy(
                    isConnected = false,
                    isLoading = false,
                    statusMessage = "Google Play Billing disconnected. Offline access continues."
                )
            }
        })
    }

    fun queryProductDetails() {
        if (!billingClient.isReady) return
        val productList = listOf(
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(SubscriptionPolicy.PRODUCT_ID_MONTHLY)
                .setProductType(BillingClient.ProductType.SUBS)
                .build(),
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(SubscriptionPolicy.PRODUCT_ID_YEARLY)
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
        )
        val params = QueryProductDetailsParams.newBuilder().setProductList(productList).build()
        billingClient.queryProductDetailsAsync(params) { billingResult, queryProductDetailsResult ->
            val productDetailsList = queryProductDetailsResult.productDetailsList
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK && productDetailsList.isNotEmpty()) {
                val mapped = productDetailsList.map { details ->
                    val offer = details.subscriptionOfferDetails?.firstOrNull()
                    val phase = offer?.pricingPhases?.pricingPhaseList?.firstOrNull()
                    SubscriptionPlanOffer(
                        productId = details.productId,
                        title = details.name,
                        formattedPrice = phase?.formattedPrice
                            ?: if (details.productId == SubscriptionPolicy.PRODUCT_ID_YEARLY) "PKR 4,999" else "PKR 499",
                        billingPeriodLabel = if (details.productId == SubscriptionPolicy.PRODUCT_ID_YEARLY) "Yearly" else "Monthly",
                        productDetails = details,
                        offerToken = offer?.offerToken
                    )
                }.sortedBy { it.productId }
                _billingState.value = _billingState.value.copy(offers = mapped, errorMessage = null)
            } else if (billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
                _billingState.value = _billingState.value.copy(
                    errorMessage = mapBillingError(billingResult.responseCode)
                )
            }
        }
    }

    fun launchSubscriptionPurchase(activity: Activity, productId: String) {
        if (!billingClient.isReady) {
            _billingState.value = _billingState.value.copy(
                errorMessage = "Google Play Billing is currently unavailable. Connect to the internet and sign into Google Play to subscribe."
            )
            startConnection()
            return
        }
        val offer = _billingState.value.offers.firstOrNull { it.productId == productId }
        val details = offer?.productDetails
        val token = offer?.offerToken
        if (details == null || token == null) {
            _billingState.value = _billingState.value.copy(
                errorMessage = "Subscription product '$productId' is not configured in Play Console for this build yet. Real purchases require a published Play Console track."
            )
            return
        }

        val productDetailsParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
            .setOfferToken(token)
            .build()
        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productDetailsParams))
            .build()
        val result = billingClient.launchBillingFlow(activity, flowParams)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            _billingState.value = _billingState.value.copy(
                errorMessage = mapBillingError(result.responseCode)
            )
        }
    }

    fun queryExistingPurchases() {
        if (!billingClient.isReady) {
            _billingState.value = _billingState.value.copy(
                statusMessage = "Offline mode: using last verified local subscription status."
            )
            return
        }
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()
        billingClient.queryPurchasesAsync(params) { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                processPurchases(purchases, isRestore = true)
            } else {
                _billingState.value = _billingState.value.copy(
                    errorMessage = mapBillingError(result.responseCode)
                )
            }
        }
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: MutableList<Purchase>?) {
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                if (purchases != null) {
                    processPurchases(purchases, isRestore = false)
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                _billingState.value = _billingState.value.copy(
                    statusMessage = "Purchase canceled.",
                    errorMessage = null
                )
            }
            else -> {
                _billingState.value = _billingState.value.copy(
                    errorMessage = mapBillingError(billingResult.responseCode)
                )
            }
        }
    }

    private fun processPurchases(purchases: List<Purchase>, isRestore: Boolean) {
        scope.launch {
            val proPurchase = purchases.firstOrNull { p ->
                p.products.any {
                    it == SubscriptionPolicy.PRODUCT_ID_MONTHLY || it == SubscriptionPolicy.PRODUCT_ID_YEARLY
                }
            }
            val now = System.currentTimeMillis()
            if (proPurchase == null) {
                val existing = dao.getEntitlement()
                if (existing != null && existing.isPro) {
                    dao.upsertEntitlement(
                        existing.copy(
                            isPro = false,
                            status = "EXPIRED",
                            autoRenewing = false,
                            lastVerifiedMillis = now,
                            updatedAt = now
                        )
                    )
                }
                if (isRestore) {
                    _billingState.value = _billingState.value.copy(
                        statusMessage = "No active ShopKeeper Pro subscription found on this Google Play account.",
                        errorMessage = null
                    )
                }
                return@launch
            }

            val productId = proPurchase.products.firstOrNull().orEmpty()
            val tokenHash = SecurityCryptoManager.sha256Hex(proPurchase.purchaseToken.toByteArray(Charsets.UTF_8))

            when (proPurchase.purchaseState) {
                Purchase.PurchaseState.PURCHASED -> {
                    if (!proPurchase.isAcknowledged) {
                        val ackParams = AcknowledgePurchaseParams.newBuilder()
                            .setPurchaseToken(proPurchase.purchaseToken)
                            .build()
                        billingClient.acknowledgePurchase(ackParams) { ackResult ->
                            if (ackResult.responseCode == BillingClient.BillingResponseCode.OK) {
                                scope.launch {
                                    saveActiveEntitlement(productId, tokenHash, proPurchase.isAutoRenewing, now)
                                }
                            } else {
                                _billingState.value = _billingState.value.copy(
                                    errorMessage = "Purchase received but acknowledgement failed: ${mapBillingError(ackResult.responseCode)}"
                                )
                            }
                        }
                    } else {
                        saveActiveEntitlement(productId, tokenHash, proPurchase.isAutoRenewing, now)
                    }
                }
                Purchase.PurchaseState.PENDING -> {
                    dao.upsertEntitlement(
                        SubscriptionEntitlementEntity(
                            id = "primary",
                            isPro = false,
                            productId = productId,
                            purchaseTokenHash = tokenHash,
                            status = "PENDING",
                            lastVerifiedMillis = now,
                            autoRenewing = proPurchase.isAutoRenewing,
                            updatedAt = now
                        )
                    )
                    _billingState.value = _billingState.value.copy(
                        statusMessage = "Payment is pending confirmation from Google Play. Pro will unlock automatically once settled.",
                        errorMessage = null
                    )
                }
                else -> Unit
            }
        }
    }

    private suspend fun saveActiveEntitlement(
        productId: String,
        tokenHash: String,
        autoRenewing: Boolean,
        now: Long
    ) {
        val periodDuration = if (productId == SubscriptionPolicy.PRODUCT_ID_YEARLY) {
            365L * 24 * 60 * 60 * 1000
        } else {
            30L * 24 * 60 * 60 * 1000
        }
        dao.upsertEntitlement(
            SubscriptionEntitlementEntity(
                id = "primary",
                isPro = true,
                productId = productId,
                purchaseTokenHash = tokenHash,
                status = "ACTIVE",
                expiryTimeMillis = now + periodDuration,
                lastVerifiedMillis = now,
                autoRenewing = autoRenewing,
                updatedAt = now
            )
        )
        _billingState.value = _billingState.value.copy(
            statusMessage = "ShopKeeper Pro is active.",
            errorMessage = null
        )
    }

    private fun markOfflineGraceIfApplicable() {
        scope.launch {
            val existing = dao.getEntitlement() ?: return@launch
            val now = System.currentTimeMillis()
            if (existing.isPro && SubscriptionPolicy.isEffectivelyPro(existing, now)) {
                dao.upsertEntitlement(existing.copy(status = "GRACE_OFFLINE", updatedAt = now))
            }
        }
    }

    fun openPlaySubscriptionManagement(context: Context, productId: String? = null) {
        val url = if (!productId.isNullOrBlank()) {
            "https://play.google.com/store/account/subscriptions?sku=$productId&package=${context.packageName}"
        } else {
            "https://play.google.com/store/account/subscriptions"
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun mapBillingError(code: Int): String = when (code) {
        BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE,
        BillingClient.BillingResponseCode.NETWORK_ERROR ->
            "Internet connection unavailable. Core business features continue working offline."
        BillingClient.BillingResponseCode.BILLING_UNAVAILABLE ->
            "Google Play Billing is not available on this device."
        BillingClient.BillingResponseCode.ITEM_UNAVAILABLE ->
            "This subscription plan is currently unavailable on Google Play."
        BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED ->
            "You already own this subscription. Tap Restore Purchases."
        BillingClient.BillingResponseCode.USER_CANCELED ->
            "Purchase canceled."
        else -> "Google Play Billing returned code $code."
    }

    fun endConnection() {
        if (billingClient.isReady) {
            billingClient.endConnection()
        }
    }
}
