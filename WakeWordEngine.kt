package com.example.wake

import android.content.Context
import com.example.data.UltronConstants
import com.google.gson.JsonArray
import com.google.gson.JsonParser
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.File

/**
 * Offline wake word engine powered by Vosk with a strictly constrained grammar.
 * Fires exclusively on finalized matches to minimize false activations.
 */
class WakeWordEngine(
  private val context: Context,
  private val onWakePhraseDetected: (String) -> Unit,
  private val onStatusChanged: (String) -> Unit
) {

  private var model: Model? = null
  private var speechService: SpeechService? = null

  @Volatile
  private var active = false

  fun isRunning(): Boolean = active

  fun start(): Boolean {
    if (active) return true
    val modelDir: File = VoskModelLoader.unpackIfAvailable(context) ?: run {
      onStatusChanged("offline model not bundled (tap orb to talk)")
      return false
    }

    return runCatching {
      val loadedModel = model ?: Model(modelDir.absolutePath).also { model = it }
      val grammar = buildGrammarJson()
      val recognizer = Recognizer(loadedModel, SAMPLE_RATE_HZ, grammar)
      val service = SpeechService(recognizer, SAMPLE_RATE_HZ)
      speechService = service
      active = true
      onStatusChanged("listening for wake phrase")
      service.startListening(object : RecognitionListener {
        override fun onPartialResult(hypothesis: String?) {
          // Intentionally ignored — finalized matches only.
        }

        override fun onResult(hypothesis: String?) {
          checkFinalMatch(hypothesis)
        }

        override fun onFinalResult(hypothesis: String?) {
          checkFinalMatch(hypothesis)
        }

        override fun onError(exception: Exception?) {
          onStatusChanged("wake error: ${exception?.message ?: "unknown"}")
        }

        override fun onTimeout() {
          // Continuous wake loop managed by Vosk SpeechService.
        }
      })
      true
    }.getOrElse { ex ->
      stop()
      onStatusChanged("wake unavailable: ${ex.message ?: "init failed"}")
      false
    }
  }

  /**
   * Fully stops and releases the microphone immediately so Gemini Live can claim it.
   */
  fun stop() {
    active = false
    speechService?.let { service ->
      runCatching { service.stop() }
      runCatching { service.shutdown() }
    }
    speechService = null
    onStatusChanged("idle")
  }

  fun release() {
    stop()
    runCatching { model?.close() }
    model = null
  }

  private fun checkFinalMatch(hypothesis: String?) {
    if (!active || hypothesis.isNullOrBlank()) return
    val text = runCatching {
      JsonParser.parseString(hypothesis).asJsonObject.get("text")?.asString.orEmpty()
    }.getOrDefault("").trim().lowercase()
    if (text.isEmpty() || text == "[unk]") return

    val matched = UltronConstants.WAKE_PHRASES.firstOrNull { phrase ->
      text == phrase || text.contains(phrase)
    }
    if (matched != null) {
      onWakePhraseDetected(matched)
    }
  }

  private fun buildGrammarJson(): String {
    val array = JsonArray()
    UltronConstants.WAKE_PHRASES.forEach { array.add(it) }
    array.add("[unk]")
    return array.toString()
  }

  companion object {
    private const val SAMPLE_RATE_HZ = 16_000f
  }
}
