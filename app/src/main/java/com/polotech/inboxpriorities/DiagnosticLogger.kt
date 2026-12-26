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
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class DiagnosticEvent(
    val timestamp: String,
    val account: String,
    val operation: String,
    val errorType: String,
    val message: String
)

data class CountedEmailLogEntry(
    val recordedAt: String,
    val account: String,
    val sender: String,
    val subject: String,
    val emailTimestamp: String,
    val isToday: Boolean,
    val priorityLevel: String,
    val matchedRule: String?
)

data class UnreadSampleLogEntry(
    val recordedAt: String,
    val account: String,
    val sender: String,
    val subject: String,
    val emailTimestamp: String,
    val isToday: Boolean,
    val priorityLevel: String,
    val matchedRule: String?
)

object DiagnosticLogger {
    private const val MAX_EVENTS = 30
    private const val MAX_COUNTED_EMAILS = 100
    private const val MAX_UNREAD_SAMPLES = 100
    private const val LOG_TAG = "InboxPrioritiesDiag"
    private const val PREFS_NAME = "AuthPrefs"
    private const val PREF_LOG_COUNTED_EMAILS = "log_counted_emails_enabled"

    private val events = ArrayDeque<DiagnosticEvent>()
    private val countedEmails = ArrayDeque<CountedEmailLogEntry>()
    private val unreadSamples = ArrayDeque<UnreadSampleLogEntry>()
    private val timeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    private val _countedEmailLoggingEnabled = MutableStateFlow(false)
    val countedEmailLoggingEnabled: StateFlow<Boolean> = _countedEmailLoggingEnabled.asStateFlow()

    // Add known R8-minified names -> readable class names here as you spot them in logs.
    private val minifiedNameMap: Map<String, String> = mapOf(
        "lg" to "AuthExpiredException"
        // "mg" to "AuthExpiredException"
    )

    fun initPrefs(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _countedEmailLoggingEnabled.value = prefs.getBoolean(PREF_LOG_COUNTED_EMAILS, false)
    }

