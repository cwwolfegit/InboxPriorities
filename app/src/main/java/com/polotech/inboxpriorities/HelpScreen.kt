package com.polotech.inboxpriorities

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private const val HELP_SUPPORT_EMAIL = "InboxPriorities@outlook.com"

data class FaqItem(val question: String, val answer: String)

val faqList = listOf(
    FaqItem(
        question = "Q: How does Inbox Priorities handle my credentials and email data securely?",
        answer = "A: Inbox Priorities uses OAuth authentication directly with supported providers—never storing your account passwords—while managing OAuth access/refresh tokens on-device for syncing. Email headers and snippets are evaluated for your dashboard without storing or selling your email contents on external servers."
    ),
    FaqItem(
        question = "Q: What permissions does Inbox Priorities require to access my email?",
        answer = "A: Inbox Priorities requests only the scoped/read-only OAuth permissions needed to retrieve unread message headers, snippets, and counts for your dashboard. It cannot delete, send, or alter your emails."
    ),
    FaqItem(
        question = "Q: Are my custom rules, sorting preferences, and app settings stored securely?",
        answer = "A: Yes. Your custom priority rules, filters, account card order, and dashboard preferences are saved locally on your device and persisted across restarts."
    ),
    FaqItem(
        question = "Q: Is there a limit to the number of unread emails that Inbox Priorities checks?",
        answer = "A: Yes. For Gmail Primary unread counts, Inbox Priorities checks up to 200 threads (showing a '+' indicator if more pages exist) and fetches up to 50 recent messages per sync to evaluate priority rules."
    ),
    FaqItem(
        question = "Q: How many email accounts and priority rules can I add?",
        answer = "A: The Free tier supports one email account and one priority rule. Upgrading to the Pro tier removes both limits. Manage accounts under \"Accounts\" and rules under \"Rules\" (where you can edit, delete, or toggle rules active/inactive)."
    ),
    FaqItem(
        question = "Q: How do priority rules work?",
        answer = "A: Rules match against the sender address or subject line using your match pattern. Matching emails are assigned and counted at their priority level; non-matching emails are not counted as priority items."
    ),
    FaqItem(
        question = "Q: What happens if my email sign-in or session expires?",
        answer = "A: Inbox Priorities attempts silent token refresh in the background where supported, and prompts you to re-authenticate in account settings if a session expires or is revoked."
    ),
    FaqItem(
        question = "Q: How do I view priority emails and open my inbox from the dashboard?",
        answer = "A: Expand an account card on the dashboard to review matched priority items, or tap the envelope icon to launch your native mail app (such as Gmail or Outlook). Even if an in-app sync token has expired, the envelope still acts as a shortcut to your mail client; Android may still require switching to the specific account inside that app."
    ),
    FaqItem(
        question = "Q: Can I reply to emails directly inside Inbox Priorities?",
        answer = "A: No. Inbox Priorities is a read-focused dashboard and hands off reading, replying, and inbox management to your native email app."
    ),
    FaqItem(
        question = "Q: What email providers are supported, and can I use both?",
        answer = "A: Gmail and Outlook are supported. You can use both accounts in Inbox Priorities, and either configure a Unified Inbox in your preferred mail app or clear default app associations under Android Settings > Apps > [App Name] > Open by default to choose which client opens."
    ),
    FaqItem(
        question = "Q: What are the minimum system requirements?",
        answer = "A: Android 8.0 (API level 26) or higher, a physical smartphone with at least 2 GB of RAM, and an active internet connection."
    ),
    FaqItem(
        question = "Q: Why don't my Inbox Priorities unread Gmail counts match my main web inbox count?",
        answer = "A: Inbox Priorities focuses on your Primary inbox tab (category:primary) to filter out promotional, social, and update clutter, whereas web Gmail can reflect unread mail across tabs. Note that Gmail's count can also be an approximate estimate, so you may occasionally see a small count mismatch even when a search returns no Primary messages. To check what Inbox Priorities targets, search Gmail with: label:unread category:primary"
    ),
    FaqItem(
        question = "Q: What does Inbox Priorities' unread count actually measure?",
        answer = "A: For Gmail, it summarizes the provider's Primary-tab unread estimate alongside the priority items found in the fetched message batch, so minor differences from web counts or instant read/unread changes can occur."
    ),
    FaqItem(
        question = "Q: Can I use my phone contacts to prioritize emails?",
        answer = "A: Yes. On the Pro tier, you can configure the Contacts rule to prioritize emails matching addresses in your Android Contacts list, and specific email rules can override that priority."
    ),
    FaqItem(
        question = "Q: Do I need to sync Gmail and Outlook contacts to my phone?",
        answer = "A: Yes, because contact matching reads your device's central address book. Google Contacts usually sync automatically with your Android sign-in; for Outlook, enable contact syncing in the Outlook app or add the account under Android Settings > Passwords & accounts with Contacts sync enabled."
    ),
    FaqItem(
        question = "Q: Why did \"Grant Permission\" open App info instead of a popup?",
        answer = "A: Android suppresses repeated permission prompts after prior denials or blocks. In App info, tap Permissions > Contacts > Allow, then return to Inbox Priorities to refresh."
    ),
    FaqItem(
        question = "Q: How do I reorder accounts on the dashboard?",
        answer = "A: Use the up and down arrow buttons on each account card header (drag-and-drop is not used). Your order is saved automatically."
    ),
    FaqItem(
        question = "Q: What happens to my accounts, rules, and settings if I get a new phone?",
        answer = "A: If Android Auto Backup covers your app data and you sign in with the same Google Account, your saved accounts, rules, and preferences may restore—though you should expect to verify or re-authenticate your email sign-ins on a new device."
    ),
    FaqItem(
        question = "Q: When should I turn on \"Log counted emails\" in Diagnostics?",
        answer = "A: Only while reproducing a count or sync discrepancy. Enable it, refresh the dashboard, export the diagnostic report, and toggle it back off afterward so diagnostic buffers stay clear."
    ),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpScreen(
    onContactSupportClick: () -> Unit
) {
    var isFaqExpanded by remember { mutableStateOf(false) }
    var faqSearchQuery by remember { mutableStateOf("") }
    val context = LocalContext.current
    val logCountedEmailsEnabled by DiagnosticLogger.countedEmailLoggingEnabled.collectAsState()

    LaunchedEffect(context) {
        DiagnosticLogger.initPrefs(context)
    }

    val appVersionLabel = remember(context) {
        try {
            DiagnosticLogger.getAppVersionLabel(context)
        } catch (_: Exception) {
            "Unknown"
        }
    }

    // Filter FAQ list based on search query matching question or answer
    val filteredFaqList = remember(faqSearchQuery) {
        if (faqSearchQuery.isBlank()) {
            faqList
        } else {
            faqList.filter {
                it.question.contains(faqSearchQuery, ignoreCase = true) ||
                        it.answer.contains(faqSearchQuery, ignoreCase = true)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Help & Support") }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // FAQ Expandable Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { isFaqExpanded = !isFaqExpanded }
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = "Frequently Asked Questions", style = MaterialTheme.typography.titleMedium)
                            Icon(
                                imageVector = if (isFaqExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = "Toggle FAQ"
                            )
                        }

                        if (isFaqExpanded) {
                            Spacer(modifier = Modifier.height(12.dp))

                            // Search bar inside the expanded FAQ card
                            OutlinedTextField(
                                value = faqSearchQuery,
                                onValueChange = { faqSearchQuery = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp),
                                placeholder = { Text("Search FAQ...") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Search,
                                        contentDescription = "Search FAQ Icon"
                                    )
                                },
                                trailingIcon = {
                                    if (faqSearchQuery.isNotEmpty()) {
                                        IconButton(onClick = { faqSearchQuery = "" }) {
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

                            Spacer(modifier = Modifier.height(4.dp))

                            if (filteredFaqList.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "No FAQ matches \"$faqSearchQuery\"",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                filteredFaqList.forEach { item ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = item.question,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = item.answer,
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.padding(start = 16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Contact Us Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        try {
                            val versionLabel = DiagnosticLogger.getAppVersionLabel(context)
                            val body = DiagnosticLogger.buildHelpSupportEmailBody(context)
                            val subject = "Inbox Priorities Support - $versionLabel"
                            val mailtoUri = Uri.parse(
                                "mailto:${Uri.encode(HELP_SUPPORT_EMAIL)}" +
                                        "?subject=${Uri.encode(subject)}" +
                                        "&body=${Uri.encode(body)}"
                            )
                            val intent = Intent(Intent.ACTION_SENDTO, mailtoUri)
                            context.startActivity(Intent.createChooser(intent, "Contact Support"))
                        } catch (_: Exception) {
                            onContactSupportClick()
                        }
                    }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp)
                            ) {
                                Text(
                                    text = "Contact Us",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "Send feedback or report an issue",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Diagnostic logs (device info, app version, and recent sync activity) are automatically included in your email to help resolve issues faster.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.Email,
                                contentDescription = "Email Support"
                            )
                        }

                        HorizontalDivider()

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp)
                            ) {
                                Text(
                                    text = "Log counted emails",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "Only turn this on if directed by support. Captures sender, subject, and rule metadata for emails included in your counts so you can spot items not visible in your inbox.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = logCountedEmailsEnabled,
                                onCheckedChange = { enabled ->
                                    DiagnosticLogger.setCountedEmailLoggingEnabled(context, enabled)
                                    val msg = if (enabled) {
                                        "Counted email logging enabled. Refresh Dashboard to capture."
                                    } else {
                                        "Counted email logging turned off and cleared."
                                    }
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                    }
                }
            }

            // About Card
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(text = "About Inbox Priorities", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Version $appVersionLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(text = "Inbox Priorities lets you monitor your email inboxes for important messages using customizable sender and subject rules. The Dashboard displays unread priority-message counts for each configured inbox, along with total unread-message counts. Expand an inbox to preview its priority emails, then click any message to open it in your email client, where you can read and respond.")
                    }
                }
            }
        }
    }
}