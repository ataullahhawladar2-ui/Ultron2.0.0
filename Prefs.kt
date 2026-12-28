package com.example.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Stores the Gemini API key exclusively in EncryptedSharedPreferences
 * (AES256_SIV keys / AES256_GCM values). Non-secret UI preferences live in
 * a separate plain SharedPreferences file. Never logs secret values.
 */
class Prefs(context: Context) {

  private val appContext = context.applicationContext

  private val securePrefs: SharedPreferences by lazy {
    val masterKey = MasterKey.Builder(appContext)
      .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
      .build()
    EncryptedSharedPreferences.create(
      appContext,
      SECURE_PREFS_NAME,
      masterKey,
      EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
      EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )
  }

  private val settingsPrefs: SharedPreferences =
    appContext.getSharedPreferences(SETTINGS_PREFS_NAME, Context.MODE_PRIVATE)

  private val _settingsVersion = MutableStateFlow(0)
  val settingsVersion: StateFlow<Int> = _settingsVersion.asStateFlow()

  private fun bumpVersion() {
    _settingsVersion.value += 1
  }

  fun getApiKey(): String {
    return runCatching { securePrefs.getString(KEY_API_KEY, "") ?: "" }
      .getOrDefault("")
      .trim()
  }

  fun setApiKey(rawKey: String) {
    val cleaned = rawKey.trim()
    runCatching {
      securePrefs.edit().apply {
        if (cleaned.isEmpty()) remove(KEY_API_KEY) else putString(KEY_API_KEY, cleaned)
      }.apply()
    }
    bumpVersion()
  }

  fun hasApiKey(): Boolean = getApiKey().isNotEmpty()

  fun maskedApiKey(): String {
    val key = getApiKey()
    if (key.isEmpty()) return "not set"
    if (key.length <= 4) return "••••"
    return "…${key.takeLast(4)}"
  }

  fun getVoice(): String {
    val saved = settingsPrefs.getString(KEY_VOICE, UltronConstants.DEFAULT_VOICE)
    return if (saved != null && saved in UltronConstants.AVAILABLE_VOICES) {
      saved
    } else {
      UltronConstants.DEFAULT_VOICE
    }
  }

  fun setVoice(voice: String) {
    val valid = UltronConstants.AVAILABLE_VOICES.firstOrNull {
      it.equals(voice.trim(), ignoreCase = true)
    } ?: return
    settingsPrefs.edit().putString(KEY_VOICE, valid).apply()
    bumpVersion()
  }

  fun isWakeWordEnabled(): Boolean =
    settingsPrefs.getBoolean(KEY_WAKE_WORD_ENABLED, true)

  fun setWakeWordEnabled(enabled: Boolean) {
    settingsPrefs.edit().putBoolean(KEY_WAKE_WORD_ENABLED, enabled).apply()
    bumpVersion()
  }

  fun getThemeMode(): AppThemeMode =
    AppThemeMode.fromId(settingsPrefs.getString(KEY_THEME_MODE, AppThemeMode.BIO_GLOW.id))

  fun setThemeMode(mode: AppThemeMode) {
    settingsPrefs.edit().putString(KEY_THEME_MODE, mode.id).apply()
    bumpVersion()
  }

  fun getLanguage(): String =
    settingsPrefs.getString(KEY_LANGUAGE, UltronConstants.DEFAULT_LANGUAGE)
      ?.ifBlank { UltronConstants.DEFAULT_LANGUAGE }
      ?: UltronConstants.DEFAULT_LANGUAGE

  fun setLanguage(language: String) {
    settingsPrefs.edit().putString(KEY_LANGUAGE, language.trim().ifBlank { "auto" }).apply()
    bumpVersion()
  }

  fun getUserName(): String =
    settingsPrefs.getString(KEY_USER_NAME, "")?.trim().orEmpty()

  fun setUserName(name: String) {
    settingsPrefs.edit().putString(KEY_USER_NAME, name.trim()).apply()
    bumpVersion()
  }

  fun hasShownBatteryPrompt(): Boolean =
    settingsPrefs.getBoolean(KEY_BATTERY_PROMPT_SHOWN, false)

  fun markBatteryPromptShown() {
    settingsPrefs.edit().putBoolean(KEY_BATTERY_PROMPT_SHOWN, true).apply()
  }

  companion object {
    const val SECURE_PREFS_NAME = "ultron_secure_prefs"
    private const val SETTINGS_PREFS_NAME = "ultron_settings_prefs"
    private const val KEY_API_KEY = "gemini_api_key"
    private const val KEY_VOICE = "voice_name"
    private const val KEY_WAKE_WORD_ENABLED = "wake_word_enabled"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_LANGUAGE = "language"
    private const val KEY_USER_NAME = "user_name"
    private const val KEY_BATTERY_PROMPT_SHOWN = "battery_prompt_shown"
  }
}
