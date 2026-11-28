package com.vchess.app.ui.components

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput

internal fun Modifier.pointerInputIndex(count: Int, onSelect: (Int) -> Unit): Modifier = this
    .pointerInput(count) {
        detectTapGestures { p -> if (count > 1) onSelect(((p.x / size.width) * (count - 1)).toInt().coerceIn(0, count - 1)) }
    }
    .pointerInput(count) {
        detectHorizontalDragGestures { change, _ ->
            if (count > 1) onSelect(((change.position.x / size.width) * (count - 1)).toInt().coerceIn(0, count - 1))
        }
    }
