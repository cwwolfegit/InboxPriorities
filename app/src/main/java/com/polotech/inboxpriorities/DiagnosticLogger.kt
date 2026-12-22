package com.polotech.inboxpriorities

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Log
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException

data class DiagnosticEvent(
    val timestamp: String,
    val account: String,
    val operation: String,
    val errorType: String,
    val message: String
)

object DiagnosticLogger {
    private const val MAX_EVENTS = 30
    private const val LOG_TAG = "InboxPrioritiesDiag"
    private val events = ArrayDeque<DiagnosticEvent>()
    private val timeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    // Add known R8-minified names -> readable class names here as you spot them in logs.
    private val minifiedNameMap: Map<String, String> = mapOf(
        "lg" to "AuthExpiredException"
        // "mg" to "AuthExpiredException"
    )

    fun logUpgradeToProClicked(screen: String) {
        record(
            account = "billing",
            operation = "upgrade_to_pro_clicked",
            errorType = "INFO",
            message = "screen=$screen"
        )
    }

    fun logBillingResult(
        action: String,
        outcome: String,
        detail: String? = null
    ) {
        val message = if (detail.isNullOrBlank()) {
            "action=$action, outcome=$outcome"
        } else {
            "action=$action, outcome=$outcome, detail=$detail"
        }
        val level = if (outcome.startsWith("ERROR") || outcome == "FAILED") "WARN" else "INFO"
        record(
            account = "billing",
            operation = "billing_result",
            errorType = level,
            message = message
        )
    }

    fun logAuthEvent(
        provider: String,
        account: String,
        step: String,
        outcome: String,
        detail: String? = null,
        throwable: Throwable? = null
    ) {
        val safeAccount = account.ifBlank { "unknown" }
        val message = buildString {
            append("provider=$provider, step=$step, outcome=$outcome")
            if (!detail.isNullOrBlank()) {
                append(", detail=$detail")
            }
        }
        val errorType = when {
            throwable != null -> formatErrorType(throwable)
            outcome.startsWith("ERROR") || outcome == "FAILED" -> "AUTH_ERROR"
            outcome == "CANCELLED" -> "CANCELLED"
            else -> "INFO"
        }
        record(
            account = safeAccount,
            operation = "auth_$step",
            errorType = errorType,
            message = message
        )
    }

    fun logAccountAction(
        action: String,
        account: String,
        outcome: String,
        detail: String? = null,
        throwable: Throwable? = null
    ) {
        val safeAccount = account.ifBlank { "unknown" }
        val message = buildString {
            append("action=$action, outcome=$outcome")
            if (!detail.isNullOrBlank()) {
                append(", detail=$detail")
            }
        }
        val errorType = when {
            throwable != null -> formatErrorType(throwable)
            outcome.startsWith("ERROR") || outcome == "FAILED" -> "CRUD_ERROR"
            else -> "INFO"
        }
        record(
            account = safeAccount,
            operation = "account_$action",
            errorType = errorType,
            message = message
        )
    }

    // Maps runtime exception types to readable names so R8-minified class names
    // (such as "mg") are still identifiable in diagnostic reports.
    fun formatErrorType(throwable: Throwable): String {
        return when (throwable) {
            is CancellationException -> "CancellationException"
            is UnknownHostException -> "UnknownHostException"
            is SocketTimeoutException -> "SocketTimeoutException"
            is ConnectException -> "ConnectException"
            is SSLException -> "SSLException"
            is IOException -> "IOException"
            else -> {
                val rawName = throwable.javaClass.simpleName
                val mappedName = minifiedNameMap[rawName]
                val cause = throwable.cause
                when {
                    mappedName != null -> mappedName
                    rawName.isBlank() -> "AnonymousException"
                    rawName.length <= 2 && cause != null -> formatErrorType(cause)
                    else -> rawName
                }
            }
        }
    }

