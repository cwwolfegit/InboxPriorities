package com.polotech.inboxpriorities

import android.app.Activity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val ProContainerColor = Color(0xFFE8F5E9)
private val ProTextColor = Color(0xFF2E7D32)

private val FreeAmberContainerColor = Color(0xFFFFF3CD)
private val FreeAmberBorderColor = Color(0xFFFFE082)
private val FreeAmberTextColor = Color(0xFF1F1600)

@Composable
fun TierBadge(
    isPro: Boolean,
    activity: Activity?,
    screen: String,
    onUpgradeClick: (Activity) -> Unit,
    modifier: Modifier = Modifier,
    freeLabel: String = "Free Tier · Tap to Upgrade",
    proLabel: String = "PRO Tier"
) {
    val canUpgrade = !isPro && activity != null

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isPro) ProContainerColor else FreeAmberContainerColor,
        border = if (isPro) null else androidx.compose.foundation.BorderStroke(1.dp, FreeAmberBorderColor),
        modifier = modifier.then(
            if (canUpgrade) {
                Modifier.clickable(role = Role.Button) {
                    DiagnosticLogger.logUpgradeToProClicked(screen)
                    onUpgradeClick(activity)
                }
            } else {
                Modifier
            }
        )
    ) {
        Text(
            text = if (isPro) proLabel else freeLabel,
            color = if (isPro) ProTextColor else FreeAmberTextColor,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}