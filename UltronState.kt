package com.example.data

enum class AssistantState(val label: String) {
  OFF("offline"),
  STANDBY("standby"),
  LISTENING("listening…"),
  THINKING("thinking…"),
  SPEAKING("speaking…")
}

enum class AppThemeMode(val id: String, val label: String) {
  BIO_GLOW("bio_glow", "Fluid Bio-Glow"),
  OBSIDIAN("obsidian", "Minimal Obsidian");

  companion object {
    fun fromId(id: String?): AppThemeMode =
      entries.firstOrNull { it.id == id } ?: BIO_GLOW
  }
}

object UltronConstants {
  const val ASSISTANT_NAME = "ULTRON 20.0"
  const val DEFAULT_VOICE = "Fenrir"
  const val DEFAULT_LANGUAGE = "auto"
  const val GEMINI_LIVE_MODEL = "models/gemini-3.1-flash-live-preview"
  const val GEMINI_LIVE_ENDPOINT =
    "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
  const val SILENCE_TIMEOUT_MS = 10_000L
  const val TEST_TIMEOUT_MS = 9_000L
  const val TOOL_TIMEOUT_MS = 5_000L
  const val MAX_TOOL_STEPS = 25
  const val MAX_REPEATED_TOOL_CALLS = 3
  const val MAX_RECONNECT_RETRIES = 2

  val WAKE_PHRASES = listOf("hey ultron", "ok ultron", "ultron")

  val AVAILABLE_VOICES = listOf(
    "Fenrir",
    "Charon",
    "Orus",
    "Puck",
    "Kore",
    "Aoede",
    "Leda",
    "Zephyr"
  )
}

enum class ApiKeyTestStatus {
  IDLE,
  TESTING,
  SUCCESS,
  FAILED
}

data class UltronUiState(
  val isSystemActive: Boolean = false,
  val assistantState: AssistantState = AssistantState.OFF,
  val statusMessage: String = "offline",
  val audioLevel: Float = 0f,
  val hasApiKey: Boolean = false,
  val maskedApiKey: String = "not set",
  val selectedVoice: String = UltronConstants.DEFAULT_VOICE,
  val wakeWordEnabled: Boolean = true,
  val wakeModelAvailable: Boolean = false,
  val wakeEngineStatus: String = "idle",
  val themeMode: AppThemeMode = AppThemeMode.BIO_GLOW,
  val language: String = UltronConstants.DEFAULT_LANGUAGE,
  val userName: String = "",
  val accessibilityEnabled: Boolean = false,
  val hasMicPermission: Boolean = false,
  val hasNotificationPermission: Boolean = false,
  val hasContactsPermission: Boolean = false,
  val hasCallPermission: Boolean = false,
  val apiTestStatus: ApiKeyTestStatus = ApiKeyTestStatus.IDLE,
  val apiTestMessage: String? = null,
  val isPreviewingVoice: Boolean = false,
  val voicePreviewMessage: String? = null,
  val lastToolSummary: String? = null,
  val lastError: String? = null,
  val debugEnabled: Boolean = false,
  val debugPulseEnabled: Boolean = false,
  val debugAudioLevel: Float = 0.25f
)
