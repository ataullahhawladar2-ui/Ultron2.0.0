package com.example.tools

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Transparent helper Activity to request runtime permissions cleanly when
 * triggered from a background service or voice tool.
 */
class PermissionProxyActivity : Activity() {

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val requestId = intent.getIntExtra(EXTRA_REQUEST_ID, -1)
    val permissions = intent.getStringArrayExtra(EXTRA_PERMISSIONS)
    if (requestId == -1 || permissions.isNullOrEmpty()) {
      finish()
      return
    }
    ActivityCompat.requestPermissions(this, permissions, requestId)
  }

  override fun onRequestPermissionsResult(
    requestCode: Int,
    permissions: Array<out String>,
    grantResults: IntArray
  ) {
    super.onRequestPermissionsResult(requestCode, permissions, grantResults)
    val granted = grantResults.isNotEmpty() &&
      grantResults.all { it == PackageManager.PERMISSION_GRANTED }
    pending.remove(requestCode)?.complete(granted)
    finish()
    overridePendingTransition(0, 0)
  }

  override fun onDestroy() {
    val requestId = intent?.getIntExtra(EXTRA_REQUEST_ID, -1) ?: -1
    if (requestId != -1) {
      pending.remove(requestId)?.complete(false)
    }
    super.onDestroy()
  }

  companion object {
    private const val EXTRA_REQUEST_ID = "req_id"
    private const val EXTRA_PERMISSIONS = "permissions"
    private val nextId = AtomicInteger(400)
    private val pending = ConcurrentHashMap<Int, CompletableDeferred<Boolean>>()

    suspend fun request(context: Context, vararg permissions: String): Boolean {
      val missing = permissions.filter {
        ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
      }
      if (missing.isEmpty()) return true

      val id = nextId.incrementAndGet()
      val deferred = CompletableDeferred<Boolean>()
      pending[id] = deferred

      val intent = Intent(context, PermissionProxyActivity::class.java).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        putExtra(EXTRA_REQUEST_ID, id)
        putExtra(EXTRA_PERMISSIONS, missing.toTypedArray())
      }
      runCatching { context.startActivity(intent) }.onFailure {
        pending.remove(id)
        return false
      }
      return withTimeoutOrNull(15_000L) { deferred.await() } ?: false
    }
  }
}
