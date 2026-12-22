package com.polotech.inboxpriorities

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

data class QuotaPillStyle(
    val containerColor: Color,
    val contentColor: Color,
    val borderColor: Color? = null
)

@Composable
fun rememberQuotaPillStyle(
    currentCount: Int,
    freeLimit: Int,
    isPro: Boolean
): QuotaPillStyle {
    val scheme = MaterialTheme.colorScheme
    val isAtFreeLimit = !isPro && currentCount >= freeLimit

    return when {
        isAtFreeLimit -> QuotaPillStyle(
            containerColor = scheme.tertiaryContainer,
            contentColor = scheme.onTertiaryContainer,
            borderColor = scheme.outlineVariant
        )
        isPro -> QuotaPillStyle(
            containerColor = scheme.primaryContainer,
            contentColor = scheme.onPrimaryContainer
        )
        else -> QuotaPillStyle(
            containerColor = scheme.secondaryContainer,
            contentColor = scheme.onSecondaryContainer
        )
    }
}

@Composable
fun QuotaStatusPill(
    label: String,
    currentCount: Int,
    freeLimit: Int,
    isPro: Boolean,
    modifier: Modifier = Modifier
) {
    val style = rememberQuotaPillStyle(
        currentCount = currentCount,
        freeLimit = freeLimit,
        isPro = isPro
    )

    Surface(
        modifier = modifier,
        color = style.containerColor,
        contentColor = style.contentColor,
        shape = MaterialTheme.shapes.extraLarge,
        border = style.borderColor?.let { BorderStroke(1.dp, it) }
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}