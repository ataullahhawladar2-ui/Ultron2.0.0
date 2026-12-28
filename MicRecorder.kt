package com.example.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * Captures 16 kHz mono 16-bit PCM in 20 ms (640-byte) chunks with AEC + NS
 * and a 180 ms initial mute window to suppress start-up pops.
 */
class MicRecorder(
  private val onChunk: (pcmBytes: ByteArray, level: Float) -> Unit,
  private val onError: (String) -> Unit
) {

  private var audioRecord: AudioRecord? = null
  private var echoCanceler: AcousticEchoCanceler? = null
  private var noiseSuppressor: NoiseSuppressor? = null
  private var recordJob: Job? = null
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  @Volatile
  private var running = false

  @SuppressLint("MissingPermission")
  fun start(): Boolean {
    if (running) return true
    val minBuffer = AudioRecord.getMinBufferSize(
      SAMPLE_RATE_HZ,
      AudioFormat.CHANNEL_IN_MONO,
      AudioFormat.ENCODING_PCM_16BIT
    )
    if (minBuffer <= 0) {
      onError("AudioRecord buffer unavailable")
      return false
    }

    val bufferSize = maxOf(minBuffer * 2, CHUNK_BYTES * 8)
    val record = createRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, bufferSize)
      ?: createRecord(MediaRecorder.AudioSource.MIC, bufferSize)

    if (record == null || record.state != AudioRecord.STATE_INITIALIZED) {
      record?.release()
      onError("Microphone initialization failed")
      return false
    }

    audioRecord = record
    attachEffects(record.audioSessionId)

    running = true
    return runCatching {
      record.startRecording()
      val startMs = SystemClock.elapsedRealtime()
      recordJob = scope.launch {
        val chunk = ByteArray(CHUNK_BYTES)
        while (isActive && running) {
          var offset = 0
          while (offset < CHUNK_BYTES && running) {
            val read = record.read(chunk, offset, CHUNK_BYTES - offset)
            if (read < 0) {
              if (running) onError("Mic read error ($read)")
              running = false
              break
            }
            if (read == 0) continue
            offset += read
          }
          if (!running || offset < CHUNK_BYTES) break

          val elapsed = SystemClock.elapsedRealtime() - startMs
          if (elapsed < INITIAL_MUTE_MS) continue

          val level = computeRmsLevel(chunk)
          onChunk(chunk.copyOf(), level)
        }
      }
      true
    }.getOrElse { ex ->
      stop()
      onError(ex.message ?: "Microphone start failed")
      false
    }
  }

  fun stop() {
    running = false
    recordJob?.cancel()
    recordJob = null
    runCatching { echoCanceler?.release() }
    echoCanceler = null
    runCatching { noiseSuppressor?.release() }
    noiseSuppressor = null
    audioRecord?.let { record ->
      runCatching {
        if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
          record.stop()
        }
      }
      runCatching { record.release() }
    }
    audioRecord = null
  }

  @SuppressLint("MissingPermission")
  private fun createRecord(source: Int, bufferSize: Int): AudioRecord? {
    return runCatching {
      AudioRecord(
        source,
        SAMPLE_RATE_HZ,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
        bufferSize
      ).takeIf { it.state == AudioRecord.STATE_INITIALIZED }
    }.getOrNull()
  }

  private fun attachEffects(sessionId: Int) {
    if (AcousticEchoCanceler.isAvailable()) {
      echoCanceler = runCatching {
        AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
      }.getOrNull()
    }
    if (NoiseSuppressor.isAvailable()) {
      noiseSuppressor = runCatching {
        NoiseSuppressor.create(sessionId)?.apply { enabled = true }
      }.getOrNull()
    }
  }

  companion object {
    const val SAMPLE_RATE_HZ = 16_000
    const val CHUNK_BYTES = 640 // 20 ms at 16 kHz mono 16-bit PCM
    private const val INITIAL_MUTE_MS = 180L

    fun computeRmsLevel(pcm: ByteArray): Float {
      val sampleCount = pcm.size / 2
      if (sampleCount == 0) return 0f
      var sum = 0.0
      var i = 0
      while (i + 1 < pcm.size) {
        val lo = pcm[i].toInt() and 0xFF
        val hi = pcm[i + 1].toInt() shl 8
        val sample = (hi or lo).toShort().toDouble() / 32768.0
        sum += sample * sample
        i += 2
      }
      val rms = sqrt(sum / sampleCount).toFloat()
      return (rms * 3.8f).coerceIn(0f, 1f)
    }
  }
}
