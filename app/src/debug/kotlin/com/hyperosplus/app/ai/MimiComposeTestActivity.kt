package com.hyperosplus.app.ai

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity

/** Debug-only host: never opens Mimi history, starts workers or asks for credentials. */
class MimiComposeTestActivity:ComponentActivity(){
  override fun onCreate(savedInstanceState:Bundle?){
    super.onCreate(savedInstanceState)
    window.configureMimiInsets()
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
  }
}
