package com.polotech.inboxpriorities

import android.app.Activity
import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import com.android.billingclient.api.ProductDetails
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class BillingViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("AuthPrefs", Context.MODE_PRIVATE)

    // Initialize state from local storage so it persists across sessions
    private val _isProUnlocked = MutableStateFlow(prefs.getBoolean("is_pro_unlocked", false))
    val isProUnlocked: StateFlow<Boolean> = _isProUnlocked.asStateFlow()

    private val _productPrice = MutableStateFlow("Loading...")
    val productPrice: StateFlow<String> = _productPrice.asStateFlow()

    private var cachedProductDetails: ProductDetails? = null

    private val billingManager = BillingManager(application) {
        // This callback triggers when a purchase is successfully acknowledged
        _isProUnlocked.value = true
        prefs.edit().putBoolean("is_pro_unlocked", true).apply()
        DiagnosticLogger.logBillingResult(
            action = "purchase",
            outcome = "PURCHASED_ACKNOWLEDGED"
        )
    }

    init {
        billingManager.startConnection {
            // Check if the user already bought it previously
            billingManager.checkExistingPurchases { hasPurchased ->
                _isProUnlocked.value = hasPurchased
                prefs.edit().putBoolean("is_pro_unlocked", hasPurchased).apply()
                DiagnosticLogger.logBillingResult(
                    action = "restore_check",
                    outcome = if (hasPurchased) "PRO_FOUND" else "NOT_PURCHASED"
                )
            }
            // Fetch the price from Google Play Console
            billingManager.queryProductDetails { details ->
                cachedProductDetails = details
                _productPrice.value = details?.oneTimePurchaseOfferDetails?.formattedPrice ?: "N/A"
            }
        }
    }

    fun buyPro(activity: Activity) {
        // 1. Check if the user already bought Pro previously
        billingManager.checkExistingPurchases { hasPurchased ->
            if (hasPurchased) {
                // Restore Pro state and update AuthPrefs so diagnostic headers match
                _isProUnlocked.value = true
                prefs.edit().putBoolean("is_pro_unlocked", true).apply()
                DiagnosticLogger.logBillingResult(
                    action = "buy_pro",
                    outcome = "RESTORED"
                )

                android.widget.Toast.makeText(
                    getApplication(),
                    "Pro tier restored!",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            } else {
                // 2. No purchase found: proceed with standard purchase flow
                val details = cachedProductDetails
                if (details != null) {
                    DiagnosticLogger.logBillingResult(
                        action = "buy_pro",
                        outcome = "LAUNCHED",
                        detail = "productId=${details.productId}"
                    )
                    billingManager.launchPurchaseFlow(activity, details)
                } else {
                    DiagnosticLogger.logBillingResult(
                        action = "buy_pro",
                        outcome = "ERROR_NO_PRODUCT_DETAILS"
                    )
                    android.widget.Toast.makeText(
                        getApplication(),
                        "Product details not loaded. Check Play Console SKU configuration.",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }
}