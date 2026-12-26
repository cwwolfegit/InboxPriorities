package com.polotech.inboxpriorities.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.polotech.inboxpriorities.PriorityLevel

data class PriorityBadgeColors(
    val container: Color,
    val content: Color
)

object PriorityTheme {

    @Composable
    fun neutralColors(
        darkTheme: Boolean = isSystemInDarkTheme()
    ): PriorityBadgeColors = if (darkTheme) {
        PriorityBadgeColors(
            container = Color(0xFF27272A),
            content = Color(0xFFA1A1AA)
        )
    } else {
        PriorityBadgeColors(
            container = Color(0xFFE4E4E7),
            content = Color(0xFF71717A)
        )
    }

    @Composable
    fun badgeColors(
        priority: String,
        darkTheme: Boolean = isSystemInDarkTheme()
    ): PriorityBadgeColors? {
        val scheme = MaterialTheme.colorScheme
        return when (priority.uppercase()) {
            "LOW" -> if (darkTheme) {
                PriorityBadgeColors(
                    container = Color(0xFF332B18), // Rules dark pill
                    content = Color.White
                )
            } else {
                PriorityBadgeColors(
                    container = Color(0xFFF5EFE0), // Rules light pill
                    content = Color.Black
                )
            }

            "MEDIUM" -> PriorityBadgeColors(
                container = scheme.tertiaryContainer,
                content = scheme.onTertiaryContainer
            )

            "HIGH" -> PriorityBadgeColors(
                container = scheme.errorContainer,
                content = scheme.onErrorContainer
            )

            else -> null // NONE / Off: render no badge unless showNone = true
        }
    }

    @Composable
    fun badgeColors(
        priorityLevel: PriorityLevel,
        darkTheme: Boolean = isSystemInDarkTheme()
    ): PriorityBadgeColors? = badgeColors(
        priority = priorityLevel.name,
        darkTheme = darkTheme
    )

    @Composable
    fun containerOrNeutral(
        priority: String,
        darkTheme: Boolean = isSystemInDarkTheme()
    ): PriorityBadgeColors = badgeColors(priority, darkTheme) ?: neutralColors(darkTheme)
}

@Composable
fun PriorityBadge(
    priority: String,
    modifier: Modifier = Modifier,
    showNone: Boolean = false
) {
    val isNone = priority.equals("NONE", ignoreCase = true)
    if (isNone && !showNone) return

    val colors = if (isNone) {
        PriorityTheme.neutralColors()
    } else {
        PriorityTheme.badgeColors(priority) ?: return
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = colors.container
    ) {
        Text(
            text = priority.uppercase(),
            color = colors.content,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun PriorityBadge(
    priorityLevel: PriorityLevel,
    modifier: Modifier = Modifier,
    showNone: Boolean = false
) {
    if (priorityLevel == PriorityLevel.NONE && !showNone) return
    PriorityBadge(
        priority = priorityLevel.name,
        modifier = modifier,
        showNone = showNone
    )
}