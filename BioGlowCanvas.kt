package com.example.ui.orb

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.data.AppThemeMode
import com.example.data.AssistantState
import com.example.ui.theme.CosmicViolet
import com.example.ui.theme.DeepVoid
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.UltronCoreWhite
import com.example.ui.theme.UltronCrimson
import com.example.ui.theme.UltronCrimsonDeep
import com.example.ui.theme.UltronMagenta
import com.example.ui.theme.UltronRose
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private data class DustParticle(
  val angle: Float,
  val radiusRatio: Float,
  val speed: Float,
  val size: Float,
  val alpha: Float,
  val hueMix: Float
)

/**
 * Full-screen native Compose Canvas rendering the Fluid Bio-Glow backdrop,
 * drifting crimson/rose dust particles, swirling bio-plasma ribbons, and
 * orbiting energy particles driven by withFrameNanos and live audioLevel.
 */
@Composable
fun BioGlowCanvas(
  state: AssistantState,
  audioLevel: Float,
  themeMode: AppThemeMode,
  debugPulse: Boolean,
  modifier: Modifier = Modifier
) {
  var time by remember { mutableFloatStateOf(0f) }
  var smoothedLevel by remember { mutableFloatStateOf(0f) }

  val particles = remember {
    val rng = Random(2000)
    List(44) {
      DustParticle(
        angle = rng.nextFloat() * (2f * PI.toFloat()),
        radiusRatio = 0.22f + rng.nextFloat() * 0.72f,
        speed = 0.08f + rng.nextFloat() * 0.24f,
        size = 1.4f + rng.nextFloat() * 3.0f,
        alpha = 0.16f + rng.nextFloat() * 0.45f,
        hueMix = rng.nextFloat()
      )
    }
  }

  LaunchedEffect(state, debugPulse) {
    var lastNanos = 0L
    while (true) {
      withFrameNanos { nanos ->
        if (lastNanos != 0L) {
          val dt = ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
          val speedFactor = when (state) {
            AssistantState.OFF -> 0.22f
            AssistantState.STANDBY -> 0.65f
            AssistantState.LISTENING -> 1.15f
            AssistantState.THINKING -> 2.15f
            AssistantState.SPEAKING -> 1.7f
          }
          time += dt * speedFactor
          val pulse = if (debugPulse) (0.35f + 0.35f * sin(time * 3.2f)) else 0f
          val target = maxOf(audioLevel, pulse)
          smoothedLevel += (target - smoothedLevel) * (1f - kotlin.math.exp(-dt * 10f))
        }
        lastNanos = nanos
      }
    }
  }

  Canvas(modifier = modifier.fillMaxSize()) {
    val w = size.width
    val h = size.height
    val center = Offset(w * 0.5f, h * 0.47f)
    val baseRadius = minOf(w, h) * 0.34f
    val activeFactor = when (state) {
      AssistantState.OFF -> 0.28f
      AssistantState.STANDBY -> 0.62f
      AssistantState.LISTENING -> 0.92f
      AssistantState.THINKING -> 1.0f
      AssistantState.SPEAKING -> 1.05f
    }

    // 1. Deep cosmic obsidian-violet radial backdrop
    if (themeMode == AppThemeMode.BIO_GLOW) {
      drawRect(
        brush = Brush.radialGradient(
          colors = listOf(
            CosmicViolet.copy(alpha = 0.72f + smoothedLevel * 0.2f),
            DeepVoid,
            ObsidianBlack
          ),
          center = center,
          radius = maxOf(w, h) * 0.78f
        )
      )
      // Ambient bio-glow bloom behind the core
      drawCircle(
        brush = Brush.radialGradient(
          colors = listOf(
            UltronCrimson.copy(alpha = (0.24f + smoothedLevel * 0.24f) * activeFactor),
            UltronMagenta.copy(alpha = (0.11f + smoothedLevel * 0.1f) * activeFactor),
            Color.Transparent
          ),
          center = center,
          radius = baseRadius * (1.75f + smoothedLevel * 0.38f)
        ),
        radius = baseRadius * (1.75f + smoothedLevel * 0.38f),
        center = center
      )
    } else {
      drawRect(color = ObsidianBlack)
      drawCircle(
        brush = Brush.radialGradient(
          colors = listOf(
            UltronCrimsonDeep.copy(alpha = 0.18f * activeFactor + smoothedLevel * 0.16f),
            Color.Transparent
          ),
          center = center,
          radius = baseRadius * 1.45f
        ),
        radius = baseRadius * 1.45f,
        center = center
      )
    }

    // 2. Ambient drifting dust particles
    if (themeMode == AppThemeMode.BIO_GLOW) {
      particles.forEach { p ->
        val a = p.angle + time * p.speed * 0.45f
        val drift = sin(time * 0.7f + p.angle * 3f) * 18f
        val r = p.radiusRatio * maxOf(w, h) * 0.52f + drift
        val pos = Offset(
          center.x + cos(a) * r,
          center.y + sin(a) * r * 0.92f
        )
        val dotColor = if (p.hueMix > 0.45f) UltronRose else UltronCrimson
        drawCircle(
          color = dotColor.copy(alpha = p.alpha * activeFactor),
          radius = p.size * (0.8f + smoothedLevel * 0.5f),
          center = pos
        )
      }
    }

    // 3. Swirling bio-plasma orbital ribbons
    val ribbonCount = if (themeMode == AppThemeMode.BIO_GLOW) 5 else 3
    val ribbonColors = listOf(
      UltronCrimson,
      UltronRose,
      UltronMagenta,
      UltronCrimsonDeep,
      UltronCoreWhite
    )
    for (i in 0 until ribbonCount) {
      val path = Path()
      val steps = 72
      val phaseOffset = i * (2f * PI.toFloat() / ribbonCount)
      val amp = (0.055f + smoothedLevel * 0.12f) * baseRadius * activeFactor
      val ringRadius = baseRadius * (0.78f + i * 0.055f + smoothedLevel * 0.09f)
      val rot = time * (0.55f + i * 0.14f) * if (i % 2 == 0) 1f else -1f

      for (s in 0..steps) {
        val t = s.toFloat() / steps * (2f * PI.toFloat())
        val wave = sin(t * (3f + i % 2) + time * 2.2f + phaseOffset) * amp +
          cos(t * 2f - time * 1.4f + i) * (amp * 0.45f)
        val r = ringRadius + wave
        val rx = cos(t + rot) * r
        val ry = sin(t + rot) * r * (0.94f + 0.08f * sin(time + i))
        val px = center.x + rx
        val py = center.y + ry
        if (s == 0) path.moveTo(px, py) else path.lineTo(px, py)
      }
      path.close()

      val strokeColor = ribbonColors[i % ribbonColors.size]
      val baseAlpha = (if (i == ribbonCount - 1 && themeMode == AppThemeMode.BIO_GLOW) 0.42f else 0.56f) * activeFactor
      // Outer soft glow
      drawPath(
        path = path,
        color = strokeColor.copy(alpha = (baseAlpha * 0.35f).coerceIn(0f, 1f)),
        style = Stroke(width = (10f + smoothedLevel * 10f), cap = StrokeCap.Round),
        blendMode = BlendMode.Screen
      )
      // Sharp neon plasma filament
      drawPath(
        path = path,
        color = strokeColor.copy(alpha = baseAlpha.coerceIn(0f, 1f)),
        style = Stroke(width = 2.6f + smoothedLevel * 2.4f, cap = StrokeCap.Round),
        blendMode = BlendMode.Screen
      )
    }

    // 4. Orbiting plasma nodes around core
    val orbitCount = if (state == AssistantState.THINKING) 12 else 8
    for (i in 0 until orbitCount) {
      val orbitAngle = time * (1.1f + (i % 3) * 0.32f) + i * (2f * PI.toFloat() / orbitCount)
      val orbitR = baseRadius * (0.88f + 0.14f * sin(time * 1.6f + i) + smoothedLevel * 0.12f)
      val pos = Offset(
        center.x + cos(orbitAngle) * orbitR,
        center.y + sin(orbitAngle) * orbitR
      )
      drawCircle(
        color = UltronRose.copy(alpha = 0.25f * activeFactor),
        radius = 8f + smoothedLevel * 6f,
        center = pos,
        blendMode = BlendMode.Screen
      )
      drawCircle(
        color = UltronCoreWhite.copy(alpha = 0.72f * activeFactor),
        radius = 2.5f + smoothedLevel * 1.8f,
        center = pos
      )
    }
  }
}
