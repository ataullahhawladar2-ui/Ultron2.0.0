package com.example.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.ApiKeyTestStatus
import com.example.data.AppThemeMode
import com.example.data.UltronConstants
import com.example.data.UltronUiState
import com.example.ui.theme.HairlineDivider
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.UltronCrimson
import com.example.ui.theme.UltronRose

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
  uiState: UltronUiState,
  onBack: () -> Unit,
  onRefreshStatus: () -> Unit,
  onSaveApiKey: (String) -> Unit,
  onClearApiKey: () -> Unit,
  onTestApiKey: () -> Unit,
  onSelectVoice: (String) -> Unit,
  onPreviewVoice: (String) -> Unit,
  onWakeWordToggle: (Boolean) -> Unit,
  onThemeModeSelected: (AppThemeMode) -> Unit,
  onUserNameChanged: (String) -> Unit,
  onLanguageSelected: (String) -> Unit,
  onRequestPermissions: () -> Unit
) {
  BackHandler(onBack = onBack)

  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current

  // Live ON_RESUME refresh for UltronAccessibilityService & runtime permissions
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        onRefreshStatus()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  var editingApiKey by remember { mutableStateOf(false) }
  var apiKeyInput by remember { mutableStateOf("") }
  var userNameDraft by remember(uiState.userName) { mutableStateOf(uiState.userName) }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(ObsidianBlack)
      .windowInsetsPadding(WindowInsets.safeDrawing),
    contentAlignment = Alignment.TopCenter
  ) {
    Column(
      modifier = Modifier
        .widthIn(max = 640.dp)
        .fillMaxSize()
    ) {
      // Header bar
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 24.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = "SETTINGS",
          style = MaterialTheme.typography.titleMedium,
          color = TextPrimary,
          letterSpacing = 2.sp
        )
        Box(
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .clickable(onClick = onBack)
            .padding(horizontal = 10.dp, vertical = 12.dp)
            .testTag("settings_back_button"),
          contentAlignment = Alignment.Center
        ) {
          Text(
            text = stringResource(R.string.back_label),
            style = MaterialTheme.typography.labelLarge,
            color = UltronRose
          )
        }
      }

      Hairline()

      Column(
        modifier = Modifier
          .weight(1f)
          .verticalScroll(rememberScrollState())
          .padding(bottom = 32.dp)
      ) {
        // 1. API KEY (EncryptedSharedPreferences)
        SectionBlock(title = "api key") {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = uiState.maskedApiKey,
                style = MaterialTheme.typography.bodyLarge,
                color = if (uiState.hasApiKey) TextPrimary else TextMuted
              )
              Text(
                text = "stored locally in EncryptedSharedPreferences (AES256-GCM)",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
              )
            }
            OutlinedButton(
              onClick = {
                editingApiKey = !editingApiKey
                apiKeyInput = ""
              },
              modifier = Modifier.testTag("edit_api_key_button")
            ) {
              Text(if (editingApiKey) "close" else if (uiState.hasApiKey) "replace" else "set")
            }
          }

          if (editingApiKey) {
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
              value = apiKeyInput,
              onValueChange = { apiKeyInput = it },
              label = { Text("Gemini API key", style = MaterialTheme.typography.bodyMedium) },
              singleLine = true,
              visualTransformation = PasswordVisualTransformation(),
              colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = UltronCrimson,
                unfocusedBorderColor = HairlineDivider,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary
              ),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("api_key_input")
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              Button(
                onClick = {
                  onSaveApiKey(apiKeyInput)
                  apiKeyInput = ""
                  editingApiKey = false
                },
                colors = ButtonDefaults.buttonColors(containerColor = UltronCrimson),
                modifier = Modifier.testTag("save_api_key_button")
              ) {
                Text("save")
              }
              if (uiState.hasApiKey) {
                OutlinedButton(
                  onClick = {
                    onClearApiKey()
                    editingApiKey = false
                  },
                  modifier = Modifier.testTag("clear_api_key_button")
                ) {
                  Text("clear")
                }
              }
            }
          }

          Spacer(modifier = Modifier.height(12.dp))
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            OutlinedButton(
              onClick = onTestApiKey,
              enabled = uiState.apiTestStatus != ApiKeyTestStatus.TESTING,
              modifier = Modifier.testTag("test_api_key_button")
            ) {
              Text(
                if (uiState.apiTestStatus == ApiKeyTestStatus.TESTING) "testing…" else "test"
              )
            }
            val msgColor = when (uiState.apiTestStatus) {
              ApiKeyTestStatus.SUCCESS -> StatusSuccess
              ApiKeyTestStatus.FAILED -> UltronRose
              else -> TextSecondary
            }
            if (!uiState.apiTestMessage.isNullOrBlank()) {
              Text(
                text = uiState.apiTestMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = msgColor,
                modifier = Modifier.weight(1f)
              )
            }
          }
        }

        Hairline()

        // 2. VOICE
        SectionBlock(title = "voice") {
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            UltronConstants.AVAILABLE_VOICES.forEach { voice ->
              FilterChip(
                selected = uiState.selectedVoice == voice,
                onClick = { onSelectVoice(voice) },
                label = { Text(voice, style = MaterialTheme.typography.bodyMedium) },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = UltronCrimson.copy(alpha = 0.28f),
                  selectedLabelColor = TextPrimary
                ),
                modifier = Modifier.testTag("voice_chip_${voice.lowercase()}")
              )
            }
          }
          Spacer(modifier = Modifier.height(12.dp))
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            OutlinedButton(
              onClick = { onPreviewVoice(uiState.selectedVoice) },
              enabled = !uiState.isPreviewingVoice,
              modifier = Modifier.testTag("preview_voice_button")
            ) {
              Text(if (uiState.isPreviewingVoice) "playing…" else "preview")
            }
            Text(
              text = uiState.voicePreviewMessage ?: "Say only: Ultron 20.0 online.",
              style = MaterialTheme.typography.bodyMedium,
              color = TextSecondary
            )
          }
        }

        Hairline()

        // 3. WAKE WORD
        SectionBlock(title = "wake word") {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = UltronConstants.WAKE_PHRASES.joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary
              )
              Text(
                text = if (uiState.wakeModelAvailable) {
                  "offline vosk model ready"
                } else {
                  "model-en-us not bundled in assets — tap core to talk"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (uiState.wakeModelAvailable) StatusSuccess else StatusWarning
              )
            }
            Switch(
              checked = uiState.wakeWordEnabled,
              onCheckedChange = onWakeWordToggle,
              colors = SwitchDefaults.colors(
                checkedTrackColor = UltronCrimson,
                checkedThumbColor = TextPrimary
              ),
              modifier = Modifier.testTag("wake_word_switch")
            )
          }
        }

        Hairline()

        // 4. THEME
        SectionBlock(title = "theme") {
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AppThemeMode.entries.forEach { mode ->
              FilterChip(
                selected = uiState.themeMode == mode,
                onClick = { onThemeModeSelected(mode) },
                label = { Text(mode.label, style = MaterialTheme.typography.bodyMedium) },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = UltronCrimson.copy(alpha = 0.28f),
                  selectedLabelColor = TextPrimary
                ),
                modifier = Modifier.testTag("theme_chip_${mode.id}")
              )
            }
          }
        }

        Hairline()

        // 5. PHONE CONTROL (Accessibility Service + Android 13+ sideloaded steps)
        SectionBlock(title = "phone control") {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Box(
                modifier = Modifier
                  .size(8.dp)
                  .clip(CircleShape)
                  .background(if (uiState.accessibilityEnabled) StatusSuccess else StatusWarning)
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = if (uiState.accessibilityEnabled) {
                  "UltronAccessibilityService active"
                } else {
                  "UltronAccessibilityService disabled"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary
              )
            }
          }
          Spacer(modifier = Modifier.height(10.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
              onClick = { openAccessibilitySettings(context) },
              modifier = Modifier.testTag("open_accessibility_button")
            ) {
              Text("accessibility")
            }
            OutlinedButton(
              onClick = { openAppInfo(context) },
              modifier = Modifier.testTag("open_app_info_button")
            ) {
              Text("app info")
            }
          }
          Spacer(modifier = Modifier.height(10.dp))
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(8.dp))
              .background(ObsidianSurface)
              .padding(12.dp)
          ) {
            Text(
              text = "Android 13+ sideloaded APK steps",
              style = MaterialTheme.typography.labelLarge,
              color = UltronRose,
              fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = "1. Open App info\n2. Tap the three dots (top right)\n3. Select Allow restricted settings\n4. Enable ULTRON 20.0 in Accessibility settings",
              style = MaterialTheme.typography.bodyMedium,
              color = TextSecondary
            )
          }
        }

        Hairline()

        // 6. OPERATOR & LANGUAGE
        SectionBlock(title = "operator & language") {
          OutlinedTextField(
            value = userNameDraft,
            onValueChange = {
              userNameDraft = it
              onUserNameChanged(it)
            },
            label = { Text("name (optional)", style = MaterialTheme.typography.bodyMedium) },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = UltronCrimson,
              unfocusedBorderColor = HairlineDivider,
              focusedTextColor = TextPrimary,
              unfocusedTextColor = TextPrimary
            ),
            modifier = Modifier.fillMaxWidth()
          )
          Spacer(modifier = Modifier.height(10.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("auto", "English", "Bangla", "Hinglish").forEach { lang ->
              FilterChip(
                selected = uiState.language.equals(lang, ignoreCase = true),
                onClick = { onLanguageSelected(lang) },
                label = { Text(lang, style = MaterialTheme.typography.bodyMedium) },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = UltronCrimson.copy(alpha = 0.28f),
                  selectedLabelColor = TextPrimary
                )
              )
            }
          }
        }

        Hairline()

        // 7. PERMISSIONS
        SectionBlock(title = "permissions") {
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            PermissionBadge("mic", uiState.hasMicPermission)
            PermissionBadge("notifications", uiState.hasNotificationPermission)
            PermissionBadge("contacts", uiState.hasContactsPermission)
            PermissionBadge("call", uiState.hasCallPermission)
          }
          Spacer(modifier = Modifier.height(10.dp))
          OutlinedButton(onClick = onRequestPermissions) {
            Text("grant permissions")
          }
        }
      }
    }
  }
}

@Composable
private fun SectionBlock(
  title: String,
  content: @Composable () -> Unit
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 24.dp, vertical = 20.dp)
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.labelLarge,
      color = TextSecondary,
      letterSpacing = 1.4.sp
    )
    Spacer(modifier = Modifier.height(12.dp))
    content()
  }
}

@Composable
private fun Hairline() {
  HorizontalDivider(
    thickness = 1.dp,
    color = HairlineDivider
  )
}

@Composable
private fun PermissionBadge(label: String, granted: Boolean) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier
      .clip(RoundedCornerShape(16.dp))
      .background(ObsidianSurface)
      .padding(horizontal = 12.dp, vertical = 6.dp)
  ) {
    Box(
      modifier = Modifier
        .size(6.dp)
        .clip(CircleShape)
        .background(if (granted) StatusSuccess else StatusWarning)
    )
    Spacer(modifier = Modifier.width(6.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = if (granted) TextPrimary else TextSecondary
    )
  }
}

private fun openAccessibilitySettings(context: Context) {
  val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  }
  runCatching { context.startActivity(intent) }
}

private fun openAppInfo(context: Context) {
  val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
    data = Uri.parse("package:${context.packageName}")
    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  }
  runCatching { context.startActivity(intent) }
}
