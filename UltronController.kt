package com.example.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.example.R
import com.example.audio.AudioSessionRouter
import com.example.audio.MicRecorder
import com.example.audio.PcmPlayer
import com.example.data.ApiKeyTestStatus
import com.example.data.AppThemeMode
import com.example.data.AssistantState
import com.example.data.Prefs
import com.example.data.UltronConstants
import com.example.data.UltronUiState
import com.example.live.LiveClient
import com.example.live.LiveClientListener
import com.example.live.LiveToolCall
import com.example.tools.ToolDispatcher
import com.example.wake.VoskModelLoader
import com.example.wake.WakeWordEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Single-owner coordinator managing microphone handoff between offline Vosk
 * wake word detection and Gemini Live sessions, serialized by a Mutex.
 */
class UltronController(
  context: Context,
  val prefs: Prefs
) {

  private val appContext = context.applicationContext
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val micMutex = Mutex()

  private val audioRouter = AudioSessionRouter(appContext)
  private val liveClient = LiveClient()
  private val previewClient = LiveClient()
  private var silenceJob: Job? = null
  private var reconnectAttempts = 0
  private var lastActivityMs = 0L

  private val pcmPlayer = PcmPlayer { level ->
    if (_uiState.value.assistantState == AssistantState.SPEAKING) {
      _uiState.update { it.copy(audioLevel = level) }
    }
  }

  private val micRecorder = MicRecorder(
    onChunk = { pcmBytes, level ->
      if (level > 0.08f) {
        lastActivityMs = SystemClock.elapsedRealtime()
      }
      liveClient.sendAudioChunk(pcmBytes)
      if (_uiState.value.assistantState == AssistantState.LISTENING) {
        _uiState.update { it.copy(audioLevel = level) }
      }
    },
    onError = { msg ->
      scope.launch {
        _uiState.update { it.copy(lastError = msg) }
        returnToStandby()
      }
    }
  )

  private val wakeEngine = WakeWordEngine(
    context = appContext,
    onWakePhraseDetected = {
      scope.launch {
        if (_uiState.value.isSystemActive && _uiState.value.assistantState == AssistantState.STANDBY) {
          startLiveSession()
        }
      }
    },
    onStatusChanged = { status ->
      _uiState.update { it.copy(wakeEngineStatus = status) }
    }
  )

  private val toolDispatcher = ToolDispatcher(
    context = appContext,
    prefs = prefs,
    onVoiceChanged = { voice ->
      _uiState.update { it.copy(selectedVoice = voice) }
    },
    onTaskSummary = { summary ->
      _uiState.update { it.copy(lastToolSummary = summary) }
    }
  )

  private val _uiState = MutableStateFlow(buildInitialState())
  val uiState: StateFlow<UltronUiState> = _uiState.asStateFlow()

  init {
    scope.launch {
      UltronAccessibilityService.isConnected.collect { connected ->
        _uiState.update { it.copy(accessibilityEnabled = connected) }
      }
    }
  }

  fun refreshSystemStatus() {
    val hasMic = isGranted(Manifest.permission.RECORD_AUDIO)
    val hasNotif = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
      isGranted(Manifest.permission.POST_NOTIFICATIONS)
    val hasContacts = isGranted(Manifest.permission.READ_CONTACTS)
    val hasCall = isGranted(Manifest.permission.CALL_PHONE)
    val hasKey = prefs.hasApiKey()
    val a11y = UltronAccessibilityService.isConnected.value
    val modelAvail = VoskModelLoader.isModelBundledOrReady(appContext)

    _uiState.update { current ->
      val nextStatus = when {
        !hasKey && current.isSystemActive -> "add your api key in settings"
        !current.isSystemActive -> AssistantState.OFF.label
        else -> current.assistantState.label
      }
      current.copy(
        hasApiKey = hasKey,
        maskedApiKey = prefs.maskedApiKey(),
        selectedVoice = prefs.getVoice(),
        wakeWordEnabled = prefs.isWakeWordEnabled(),
        wakeModelAvailable = modelAvail,
        themeMode = prefs.getThemeMode(),
        language = prefs.getLanguage(),
        userName = prefs.getUserName(),
        accessibilityEnabled = a11y,
        hasMicPermission = hasMic,
        hasNotificationPermission = hasNotif,
        hasContactsPermission = hasContacts,
        hasCallPermission = hasCall,
        statusMessage = nextStatus
      )
    }
  }

  /**
   * One-tap ON/OFF system toggle from the Home screen.
   */
  fun setSystemActive(active: Boolean) {
    scope.launch {
      if (active) {
        refreshSystemStatus()
        if (!prefs.hasApiKey()) {
          _uiState.update {
            it.copy(
              isSystemActive = false,
              assistantState = AssistantState.OFF,
              statusMessage = "add your api key in settings",
              audioLevel = 0f
            )
          }
          return@launch
        }
        UltronForegroundService.start(
          appContext,
          appContext.getString(R.string.notification_status_standby)
        )
        if (!prefs.hasShownBatteryPrompt() &&
          !UltronForegroundService.isIgnoringBatteryOptimizations(appContext)
        ) {
          prefs.markBatteryPromptShown()
          UltronForegroundService.openBatteryOptimizationSettings(appContext)
        }
        _uiState.update {
          it.copy(
            isSystemActive = true,
            assistantState = AssistantState.STANDBY,
            statusMessage = AssistantState.STANDBY.label,
            lastError = null
          )
        }
        if (prefs.isWakeWordEnabled() && isGranted(Manifest.permission.RECORD_AUDIO)) {
          micMutex.withLock {
            wakeEngine.start()
          }
        }
      } else {
        stopEverything()
      }
    }
  }

  /**
   * Tapping the center hexagonal shield core toggles a live Gemini voice turn when ON.
   */
  fun onCoreTapped() {
    val state = _uiState.value
    if (!state.hasApiKey) {
      _uiState.update { it.copy(statusMessage = "add your api key in settings") }
      return
    }
    if (!state.isSystemActive) {
      setSystemActive(true)
      return
    }
    scope.launch {
      if (state.assistantState == AssistantState.STANDBY) {
        startLiveSession()
      } else {
        returnToStandby()
      }
    }
  }

  fun startLiveSession() {
    scope.launch {
      micMutex.withLock {
        val apiKey = prefs.getApiKey()
        if (apiKey.isEmpty()) {
          _uiState.update {
            it.copy(
              assistantState = AssistantState.OFF,
              isSystemActive = false,
              statusMessage = "add your api key in settings"
            )
          }
          return@withLock
        }
        if (!isGranted(Manifest.permission.RECORD_AUDIO)) {
          _uiState.update {
            it.copy(
              lastError = "Microphone permission required",
              statusMessage = "mic permission needed"
            )
          }
          return@withLock
        }

        // Release offline wake word microphone cleanly before starting Gemini Live.
        wakeEngine.stop()
        reconnectAttempts = 0
        toolDispatcher.resetTaskBudget()

        audioRouter.acquire()
        pcmPlayer.start()
        lastActivityMs = SystemClock.elapsedRealtime()
        _uiState.update {
          it.copy(
            assistantState = AssistantState.THINKING,
            statusMessage = AssistantState.THINKING.label,
            lastError = null
          )
        }
        UltronForegroundService.updateStatus(
          appContext,
          appContext.getString(R.string.notification_status_live)
        )
        connectLiveSocket(apiKey)
      }
    }
  }

  private fun connectLiveSocket(apiKey: String) {
    liveClient.connect(
      apiKey = apiKey,
      voice = prefs.getVoice(),
      userName = prefs.getUserName(),
      language = prefs.getLanguage(),
      callback = object : LiveClientListener {
        override fun onSetupComplete() {
          scope.launch {
            reconnectAttempts = 0
            val started = micRecorder.start()
            if (started) {
              _uiState.update {
                it.copy(
                  assistantState = AssistantState.LISTENING,
                  statusMessage = AssistantState.LISTENING.label
                )
              }
              startSilenceWatcher()
            } else {
              returnToStandby()
            }
          }
        }

        override fun onAudioPcm(pcm24k: ByteArray) {
          lastActivityMs = SystemClock.elapsedRealtime()
          val gen = pcmPlayer.currentGeneration()
          pcmPlayer.enqueue(pcm24k, gen)
          _uiState.update {
            it.copy(
              assistantState = AssistantState.SPEAKING,
              statusMessage = AssistantState.SPEAKING.label
            )
          }
        }

        override fun onInterrupted() {
          pcmPlayer.interrupt()
          lastActivityMs = SystemClock.elapsedRealtime()
          _uiState.update {
            it.copy(
              assistantState = AssistantState.LISTENING,
              statusMessage = AssistantState.LISTENING.label,
              audioLevel = 0f
            )
          }
        }

        override fun onTurnComplete() {
          lastActivityMs = SystemClock.elapsedRealtime()
          _uiState.update {
            if (it.isSystemActive && it.assistantState == AssistantState.SPEAKING) {
              it.copy(
                assistantState = AssistantState.LISTENING,
                statusMessage = AssistantState.LISTENING.label,
                audioLevel = 0f
              )
            } else {
              it
            }
          }
        }

        override fun onToolCalls(calls: List<LiveToolCall>) {
          lastActivityMs = SystemClock.elapsedRealtime()
          _uiState.update {
            it.copy(
              assistantState = AssistantState.THINKING,
              statusMessage = AssistantState.THINKING.label
            )
          }
          scope.launch(Dispatchers.IO) {
            val responses = calls.map { call ->
              call to toolDispatcher.dispatch(call)
            }
            liveClient.sendToolResponses(responses)
          }
        }

        override fun onGoAway() {
          scope.launch { attemptQuietReconnect() }
        }

        override fun onDisconnected(code: Int, reason: String) {
          scope.launch {
            if (_uiState.value.isSystemActive &&
              _uiState.value.assistantState != AssistantState.STANDBY &&
              _uiState.value.assistantState != AssistantState.OFF
            ) {
              attemptQuietReconnect()
            }
          }
        }

        override fun onError(message: String) {
          scope.launch {
            _uiState.update { it.copy(lastError = message) }
          }
        }
      }
    )
  }

  private suspend fun attemptQuietReconnect() {
    if (reconnectAttempts >= UltronConstants.MAX_RECONNECT_RETRIES) {
      returnToStandby()
      return
    }
    reconnectAttempts += 1
    micRecorder.stop()
    val apiKey = prefs.getApiKey()
    if (apiKey.isEmpty() || !_uiState.value.isSystemActive) {
      returnToStandby()
      return
    }
    delay(450L)
    connectLiveSocket(apiKey)
  }

  private fun startSilenceWatcher() {
    silenceJob?.cancel()
    silenceJob = scope.launch {
      while (_uiState.value.isSystemActive &&
        _uiState.value.assistantState != AssistantState.STANDBY &&
        _uiState.value.assistantState != AssistantState.OFF
      ) {
        delay(1000L)
        val idle = SystemClock.elapsedRealtime() - lastActivityMs
        if (idle >= UltronConstants.SILENCE_TIMEOUT_MS &&
          _uiState.value.assistantState == AssistantState.LISTENING
        ) {
          returnToStandby()
          break
        }
      }
    }
  }

  private suspend fun returnToStandby() {
    micMutex.withLock {
      silenceJob?.cancel()
      silenceJob = null
      micRecorder.stop()
      liveClient.disconnect()
      pcmPlayer.stop()
      audioRouter.release()

      if (!_uiState.value.isSystemActive) {
        _uiState.update {
          it.copy(
            assistantState = AssistantState.OFF,
            statusMessage = AssistantState.OFF.label,
            audioLevel = 0f
          )
        }
        return@withLock
      }

      _uiState.update {
        it.copy(
          assistantState = AssistantState.STANDBY,
          statusMessage = AssistantState.STANDBY.label,
          audioLevel = 0f
        )
      }
      UltronForegroundService.updateStatus(
        appContext,
        appContext.getString(R.string.notification_status_standby)
      )
      if (prefs.isWakeWordEnabled() && isGranted(Manifest.permission.RECORD_AUDIO)) {
        wakeEngine.start()
      }
    }
  }

  private suspend fun stopEverything() {
    micMutex.withLock {
      silenceJob?.cancel()
      silenceJob = null
      micRecorder.stop()
      liveClient.disconnect()
      previewClient.disconnect()
      pcmPlayer.stop()
      wakeEngine.stop()
      audioRouter.release()
      UltronForegroundService.stop(appContext)
      _uiState.update {
        it.copy(
          isSystemActive = false,
          assistantState = AssistantState.OFF,
          statusMessage = if (prefs.hasApiKey()) AssistantState.OFF.label else "add your api key in settings",
          audioLevel = 0f
        )
      }
    }
  }

  fun saveApiKey(rawKey: String) {
    prefs.setApiKey(rawKey)
    _uiState.update {
      it.copy(
        apiTestStatus = ApiKeyTestStatus.IDLE,
        apiTestMessage = null
      )
    }
    refreshSystemStatus()
  }

  fun clearApiKey() {
    prefs.setApiKey("")
    setSystemActive(false)
    _uiState.update {
      it.copy(
        apiTestStatus = ApiKeyTestStatus.IDLE,
        apiTestMessage = null
      )
    }
    refreshSystemStatus()
  }

  fun testApiKey() {
    val key = prefs.getApiKey()
    if (key.isEmpty()) {
      _uiState.update {
        it.copy(
          apiTestStatus = ApiKeyTestStatus.FAILED,
          apiTestMessage = "Enter an API key first"
        )
      }
      return
    }
    scope.launch(Dispatchers.IO) {
      _uiState.update {
        it.copy(
          apiTestStatus = ApiKeyTestStatus.TESTING,
          apiTestMessage = "Testing setupComplete (9s timeout)…"
        )
      }
      val result = liveClient.testSetupComplete(key, prefs.getVoice())
      result.onSuccess { msg ->
        _uiState.update {
          it.copy(
            apiTestStatus = ApiKeyTestStatus.SUCCESS,
            apiTestMessage = msg
          )
        }
      }.onFailure { err ->
        _uiState.update {
          it.copy(
            apiTestStatus = ApiKeyTestStatus.FAILED,
            apiTestMessage = err.message ?: "Connection failed"
          )
        }
      }
    }
  }

  fun selectVoice(voice: String) {
    prefs.setVoice(voice)
    _uiState.update { it.copy(selectedVoice = voice, voicePreviewMessage = null) }
  }

  fun previewVoice(voice: String = prefs.getVoice()) {
    val key = prefs.getApiKey()
    if (key.isEmpty()) {
      _uiState.update { it.copy(voicePreviewMessage = "Add your API key first") }
      return
    }
    previewClient.disconnect()
    audioRouter.acquire()
    pcmPlayer.start()
    _uiState.update {
      it.copy(
        isPreviewingVoice = true,
        voicePreviewMessage = "Connecting $voice…"
      )
    }
    previewClient.connect(
      apiKey = key,
      voice = voice,
      userName = prefs.getUserName(),
      language = "en",
      callback = object : LiveClientListener {
        override fun onSetupComplete() {
          previewClient.sendTextPrompt("Say only: Ultron 20.0 online.")
          _uiState.update { it.copy(voicePreviewMessage = "Playing preview…") }
        }

        override fun onAudioPcm(pcm24k: ByteArray) {
          pcmPlayer.enqueue(pcm24k, pcmPlayer.currentGeneration())
        }

        override fun onInterrupted() {
          pcmPlayer.interrupt()
        }

        override fun onTurnComplete() {
          scope.launch {
            delay(650L)
            previewClient.disconnect()
            if (!_uiState.value.isSystemActive ||
              _uiState.value.assistantState == AssistantState.STANDBY
            ) {
              audioRouter.release()
            }
            _uiState.update {
              it.copy(
                isPreviewingVoice = false,
                voicePreviewMessage = "$voice ready"
              )
            }
          }
        }

        override fun onToolCalls(calls: List<LiveToolCall>) {}
        override fun onGoAway() {}

        override fun onDisconnected(code: Int, reason: String) {
          scope.launch {
            _uiState.update { it.copy(isPreviewingVoice = false) }
          }
        }

        override fun onError(message: String) {
          scope.launch {
            previewClient.disconnect()
            _uiState.update {
              it.copy(
                isPreviewingVoice = false,
                voicePreviewMessage = message
              )
            }
          }
        }
      }
    )
  }

  fun setWakeWordEnabled(enabled: Boolean) {
    prefs.setWakeWordEnabled(enabled)
    _uiState.update { it.copy(wakeWordEnabled = enabled) }
    scope.launch {
      if (_uiState.value.isSystemActive && _uiState.value.assistantState == AssistantState.STANDBY) {
        micMutex.withLock {
          if (enabled && isGranted(Manifest.permission.RECORD_AUDIO)) {
            wakeEngine.start()
          } else {
            wakeEngine.stop()
          }
        }
      }
    }
  }

  fun setThemeMode(mode: AppThemeMode) {
    prefs.setThemeMode(mode)
    _uiState.update { it.copy(themeMode = mode) }
  }

  fun setUserName(name: String) {
    prefs.setUserName(name)
    _uiState.update { it.copy(userName = prefs.getUserName()) }
  }

  fun setLanguage(language: String) {
    prefs.setLanguage(language)
    _uiState.update { it.copy(language = prefs.getLanguage()) }
  }

  fun toggleDebugRow() {
    _uiState.update { it.copy(debugEnabled = !it.debugEnabled) }
  }

  fun setDebugState(state: AssistantState) {
    _uiState.update {
      it.copy(
        assistantState = state,
        statusMessage = state.label,
        isSystemActive = state != AssistantState.OFF
      )
    }
  }

  fun setDebugAudioLevel(level: Float) {
    _uiState.update {
      it.copy(
        debugAudioLevel = level.coerceIn(0f, 1f),
        audioLevel = level.coerceIn(0f, 1f)
      )
    }
  }

  fun setDebugPulse(enabled: Boolean) {
    _uiState.update { it.copy(debugPulseEnabled = enabled) }
  }

  private fun isGranted(permission: String): Boolean =
    ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED

  private fun buildInitialState(): UltronUiState {
    val hasKey = prefs.hasApiKey()
    return UltronUiState(
      isSystemActive = false,
      assistantState = AssistantState.OFF,
      statusMessage = if (hasKey) AssistantState.OFF.label else "add your api key in settings",
      hasApiKey = hasKey,
      maskedApiKey = prefs.maskedApiKey(),
      selectedVoice = prefs.getVoice(),
      wakeWordEnabled = prefs.isWakeWordEnabled(),
      wakeModelAvailable = VoskModelLoader.isModelBundledOrReady(appContext),
      themeMode = prefs.getThemeMode(),
      language = prefs.getLanguage(),
      userName = prefs.getUserName(),
      accessibilityEnabled = UltronAccessibilityService.isConnected.value
    )
  }
}
