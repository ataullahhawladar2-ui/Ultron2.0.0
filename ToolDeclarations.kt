package com.example.tools

import com.google.gson.JsonArray
import com.google.gson.JsonObject

/**
 * Gemini Live function declarations for all 16 ULTRON 20.0 phone control tools.
 */
object ToolDeclarations {

  fun buildJsonArray(): JsonArray {
    val declarations = JsonArray()
    declarations.add(tool("inspect_screen", "Capture the current screen elements with numbered labels for LOOK -> ACT -> CHECK."))
    declarations.add(
      tool(
        "tap",
        "Tap an on-screen element by its number or label.",
        props = mapOf(
          "number" to prop("INTEGER", "Element number returned by inspect_screen."),
          "label" to prop("STRING", "Visible text or content description to tap."),
          "mode" to prop("STRING", "Tap mode: click or long_click.", listOf("click", "long_click")),
          "user_confirmed" to prop("BOOLEAN", "Must be true for risky actions like send, pay, buy, delete.")
        )
      )
    )
    declarations.add(
      tool(
        "type_text",
        "Type text into an input field by number or label. Blocked on password/PIN/card fields.",
        props = mapOf(
          "number" to prop("INTEGER", "Target input element number."),
          "label" to prop("STRING", "Target input label."),
          "text" to prop("STRING", "Text to enter."),
          "submit" to prop("BOOLEAN", "Press enter/submit after typing."),
          "clear_first" to prop("BOOLEAN", "Clear existing text before typing.")
        ),
        required = listOf("text")
      )
    )
    declarations.add(
      tool(
        "scroll",
        "Scroll the active screen container.",
        props = mapOf(
          "direction" to prop("STRING", "Scroll direction.", listOf("up", "down", "left", "right")),
          "amount" to prop("STRING", "Scroll distance.", listOf("small", "medium", "large"))
        ),
        required = listOf("direction")
      )
    )
    declarations.add(
      tool(
        "press_key",
        "Trigger a global Android navigation key.",
        props = mapOf(
          "key" to prop("STRING", "Key to press.", listOf("back", "home", "recents", "notifications", "quick_settings", "enter"))
        ),
        required = listOf("key")
      )
    )
    declarations.add(
      tool(
        "wait",
        "Pause briefly for UI animations or loading (max 4500 ms).",
        props = mapOf(
          "ms" to prop("INTEGER", "Milliseconds to wait.")
        ),
        required = listOf("ms")
      )
    )
    declarations.add(
      tool(
        "open_app",
        "Open an installed app by its launcher name.",
        props = mapOf(
          "app_name" to prop("STRING", "Human-readable name of the app.")
        ),
        required = listOf("app_name")
      )
    )
    declarations.add(
      tool(
        "open_url",
        "Open an http or https URL in the default browser.",
        props = mapOf(
          "url" to prop("STRING", "Full http:// or https:// URL.")
        ),
        required = listOf("url")
      )
    )
    declarations.add(
      tool(
        "media_control",
        "Control active media playback.",
        props = mapOf(
          "action" to prop("STRING", "Media action.", listOf("play", "pause", "toggle", "next", "previous", "stop"))
        ),
        required = listOf("action")
      )
    )
    declarations.add(
      tool(
        "set_volume",
        "Adjust media volume by percent (0..100) or direction (up/down/mute).",
        props = mapOf(
          "percent" to prop("INTEGER", "Target volume percent from 0 to 100."),
          "direction" to prop("STRING", "Relative direction.", listOf("up", "down", "mute"))
        )
      )
    )
    declarations.add(
      tool(
        "set_flashlight",
        "Turn the device torch flashlight on or off.",
        props = mapOf(
          "on" to prop("BOOLEAN", "True to enable flashlight, false to turn off.")
        ),
        required = listOf("on")
      )
    )
    declarations.add(
      tool(
        "set_alarm",
        "Create an alarm using the Clock app.",
        props = mapOf(
          "hour" to prop("INTEGER", "Hour in 24-hour format (0..23)."),
          "minute" to prop("INTEGER", "Minute (0..59)."),
          "label" to prop("STRING", "Optional alarm label.")
        ),
        required = listOf("hour", "minute")
      )
    )
    declarations.add(
      tool(
        "set_timer",
        "Start a countdown timer in the Clock app.",
        props = mapOf(
          "seconds" to prop("INTEGER", "Duration in seconds."),
          "label" to prop("STRING", "Optional timer label.")
        ),
        required = listOf("seconds")
      )
    )
    declarations.add(
      tool(
        "call_contact",
        "Look up a contact by name and place a phone call after explicit user confirmation.",
        props = mapOf(
          "name" to prop("STRING", "Contact name."),
          "user_confirmed" to prop("BOOLEAN", "True only after the user explicitly confirms calling.")
        ),
        required = listOf("name")
      )
    )
    declarations.add(
      tool(
        "set_voice",
        "Change ULTRON 20.0's speaking voice.",
        props = mapOf(
          "name" to prop("STRING", "Voice name.", listOf("Fenrir", "Charon", "Orus", "Puck", "Kore", "Aoede", "Leda", "Zephyr"))
        ),
        required = listOf("name")
      )
    )
    declarations.add(
      tool(
        "task_done",
        "Mark the current multi-step device task as complete.",
        props = mapOf(
          "summary" to prop("STRING", "Brief summary of the completed task.")
        ),
        required = listOf("summary")
      )
    )
    return declarations
  }

  private fun tool(
    name: String,
    description: String,
    props: Map<String, JsonObject> = emptyMap(),
    required: List<String> = emptyList()
  ): JsonObject {
    return JsonObject().apply {
      addProperty("name", name)
      addProperty("description", description)
      if (props.isNotEmpty()) {
        add("parameters", JsonObject().apply {
          addProperty("type", "OBJECT")
          add("properties", JsonObject().apply {
            props.forEach { (k, v) -> add(k, v) }
          })
          if (required.isNotEmpty()) {
            add("required", JsonArray().apply { required.forEach { add(it) } })
          }
        })
      }
    }
  }

  private fun prop(type: String, description: String, enumValues: List<String>? = null): JsonObject {
    return JsonObject().apply {
      addProperty("type", type)
      addProperty("description", description)
      if (!enumValues.isNullOrEmpty()) {
        add("enum", JsonArray().apply { enumValues.forEach { add(it) } })
      }
    }
  }
}
