package com.example

import android.app.Application
import com.example.data.Prefs
import com.example.service.UltronController

class UltronApp : Application() {

  lateinit var prefs: Prefs
    private set

  lateinit var controller: UltronController
    private set

  override fun onCreate() {
    super.onCreate()
    prefs = Prefs(this)
    controller = UltronController(this, prefs)
  }
}
