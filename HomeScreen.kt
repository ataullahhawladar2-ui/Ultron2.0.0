package com.example.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.AssistantState
import com.example.data.UltronUiState
import com.example.ui.orb.BioGlowCanvas
import com.example.ui.orb.BottomWaveform
import com.example.ui.theme.HairlineDivider
import com.example.ui.theme.StatusActive
import com.example.ui.theme.StatusStandby
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.UltronCrimson
import com.example.ui.theme.UltronMagenta
import com.example.ui.theme.UltronRose

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
  uiState: UltronUiState,
  onOpenSettings: () -> Unit,
  onTogglePower: (Boolean) -> Unit,
  onCoreTapped: () -> Unit,
  onToggleDebug: () -> Unit,
  onDebugState: (AssistantState) -> Unit,
  onDebugAudioLevel: (Float) -> Unit,
  onDebugPulseToggle: (Boolean) -> Unit
) {
  val isLive = uiState.assistantState == AssistantState.LISTENING ||
    uiState.assistantState == AssistantState.THINKING ||
    uiState.assistantState == AssistantState.SPEAKING

  val coreScale by animateFloatAsState(
    targetValue = 1f + (uiState.audioLevel * 0.14f) + if (uiState.assistantState == AssistantState.SPEAKING) 0.05f else 0f,
    animationSpec = spring(stiffness = 220f, dampingRatio = 0.65f),
    label = "core_scale"
  )

  val dotColor by animateColorAsState(
    targetValue = when (uiState.assistantState) {
      AssistantState.OFF -> TextMuted
      AssistantState.STANDBY -> StatusStandby
      AssistantState.LISTENING,
      AssistantState.THINKING,
      AssistantState.SPEAKING -> StatusActive
    },
    animationSpec = tween(260),
    label = "status_dot"
  )

  Box(modifier = Modifier.fillMaxSize()) {
    // Full-screen Fluid Bio-Glow animated Canvas
    BioGlowCanvas(
      state = uiState.assistantState,
      audioLevel = uiState.audioLevel,
      themeMode = uiState.themeMode,
      debugPulse = uiState.debugPulseEnabled
    )

    Column(
      modifier = Modifier
        .fillMaxSize()
        .windowInsetsPadding(WindowInsets.safeDrawing),
      horizontalAlignment = Alignment.CenterHorizontally
    ) {
      // Top Bar: ULTRON 20.0 + status dot on left, plain text "settings" on right
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Box(
            modifier = Modifier
              .size(9.dp)
              .clip(CircleShape)
              .background(dotColor)
          )
          Spacer(modifier = Modifier.width(10.dp))
          Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 2.2.sp
          )
        }

        Box(
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .clickable(onClick = onOpenSettings)
            .padding(horizontal = 8.dp, vertical = 12.dp)
            .testTag("settings_button"),
          contentAlignment = Alignment.Center
        ) {
          Text(
            text = stringResource(R.string.settings_label),
            style = MaterialTheme.typography.labelLarge,
            color = TextSecondary,
            letterSpacing = 1.sp
          )
        }
      }

      // One-Tap Power Toggle Switch aligned right below top bar
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 24.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
      ) {
        UltronPowerToggle(
          active = uiState.isSystemActive,
          onToggle = { onTogglePower(!uiState.isSystemActive) }
        )
      }

      // Center Visualizer Emblem (cropped hexagonal shield, zero legacy text)
      Box(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth(),
        contentAlignment = Alignment.Center
      ) {
        Box(
          modifier = Modifier
            .size(196.dp)
            .scale(coreScale)
            .clip(CircleShape)
            .clickable(
              interactionSource = remember { MutableInteractionSource() },
              indication = null,
              onClick = onCoreTapped
            )
            .testTag("ultron_core_button"),
          contentAlignment = Alignment.Center
        ) {
          Image(
            painter = painterResource(id = R.drawable.ultron_logo),
            contentDescription = "ULTRON 20.0 Core",
            contentScale = ContentScale.Fit,
            modifier = Modifier
              .size(174.dp)
              .alpha(if (uiState.isSystemActive || isLive) 1f else 0.72f)
          )
        }
      }

      // Centered monospace status line (long-press opens compact debug bar)
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
      ) {
        Text(
          text = uiState.statusMessage,
          style = MaterialTheme.typography.bodyLarge,
          color = if (!uiState.hasApiKey) UltronRose else TextPrimary,
          textAlign = TextAlign.Center,
          letterSpacing = 1.1.sp,
          modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .combinedClickable(
              onClick = { if (!uiState.hasApiKey) onOpenSettings() },
              onLongClick = onToggleDebug
            )
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("status_line")
        )

        if (!uiState.lastError.isNullOrBlank()) {
          Text(
            text = uiState.lastError,
            style = MaterialTheme.typography.bodyMedium,
            color = UltronRose.copy(alpha = 0.85f),
            textAlign = TextAlign.Center,
            maxLines = 2,
            modifier = Modifier.padding(top = 2.dp)
          )
        } else if (!uiState.lastToolSummary.isNullOrBlank() && uiState.isSystemActive) {
          Text(
            text = uiState.lastToolSummary,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.padding(top = 2.dp)
          )
        }

        // Hidden debug strip toggled via long-press on status line
        AnimatedVisibility(
          visible = uiState.debugEnabled,
          enter = fadeIn(tween(180)),
          exit = fadeOut(tween(140))
        ) {
          DebugControlsRow(
            uiState = uiState,
            onDebugState = onDebugState,
            onDebugAudioLevel = onDebugAudioLevel,
            onDebugPulseToggle = onDebugPulseToggle
          )
        }
      }

      Spacer(modifier = Modifier.height(6.dp))

      // Multi-layered crimson-rose bottom waveform (no persona switcher bar)
      BottomWaveform(
        state = uiState.assistantState,
        audioLevel = uiState.audioLevel,
        debugPulse = uiState.debugPulseEnabled
      )
    }
  }
}

