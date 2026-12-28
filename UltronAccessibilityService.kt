package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.tools.BlockedApps
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class IndexedNode(
  val index: Int,
  val label: String,
  val className: String,
  val isPassword: Boolean,
  val isClickable: Boolean,
  val isEditable: Boolean,
  val isScrollable: Boolean,
  val bounds: Rect,
  val node: AccessibilityNodeInfo
)

/**
 * Accessibility service enabling ULTRON 20.0 LOOK -> ACT -> CHECK control.
 * Blocks inspection and actions inside banking, wallet, and password apps.
 */
class UltronAccessibilityService : AccessibilityService() {

  @Volatile
  private var lastNodes: List<IndexedNode> = emptyList()

  override fun onServiceConnected() {
    super.onServiceConnected()
    instance = this
    _isConnected.value = true
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    // On-demand tree inspection keeps CPU & battery overhead low.
  }

  override fun onInterrupt() {
    // Required override.
  }

  override fun onUnbind(intent: android.content.Intent?): Boolean {
    lastNodes = emptyList()
    instance = null
    _isConnected.value = false
    return super.onUnbind(intent)
  }

  override fun onDestroy() {
    lastNodes = emptyList()
    instance = null
    _isConnected.value = false
    super.onDestroy()
  }

  fun inspectScreen(): String {
    val root = rootInActiveWindow ?: return "error: no active screen window"
    val pkg = root.packageName?.toString().orEmpty()
    if (BlockedApps.isPackageBlocked(pkg)) {
      lastNodes = emptyList()
      return "blocked: current app ($pkg) is protected by ULTRON security policy"
    }

    val collected = mutableListOf<IndexedNode>()
    collectNodes(root, collected, maxNodes = 80)
    lastNodes = collected

    if (collected.isEmpty()) {
      return "screen($pkg): no readable elements"
    }
    return buildString {
      append("screen(").append(pkg).append(") elements=").append(collected.size).append('\n')
      collected.forEach { item ->
        val flags = buildList {
          if (item.isClickable) add("click")
          if (item.isEditable) add("input")
          if (item.isScrollable) add("scroll")
          if (item.isPassword) add("masked")
        }.joinToString(",")
        val displayLabel = if (item.isPassword) "[PASSWORD FIELD]" else item.label
        append('[').append(item.index).append("] ")
        append(displayLabel.take(64))
        if (flags.isNotEmpty()) append(" (").append(flags).append(')')
        append('\n')
      }
    }.trim()
  }

  fun tap(number: Int?, label: String?, mode: String?, userConfirmed: Boolean): String {
    val root = rootInActiveWindow ?: return "error: no active screen"
    if (BlockedApps.isPackageBlocked(root.packageName?.toString())) {
      return "blocked: protected app"
    }
    val target = findTarget(number, label) ?: return "error: target not found; run inspect_screen first"

    if (BlockedApps.isRiskyAction(target.label) && !userConfirmed) {
      return "confirmation_required: '${target.label}' looks risky; ask the user to confirm first and retry with user_confirmed=true"
    }

    val isLong = mode.equals("long_click", ignoreCase = true)
    val action = if (isLong) AccessibilityNodeInfo.ACTION_LONG_CLICK else AccessibilityNodeInfo.ACTION_CLICK
    val nodePerformed = performClickClimbing(target.node, action)
    if (nodePerformed) {
      return "ok: ${if (isLong) "long_clicked" else "tapped"} [${target.index}] ${target.label}"
    }

    val cx = target.bounds.centerX().toFloat()
    val cy = target.bounds.centerY().toFloat()
    return if (dispatchTapGesture(cx, cy, if (isLong) 600L else 60L)) {
      "ok: gesture tapped [${target.index}] ${target.label}"
    } else {
      "error: tap failed on [${target.index}]"
    }
  }

  fun typeText(
    number: Int?,
    label: String?,
    text: String,
    submit: Boolean,
    clearFirst: Boolean
  ): String {
    val root = rootInActiveWindow ?: return "error: no active screen"
    if (BlockedApps.isPackageBlocked(root.packageName?.toString())) {
      return "blocked: protected app"
    }
    val target = findTarget(number, label)
      ?: lastNodes.firstOrNull { it.isEditable }
      ?: return "error: input field not found; run inspect_screen first"

    if (BlockedApps.isSensitiveField(target.label, target.isPassword)) {
      return "blocked: typing into password, PIN, OTP, or card fields is strictly prohibited"
    }
    if (BlockedApps.containsLuhnCardNumber(text)) {
      return "blocked: payment card numbers cannot be typed by ULTRON"
    }

    target.node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
    if (clearFirst) {
      val clearArgs = Bundle().apply {
        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
      }
      target.node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, clearArgs)
    }
    val args = Bundle().apply {
      putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
    }
    val ok = target.node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    if (!ok) return "error: could not set text on [${target.index}]"

