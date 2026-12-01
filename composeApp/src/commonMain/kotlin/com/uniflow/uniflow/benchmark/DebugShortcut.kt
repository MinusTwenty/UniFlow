package com.uniflow.uniflow.benchmark

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.russhwolf.settings.Settings
import kotlin.math.roundToInt

internal class DebugShortcutSettings(private val settings: Settings) {
    var visible: Boolean
        get() = settings.getBoolean("debug_shortcut_visible", false)
        set(value) = settings.putBoolean("debug_shortcut_visible", value)

    fun position() = ShortcutPosition(
        settings.getBoolean("debug_shortcut_right", true),
        settings.getFloat("debug_shortcut_height", 0.65f).coerceIn(0f, 1f)
    )

    fun save(position: ShortcutPosition) {
        settings.putBoolean("debug_shortcut_right", position.right)
        settings.putFloat("debug_shortcut_height", position.heightFraction)
    }
}

internal data class ShortcutPosition(val right: Boolean, val heightFraction: Float)

@Composable
internal fun DebugShortcut(modifier: Modifier, settings: DebugShortcutSettings, onOpen: () -> Unit) {
    BoxWithConstraints(modifier.fillMaxSize().padding(8.dp)) {
        val size = 48.dp
        val density = LocalDensity.current
        val travelX = with(density) { (maxWidth - size).toPx().coerceAtLeast(0f) }
        val travelY = with(density) { (maxHeight - size).toPx().coerceAtLeast(0f) }
        val position = remember(travelX, travelY) { settings.position() }
        var x by remember(travelX, travelY) { mutableFloatStateOf(if (position.right) travelX else 0f) }
        var y by remember(travelX, travelY) { mutableFloatStateOf(travelY * position.heightFraction) }
        FloatingActionButton(
            onClick = onOpen,
            modifier = Modifier.absoluteOffset { IntOffset(x.roundToInt(), y.roundToInt()) }
                .size(size).pointerInput(travelX, travelY) {
                    fun snap() {
                        val right = x >= travelX / 2
                        x = if (right) travelX else 0f
                        settings.save(ShortcutPosition(right, if (travelY > 0) y / travelY else position.heightFraction))
                    }
                    detectDragGestures(onDragEnd = ::snap, onDragCancel = ::snap) { change, delta ->
                        change.consume()
                        x = (x + delta.x).coerceIn(0f, travelX)
                        y = (y + delta.y).coerceIn(0f, travelY)
                    }
                }
        ) {
            Icon(Icons.Default.BugReport, contentDescription = "Performance Lab megnyitása")
        }
    }
}
