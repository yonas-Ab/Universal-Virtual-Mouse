package com.example

import android.content.Context
import com.example.core.accessibility.AccessibilityBridge
import com.example.core.camera.CameraLensFacing
import com.example.core.camera.HandTrackingAdapter
import com.example.core.camera.HandTrackingConfig
import com.example.core.camera.SkinCalibrationSample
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
  val handTrackingAdapter = HandTrackingAdapter(appContext)
  val cursorEngine = CursorEngine(appContext, scope, inputManager)
  val diagnosticsMonitor =
    DiagnosticsMonitor(
      context = appContext,
      cursorEngine = cursorEngine,
      inputManager = inputManager,
      isCameraRunningProvider = { handTrackingAdapter.cameraState.value.isCameraRunning },
    )

  @Volatile
  var latestHandTrackingConfig: HandTrackingConfig = HandTrackingConfig()
    private set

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
    inputManager.registerAdapter(handTrackingAdapter)

    scope.launch {
      settingsRepository.ensureAuthTokenInitialized()
      settingsRepository.settingsFlow.distinctUntilChanged().collect { settings ->
        cursorEngine.updateAppearance(settings.appearance)
        cursorEngine.updateStabilization(settings.stabilization)
        cursorEngine.updateMapping(settings.mapping)
        embeddedControlServer.updateConfig(settings.networkConfig)

        val handChanged = latestHandTrackingConfig != settings.handTrackingConfig
        latestHandTrackingConfig = settings.handTrackingConfig
        if (handChanged) {
          handTrackingAdapter.notifyConfigUpdated()
        }

        inputManager.configureWatchdog(settings.watchdogTimeoutMs) {
          AccessibilityBridge.cancelActiveDrag()
          cursorEngine.pause()
        }
      }
    }
  }

  fun updateHandTrackingConfig(transform: (HandTrackingConfig) -> HandTrackingConfig) {
    val updated = transform(latestHandTrackingConfig)
    latestHandTrackingConfig = updated
    handTrackingAdapter.notifyConfigUpdated()
    scope.launch {
      settingsRepository.saveHandTrackingConfig(updated)
    }
  }

  fun applySkinCalibrationSample(sample: SkinCalibrationSample) {
    updateHandTrackingConfig {
      it.copy(
        skinCbCenter = sample.cbCenter.coerceIn(40, 210),
        skinCrCenter = sample.crCenter.coerceIn(40, 210),
      )
    }
  }

  fun flipCameraLensFromOverlay() {
    updateHandTrackingConfig { cfg ->
      val nextLens =
        if (cfg.lensFacing == CameraLensFacing.FRONT) CameraLensFacing.BACK
        else CameraLensFacing.FRONT
      cfg.copy(
        lensFacing = nextLens,
        mirrorX = nextLens == CameraLensFacing.FRONT,
      )
    }
  }

  fun updateCameraPreviewWidthDp(widthDp: Int) {
    updateHandTrackingConfig { it.copy(previewWidthDp = widthDp.coerceIn(112, 260)) }
  }
}