@Composable
private fun UltronPowerToggle(
  active: Boolean,
  onToggle: () -> Unit
) {
  val thumbOffset by animateDpAsState(
    targetValue = if (active) 24.dp else 2.dp,
    animationSpec = spring(stiffness = 420f, dampingRatio = 0.72f),
    label = "power_thumb"
  )
  val borderColor by animateColorAsState(
    targetValue = if (active) UltronCrimson else HairlineDivider,
    animationSpec = tween(220),
    label = "power_border"
  )

  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(28.dp))
      .background(Color(0x880B0408))
      .border(1.dp, borderColor, RoundedCornerShape(28.dp))
      .clickable(onClick = onToggle)
      .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
      .testTag("power_toggle_switch")
  ) {
    Column(horizontalAlignment = Alignment.End) {
      Text(
        text = stringResource(
          if (active) R.string.power_label_active else R.string.power_label_inactive
        ),
        style = MaterialTheme.typography.labelSmall,
        color = if (active) UltronRose else TextMuted,
        letterSpacing = 1.sp
      )
      Text(
        text = if (active) "ON" else "OFF",
        style = MaterialTheme.typography.labelLarge,
        color = if (active) TextPrimary else TextSecondary,
        fontWeight = FontWeight.SemiBold
      )
    }
    Spacer(modifier = Modifier.width(12.dp))
    Box(
      modifier = Modifier
        .width(52.dp)
        .height(28.dp)
        .clip(RoundedCornerShape(14.dp))
        .background(
          if (active) {
            Brush.horizontalGradient(listOf(UltronCrimson, UltronMagenta))
          } else {
            Brush.horizontalGradient(listOf(Color(0xFF1E1A1C), Color(0xFF2B2427)))
          }
        ),
      contentAlignment = Alignment.CenterStart
    ) {
      Box(
        modifier = Modifier
          .offset(x = thumbOffset)
          .size(24.dp)
          .clip(CircleShape)
          .background(if (active) Color(0xFFFFF1F5) else Color(0xFF8C7F85))
      )
    }
  }
}

@Composable
private fun DebugControlsRow(
  uiState: UltronUiState,
  onDebugState: (AssistantState) -> Unit,
  onDebugAudioLevel: (Float) -> Unit,
  onDebugPulseToggle: (Boolean) -> Unit
) {
  Column(
    modifier = Modifier
      .padding(top = 12.dp)
      .widthIn(max = 520.dp)
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .background(Color(0xBB0D080B))
      .border(1.dp, HairlineDivider, RoundedCornerShape(12.dp))
      .padding(12.dp)
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
      val items = listOf(
        AssistantState.OFF to "OFF",
        AssistantState.STANDBY to "STBY",
        AssistantState.LISTENING to "LSTN",
        AssistantState.THINKING to "THNK",
        AssistantState.SPEAKING to "SPK"
      )
      items.forEach { (st, short) ->
        FilterChip(
          selected = uiState.assistantState == st,
          onClick = { onDebugState(st) },
          label = { Text(short, style = MaterialTheme.typography.labelSmall) },
          colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = UltronCrimson.copy(alpha = 0.28f),
            selectedLabelColor = TextPrimary
          ),
          modifier = Modifier.weight(1f)
        )
      }
    }
    Spacer(modifier = Modifier.height(6.dp))
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text(
        text = "lvl",
        style = MaterialTheme.typography.labelSmall,
        color = TextSecondary,
        modifier = Modifier.width(28.dp)
      )
      Slider(
        value = uiState.debugAudioLevel,
        onValueChange = onDebugAudioLevel,
        colors = SliderDefaults.colors(
          thumbColor = UltronRose,
          activeTrackColor = UltronCrimson
        ),
        modifier = Modifier.weight(1f)
      )
      Spacer(modifier = Modifier.width(8.dp))
      FilterChip(
        selected = uiState.debugPulseEnabled,
        onClick = { onDebugPulseToggle(!uiState.debugPulseEnabled) },
        label = { Text("pulse", style = MaterialTheme.typography.labelSmall) },
        colors = FilterChipDefaults.filterChipColors(
          selectedContainerColor = UltronRose.copy(alpha = 0.28f),
          selectedLabelColor = TextPrimary
        )
      )
    }
  }
}