    @Synchronized
    fun record(
        account: String,
        operation: String,
        errorType: String,
        message: String
    ) {
        val timestamp = LocalDateTime.now().format(timeFormatter)
        if (events.size >= MAX_EVENTS) {
            events.removeFirst()
        }
        val event = DiagnosticEvent(
            timestamp = timestamp,
            account = account,
            operation = operation,
            errorType = errorType,
            message = message
        )
        events.addLast(event)

        val logLine = "[$timestamp] $account | $operation | $errorType: $message"
        if (errorType == "INFO") {
            Log.d(LOG_TAG, logLine)
        } else {
            Log.w(LOG_TAG, logLine)
        }
    }

    // Optional overload so callers with a Throwable can pass it directly
    fun record(
        account: String,
        operation: String,
        throwable: Throwable,
        message: String
    ) {
        val detail = throwable.message?.takeIf { it.isNotBlank() }
        val fullMessage = if (detail != null) "$message ($detail)" else message
        record(
            account = account,
            operation = operation,
            errorType = formatErrorType(throwable),
            message = fullMessage
        )
    }

    @Synchronized
    fun clearEvents() {
        events.clear()
    }

    fun getAppVersionLabel(context: Context): String {
        return try {
            val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            val versionName = packageInfo.versionName ?: "unknown"
            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                packageInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                packageInfo.versionCode.toLong()
            }
            "$versionName ($versionCode)"
        } catch (_: Exception) {
            "unknown"
        }
    }

    fun getNetworkSummary(context: Context): String {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return "Unknown"
            val network = cm.activeNetwork ?: return "Offline"
            val caps = cm.getNetworkCapabilities(network) ?: return "Offline"
            val transports = buildList {
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add("Wi-Fi")
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add("Cellular")
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) add("Ethernet")
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add("VPN")
            }
            if (transports.isEmpty()) "Connected (Other)" else transports.joinToString(" + ")
        } catch (_: Exception) {
            "Unknown"
        }
    }

    fun buildEnvironmentHeader(
        context: Context,
        appVersion: String = getAppVersionLabel(context)
    ): String {
        val prefs = context.getSharedPreferences("AuthPrefs", Context.MODE_PRIVATE)
        val tier = if (prefs.getBoolean("is_pro_unlocked", false)) "Pro" else "Free"
        val sb = StringBuilder()
        sb.appendLine("App Version: $appVersion")
        sb.appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        sb.appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
        sb.appendLine("Network: ${getNetworkSummary(context)}")
        sb.appendLine("Tier: $tier")
        return sb.toString().trimEnd()
    }

    @Synchronized
    fun buildReport(
        appVersion: String,
        activeNoticeSummary: String? = null,
        context: Context? = null
    ): String {
        val sb = StringBuilder()
        sb.appendLine("=== Inbox Priorities Diagnostic Report ===")
        if (context != null) {
            sb.appendLine(buildEnvironmentHeader(context, appVersion))
        } else {
            sb.appendLine("App Version: $appVersion")
            sb.appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            sb.appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
        }
        if (!activeNoticeSummary.isNullOrBlank()) {
            sb.appendLine("Active Notice: $activeNoticeSummary")
        }
        sb.appendLine("--- Recent Events (${events.size}) ---")
        events.reversed().forEach { e ->
            sb.appendLine("[${e.timestamp}] ${e.account} | ${e.operation} | ${e.errorType}: ${e.message}")
        }
        return sb.toString()
    }

    @Synchronized
    fun buildHelpSupportEmailBody(context: Context): String {
        val appVersion = getAppVersionLabel(context)
        val sb = StringBuilder()
        sb.appendLine("Please describe your question or issue above the line below and attach any helpful screenshots.")
        sb.appendLine("Do not alter or delete the diagnostic log below.")
        sb.appendLine()
        sb.appendLine("--------------------------------------------------")
        sb.appendLine()
        sb.append(buildReport(appVersion = appVersion, context = context))
        return sb.toString()
    }
}