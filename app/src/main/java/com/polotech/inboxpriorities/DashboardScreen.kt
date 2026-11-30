package com.polotech.inboxpriorities

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.polotech.inboxpriorities.utils.openEmailInbox

enum class EmailFilterTab { TODAY, TOTAL }

private fun getAppVersionLabel(context: Context): String {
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

private const val SUPPORT_EMAIL = "InboxPriorities@outlook.com"

private fun sendDiagnosticReportToSupport(
    context: Context,
    subjectDetail: String,
    reportBody: String
) {
    val subject = "Support Needed: $subjectDetail"
    val fullEmailBody = buildString {
        appendLine("Please describe what happened above the line below (and attach any helpful screenshots).")
        appendLine("Please do not alter the diagnostic report below.")
        appendLine()
        appendLine("--------------------------------------------------")
        appendLine()
        append(reportBody)
    }
    val mailtoUri = Uri.parse(
        "mailto:${Uri.encode(SUPPORT_EMAIL)}" +
                "?subject=${Uri.encode(subject)}" +
                "&body=${Uri.encode(fullEmailBody)}"
    )
    val emailIntent = Intent(Intent.ACTION_SENDTO, mailtoUri)
    try {
        context.startActivity(Intent.createChooser(emailIntent, "Send diagnostic report"))
    } catch (_: Exception) {
        Toast.makeText(
            context,
            "Diagnostic info copied. No email app found to open automatically.",
            Toast.LENGTH_LONG
        ).show()
    }
}

@Composable
fun ProviderBadge(provider: AccountProvider) {
    val isGmail = provider == AccountProvider.GMAIL
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (isGmail) Color(0xFFE8F5E9) else Color(0xFFE3F2FD)
    ) {
        Text(
            text = if (isGmail) "✉️ Gmail" else "📧 Outlook",
            style = MaterialTheme.typography.labelSmall,
            color = if (isGmail) Color(0xFF2E7D32) else Color(0xFF1565C0),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun DashboardScreen(
    viewModel: MainViewModel,
    billingViewModel: BillingViewModel = viewModel(),
    emails: List<Email>,
    rules: List<PriorityRule>,
    accounts: List<EmailAccount>,
    unreadCounts: Map<String, String>,
    unreadTodayCounts: Map<String, String>,
    contactPriority: String = "NONE"
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val appVersionLabel = remember(context) { getAppVersionLabel(context) }
    val googleAuthHelper = remember { GoogleAuthHelper(context) }
    val isLoading by viewModel.isLoading.collectAsState()
    val accountErrors by viewModel.accountErrors.collectAsState()
    val accountAuthNotices by viewModel.accountAuthNotices.collectAsState()

    val priorityUnreadMap by viewModel.priorityUnreadCounts.collectAsState()
    val priorityTodayMap by viewModel.priorityTodayCounts.collectAsState()
    val priorityEmailsByAccount by viewModel.todayPriorityEmailsByAccount.collectAsState()
    var expandedAccounts by remember { mutableStateOf(setOf<String>()) }
    var searchQuery by remember { mutableStateOf("") }

    // Collect Pro status and price from the BillingViewModel
    val isPro by billingViewModel.isProUnlocked.collectAsState()
    val price by billingViewModel.productPrice.collectAsState()
    val activity = LocalContext.current as? Activity

    val lifecycleOwner = LocalLifecycleOwner.current
    var hasContactsPermission by remember(context) {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_CONTACTS
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    fun refreshContactsPermission() {
        val previouslyGranted = hasContactsPermission
        val nowGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        hasContactsPermission = nowGranted

        if (!previouslyGranted && nowGranted) {
            viewModel.loadAllDefinedAccounts(context, force = true)
        }
    }

    // Runtime Permission Launcher for reading contacts
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasContactsPermission = isGranted
        if (isGranted) {
            Log.d("Permissions", "READ_CONTACTS permission granted")
            viewModel.loadAllDefinedAccounts(context, force = true)
        } else {
            Log.w("Permissions", "READ_CONTACTS permission denied")
        }
    }

    val requestContactsPermission: () -> Unit = {
        val currentGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        hasContactsPermission = currentGranted

        if (!currentGranted) {
            val shouldShowRationale = activity != null &&
                    ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.READ_CONTACTS)
            if (!shouldShowRationale && activity != null) {
                try {
                    val intent = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null)
                    )
                    context.startActivity(intent)
                } catch (e: Exception) {
                    Log.e("Permissions", "Failed to open app settings for contacts permission", e)
                    permissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                }
            } else {
                permissionLauncher.launch(Manifest.permission.READ_CONTACTS)
            }
        }
    }

    // Re-check READ_CONTACTS permission when returning to the screen (e.g., from App Settings)
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshContactsPermission()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Unified start of today timestamp helper
    val startOfTodayMillis = remember {
        val calendar = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        calendar.timeInMillis
    }

    // This will trigger whenever the accounts list changes
    LaunchedEffect(key1 = accounts) {
        if (accounts.isNotEmpty()) {
            viewModel.loadAllDefinedAccounts(context)
        }
    }

    // Re-sync accounts when contactPriority changes after initial composition
    var didInitContactPriority by remember { mutableStateOf(false) }
    LaunchedEffect(contactPriority) {
        if (!didInitContactPriority) {
            didInitContactPriority = true
        } else if (accounts.isNotEmpty()) {
            viewModel.loadAllDefinedAccounts(context, force = true)
        }
    }

    // 1. Filter accounts based on searchQuery matching nickname or email address
    val filteredAccounts = remember(accounts, searchQuery) {
        if (searchQuery.isBlank()) {
            accounts
        } else {
            accounts.filter { account ->
                account.nickname.contains(searchQuery, ignoreCase = true) ||
                        account.emailAddress.contains(searchQuery, ignoreCase = true)
            }
        }
    }

    // 2. Dynamic top summary calculations
    val hasActiveRules = rules.any { it.isEnabled }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // --- 1. TOP HEADER SECTION ---
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Line 1: "INBOX PRIORITIES" inside a styled Surface matching priority counts
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primary
                ) {
                    Text(
                        text = "INBOX PRIORITIES",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                // Line 2: "Free Tier" badge
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isPro) {
                        Color(0xFFE8F5E9)
                    } else {
                        Color(0xFFFFCDD2)
                    },
                    modifier = Modifier
                        .then(
                            if (!isPro && activity != null) {
                                Modifier.clickable { billingViewModel.buyPro(activity) }
                            } else {
                                Modifier
                            }
                        )
                ) {
                    Text(
                        text = if (isPro) "PRO Tier" else "Free Tier (Unlock Pro - $price)",
                        color = if (isPro) {
                            Color(0xFF2E7D32)
                        } else {
                            Color(0xFFB71C1C)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }

                // Line 3: "Dashboard" on left, Refresh icon on right
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Dashboard",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )

                    IconButton(
                        onClick = { viewModel.loadAllDefinedAccounts(context, force = true) },
                        enabled = !isLoading
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Refresh Dashboard",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        // --- CONTACTS PERMISSION NOTICE (PRO + ACTIVE CONTACTS RULE) ---
        if (isPro && contactPriority.uppercase() != "NONE" && !hasContactsPermission) {
            item(key = "contacts_permission_notice") {
                Surface(
                    color = Color(0xFFFFF3E0),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Contacts Permission Required",
                            color = Color(0xFFE65100),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Contacts priority is set to ${contactPriority.uppercase()}, but Contacts access is not granted.",
                            color = Color(0xFF4E342E),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Button(
                            onClick = requestContactsPermission,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "Grant Permission",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // --- 2. ACCOUNTS BREAKDOWN & INLINE ACCORDIONS ---
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Accounts",
                    style = MaterialTheme.typography.titleLarge
                )

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Search accounts...") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Search Icon"
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = "Clear Search"
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
            }
        }

        if (accounts.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = Color(0xFFFCE4EC)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                ) {
                    Text(
                        text = "No connected accounts. Please add an email account.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFF880E4F),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    )
                }
            }
        } else if (filteredAccounts.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No accounts match \"$searchQuery\"",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(filteredAccounts, key = { it.id }) { account ->
                val index = accounts.indexOfFirst { it.id == account.id }
                val accountEmails = priorityEmailsByAccount[account.emailAddress] ?: emptyList()
                val isExpanded = expandedAccounts.contains(account.emailAddress)
                val accountUnreadToday = unreadTodayCounts[account.emailAddress] ?: "0"
                val trueAccountTotal = unreadCounts[account.emailAddress] ?: "0"

                val accountPriorityToday = priorityTodayMap[account.emailAddress] ?: "0"
                val accountPriorityTotal = priorityUnreadMap[account.emailAddress] ?: "0"
                val numericPriorityTotal = accountPriorityTotal.toIntOrNull() ?: 0
                val hasPriority = numericPriorityTotal > 0

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val titleText = account.nickname.ifBlank { account.emailAddress }
                        val errorText = accountErrors[account.emailAddress]
                        val authNotice = accountAuthNotices[account.emailAddress]

                        val triggerAccountAuth: () -> Unit = {
                            if (account.provider == AccountProvider.OUTLOOK) {
                                MicrosoftAuthHelper.startLogin(context)
                            } else {
                                val authRequest = googleAuthHelper.createAuthorizationRequest(account.emailAddress)
                                googleAuthHelper.authClient.authorize(authRequest)
                                    .addOnSuccessListener { authorizationResult ->
                                        if (authorizationResult.accessToken != null) {
                                            val newToken = authorizationResult.accessToken!!
                                            viewModel.retryAccountAuth(account.emailAddress, newToken, context)
                                        }
                                    }
                                    .addOnFailureListener { e ->
                                        Log.e("Debug_Dashboard", "Failed to re-authorize Google account: ${account.emailAddress}", e)
                                    }
                            }
                        }

                        val hasRawContactsPermissionError = listOfNotNull(
                            authNotice?.title,
                            authNotice?.reason,
                            authNotice?.technicalDetail,
                            errorText
                        ).any { text ->
                            text.contains("READ_CONTACTS", ignoreCase = true) ||
                                    text.contains("ContactsProvider2", ignoreCase = true)
                        }
                        val showContactsPermissionError = hasRawContactsPermissionError &&
                                isPro &&
                                !contactPriority.equals("NONE", ignoreCase = true)

                        if (showContactsPermissionError) {
                            Surface(
                                color = Color(0xFFFFF3E0),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "No Contacts Permission",
                                        color = Color(0xFFE65100),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Grant Contacts permission above to prioritize emails from your contacts.",
                                        color = Color(0xFF4E342E),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        } else if (authNotice != null && !hasRawContactsPermissionError) {
                            var showDetails by remember(account.emailAddress, authNotice) { mutableStateOf(false) }
                            var sentToSupport by remember(account.emailAddress, authNotice) { mutableStateOf(false) }

                            Surface(
                                color = Color(0xFFFFF3E0),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { triggerAccountAuth() }
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = authNotice.title,
                                            color = Color(0xFFE65100),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            imageVector = Icons.Default.Refresh,
                                            contentDescription = "Fix Authentication",
                                            tint = Color(0xFFE65100),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }

                                    Text(
                                        text = authNotice.reason,
                                        color = Color(0xFF4E342E),
                                        style = MaterialTheme.typography.bodySmall
                                    )

                                    Text(
                                        text = authNotice.howToFix,
                                        color = Color(0xFFBF360C),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium
                                    )

                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        TextButton(
                                            onClick = {
                                                val report = DiagnosticLogger.buildReport(
                                                    appVersion = appVersionLabel,
                                                    activeNoticeSummary = "${authNotice.title} — ${authNotice.technicalDetail ?: authNotice.reason}",
                                                    context = context
                                                )
                                                clipboardManager.setText(AnnotatedString(report))

                                                val subjectReason = authNotice.reason.lineSequence().firstOrNull()?.take(80)
                                                    ?: authNotice.title
                                                sendDiagnosticReportToSupport(
                                                    context = context,
                                                    subjectDetail = subjectReason,
                                                    reportBody = report
                                                )
                                                sentToSupport = true
                                            },
                                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp)
                                        ) {
                                            Text(if (sentToSupport) "Sent!" else "Send to support")
                                        }

                                        if (!authNotice.technicalDetail.isNullOrBlank()) {
                                            TextButton(
                                                onClick = { showDetails = !showDetails },
                                                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp)
                                            ) {
                                                Text(if (showDetails) "Hide details" else "Technical details")
                                            }
                                        }
                                    }

                                    if (showDetails && !authNotice.technicalDetail.isNullOrBlank()) {
                                        Text(
                                            text = authNotice.technicalDetail,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontFamily = FontFamily.Monospace,
                                            modifier = Modifier.padding(top = 4.dp)
                                        )
                                    }
                                }
                            }
                        } else if (errorText != null && !hasRawContactsPermissionError) {
                            Surface(
                                color = Color(0xFFFFCDD2),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { triggerAccountAuth() }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Tap to Sign-in!",
                                        color = Color(0xFFB71C1C),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Retry Sign-in",
                                        tint = Color(0xFFB71C1C),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        // Line 1: Account Name/Nickname + Provider Badge
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = titleText,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )

                            ProviderBadge(provider = account.provider)
                        }

                        // Line 2: Email Address + Reorder Controls
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (account.nickname.isNotBlank()) account.emailAddress else "Email account",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )

                            // Reordering controls (Move Up / Move Down with a Drag Handle)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Menu,
                                    contentDescription = "Drag Handle",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.size(20.dp)
                                )

                                Column {
                                    IconButton(
                                        onClick = {
                                            if (index > 0) {
                                                val mutableList = accounts.toMutableList()
                                                val item = mutableList.removeAt(index)
                                                mutableList.add(index - 1, item)
                                                viewModel.updateAccountOrder(mutableList)
                                            }
                                        },
                                        enabled = index > 0,
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Text("▲", fontSize = 12.sp, color = if (index > 0) MaterialTheme.colorScheme.primary else Color.Gray)
                                    }
                                    IconButton(
                                        onClick = {
                                            if (index < accounts.size - 1) {
                                                val mutableList = accounts.toMutableList()
                                                val item = mutableList.removeAt(index)
                                                mutableList.add(index + 1, item)
                                                viewModel.updateAccountOrder(mutableList)
                                            }
                                        },
                                        enabled = index < accounts.size - 1,
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Text("▼", fontSize = 12.sp, color = if (index < accounts.size - 1) MaterialTheme.colorScheme.primary else Color.Gray)
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = if (hasPriority) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                modifier = Modifier.then(
                                    if (hasPriority) {
                                        Modifier.clickable {
                                            expandedAccounts = if (isExpanded) {
                                                expandedAccounts - account.emailAddress
                                            } else {
                                                expandedAccounts + account.emailAddress
                                            }
                                        }
                                    } else Modifier
                                )
                            ) {
                                val badgeText = when {
                                    !hasPriority -> "No priorities"
                                    accountPriorityToday == accountPriorityTotal -> "$accountPriorityToday priority"
                                    else -> "$accountPriorityToday today · $accountPriorityTotal total priority"
                                }

                                Text(
                                    text = badgeText,
                                    color = if (hasPriority) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }

                            if (hasPriority) {
                                Box(
                                    modifier = Modifier
                                        .clickable {
                                            expandedAccounts = if (isExpanded) {
                                                expandedAccounts - account.emailAddress
                                            } else {
                                                expandedAccounts + account.emailAddress
                                            }
                                        }
                                        .padding(8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (isExpanded) "▲" else "▼",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "$accountUnreadToday today ·",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (isLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(12.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    Text(
                                        text = "$trueAccountTotal total unread",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            IconButton(
                                onClick = { openEmailInbox(context, account.emailAddress) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Email,
                                    contentDescription = "Open Email Inbox",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        if (isExpanded && accountEmails.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            HorizontalDivider()
                            Spacer(modifier = Modifier.height(8.dp))

                            var selectedTab by remember(accountEmails) {
                                val todayCount = accountEmails.count { it.timestamp >= startOfTodayMillis }
                                if (todayCount == 0 && accountEmails.isNotEmpty()) {
                                    mutableStateOf(EmailFilterTab.TOTAL)
                                } else {
                                    mutableStateOf(EmailFilterTab.TODAY)
                                }
                            }

                            val displayedEmails = remember(accountEmails, selectedTab) {
                                when (selectedTab) {
                                    EmailFilterTab.TODAY -> accountEmails.filter { it.timestamp >= startOfTodayMillis }
                                    EmailFilterTab.TOTAL -> accountEmails
                                }
                            }

                            SingleChoiceSegmentedButtonRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 12.dp)
                            ) {
                                SegmentedButton(
                                    selected = selectedTab == EmailFilterTab.TODAY,
                                    onClick = { selectedTab = EmailFilterTab.TODAY },
                                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                                ) {
                                    Text("Today ($accountPriorityToday)")
                                }
                                SegmentedButton(
                                    selected = selectedTab == EmailFilterTab.TOTAL,
                                    onClick = { selectedTab = EmailFilterTab.TOTAL },
                                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                                ) {
                                    Text("Total (${accountEmails.size})")
                                }
                            }

                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                displayedEmails.forEach { email ->
                                    EmailCard(
                                        email = email,
                                        onClick = { openEmailInbox(context, account.emailAddress) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (!hasActiveRules && contactPriority.uppercase() == "NONE") {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = Color(0xFFFCE4EC)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                ) {
                    Text(
                        text = "No active priority rules. Please add or enable priority rule(s).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFF880E4F),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun EmailCard(email: Email, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = email.sender,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = email.subject,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = email.body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Email,
                    contentDescription = "Email Icon",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )

                if (email.priorityLevel != PriorityLevel.NONE) {
                    PriorityBadge(priorityLevel = email.priorityLevel)
                }
            }
        }
    }
}
