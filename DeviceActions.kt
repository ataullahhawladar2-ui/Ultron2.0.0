package com.example.tools

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.view.KeyEvent
import androidx.core.content.ContextCompat

/**
 * Real Android device control implementations for apps, URLs, media, volume,
 * flashlight, alarms, timers, and contact calling.
 */
class DeviceActions(private val context: Context) {

  private val appContext = context.applicationContext

  fun openApp(appName: String): String {
    val cleanName = appName.trim()
    if (cleanName.isEmpty()) return "error: app_name is empty"
    if (BlockedApps.isAppNameBlocked(cleanName)) {
      return "blocked: security policy prohibits opening banking, wallet, or password apps"
    }

    val pm = appContext.packageManager
    val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
      addCategory(Intent.CATEGORY_LAUNCHER)
    }
    val matches = pm.queryIntentActivities(launcherIntent, PackageManager.MATCH_ALL)
    val best = matches.firstOrNull {
      it.loadLabel(pm).toString().equals(cleanName, ignoreCase = true)
    } ?: matches.firstOrNull {
      it.loadLabel(pm).toString().contains(cleanName, ignoreCase = true)
    } ?: return "error: app '$cleanName' not found"

    val pkg = best.activityInfo.packageName
    if (BlockedApps.isPackageBlocked(pkg)) {
      return "blocked: security policy prohibits opening $pkg"
    }
    val launch = pm.getLaunchIntentForPackage(pkg)
      ?: return "error: unable to launch $pkg"
    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatching {
      appContext.startActivity(launch)
      "ok: opened ${best.loadLabel(pm)}"
    }.getOrElse { "error: failed to launch ${best.loadLabel(pm)}" }
  }

  fun openUrl(rawUrl: String): String {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty()) return "error: url is empty"
    val candidate = if (trimmed.startsWith("http://", ignoreCase = true) ||
      trimmed.startsWith("https://", ignoreCase = true)
    ) trimmed else "https://$trimmed"

    val uri = runCatching { Uri.parse(candidate) }.getOrNull()
      ?: return "error: invalid url"
    val scheme = uri.scheme?.lowercase()
    if (scheme != "http" && scheme != "https") {
      return "blocked: only http and https URLs are allowed"
    }
    if (uri.host.isNullOrBlank()) return "error: missing url host"

    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatching {
      appContext.startActivity(intent)
      "ok: opened ${uri.host}"
    }.getOrElse { "error: no browser available" }
  }

  fun mediaControl(action: String): String {
    val keyCode = when (action.lowercase()) {
      "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
      "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
      "toggle" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
      "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
      "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
      "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
      else -> return "error: unknown media action '$action'"
    }
    val am = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
    am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    return "ok: media $action"
  }

  fun setVolume(percent: Int?, direction: String?): String {
    val am = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    return when {
      percent != null -> {
        val clamped = percent.coerceIn(0, 100)
        val index = (max * clamped / 100f).toInt().coerceIn(0, max)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0)
        "ok: media volume set to $clamped%"
      }
      direction.equals("up", ignoreCase = true) -> {
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
        "ok: volume raised"
      }
      direction.equals("down", ignoreCase = true) -> {
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0)
        "ok: volume lowered"
      }
      direction.equals("mute", ignoreCase = true) -> {
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
        "ok: media muted"
      }
      else -> "error: specify percent or direction"
    }
  }

  fun setFlashlight(on: Boolean): String {
    val cm = appContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    val cameraId = runCatching {
      cm.cameraIdList.firstOrNull { id ->
        val chars = cm.getCameraCharacteristics(id)
        val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        val lens = chars.get(CameraCharacteristics.LENS_FACING)
        hasFlash && lens == CameraCharacteristics.LENS_FACING_BACK
      }
    }.getOrNull() ?: return "error: no rear flashlight available"

    return runCatching {
      cm.setTorchMode(cameraId, on)
      if (on) "ok: flashlight on" else "ok: flashlight off"
    }.getOrElse { "error: unable to toggle flashlight" }
  }

  fun setAlarm(hour: Int, minute: Int, label: String?): String {
    val h = hour.coerceIn(0, 23)
    val m = minute.coerceIn(0, 59)
    val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      putExtra(AlarmClock.EXTRA_HOUR, h)
      putExtra(AlarmClock.EXTRA_MINUTES, m)
      putExtra(AlarmClock.EXTRA_SKIP_UI, true)
      if (!label.isNullOrBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, label.trim())
    }
    return runCatching {
      appContext.startActivity(intent)
      "ok: alarm set for %02d:%02d".format(h, m)
    }.getOrElse { "error: clock app unavailable" }
  }

  fun setTimer(seconds: Int, label: String?): String {
    val secs = seconds.coerceAtLeast(1)
    val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      putExtra(AlarmClock.EXTRA_LENGTH, secs)
      putExtra(AlarmClock.EXTRA_SKIP_UI, true)
      if (!label.isNullOrBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, label.trim())
    }
    return runCatching {
      appContext.startActivity(intent)
      "ok: timer started for ${secs}s"
    }.getOrElse { "error: clock app unavailable" }
  }

  suspend fun callContact(name: String, userConfirmed: Boolean): String {
    val query = name.trim()
    if (query.isEmpty()) return "error: contact name is empty"
    if (!userConfirmed) {
      return "confirmation_required: ask the user to confirm before calling $query, then call again with user_confirmed=true"
    }

    val hasContacts = ContextCompat.checkSelfPermission(
      appContext,
      Manifest.permission.READ_CONTACTS
    ) == PackageManager.PERMISSION_GRANTED ||
      PermissionProxyActivity.request(appContext, Manifest.permission.READ_CONTACTS)

    if (!hasContacts) return "error: READ_CONTACTS permission denied"

    val number = lookupPhoneNumber(query) ?: return "error: contact '$query' not found"

    val hasCall = ContextCompat.checkSelfPermission(
      appContext,
      Manifest.permission.CALL_PHONE
    ) == PackageManager.PERMISSION_GRANTED ||
      PermissionProxyActivity.request(appContext, Manifest.permission.CALL_PHONE)

    val action = if (hasCall) Intent.ACTION_CALL else Intent.ACTION_DIAL
    val intent = Intent(action, Uri.parse("tel:${Uri.encode(number)}")).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatching {
      appContext.startActivity(intent)
      if (hasCall) "ok: calling $query" else "ok: opened dialer for $query"
    }.getOrElse { "error: could not initiate call" }
  }

  private fun lookupPhoneNumber(contactName: String): String? {
    val projection = arrayOf(
      ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
      ContactsContract.CommonDataKinds.Phone.NUMBER
    )
    val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
    val args = arrayOf("%$contactName%")
    return runCatching {
      appContext.contentResolver.query(
        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
        projection,
        selection,
        args,
        null
      )?.use { cursor ->
        if (cursor.moveToFirst()) {
          cursor.getString(1)?.trim()?.takeIf { it.isNotEmpty() }
        } else {
          null
        }
      }
    }.getOrNull()
  }
}
