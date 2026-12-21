package com.polotech.inboxpriorities

import android.app.Activity
import android.content.Context
import android.util.Log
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

class BillingManager(
    context: Context,
    private val onPurchaseSuccess: () -> Unit
) : PurchasesUpdatedListener {

    private val billingClient = BillingClient.newBuilder(context)
        .setListener(this)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder().enableOneTimeProducts().build()
        )
        .build()

    fun startConnection(onConnected: () -> Unit) {
        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    DiagnosticLogger.logBillingResult(
                        action = "connect",
                        outcome = "OK"
                    )
                    onConnected()
                } else {
                    DiagnosticLogger.logBillingResult(
                        action = "connect",
                        outcome = "ERROR_${billingResult.responseCode}",
                        detail = billingResult.debugMessage
                    )
                }
            }

            override fun onBillingServiceDisconnected() {
                DiagnosticLogger.logBillingResult(
                    action = "connect",
                    outcome = "DISCONNECTED"
                )
            }
        })
    }

    fun queryProductDetails(onResult: (ProductDetails?) -> Unit) {
        val productId = "inbox_priorities_pro_lifetime"
        val productList = listOf(
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(productId)
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        )
        val params = QueryProductDetailsParams.newBuilder().setProductList(productList).build()

        billingClient.queryProductDetailsAsync(params) { billingResult, queryProductDetailsResult ->
            Log.d(
                "BillingManager",
                "queryProductDetails responseCode: ${billingResult.responseCode}, message: ${billingResult.debugMessage}"
            )

            val productDetailsList = queryProductDetailsResult.productDetailsList
            Log.d("BillingManager", "Found products count: ${productDetailsList?.size ?: 0}")

            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                val product = productDetailsList?.firstOrNull()
                DiagnosticLogger.logBillingResult(
                    action = "query_product",
                    outcome = if (product != null) "FOUND" else "NOT_FOUND",
                    detail = "productId=$productId, count=${productDetailsList?.size ?: 0}"
                )
                onResult(product)
            } else {
                DiagnosticLogger.logBillingResult(
                    action = "query_product",
                    outcome = "ERROR_${billingResult.responseCode}",
                    detail = billingResult.debugMessage
                )
                onResult(null)
            }
        }
    }

    fun launchPurchaseFlow(activity: Activity, productDetails: ProductDetails) {
        val productDetailsParamsList = listOf(
            BillingFlowParams.ProductDetailsParams.newBuilder()
                .setProductDetails(productDetails)
                .build()
        )
        val billingFlowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(productDetailsParamsList)
            .build()

        val result = billingClient.launchBillingFlow(activity, billingFlowParams)
        DiagnosticLogger.logBillingResult(
            action = "launch_flow",
            outcome = if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                "LAUNCHED"
            } else {
                "ERROR_${result.responseCode}"
            },
            detail = "productId=${productDetails.productId}, msg=${result.debugMessage}"
        )
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: List<Purchase>?) {
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                if (purchases.isNullOrEmpty()) {
                    DiagnosticLogger.logBillingResult(
                        action = "purchases_updated",
                        outcome = "EMPTY_LIST"
                    )
                    return
                }
                DiagnosticLogger.logBillingResult(
                    action = "purchases_updated",
                    outcome = "OK",
                    detail = "count=${purchases.size}"
                )
                for (purchase in purchases) {
                    handlePurchase(purchase)
                }
            }

            BillingClient.BillingResponseCode.USER_CANCELED -> {
                DiagnosticLogger.logBillingResult(
                    action = "purchases_updated",
                    outcome = "USER_CANCELED"
                )
            }

            else -> {
                DiagnosticLogger.logBillingResult(
                    action = "purchases_updated",
                    outcome = "ERROR_${billingResult.responseCode}",
                    detail = billingResult.debugMessage
                )
            }
        }
    }

    private fun handlePurchase(purchase: Purchase) {
        val productSummary = purchase.products.joinToString(",")
        when (purchase.purchaseState) {
            Purchase.PurchaseState.PURCHASED -> {
                if (!purchase.isAcknowledged) {
                    val acknowledgeParams = AcknowledgePurchaseParams.newBuilder()
                        .setPurchaseToken(purchase.purchaseToken)
                        .build()
                    billingClient.acknowledgePurchase(acknowledgeParams) { billingResult: BillingResult ->
                        if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                            DiagnosticLogger.logBillingResult(
                                action = "acknowledge",
                                outcome = "OK",
                                detail = "products=$productSummary"
                            )
                            onPurchaseSuccess()
                        } else {
                            DiagnosticLogger.logBillingResult(
                                action = "acknowledge",
                                outcome = "ERROR_${billingResult.responseCode}",
                                detail = "products=$productSummary, msg=${billingResult.debugMessage}"
                            )
                        }
                    }
                } else {
                    DiagnosticLogger.logBillingResult(
                        action = "purchase",
                        outcome = "ALREADY_ACKNOWLEDGED",
                        detail = "products=$productSummary"
                    )
                    onPurchaseSuccess()
                }
            }

            Purchase.PurchaseState.PENDING -> {
                DiagnosticLogger.logBillingResult(
                    action = "purchase",
                    outcome = "PENDING",
                    detail = "products=$productSummary"
                )
            }

            else -> {
                DiagnosticLogger.logBillingResult(
                    action = "purchase",
                    outcome = "STATE_${purchase.purchaseState}",
                    detail = "products=$productSummary"
                )
            }
        }
    }

    fun checkExistingPurchases(onChecked: (Boolean) -> Unit) {
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()

        billingClient.queryPurchasesAsync(params) { billingResult: BillingResult, purchases: List<Purchase> ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                val hasPurchased = purchases.any { purchase ->
                    purchase.products.contains("inbox_priorities_pro_lifetime") &&
                            purchase.purchaseState == Purchase.PurchaseState.PURCHASED
                }
                DiagnosticLogger.logBillingResult(
                    action = "query_purchases",
                    outcome = if (hasPurchased) "PRO_FOUND" else "NOT_FOUND",
                    detail = "totalPurchases=${purchases.size}"
                )
                onChecked(hasPurchased)
            } else {
                DiagnosticLogger.logBillingResult(
                    action = "query_purchases",
                    outcome = "ERROR_${billingResult.responseCode}",
                    detail = billingResult.debugMessage
                )
                onChecked(false)
            }
        }
    }
}
