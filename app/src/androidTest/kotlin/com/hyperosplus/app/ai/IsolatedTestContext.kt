package com.hyperosplus.app.ai

import android.content.Context
import android.content.ContextWrapper
import java.io.File

internal class IsolatedTestContext(target: Context) : ContextWrapper(target) {
  private val root = File(target.cacheDir, "instrumentation-test")

  override fun getApplicationContext(): Context = this
  override fun getDatabasePath(name: String): File = File(directory("databases"), name)
  override fun getFilesDir(): File = directory("files")
  override fun getNoBackupFilesDir(): File = directory("no_backup")

  private fun directory(name: String) = File(root, name).apply { check(mkdirs() || isDirectory) }
  fun clean() { root.deleteRecursively() }
}
