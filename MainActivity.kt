package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.home.HomeScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.UltronTheme

private enum class UltronScreen {
  HOME,
  SETTINGS
}

class MainActivity : ComponentActivity() {

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    val controller = (application as UltronApp).controller

    setContent {
      UltronTheme {
        val uiState by controller.uiState.collectAsStateWithLifecycle()
        var currentScreen by remember { mutableStateOf(UltronScreen.HOME) }

        val runtimePermissionLauncher = rememberLauncherForActivityResult(
          contract = ActivityResultContracts.RequestMultiplePermissions()
        ) {
          controller.refreshSystemStatus()
        }

        val micPermissionLauncher = rememberLauncherForActivityResult(
          contract = ActivityResultContracts.RequestPermission()
        ) { granted ->
          controller.refreshSystemStatus()
          if (granted) {
            controller.setSystemActive(true)
          }
        }

        LaunchedEffect(Unit) {
          controller.refreshSystemStatus()
        }

        AnimatedContent(
          targetState = currentScreen,
          transitionSpec = {
            fadeIn(animationSpec = tween(220)) togetherWith
              fadeOut(animationSpec = tween(180))
          },
          label = "screen_transition"
        ) { screen ->
          when (screen) {
            UltronScreen.HOME -> {
              HomeScreen(
                uiState = uiState,
                onOpenSettings = { currentScreen = UltronScreen.SETTINGS },
                onTogglePower = { enable ->
                  if (enable && !uiState.hasMicPermission) {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                  } else {
                    controller.setSystemActive(enable)
                  }
                },
                onCoreTapped = {
                  if (!uiState.hasMicPermission) {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                  } else {
                    controller.onCoreTapped()
                  }
                },
                onToggleDebug = controller::toggleDebugRow,
                onDebugState = controller::setDebugState,
                onDebugAudioLevel = controller::setDebugAudioLevel,
                onDebugPulseToggle = controller::setDebugPulse
              )
            }
            UltronScreen.SETTINGS -> {
              SettingsScreen(
                uiState = uiState,
                onBack = { currentScreen = UltronScreen.HOME },
                onRefreshStatus = controller::refreshSystemStatus,
                onSaveApiKey = controller::saveApiKey,
                onClearApiKey = controller::clearApiKey,
                onTestApiKey = controller::testApiKey,
                onSelectVoice = controller::selectVoice,
                onPreviewVoice = controller::previewVoice,
                onWakeWordToggle = controller::setWakeWordEnabled,
                onThemeModeSelected = controller::setThemeMode,
                onUserNameChanged = controller::setUserName,
                onLanguageSelected = controller::setLanguage,
                onRequestPermissions = {
                  val perms = buildList {
                    add(Manifest.permission.RECORD_AUDIO)
                    add(Manifest.permission.READ_CONTACTS)
                    add(Manifest.permission.CALL_PHONE)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                      add(Manifest.permission.POST_NOTIFICATIONS)
                    }
                  }.toTypedArray()
                  runtimePermissionLauncher.launch(perms)
                }
              )
            }
          }
        }
      }
    }
  }
}
