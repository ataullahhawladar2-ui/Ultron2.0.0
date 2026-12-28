package com.example.ui.orb

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.data.AssistantState
import com.example.ui.theme.UltronCoreWhite
import com.example.ui.theme.UltronCrimson
import com.example.ui.theme.UltronMagenta
import com.example.ui.theme.UltronRose
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/**
 * Multi-layered glowing crimson-rose fluid sine waveform anchored to the bottom of the Home screen.
 */
@Composable
fun BottomWaveform(
  state: AssistantState,
  audioLevel: Float,
  debugPulse: Boolean,
  modifier: Modifier = Modifier
) {
  var phase by remember { mutableFloatStateOf(0f) }
  var smoothed by remember { mutableFloatStateOf(0f) }

  LaunchedEffect(state, debugPulse) {
    var last = 0L
    while (true) {
      withFrameNanos { nanos ->
        if (last != 0L) {
          val dt = ((nanos - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
          val speed = when (state) {
            AssistantState.OFF -> 0.8f
            AssistantState.STANDBY -> 1.8f
            AssistantState.LISTENING -> 3.6f
            AssistantState.THINKING -> 4.8f
            AssistantState.SPEAKING -> 5.2f
          }
          phase += dt * speed
          val baseTarget = when (state) {
            AssistantState.OFF -> 0.05f
            AssistantState.STANDBY -> 0.14f
            AssistantState.LISTENING -> maxOf(0.26f, audioLevel)
            AssistantState.THINKING -> 0.34f
            AssistantState.SPEAKING -> maxOf(0.42f, audioLevel)
          }
          val pulse = if (debugPulse) 0.35f + 0.35f * sin(phase * 1.4f) else 0f
          val target = maxOf(baseTarget, pulse)
          smoothed += (target - smoothed) * (1f - exp(-dt * 11f))
        }
        last = nanos
      }
    }
  }

  Canvas(
    modifier = modifier
      .fillMaxWidth()
      .height(92.dp)
  ) {
    val w = size.width
    val midY = size.height * 0.56f
    val maxAmp = size.height * 0.42f * smoothed.coerceIn(0.04f, 1.15f)
    val layers = listOf(
      Triple(1.0f, UltronMagenta.copy(alpha = 0.36f), 10f),
      Triple(1.35f, UltronCrimson.copy(alpha = 0.55f), 5f),
      Triple(1.85f, UltronRose.copy(alpha = 0.82f), 3f),
      Triple(2.15f, UltronCoreWhite.copy(alpha = 0.7f), 1.6f)
    )

    layers.forEachIndexed { idx, (freqMult, color, strokeWidth) ->
      val path = Path()
      val segments = 96
      for (i in 0..segments) {
        val xNorm = i.toFloat() / segments
        val x = xNorm * w
        val envelope = sin(xNorm * PI).toFloat().pow(1.45f)
        val yOffset = sin(xNorm * PI.toFloat() * 2f * freqMult + phase * (1f + idx * 0.25f)) *
          maxAmp * envelope * (1f - idx * 0.14f)
        val y = midY + yOffset
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
      }
      drawPath(
        path = path,
        brush = Brush.horizontalGradient(
          colors = listOf(
            color.copy(alpha = 0f),
            color,
            color,
            color.copy(alpha = 0f)
          )
        ),
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
        blendMode = BlendMode.Screen
      )
    }
  }
}