    if (submit) {
      target.node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }
    return "ok: text entered in [${target.index}]"
  }

  fun scroll(direction: String, amount: String?): String {
    val root = rootInActiveWindow ?: return "error: no active screen"
    if (BlockedApps.isPackageBlocked(root.packageName?.toString())) {
      return "blocked: protected app"
    }
    val dm = resources.displayMetrics
    val w = dm.widthPixels.toFloat()
    val h = dm.heightPixels.toFloat()
    val spanFactor = when (amount?.lowercase()) {
      "small" -> 0.25f
      "large" -> 0.65f
      else -> 0.45f
    }

    val (sx, sy, ex, ey) = when (direction.lowercase()) {
      "down" -> listOf(w * 0.5f, h * (0.5f + spanFactor / 2f), w * 0.5f, h * (0.5f - spanFactor / 2f))
      "up" -> listOf(w * 0.5f, h * (0.5f - spanFactor / 2f), w * 0.5f, h * (0.5f + spanFactor / 2f))
      "right" -> listOf(w * (0.5f + spanFactor / 2f), h * 0.5f, w * (0.5f - spanFactor / 2f), h * 0.5f)
      "left" -> listOf(w * (0.5f - spanFactor / 2f), h * 0.5f, w * (0.5f + spanFactor / 2f), h * 0.5f)
      else -> return "error: invalid direction '$direction'"
    }

    val path = Path().apply {
      moveTo(sx, sy)
      lineTo(ex, ey)
    }
    val gesture = GestureDescription.Builder()
      .addStroke(GestureDescription.StrokeDescription(path, 0, 280L))
      .build()
    val dispatched = dispatchGesture(gesture, null, null)
    return if (dispatched) "ok: scrolled $direction" else "error: scroll gesture failed"
  }

  fun pressKey(key: String): String {
    val globalAction = when (key.lowercase()) {
      "back" -> GLOBAL_ACTION_BACK
      "home" -> GLOBAL_ACTION_HOME
      "recents" -> GLOBAL_ACTION_RECENTS
      "notifications" -> GLOBAL_ACTION_NOTIFICATIONS
      "quick_settings" -> GLOBAL_ACTION_QUICK_SETTINGS
      else -> return "error: unsupported key '$key'"
    }
    return if (performGlobalAction(globalAction)) {
      "ok: pressed $key"
    } else {
      "error: key action '$key' failed"
    }
  }

  private fun findTarget(number: Int?, label: String?): IndexedNode? {
    if (number != null) {
      lastNodes.firstOrNull { it.index == number }?.let { return it }
    }
    if (!label.isNullOrBlank()) {
      lastNodes.firstOrNull { it.label.equals(label.trim(), ignoreCase = true) }?.let { return it }
      lastNodes.firstOrNull { it.label.contains(label.trim(), ignoreCase = true) }?.let { return it }
    }
    return null
  }

  private fun performClickClimbing(start: AccessibilityNodeInfo, action: Int): Boolean {
    var cursor: AccessibilityNodeInfo? = start
    var depth = 0
    while (cursor != null && depth < 5) {
      if (cursor.isClickable && cursor.performAction(action)) return true
      cursor = cursor.parent
      depth++
    }
    return false
  }

  private fun dispatchTapGesture(x: Float, y: Float, durationMs: Long): Boolean {
    val path = Path().apply { moveTo(x, y) }
    val gesture = GestureDescription.Builder()
      .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
      .build()
    return dispatchGesture(gesture, null, null)
  }

  private fun collectNodes(
    node: AccessibilityNodeInfo?,
    out: MutableList<IndexedNode>,
    maxNodes: Int
  ) {
    if (node == null || out.size >= maxNodes) return
    val text = node.text?.toString()?.trim().orEmpty()
    val desc = node.contentDescription?.toString()?.trim().orEmpty()
    val hint = node.hintText?.toString()?.trim().orEmpty()
    val label = text.ifEmpty { desc.ifEmpty { hint } }
    val useful = node.isClickable || node.isEditable || node.isScrollable || label.isNotEmpty()
    if (useful && node.isVisibleToUser) {
      val rect = Rect()
      node.getBoundsInScreen(rect)
      if (rect.width() > 4 && rect.height() > 4) {
        out.add(
          IndexedNode(
            index = out.size + 1,
            label = label.ifEmpty { node.className?.toString()?.substringAfterLast('.') ?: "control" },
            className = node.className?.toString().orEmpty(),
            isPassword = node.isPassword,
            isClickable = node.isClickable,
            isEditable = node.isEditable,
            isScrollable = node.isScrollable,
            bounds = rect,
            node = node
          )
        )
      }
    }
    for (i in 0 until node.childCount) {
      if (out.size >= maxNodes) break
      collectNodes(node.getChild(i), out, maxNodes)
    }
  }

  companion object {
    @Volatile
    var instance: UltronAccessibilityService? = null
      private set

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()
  }
}
