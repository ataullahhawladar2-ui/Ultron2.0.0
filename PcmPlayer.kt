package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Low-latency 24 kHz mono 16-bit PCM streaming player with an atomic generation
 * counter for instant barge-in interruption.
 */
class PcmPlayer(
  private val onLevel: (Float) -> Unit = {}
) {

  private val generation = AtomicInteger(0)
  private val executor = Executors.newSingleThreadExecutor()
  private var audioTrack: AudioTrack? = null

  @Volatile
  private var released = false

  fun currentGeneration(): Int = generation.get()

  fun start() {
    if (released || audioTrack != null) return
    val minBuffer = AudioTrack.getMinBufferSize(
      SAMPLE_RATE_HZ,
      AudioFormat.CHANNEL_OUT_MONO,
      AudioFormat.ENCODING_PCM_16BIT
    )
    if (minBuffer <= 0) return

    val attributes = AudioAttributes.Builder()
      .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
      .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
      .build()

    val format = AudioFormat.Builder()
      .setSampleRate(SAMPLE_RATE_HZ)
      .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
      .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
      .build()

    val track = runCatching {
      AudioTrack.Builder()
        .setAudioAttributes(attributes)
        .setAudioFormat(format)
        .setBufferSizeInBytes(maxOf(minBuffer * 2, 4096))
        .setTransferMode(AudioTrack.MODE_STREAM)
        .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        .build()
    }.getOrNull() ?: return

    runCatching { track.play() }
    audioTrack = track
  }

  fun enqueue(pcmBytes: ByteArray, expectedGeneration: Int = generation.get()) {
    if (released || pcmBytes.isEmpty()) return
    if (audioTrack == null) start()
    executor.execute {
      if (released || expectedGeneration != generation.get()) return@execute
      val track = audioTrack ?: return@execute
      val level = MicRecorder.computeRmsLevel(pcmBytes)
      onLevel(level)
      var written = 0
      while (written < pcmBytes.size && expectedGeneration == generation.get() && !released) {
        val count = track.write(
          pcmBytes,
          written,
          pcmBytes.size - written,
          AudioTrack.WRITE_BLOCKING
        )
        if (count <= 0) break
        written += count
      }
    }
  }

  /**
   * Instantly invalidates queued audio frames and flushes the AudioTrack buffer.
   */
  fun interrupt() {
    generation.incrementAndGet()
    onLevel(0f)
    audioTrack?.let { track ->
      runCatching {
        track.pause()
        track.flush()
        track.play()
      }
    }
  }

  fun stop() {
    generation.incrementAndGet()
    onLevel(0f)
    audioTrack?.let { track ->
      runCatching {
        track.pause()
        track.flush()
        track.stop()
      }
      runCatching { track.release() }
    }
    audioTrack = null
  }

  fun release() {
    released = true
    stop()
    executor.shutdownNow()
  }

  companion object {
    const val SAMPLE_RATE_HZ = 24_000
  }
}
