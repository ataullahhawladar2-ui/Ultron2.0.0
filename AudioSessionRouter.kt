package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build

/**
 * Manages transient audio focus, MODE_IN_COMMUNICATION routing, and speakerphone
 * fallback when no wired or Bluetooth headset is attached.
 */
class AudioSessionRouter(context: Context) {

  private val audioManager =
    context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

  private var focusRequest: AudioFocusRequest? = null
  private var previousMode: Int = AudioManager.MODE_NORMAL
  private var isActive = false

  @Suppress("DEPRECATION")
  fun acquire() {
    if (isActive) return
    previousMode = audioManager.mode

    val attributes = AudioAttributes.Builder()
      .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
      .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
      .build()

    val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
      .setAudioAttributes(attributes)
      .setWillPauseWhenDucked(false)
      .setOnAudioFocusChangeListener { }
      .build()

    focusRequest = request
    audioManager.requestAudioFocus(request)
    audioManager.mode = AudioManager.MODE_IN_COMMUNICATION

    val hasHeadset = hasExternalAudioRoute()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      val targetDevice = if (!hasHeadset) {
        audioManager.availableCommunicationDevices.firstOrNull {
          it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        }
      } else {
        null
      }
      if (targetDevice != null) {
        runCatching { audioManager.setCommunicationDevice(targetDevice) }
      }
    } else {
      audioManager.isSpeakerphoneOn = !hasHeadset
    }
    isActive = true
  }

  @Suppress("DEPRECATION")
  fun release() {
    if (!isActive) return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      runCatching { audioManager.clearCommunicationDevice() }
    } else {
      audioManager.isSpeakerphoneOn = false
    }
    focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
    focusRequest = null
    audioManager.mode = previousMode
    isActive = false
  }

  private fun hasExternalAudioRoute(): Boolean {
    val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
    return outputs.any { device ->
      when (device.type) {
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_BLE_HEADSET -> true
        else -> false
      }
    }
  }
}
