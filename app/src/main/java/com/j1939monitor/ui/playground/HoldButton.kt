package com.j1939monitor.ui.playground

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.j1939monitor.ui.theme.Palette
import kotlinx.coroutines.launch

/**
 * Runs [onDone] only after a press held for [millis]; releasing early cancels. A ring shows progress.
 * Used for "hold 1 s to send" and the hidden 5 s reveal of a locked safety switch.
 */
fun Modifier.holdToConfirm(millis: Int, progress: Animatable<Float, *>, scope: kotlinx.coroutines.CoroutineScope, enabled: Boolean = true, onDone: () -> Unit): Modifier =
    if (!enabled) this else pointerInput(millis) {
        awaitEachGesture {
            awaitFirstDown()
            val job = scope.launch {
                progress.snapTo(0f)
                progress.animateTo(1f, tween(millis, easing = LinearEasing))
                onDone()
            }
            waitForUpOrCancellation()
            job.cancel()
            scope.launch { progress.snapTo(0f) }
        }
    }

@Composable
fun HoldButton(text: String, millis: Int, color: Color, enabled: Boolean = true, onDone: () -> Unit) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Row(
        Modifier.background(if (enabled) color.copy(alpha = 0.2f) else Palette.Surface, RoundedCornerShape(24.dp))
            .holdToConfirm(millis, progress, scope, enabled, onDone)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(progress = { progress.value }, color = color, trackColor = Palette.Divider, strokeWidth = 3.dp, modifier = Modifier.size(20.dp))
        }
        Text(text, color = if (enabled) color else Palette.TextDim, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 10.dp))
    }
}
