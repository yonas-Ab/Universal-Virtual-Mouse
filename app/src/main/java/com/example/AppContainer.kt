package com.example

import android.content.Context
import com.example.core.cursor.CursorEngine
import com.example.core.diagnostics.DiagnosticsMonitor
import com.example.core.input.BuiltInTrackpadAdapter
import com.example.core.input.InputManager
import com.example.core.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

class AppContainer(context: Context) {
  private val appContext = context.applicationContext
  val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

  val settingsRepository = SettingsRepository(appContext)
  val inputManager = InputManager(scope)
  val trackpadAdapter = BuiltInTrackpadAdapter()
  val cursorEngine = CursorEngine(appContext, scope, inputManager)
  val diagnosticsMonitor = DiagnosticsMonitor(appContext, cursorEngine, inputManager)

  init {
    inputManager.registerAdapter(trackpadAdapter)

    scope.launch {
      settingsRepository.settingsFlow.distinctUntilChanged().collect { settings ->
        cursorEngine.updateAppearance(settings.appearance)
        cursorEngine.updateStabilization(settings.stabilization)
        cursorEngine.updateMapping(settings.mapping)
        inputManager.configureWatchdog(settings.watchdogTimeoutMs) {
          cursorEngine.pause()
        }
      }
    }
  }
}
