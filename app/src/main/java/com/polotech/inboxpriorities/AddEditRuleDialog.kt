package com.polotech.inboxpriorities

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditRuleDialog(
    ruleToEdit: PriorityRule? = null,
    errorMessage: String? = null,
    onDismissRequest: () -> Unit,
    onSaveRule: (name: String, pattern: String, ruleType: RuleType, priorityLevel: PriorityLevel) -> Unit
) {
    val scheme = MaterialTheme.colorScheme

    var name by remember { mutableStateOf(ruleToEdit?.name ?: "") }
    var matchPattern by remember { mutableStateOf(ruleToEdit?.matchPattern ?: "") }
    var selectedRuleType by remember { mutableStateOf(ruleToEdit?.ruleType ?: RuleType.SENDER_CONTAINS) }
    var selectedPriority by remember { mutableStateOf(ruleToEdit?.priorityLevel ?: PriorityLevel.HIGH) }

    val isEditing = ruleToEdit != null

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(text = if (isEditing) "Edit Priority Rule" else "Add Priority Rule") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Rule Name Field
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Rule Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Rule Type Selector
                Text(
                    text = "Rule Type",
                    style = MaterialTheme.typography.labelLarge
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedRuleType == RuleType.SENDER_CONTAINS,
                        onClick = { selectedRuleType = RuleType.SENDER_CONTAINS },
                        label = { Text("Sender") }
                    )
                    FilterChip(
                        selected = selectedRuleType == RuleType.SUBJECT_CONTAINS,
                        onClick = { selectedRuleType = RuleType.SUBJECT_CONTAINS },
                        label = { Text("Subject") }
                    )
                }

                // Match Pattern Field
                OutlinedTextField(
                    value = matchPattern,
                    onValueChange = { matchPattern = it },
                    label = { Text("Match Pattern") },
                    supportingText = {
                        Text(
                            text = "Any text allowed — matches if sender or subject contains this (case-insensitive)",
                            style = MaterialTheme.typography.bodySmall
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                errorMessage?.let { error ->
                    Text(
                        text = error,
                        color = scheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }

                Text(
                    text = "Priority Level",
                    style = MaterialTheme.typography.labelLarge
                )
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PriorityLevel.entries.chunked(2).forEach { rowLevels ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowLevels.forEach { level ->
                                val (containerColor, contentColor) = when (level) {
                                    PriorityLevel.HIGH -> scheme.errorContainer to scheme.onErrorContainer
                                    PriorityLevel.MEDIUM -> scheme.tertiaryContainer to scheme.onTertiaryContainer
                                    PriorityLevel.LOW -> scheme.secondaryContainer to scheme.onSecondaryContainer
                                    PriorityLevel.NONE -> scheme.surfaceVariant to scheme.onSurfaceVariant
                                }

                                FilterChip(
                                    selected = selectedPriority == level,
                                    onClick = { selectedPriority = level },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = containerColor,
                                        selectedLabelColor = contentColor,
                                        selectedLeadingIconColor = contentColor
                                    ),
                                    label = {
                                        Box(
                                            modifier = Modifier.fillMaxWidth(),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = level.name,
                                                color = if (selectedPriority == level) contentColor else scheme.onSurface
                                            )
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (rowLevels.size < 2) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && matchPattern.isNotBlank(),
                onClick = {
                    onSaveRule(name, matchPattern, selectedRuleType, selectedPriority)
                }
            ) {
                Text(if (isEditing) "Update" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text("Cancel")
            }
        }
    )
}