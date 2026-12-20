package com.clippull.app

import android.app.Activity
import android.content.Context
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

/**
 * One-time in-app purchase ("clippull_pro", the existing Play product id)
 * backed by Google Play Billing for VIDZORA Pro.
 *
 * The entitlement is cached locally so Pro stays active offline. If the app was
 * sideloaded (not installed from Google Play) Billing reports BILLING_UNAVAILABLE
 * and the UI shows a clear explanation instead of failing silently.
 */
object ProManager {
    const val PRODUCT_ID = "clippull_pro"
    private const val PREFS = "clippull_pro"
    private const val KEY_PRO = "pro_unlocked"

    private var appContext: Context? = null
    private var billingClient: BillingClient? = null
    private var productDetails: ProductDetails? = null
    private var initialized = false
    private var connecting = false
    private var ready = false
    private var setupError = "Google Play billing isn't ready yet."
    private var productQueryError = ""
    private var purchaseCallback: ((Boolean, String) -> Unit)? = null
    private val pendingActions = mutableListOf<Pair<() -> Unit, (String) -> Unit>>()

    fun isPro(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_PRO, false)

    private fun setPro(context: Context, value: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_PRO, value).apply()
    }

    fun init(context: Context) {
        if (initialized) return
        val app = context.applicationContext
        appContext = app
        initialized = true
        val listener = PurchasesUpdatedListener { result, purchases ->
            handlePurchasesUpdated(result, purchases)
        }
        val pendingParams = PendingPurchasesParams.newBuilder()
            .enableOneTimeProducts()
            .build()
        billingClient = BillingClient.newBuilder(app)
            .setListener(listener)
            .enablePendingPurchases(pendingParams)
            .build()
        connect()
    }

    private fun connect() {
        val client = billingClient ?: return
        if (ready || connecting) return
        connecting = true
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                connecting = false
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    ready = true
                    setupError = ""
                    val actions = pendingActions.toList()
                    pendingActions.clear()
                    actions.forEach { it.first() }
                    refreshPurchasesSilently()
                } else {
                    ready = false
                    setupError = billingMessage(billingResult)
                    val actions = pendingActions.toList()
                    pendingActions.clear()
                    actions.forEach { it.second(setupError) }
                }
            }

            override fun onBillingServiceDisconnected() {
                connecting = false
                ready = false
            }
        })
    }

    private fun whenReady(onReady: () -> Unit, onError: (String) -> Unit) {
        val app = appContext
        if (app == null) {
            onError("Billing isn't initialized.")
            return
        }
        if (billingClient == null) init(app)
        if (ready && billingClient?.isReady == true) {
            onReady()
            return
        }
        pendingActions.add(onReady to onError)
        if (!connecting) {
            if (billingClient?.isReady == true) {
                ready = true
                val actions = pendingActions.toList()
                pendingActions.clear()
                actions.forEach { it.first() }
            } else {
                connect()
            }
        }
    }

    private fun fetchProductDetails(onLoaded: (ProductDetails?) -> Unit) {
        val client = billingClient ?: run {
            onLoaded(null)
            return
        }
        val product = QueryProductDetailsParams.Product.newBuilder()
            .setProductId(PRODUCT_ID)
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(listOf(product))
            .build()
        client.queryProductDetailsAsync(params) { result, detailsList ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                productDetails = detailsList.firstOrNull { it.productId == PRODUCT_ID }
                productQueryError = ""
            } else {
                productQueryError = billingMessage(result)
                productDetails = null
            }
            onLoaded(productDetails)
        }
    }

    fun refreshPurchasesSilently() {
        val client = billingClient ?: return
        if (!ready || !client.isReady) return
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        client.queryPurchasesAsync(params) { result, purchases ->
            if (result.responseCode != BillingClient.BillingResponseCode.OK) return@queryPurchasesAsync
            val owned = purchases.firstOrNull { purchase ->
                purchase.products.contains(PRODUCT_ID) &&
                    purchase.purchaseState == Purchase.PurchaseState.PURCHASED
            }
            if (owned != null) {
                grantPurchase(owned)
            } else if (purchases.none { it.products.contains(PRODUCT_ID) }) {
                val app = appContext ?: return@queryPurchasesAsync
                if (isPro(app)) setPro(app, false)
            }
        }
    }

    /**
     * Queries the real Play Billing product so the Pro page can display the
     * localized price. Never invents a price when Play has no product yet.
     */
    fun loadPrice(callback: (String?, String?) -> Unit) {
        whenReady({
            val deliver = { details: ProductDetails? ->
                if (details == null) {
                    callback(
                        null,
                        productQueryError.ifBlank { "VIDZORA Pro isn't available in Google Play yet." },
                    )
                } else {
                    callback(details.oneTimePurchaseOfferDetails?.formattedPrice, null)
                }
            }
            if (productDetails != null) deliver(productDetails) else fetchProductDetails(deliver)
        }, { message ->
            callback(null, message)
        })
    }

    fun purchase(activity: Activity, callback: (Boolean, String) -> Unit) {
        if (isPro(activity)) {
            callback(true, "Pro is already active on this device.")
            return
        }
        if (purchaseCallback != null) {
            callback(false, "A purchase is already in progress.")
            return
        }
        purchaseCallback = callback
        whenReady({
            val launch = {
                val details = productDetails
                if (details == null) {
                    finishPurchase(false, productUnavailableMessage())
                } else {
                    launchBillingFlow(activity, details)
                }
            }
            if (productDetails == null) {
                fetchProductDetails { details ->
                    if (details == null) {
                        finishPurchase(false, productUnavailableMessage())
                    } else {
                        launchBillingFlow(activity, details)
                    }
                }
            } else {
                launch()
            }
        }, { message ->
            finishPurchase(false, message)
        })
    }

    private fun launchBillingFlow(activity: Activity, details: ProductDetails) {
        val client = billingClient
        if (client == null || !ready) {
            finishPurchase(false, "Google Play billing isn't ready. Try again in a moment.")
            return
        }
        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
            .build()
        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParams))
            .build()
        val result = try {
            client.launchBillingFlow(activity, flowParams)
        } catch (error: Exception) {
            finishPurchase(false, "Couldn't open Google Play billing: ${error.message ?: "unknown error"}")
            return
        }
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            finishPurchase(false, billingMessage(result))
        }
    }

    fun restore(context: Context, callback: (Boolean, String) -> Unit) {
        if (isPro(context)) {
            callback(true, "Pro is already active on this device.")
            return
        }
        whenReady({
            val client = billingClient
            if (client == null) {
                callback(false, "Google Play billing isn't available.")
                return@whenReady
            }
            val params = QueryPurchasesParams.newBuilder()
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
            client.queryPurchasesAsync(params) { result, purchases ->
                if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                    callback(false, billingMessage(result))
                    return@queryPurchasesAsync
                }
                val owned = purchases.firstOrNull { purchase ->
                    purchase.products.contains(PRODUCT_ID) &&
                        purchase.purchaseState == Purchase.PurchaseState.PURCHASED
                }
                if (owned != null) {
                    grantPurchase(owned)
                    callback(true, "VIDZORA Pro restored — ads are gone and HD/4K + batch downloads are unlocked.")
                } else {
                    callback(false, "No previous VIDZORA Pro purchase was found for this Google account.")
                }
            }
        }, { message ->
            callback(false, message)
        })
    }

    private fun grantPurchase(purchase: Purchase) {
        val ctx = appContext ?: return
        setPro(ctx, true)
        if (!purchase.isAcknowledged) {
            val params = AcknowledgePurchaseParams.newBuilder()
                .setPurchaseToken(purchase.purchaseToken)
                .build()
            billingClient?.acknowledgePurchase(params) { _ -> }
        }
    }

    private fun handlePurchasesUpdated(result: BillingResult, purchases: List<Purchase>?) {
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                var owned = false
                var pending = false
                purchases?.forEach { purchase ->
                    if (!purchase.products.contains(PRODUCT_ID)) return@forEach
                    when (purchase.purchaseState) {
                        Purchase.PurchaseState.PURCHASED -> {
                            grantPurchase(purchase)
                            owned = true
                        }
                        Purchase.PurchaseState.PENDING -> pending = true
                        else -> Unit
                    }
                }
                when {
                    owned -> finishPurchase(
                        true,
                        "VIDZORA Pro unlocked — ads removed, HD/4K and batch downloads enabled.",
                    )
                    pending -> finishPurchase(
                        false,
                        "Purchase is pending. Pro unlocks automatically after Google Play completes it.",
                    )
                    else -> finishPurchase(false, "Purchase finished, but VIDZORA Pro wasn't included.")
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> finishPurchase(false, "Purchase cancelled.")
            else -> finishPurchase(false, billingMessage(result))
        }
    }

    private fun finishPurchase(success: Boolean, message: String) {
        val callback = purchaseCallback
        purchaseCallback = null
        callback?.invoke(success, message)
    }

    private fun productUnavailableMessage(): String {
        if (productQueryError.isNotBlank()) return productQueryError
        return "VIDZORA Pro isn't available in Google Play yet. Check your connection and try again."
    }

    private fun billingMessage(result: BillingResult): String = when (result.responseCode) {
        BillingClient.BillingResponseCode.BILLING_UNAVAILABLE ->
            "Google Play billing isn't available on this device. Pro purchases need the Google Play version of VIDZORA."
        BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE,
        BillingClient.BillingResponseCode.SERVICE_DISCONNECTED,
        BillingClient.BillingResponseCode.SERVICE_TIMEOUT,
        -> "Google Play billing is unavailable right now. Check your connection and try again."
        BillingClient.BillingResponseCode.FEATURE_NOT_SUPPORTED ->
            "In-app purchases aren't supported on this device."
        BillingClient.BillingResponseCode.ITEM_UNAVAILABLE ->
            "VIDZORA Pro isn't set up in Google Play yet."
        BillingClient.BillingResponseCode.DEVELOPER_ERROR ->
            "Google Play billing reported a setup error. Please try again later."
        BillingClient.BillingResponseCode.NETWORK_ERROR ->
            "Network problem while contacting Google Play. Check your connection and try again."
        BillingClient.BillingResponseCode.USER_CANCELED -> "Purchase cancelled."
        BillingClient.BillingResponseCode.OK -> ""
        else -> result.debugMessage.ifBlank { "Google Play billing error (${result.responseCode})." }
    }
}
