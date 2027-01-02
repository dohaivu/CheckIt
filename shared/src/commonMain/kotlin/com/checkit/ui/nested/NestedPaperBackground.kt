package com.checkit.ui.nested

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/**
 * Local view-only notebook page backdrop for the nested outline workspace.
 * Persisted app-wide on the device (DataStore / UserDefaults) and never synced.
 */
enum class NestedPaperBackground {
    Plain,
    WarmPaper,
    DotGrid,
    Ruled;

    val code: String
        get() = when (this) {
            Plain -> "plain"
            WarmPaper -> "warm_paper"
            DotGrid -> "dot_grid"
            Ruled -> "ruled"
        }

    fun displayName(): String = when (this) {
        Plain -> "Plain"
        WarmPaper -> "Warm paper"
        DotGrid -> "Dot grid"
        Ruled -> "Ruled"
    }

    companion object {
        fun fromCode(code: String): NestedPaperBackground = when (code) {
            "warm_paper" -> WarmPaper
            "dot_grid" -> DotGrid
            "ruled" -> Ruled
            else -> Plain
        }
    }
}

private val WarmPaperLight = Color(0xFFFAF8F3)
private val WarmPaperDark = Color(0xFF1C1B19)

/**
 * Draws the selected notebook page backdrop across the visible list viewport
 * with zero per-row overhead. Adapts tint and ink opacity to light/dark themes.
 */
@Composable
internal fun Modifier.nestedPaperBackground(style: NestedPaperBackground): Modifier {
    if (style == NestedPaperBackground.Plain) return this
    val isDark = MaterialTheme.colorScheme.surface.luminance() <= 0.5f
    val warmTint = if (isDark) WarmPaperDark else WarmPaperLight
    val ink = MaterialTheme.colorScheme.onSurface
    val dotColor = ink.copy(alpha = if (isDark) 0.16f else 0.15f)
    val ruleColor = ink.copy(alpha = if (isDark) 0.11f else 0.10f)

    return drawBehind {
        when (style) {
            NestedPaperBackground.Plain -> Unit
            NestedPaperBackground.WarmPaper -> {
                drawRect(color = warmTint)
            }
            NestedPaperBackground.DotGrid -> {
                val step = 20.dp.toPx()
                val radius = 1.dp.toPx()
                val startX = step * 0.5f
                val startY = step * 0.5f
                var y = startY
                while (y < size.height) {
                    var x = startX
                    while (x < size.width) {
                        drawCircle(
                            color = dotColor,
                            radius = radius,
                            center = Offset(x, y)
                        )
                        x += step
                    }
                    y += step
                }
            }
            NestedPaperBackground.Ruled -> {
                val step = 28.dp.toPx()
                val strokeWidth = 0.75.dp.toPx()
                var y = step
                while (y < size.height) {
                    drawLine(
                        color = ruleColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = strokeWidth
                    )
                    y += step
                }
            }
        }
    }
}
