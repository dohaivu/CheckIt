package com.checkit.ui.tasks

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

@Composable
internal fun TaskActionFab(
    onTaskClick: (() -> Unit)? = null,
    onHabitClick: (() -> Unit)? = null,
    onNoteClick: (() -> Unit)? = null
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        FloatingActionButton(
            onClick = { expanded = true },
            shape = if (expanded) MaterialShapes.Cookie4Sided.toShape() else MaterialTheme.shapes.largeIncreased
        ) {
            Icon(Icons.Default.Add, contentDescription = "Add")
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            if (onTaskClick != null) {
                DropdownMenuItem(
                    text = { Text("Task") },
                    leadingIcon = { Icon(Icons.Default.TaskAlt, contentDescription = null) },
                    onClick = {
                        expanded = false
                        onTaskClick()
                    }
                )
            }
            if (onHabitClick != null) {
                DropdownMenuItem(
                    text = { Text("Habit") },
                    leadingIcon = { Icon(Icons.Default.Repeat, contentDescription = null) },
                    onClick = {
                        expanded = false
                        onHabitClick()
                    }
                )
            }
            if (onNoteClick != null) {
                DropdownMenuItem(
                    text = { Text("Note") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.Notes, contentDescription = null) },
                    onClick = {
                        expanded = false
                        onNoteClick()
                    }
                )
            }
        }
    }
}