    fun isCountedEmailLoggingEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean(PREF_LOG_COUNTED_EMAILS, false)
        if (_countedEmailLoggingEnabled.value != enabled) {
            _countedEmailLoggingEnabled.value = enabled
        }
        return enabled
    }

    @Synchronized
    fun setCountedEmailLoggingEnabled(context: Context, enabled: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(PREF_LOG_COUNTED_EMAILS, enabled).apply()
        _countedEmailLoggingEnabled.value = enabled
        if (!enabled) {
            countedEmails.clear()
            unreadSamples.clear()
        }
        record(
            account = "diagnostics",
            operation = "toggle_counted_email_logging",
            errorType = "INFO",
            message = "enabled=$enabled"
        )
    }

    @Synchronized
    fun logCountedEmail(
        context: Context,
        account: String,
        sender: String,
        subject: String,
        timestampMillis: Long,
        isToday: Boolean,
        priorityLevel: PriorityLevel,
        matchedRule: String? = null
    ) {
        if (!isCountedEmailLoggingEnabled(context)) return

        val nowStr = LocalDateTime.now().format(timeFormatter)
        val emailTimeStr = formatEmailTimestamp(timestampMillis)

        if (countedEmails.size >= MAX_COUNTED_EMAILS) {
            countedEmails.removeFirst()
        }

        val cleanSender = sender.replace(Regex("[\\r\\n]+"), " ").take(120)
        val cleanSubject = subject.replace(Regex("[\\r\\n]+"), " ").take(160)
        val cleanRule = matchedRule?.replace(Regex("[\\r\\n]+"), " ")?.take(80)

        countedEmails.addLast(
            CountedEmailLogEntry(
                recordedAt = nowStr,
                account = account,
                sender = cleanSender,
                subject = cleanSubject,
                emailTimestamp = emailTimeStr,
                isToday = isToday,
                priorityLevel = priorityLevel.name,
                matchedRule = cleanRule
            )
        )
    }

    @Synchronized
    fun logUnreadSample(
        context: Context,
        account: String,
        sender: String,
        subject: String,
        timestampMillis: Long,
        isToday: Boolean,
        priorityLevel: PriorityLevel,
        matchedRule: String? = null
    ) {
        if (!isCountedEmailLoggingEnabled(context)) return

        val nowStr = LocalDateTime.now().format(timeFormatter)
        val emailTimeStr = formatEmailTimestamp(timestampMillis)

        if (unreadSamples.size >= MAX_UNREAD_SAMPLES) {
            unreadSamples.removeFirst()
        }

        val cleanSender = sender.replace(Regex("[\\r\\n]+"), " ").take(120)
        val cleanSubject = subject.replace(Regex("[\\r\\n]+"), " ").take(160)
        val cleanRule = matchedRule?.replace(Regex("[\\r\\n]+"), " ")?.take(80)

        unreadSamples.addLast(
            UnreadSampleLogEntry(
                recordedAt = nowStr,
                account = account,
                sender = cleanSender,
                subject = cleanSubject,
                emailTimestamp = emailTimeStr,
                isToday = isToday,
                priorityLevel = priorityLevel.name,
                matchedRule = cleanRule
            )
        )
    }

    private fun formatEmailTimestamp(timestampMillis: Long): String {
        return if (timestampMillis > 0L) {
            Instant.ofEpochMilli(timestampMillis)
                .atZone(ZoneId.systemDefault())
                .toLocalDateTime()
                .format(timeFormatter)
        } else {
            "unknown"
        }
    }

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
        countedEmails.clear()
        unreadSamples.clear()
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
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val tier = if (prefs.getBoolean("is_pro_unlocked", false)) "Pro" else "Free"
        val emailLoggingEnabled = prefs.getBoolean(PREF_LOG_COUNTED_EMAILS, false)
        val sb = StringBuilder()
        sb.appendLine("App Version: $appVersion")
        sb.appendLine("Android: ${Build.VERSION.RELEASE} (API${Build.VERSION.SDK_INT})")
        sb.appendLine("Device: ${Build.MANUFACTURER}${Build.MODEL}")
        sb.appendLine("Network: ${getNetworkSummary(context)}")
        sb.appendLine("Tier: $tier")
        sb.appendLine("Log Counted Emails: ${if (emailLoggingEnabled) "ON" else "OFF"}")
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
            sb.appendLine("Android: ${Build.VERSION.RELEASE} (API${Build.VERSION.SDK_INT})")
            sb.appendLine("Device: ${Build.MANUFACTURER}${Build.MODEL}")
        }
        if (!activeNoticeSummary.isNullOrBlank()) {
            sb.appendLine("Active Notice: $activeNoticeSummary")
        }
        sb.appendLine("--- Recent Events (${events.size}) ---")
        events.reversed().forEach { e ->
            sb.appendLine("[${e.timestamp}] ${e.account} | ${e.operation} | ${e.errorType}: ${e.message}")
        }
        if (countedEmails.isNotEmpty()) {
            sb.appendLine("--- Counted Emails Debug (${countedEmails.size}) ---")
            countedEmails.forEach { entry ->
                val rulePart = entry.matchedRule?.let { " rule=$it" } ?: ""
                sb.appendLine(
                    "[${entry.emailTimestamp}] ${entry.account} | ${entry.priorityLevel} | today=${entry.isToday}$rulePart | from=${entry.sender} | subj=${entry.subject}"                )
            }
        }
        if (unreadSamples.isNotEmpty()) {
            sb.appendLine("--- Unread Sample Debug (${unreadSamples.size}) ---")
            unreadSamples.forEach { entry ->
                val rulePart = entry.matchedRule?.let { " rule=$it" } ?: ""
                sb.appendLine(
                    "[${entry.emailTimestamp}] ${entry.account} | ${entry.priorityLevel} | today=${entry.isToday}$rulePart | from=${entry.sender} | subj=${entry.subject}"                )
            }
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