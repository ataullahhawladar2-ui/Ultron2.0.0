package com.example.live

import android.util.Base64
import com.example.data.UltronConstants
import com.example.tools.PromptBuilder
import com.example.tools.ToolDeclarations
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.concurrent.TimeUnit

data class LiveToolCall(
  val id: String,
  val name: String,
  val args: JsonObject
)

interface LiveClientListener {
  fun onSetupComplete()
  fun onAudioPcm(pcm24k: ByteArray)
  fun onInterrupted()
  fun onTurnComplete()
  fun onToolCalls(calls: List<LiveToolCall>)
  fun onGoAway()
  fun onDisconnected(code: Int, reason: String)
  fun onError(message: String)
}

/**
 * OkHttp WebSocket client for Gemini Live BidiGenerateContent.
 * Handles both text and binary ByteString frames and never logs API keys or URL query strings.
 */
class LiveClient(
  private val okHttpClient: OkHttpClient = defaultHttpClient()
) {

  private var socket: WebSocket? = null
  private var listener: LiveClientListener? = null

  @Volatile
  private var closingIntentionally = false

  fun isConnected(): Boolean = socket != null

  fun connect(
    apiKey: String,
    voice: String,
    userName: String,
    language: String,
    callback: LiveClientListener
  ) {
    disconnect()
    val key = apiKey.trim()
    if (key.isEmpty()) {
      callback.onError("API key not configured")
      return
    }
    closingIntentionally = false
    listener = callback

    val request = Request.Builder()
      .url("${UltronConstants.GEMINI_LIVE_ENDPOINT}?key=$key")
      .build()

    socket = okHttpClient.newWebSocket(request, object : WebSocketListener() {
      override fun onOpen(webSocket: WebSocket, response: Response) {
        val setup = buildSetupMessage(voice, userName, language)
        webSocket.send(setup.toString())
      }

      override fun onMessage(webSocket: WebSocket, text: String) {
        handleIncomingJson(text)
      }

      override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
        handleIncomingJson(bytes.utf8())
      }

      override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
        webSocket.close(code, reason)
        if (!closingIntentionally) {
          socket = null
          listener?.onDisconnected(code, sanitizeReason(reason))
        }
      }

      override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
        if (socket === webSocket) socket = null
        if (!closingIntentionally) {
          listener?.onDisconnected(code, sanitizeReason(reason))
        }
      }

      override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
        if (socket === webSocket) socket = null
        if (!closingIntentionally) {
          val code = response?.code ?: -1
          val safeMsg = sanitizeReason(t.message ?: "Connection failed")
          listener?.onError("Live error ($code): $safeMsg")
          listener?.onDisconnected(code, safeMsg)
        }
      }
    })
  }

  fun sendAudioChunk(pcm16k: ByteArray) {
    val ws = socket ?: return
    val encoded = Base64.encodeToString(pcm16k, Base64.NO_WRAP)
    val payload = JsonObject().apply {
      add("realtimeInput", JsonObject().apply {
        add("audio", JsonObject().apply {
          addProperty("mimeType", "audio/pcm;rate=16000")
          addProperty("data", encoded)
        })
      })
    }
    ws.send(payload.toString())
  }

  fun sendTextPrompt(text: String) {
    val ws = socket ?: return
    val payload = JsonObject().apply {
      add("clientContent", JsonObject().apply {
        add("turns", JsonArray().apply {
          add(JsonObject().apply {
            addProperty("role", "user")
            add("parts", JsonArray().apply {
              add(JsonObject().apply { addProperty("text", text) })
            })
          })
        })
        addProperty("turnComplete", true)
      })
    }
    ws.send(payload.toString())
  }

  fun sendToolResponses(responses: List<Pair<LiveToolCall, JsonObject>>) {
    val ws = socket ?: return
    val list = JsonArray()
    responses.forEach { (call, result) ->
      list.add(JsonObject().apply {
        if (call.id.isNotEmpty()) addProperty("id", call.id)
        addProperty("name", call.name)
        add("response", result)
      })
    }
    val payload = JsonObject().apply {
      add("toolResponse", JsonObject().apply {
        add("functionResponses", list)
      })
    }
    ws.send(payload.toString())
  }

  fun disconnect() {
    closingIntentionally = true
    socket?.close(1000, "stopped")
    socket = null
    listener = null
  }

  private fun handleIncomingJson(raw: String) {
    val root = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull() ?: return
    val cb = listener ?: return

    if (root.has("setupComplete")) {
      cb.onSetupComplete()
      return
    }
    if (root.has("goAway")) {
      cb.onGoAway()
      return
    }
    if (root.has("toolCall")) {
      val toolObj = root.getAsJsonObject("toolCall")
      val fnArray = toolObj?.getAsJsonArray("functionCalls")
      if (fnArray != null && fnArray.size() > 0) {
        val calls = fnArray.mapNotNull { elem ->
          val obj = elem.asJsonObject
          val name = obj.get("name")?.asString ?: return@mapNotNull null
          val id = obj.get("id")?.asString ?: ""
          val args = obj.getAsJsonObject("args") ?: JsonObject()
          LiveToolCall(id = id, name = name, args = args)
        }
        if (calls.isNotEmpty()) cb.onToolCalls(calls)
      }
    }
    if (root.has("serverContent")) {
      val content = root.getAsJsonObject("serverContent") ?: return
      if (content.get("interrupted")?.asBoolean == true) {
        cb.onInterrupted()
      }
      val parts = content.getAsJsonObject("modelTurn")?.getAsJsonArray("parts")
      parts?.forEach { partElem ->
        val inline = partElem.asJsonObject.getAsJsonObject("inlineData") ?: return@forEach
        val mime = inline.get("mimeType")?.asString.orEmpty()
        val data = inline.get("data")?.asString ?: return@forEach
        if (mime.startsWith("audio/pcm")) {
          val decoded = runCatching { Base64.decode(data, Base64.DEFAULT) }.getOrNull()
          if (decoded != null && decoded.isNotEmpty()) {
            cb.onAudioPcm(decoded)
          }
        }
      }
      if (content.get("turnComplete")?.asBoolean == true) {
        cb.onTurnComplete()
      }
    }
  }

  private fun buildSetupMessage(voice: String, userName: String, language: String): JsonObject {
    return JsonObject().apply {
      add("setup", JsonObject().apply {
        addProperty("model", UltronConstants.GEMINI_LIVE_MODEL)
        add("generationConfig", JsonObject().apply {
          add("responseModalities", JsonArray().apply { add("AUDIO") })
          add("speechConfig", JsonObject().apply {
            add("voiceConfig", JsonObject().apply {
              add("prebuiltVoiceConfig", JsonObject().apply {
                addProperty("voiceName", voice)
              })
            })
          })
        })
        add("systemInstruction", JsonObject().apply {
          add("parts", JsonArray().apply {
            add(JsonObject().apply {
              addProperty("text", PromptBuilder.build(userName, language))
            })
          })
        })
        add("tools", JsonArray().apply {
          add(JsonObject().apply {
            add("functionDeclarations", ToolDeclarations.buildJsonArray())
          })
        })
      })
    }
  }

  /**
   * Opens a short-lived WebSocket connection to confirm setupComplete within 9 seconds.
   */
  suspend fun testSetupComplete(apiKey: String, voice: String): Result<String> {
    val key = apiKey.trim()
    if (key.isEmpty()) return Result.failure(IllegalArgumentException("API key is empty"))

    val deferred = CompletableDeferred<Result<String>>()
    val request = Request.Builder()
      .url("${UltronConstants.GEMINI_LIVE_ENDPOINT}?key=$key")
      .build()

    val ws = okHttpClient.newWebSocket(request, object : WebSocketListener() {
      override fun onOpen(webSocket: WebSocket, response: Response) {
        val setup = JsonObject().apply {
          add("setup", JsonObject().apply {
            addProperty("model", UltronConstants.GEMINI_LIVE_MODEL)
            add("generationConfig", JsonObject().apply {
              add("responseModalities", JsonArray().apply { add("AUDIO") })
              add("speechConfig", JsonObject().apply {
                add("voiceConfig", JsonObject().apply {
                  add("prebuiltVoiceConfig", JsonObject().apply {
                    addProperty("voiceName", voice)
                  })
                })
              })
            })
          })
        }
        webSocket.send(setup.toString())
      }

      override fun onMessage(webSocket: WebSocket, text: String) {
        if (text.contains("setupComplete")) {
          deferred.complete(Result.success("setupComplete verified"))
          webSocket.close(1000, "test_done")
        }
      }

      override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
        if (bytes.utf8().contains("setupComplete")) {
          deferred.complete(Result.success("setupComplete verified"))
          webSocket.close(1000, "test_done")
        }
      }

      override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
        if (!deferred.isCompleted) {
          deferred.complete(Result.failure(RuntimeException("Closed ($code): ${sanitizeReason(reason)}")))
        }
        webSocket.close(code, reason)
      }

      override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
        if (!deferred.isCompleted) {
          val code = response?.code ?: -1
          deferred.complete(Result.failure(RuntimeException("Failed ($code): ${sanitizeReason(t.message ?: "network error")}")))
        }
      }
    })

    val result = withTimeoutOrNull(UltronConstants.TEST_TIMEOUT_MS) {
      deferred.await()
    }
    if (result == null) {
      ws.close(1000, "timeout")
      return Result.failure(RuntimeException("Timed out after 9s waiting for setupComplete"))
    }
    return result
  }

  private fun sanitizeReason(raw: String): String {
    return raw.replace(Regex("AIza[0-9A-Za-z_\\-]{20,}"), "[redacted]")
      .replace(Regex("key=[^&\\s]+"), "key=[redacted]")
      .take(140)
      .ifBlank { "unknown" }
  }

  companion object {
    fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
      .connectTimeout(10, TimeUnit.SECONDS)
      .readTimeout(0, TimeUnit.MILLISECONDS)
      .pingInterval(20, TimeUnit.SECONDS)
      .build()
  }
}
