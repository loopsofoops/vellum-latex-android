package com.vellum.latex.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vellum.latex.engine.CompletionSuggestion
import com.vellum.latex.ui.components.VIcon
import com.vellum.latex.ui.theme.LocalVellumPalette
import com.vellum.latex.ui.theme.VellumHaptics
import kotlin.math.abs

private data class RailKey(
    val label: String,
    val tapInsert: String,
    val swipeUpLabel: String,
    val swipeUpInsert: String
)

private val primaryKeys = listOf(
    RailKey("\\", "\\", "\\\\", "\\\\\n"),
    RailKey("{ }", "{•}", "\\{\\}", "\\left\\{ • \\right\\}"),
    RailKey("$", "\$•\$", "\\[\\]", "\\[\n  •\n\\]"),
    RailKey("^", "^{•}", "^", "^"),
    RailKey("_", "_{•}", "_", "_"),
    RailKey("( )", "(•)", "auto", "\\left( • \\right)"),
    RailKey("[ ]", "[•]", "auto", "\\left[ • \\right]"),
    RailKey("a/b", "\\frac{•}{•}", "√", "\\sqrt{•}"),
    RailKey("&", " & ", "=", " &= "),
    RailKey("%", "% ", "—", "---")
)

@Composable
fun ContextualSymbolRail(
    completions: List<CompletionSuggestion>,
    canUndo: Boolean,
    canRedo: Boolean,
    onInsert: (insertText: String, replaceBefore: Int) -> Unit,
    onNextSlot: () -> Unit,
    onTrackpadDelta: (Int) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onOpenSymbols: () -> Unit,
    onOpenTable: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalVellumPalette.current
    val view = LocalView.current
    var trackpadMode by remember { mutableStateOf(false) }
    var scrubAccumulator by remember { mutableFloatStateOf(0f) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.surface)
            .border(0.5.dp, palette.hairline)
    ) {
        if (trackpadMode) {
            // 1:1 Haptic Trackpad Scrubber Mode
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.recessed)
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { scrubAccumulator = 0f },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    scrubAccumulator += dragAmount.x
                                    val stepPx = 18f
                                    if (abs(scrubAccumulator) >= stepPx) {
                                        val steps = (scrubAccumulator / stepPx).toInt()
                                        scrubAccumulator -= steps * stepPx
                                        VellumHaptics.tick(view)
                                        onTrackpadDelta(steps)
                                    }
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Slide to Scrub Cursor",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.inkSecondary
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.accent)
                        .clickable {
                            VellumHaptics.tap(view)
                            trackpadMode = false
                        }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Done", style = MaterialTheme.typography.labelMedium, color = androidx.compose.ui.graphics.Color.White)
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (completions.isNotEmpty()) {
                    // Contextual Autocomplete Mode
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        completions.forEach { item ->
                            Row(
                                modifier = Modifier
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(palette.accentSoft)
                                    .clickable {
                                        VellumHaptics.tap(view)
                                        onInsert(item.insertText, item.replaceLength)
                                    }
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = item.display,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.accent
                                )
                                Text(
                                    text = item.detail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.inkSecondary
                                )
                            }
                        }
                    }
                } else {
                    // Primary Adaptive Dual-Action Symbol Keys (Tap / Swipe-Up)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Undo / Redo subtle utility keys
                        RailUtilityButton(enabled = canUndo, onClick = { VellumHaptics.tap(view); onUndo() }) {
                            VIcon("undo", if (canUndo) palette.inkPrimary else palette.inkTertiary, 17.dp)
                        }
                        RailUtilityButton(enabled = canRedo, onClick = { VellumHaptics.tap(view); onRedo() }) {
                            VIcon("redo", if (canRedo) palette.inkPrimary else palette.inkTertiary, 17.dp)
                        }

                        primaryKeys.forEach { k ->
                            var dragY by remember { mutableFloatStateOf(0f) }
                            var swipedUp by remember { mutableStateOf(false) }

                            Box(
                                modifier = Modifier
                                    .height(36.dp)
                                    .defaultMinSize(minWidth = 38.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (swipedUp) palette.accentSoft else palette.recessed)
                                    .clickable {
                                        VellumHaptics.tap(view)
                                        onInsert(k.tapInsert, 0)
                                    }
                                    .pointerInput(k) {
                                        detectDragGestures(
                                            onDragStart = { dragY = 0f; swipedUp = false },
                                            onDragEnd = {
                                                if (swipedUp) {
                                                    VellumHaptics.confirm(view)
                                                    onInsert(k.swipeUpInsert, 0)
                                                }
                                                swipedUp = false
                                            },
                                            onDragCancel = { swipedUp = false },
                                            onDrag = { _, amt ->
                                                dragY += amt.y
                                                if (dragY < -28f) swipedUp = true
                                            }
                                        )
                                    }
                                    .padding(horizontal = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = if (swipedUp) k.swipeUpLabel else k.label,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (swipedUp) palette.accent else palette.inkPrimary
                                    )
                                }
                            }
                        }

                        // Quick launchers for Visual Builders & Trackpad
                        RailUtilityButton(enabled = true, onClick = { VellumHaptics.tap(view); onOpenSymbols() }) {
                            VIcon("sigma", palette.inkPrimary, 17.dp)
                        }
                        RailUtilityButton(enabled = true, onClick = { VellumHaptics.tap(view); onOpenTable() }) {
                            VIcon("table", palette.inkPrimary, 17.dp)
                        }
                        Box(
                            modifier = Modifier
                                .height(36.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(palette.recessed)
                                .clickable {
                                    VellumHaptics.tap(view)
                                    trackpadMode = true
                                }
                                .padding(horizontal = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("◄►", fontSize = 11.sp, color = palette.inkSecondary)
                        }
                    }
                }

                Spacer(Modifier.width(6.dp))

                // Thumb-reachable Next Tab-Stop Jump Button (→|)
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(palette.accent)
                        .clickable {
                            VellumHaptics.tap(view)
                            onNextSlot()
                        }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "→|",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = androidx.compose.ui.graphics.Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun RailUtilityButton(
    enabled: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val palette = LocalVellumPalette.current
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(palette.recessed.copy(alpha = if (enabled) 1f else 0.45f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}
