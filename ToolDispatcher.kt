package com.example.tools

import android.content.Context
import com.example.data.Prefs
import com.example.data.UltronConstants
import com.example.live.LiveToolCall
import com.example.service.UltronAccessibilityService
import com.google.gson.JsonObject
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Dispatches all 16 ULTRON 20.0 phone control tools with a 25-step budget,
 * 3-repeat stuck detector, 5-second timeout, and code-enforced safety checks.
 */
class ToolDispatcher(
  context: Context,
  private val prefs: Prefs,
  private val onVoiceChanged: (String) -> Unit,
  private val onTaskSummary: (String) -> Unit
) {

  private val deviceActions = DeviceActions(context)
  private var stepCount = 0
  private var lastSignature = ""
  private var repeatCount = 0

  fun resetTaskBudget() {
    stepCount = 0
    lastSignature = ""
    repeatCount = 0
  }

  suspend fun dispatch(call: LiveToolCall): JsonObject {
    if (call.name == "task_done") {
      val summary = call.args.str("summary").ifBlank { "Task complete" }
      resetTaskBudget()
      onTaskSummary(summary)
      return resultObj("ok: $summary")
    }

    stepCount += 1
    if (stepCount > UltronConstants.MAX_TOOL_STEPS) {
      return resultObj("error: step budget (25) exceeded; stop and summarize progress to the user")
    }

    val signature = "${call.name}:${call.args.keySet().sorted().joinToString(",")}"
    if (signature == lastSignature && call.name != "inspect_screen" && call.name != "wait") {
      repeatCount += 1
      if (repeatCount >= UltronConstants.MAX_REPEATED_TOOL_CALLS) {
        return resultObj("error: stuck detector triggered after 3 repeated '${call.name}' calls; try a different strategy or ask the user")
      }
    } else {
      lastSignature = signature
      repeatCount = 1
    }

    val output = withTimeoutOrNull(UltronConstants.TOOL_TIMEOUT_MS) {
      executeSingleTool(call)
    } ?: "error: tool '${call.name}' timed out after 5s"

    return resultObj(output)
  }

  private suspend fun executeSingleTool(call: LiveToolCall): String {
    val a = call.args
    val a11y = UltronAccessibilityService.instance

    return when (call.name) {
      "inspect_screen" -> a11y?.inspectScreen()
        ?: "error: Accessibility Service is disabled. Tell the user to enable ULTRON 20.0 in Settings > phone control."

      "tap" -> a11y?.tap(
        number = a.intOrNull("number"),
        label = a.strOrNull("label"),
        mode = a.strOrNull("mode"),
        userConfirmed = a.bool("user_confirmed")
      ) ?: "error: Accessibility Service is disabled."

      "type_text" -> a11y?.typeText(
        number = a.intOrNull("number"),
        label = a.strOrNull("label"),
        text = a.str("text"),
        submit = a.bool("submit"),
        clearFirst = a.bool("clear_first")
      ) ?: "error: Accessibility Service is disabled."

      "scroll" -> a11y?.scroll(
        direction = a.str("direction").ifBlank { "down" },
        amount = a.strOrNull("amount")
      ) ?: "error: Accessibility Service is disabled."

      "press_key" -> a11y?.pressKey(a.str("key").ifBlank { "back" })
        ?: "error: Accessibility Service is disabled."

      "wait" -> {
        val ms = (a.intOrNull("ms") ?: 500).coerceIn(50, 4500)
        delay(ms.toLong())
        "ok: waited ${ms}ms"
      }

      "open_app" -> deviceActions.openApp(a.str("app_name"))

      "open_url" -> deviceActions.openUrl(a.str("url"))

      "media_control" -> deviceActions.mediaControl(a.str("action"))

      "set_volume" -> deviceActions.setVolume(
        percent = a.intOrNull("percent"),
        direction = a.strOrNull("direction")
      )

      "set_flashlight" -> deviceActions.setFlashlight(a.bool("on"))

      "set_alarm" -> deviceActions.setAlarm(
        hour = a.intOrNull("hour") ?: return "error: missing hour",
        minute = a.intOrNull("minute") ?: return "error: missing minute",
        label = a.strOrNull("label")
      )

      "set_timer" -> deviceActions.setTimer(
        seconds = a.intOrNull("seconds") ?: return "error: missing seconds",
        label = a.strOrNull("label")
      )

      "call_contact" -> deviceActions.callContact(
        name = a.str("name"),
        userConfirmed = a.bool("user_confirmed")
      )

      "set_voice" -> {
        val requested = a.str("name")
        val match = UltronConstants.AVAILABLE_VOICES.firstOrNull {
          it.equals(requested, ignoreCase = true)
        }
        if (match == null) {
          "error: unknown voice '$requested'. Valid: ${UltronConstants.AVAILABLE_VOICES.joinToString()}"
        } else {
          prefs.setVoice(match)
          onVoiceChanged(match)
          "ok: voice set to $match"
        }
      }

      else -> "error: unknown tool '${call.name}'"
    }
  }

  private fun resultObj(message: String): JsonObject =
    JsonObject().apply { addProperty("result", message) }

  private fun JsonObject.str(key: String): String =
    runCatching { if (has(key) && !get(key).isJsonNull) get(key).asString else "" }.getOrDefault("")

  private fun JsonObject.strOrNull(key: String): String? =
    str(key).takeIf { it.isNotBlank() }

  private fun JsonObject.bool(key: String): Boolean =
    runCatching { if (has(key) && !get(key).isJsonNull) get(key).asBoolean else false }.getOrDefault(false)

  private fun JsonObject.intOrNull(key: String): Int? =
    runCatching { if (has(key) && !get(key).isJsonNull) get(key).asInt else null }.getOrNull()
}
