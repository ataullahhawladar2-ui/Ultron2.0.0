package com.example.wake

import android.content.Context
import android.content.res.AssetManager
import java.io.File
import java.io.FileOutputStream

/**
 * Unpacks the bundled offline Vosk model from assets/model-en-us into internal storage once.
 * Safely reports when the optional model asset directory is not bundled in the APK.
 */
object VoskModelLoader {

  private const val ASSET_DIR = "model-en-us"
  private const val TARGET_DIR = "vosk-model-small-en-us"
  private const val MARKER_FILE = ".unpacked_v1"

  fun isModelBundledOrReady(context: Context): Boolean {
    val target = File(context.filesDir, TARGET_DIR)
    if (File(target, MARKER_FILE).exists() && target.isDirectory) return true
    return hasAssetEntries(context.assets, ASSET_DIR)
  }

  fun unpackIfAvailable(context: Context): File? {
    val target = File(context.filesDir, TARGET_DIR)
    val marker = File(target, MARKER_FILE)
    if (marker.exists() && target.isDirectory) return target

    if (!hasAssetEntries(context.assets, ASSET_DIR)) {
      return null
    }

    return runCatching {
      if (target.exists()) target.deleteRecursively()
      target.mkdirs()
      copyAssetTree(context.assets, ASSET_DIR, target)
      marker.writeText("v1")
      target
    }.getOrNull()
  }

  private fun hasAssetEntries(assets: AssetManager, path: String): Boolean {
    val entries = runCatching { assets.list(path) }.getOrNull()
    return !entries.isNullOrEmpty()
  }

  private fun copyAssetTree(assets: AssetManager, assetPath: String, destDir: File) {
    val children = assets.list(assetPath).orEmpty()
    if (children.isEmpty()) {
      destDir.parentFile?.mkdirs()
      assets.open(assetPath).use { input ->
        FileOutputStream(destDir).use { output ->
          input.copyTo(output)
        }
      }
      return
    }
    destDir.mkdirs()
    for (child in children) {
      copyAssetTree(assets, "$assetPath/$child", File(destDir, child))
    }
  }
}
