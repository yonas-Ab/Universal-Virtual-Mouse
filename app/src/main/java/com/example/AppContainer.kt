package com.example

import android.content.Context
import com.example.core.accessibility.AccessibilityBridge
import com.example.core.cursor.CursorEngine
import com.example.core.diagnostics.DiagnosticsMonitor
import com.example.core.input.BuiltInTrackpadAdapter
import com.example.core.input.InputManager
import com.example.core.network.EmbeddedControlServer
import com.example.core.network.ExternalNetworkAdapter
import com.example.core.network.ServerRuntimeSnapshot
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
  val externalNetworkAdapter = ExternalNetworkAdapter()
  val cursorEngine = CursorEngine(appContext, scope, inputManager)
  val diagnosticsMonitor = DiagnosticsMonitor(appContext, cursorEngine, inputManager)

  val embeddedControlServer =
    EmbeddedControlServer(
      scope = scope,
      getRuntimeSnapshot = {
        val t = cursorEngine.telemetry.value
        ServerRuntimeSnapshot(
          engineState = t.state.name,
          activeInputSourceId = inputManager.activeAdapterId.value,
          cursorX = t.cursorX,
          cursorY = t.cursorY,
          bounds = cursorEngine.overlayController.getScreenBounds(),
          accessibilityConnected = AccessibilityBridge.isConnected.value,
          overlayPermitted = cursorEngine.overlayController.hasOverlayPermission(),
        )
      },
      onCommandAccepted = { cmd, typeName ->
        externalNetworkAdapter.onExternalCommand(cmd, typeName)
      },
      onAllClientsDisconnected = {
        if (inputManager.activeAdapterId.value == ExternalNetworkAdapter.ID) {
          AccessibilityBridge.cancelActiveDrag()
        }
      },
    )

  init {
    inputManager.registerAdapter(trackpadAdapter)
    inputManager.registerAdapter(externalNetworkAdapter)

    scope.launch {
      settingsRepository.ensureAuthTokenInitialized()
      settingsRepository.settingsFlow.distinctUntilChanged().collect { settings ->
        cursorEngine.updateAppearance(settings.appearance)
        cursorEngine.updateStabilization(settings.stabilization)
        cursorEngine.updateMapping(settings.mapping)
        embeddedControlServer.updateConfig(settings.networkConfig)
        inputManager.configureWatchdog(settings.watchdogTimeoutMs) {
          AccessibilityBridge.cancelActiveDrag()
          cursorEngine.pause()
        }
      }
    }
  }
}
