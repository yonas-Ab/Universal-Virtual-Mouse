package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.VirtualMouseApp
import com.example.core.accessibility.AccessibilityBridge
import com.example.core.camera.CameraTrackingState
import com.example.core.camera.HandTrackingAdapter
import com.example.core.camera.HandTrackingConfig
import com.example.core.model.CoordinateMappingConfig
import com.example.core.model.CursorAppearanceConfig
import com.example.core.model.CursorEngineState
import com.example.core.model.CursorProfile
import com.example.core.model.DiagnosticsSnapshot
import com.example.core.model.GlobalSystemAction
import com.example.core.model.InputSourceStatus
import com.example.core.model.ScrollDirection
import com.example.core.model.StabilizationConfig
import com.example.core.model.StabilizationPreset
import com.example.core.network.ExternalNetworkAdapter
import com.example.core.network.NetworkServerConfig
import com.example.core.network.NetworkServerState
import com.example.core.settings.PersistedSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class MouseControlMode(
  val title: String,
  val subtitle: String,
) {
  NONE("Nothing (Off)", "Floating cursor, camera tracking, and API server are off"),
  HAND_CAMERA("Hand-Controlled Mouse", "Floating CameraX window with on-device hand & pinch gestures"),
  EXTERNAL_API("API Mouse", "Control cursor remotely over local HTTP, WebSocket, or UDP"),
}

enum class AppErrorSeverity {
  ERROR,
  WARNING,
}

data class AppErrorItem(
  val id: String,
  val title: String,
  val message: String,
  val severity: AppErrorSeverity,
  val fixInSettings: Boolean = false,
)

data class MainUiState(
  val settings: PersistedSettings = PersistedSettings(),
  val diagnostics: DiagnosticsSnapshot = DiagnosticsSnapshot(),
  val inputSources: List<InputSourceStatus> = emptyList(),
  val activeInputSourceId: String = "trackpad_local",
  val networkState: NetworkServerState = NetworkServerState(),
  val cameraState: CameraTrackingState = CameraTrackingState(),
  val activeControlMode: MouseControlMode = MouseControlMode.NONE,
  val lastModeError: String? = null,
  val activeErrors: List<AppErrorItem> = emptyList(),
  val statusBannerMessage: String? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
  private val container = (application as VirtualMouseApp).container
  private val settingsRepo = container.settingsRepository
  private val cursorEngine = container.cursorEngine
  private val inputManager = container.inputManager
  private val trackpad = container.trackpadAdapter
  private val handAdapter = container.handTrackingAdapter
  private val diagnosticsMonitor = container.diagnosticsMonitor
  private val embeddedServer = container.embeddedControlServer

  private val diagnosticsFlow = MutableStateFlow(DiagnosticsSnapshot())
  private val bannerFlow = MutableStateFlow<String?>(null)
  private val lastModeErrorFlow = MutableStateFlow<String?>(null)

  private val coreFlow =
    combine(
      settingsRepo.settingsFlow,
      diagnosticsFlow,
      inputManager.sources,
      inputManager.activeAdapterId,
      bannerFlow,
    ) { settings, diag, sources, activeId, banner ->
      MainUiState(
        settings = settings,
        diagnostics = diag,
        inputSources = sources,
        activeInputSourceId = activeId,
        statusBannerMessage = banner,
      )
    }

  val uiState: StateFlow<MainUiState> =
    combine(coreFlow, embeddedServer.state, handAdapter.cameraState, lastModeErrorFlow) {
      base,
      netState,
      camState,
      modeErr,
      ->
      val derivedMode =
        when {
          camState.isCameraRunning -> MouseControlMode.HAND_CAMERA
          netState.isRunning &&
            base.activeInputSourceId == ExternalNetworkAdapter.ID &&
            base.diagnostics.engineState != CursorEngineState.STOPPED -> MouseControlMode.EXTERNAL_API
          else -> MouseControlMode.NONE
        }
      val errors = buildActiveErrors(base.diagnostics, camState, netState, modeErr)
      base.copy(
        networkState = netState,
        cameraState = camState,
        activeControlMode = derivedMode,
        lastModeError = modeErr,
        activeErrors = errors,
      )
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000L),
      initialValue = MainUiState(),
    )

  init {
    viewModelScope.launch {
      while (isActive) {
        refreshDiagnostics()
        delay(1_000L)
      }
    }
  }

  private fun buildActiveErrors(
    diag: DiagnosticsSnapshot,
    camState: CameraTrackingState,
    netState: NetworkServerState,
    modeErr: String?,
  ): List<AppErrorItem> =
    buildList {
      if (!modeErr.isNullOrBlank()) {
        add(
          AppErrorItem(
            id = "mode_error",
            title = "Mode Activation Error",
            message = modeErr,
            severity = AppErrorSeverity.ERROR,
            fixInSettings = modeErr.contains("Settings", ignoreCase = true) || modeErr.contains("permission", ignoreCase = true),
          )
        )
      }
      if (!camState.lastError.isNullOrBlank()) {
        val camErr = camState.lastError
        add(
          AppErrorItem(
            id = "camera_error",
            title = "Hand-Controlled Mouse Error",
            message = camErr,
            severity = AppErrorSeverity.ERROR,
            fixInSettings = camErr.contains("permission", ignoreCase = true) || camErr.contains("Settings", ignoreCase = true),
          )
        )
      }
      if (!netState.lastError.isNullOrBlank()) {
        add(
          AppErrorItem(
            id = "network_error",
            title = "API Mouse Server Error",
            message = netState.lastError,
            severity = AppErrorSeverity.ERROR,
            fixInSettings = false,
          )
        )
      }
      if (!diag.lastInteraction.succeeded && diag.lastInteraction.actionName != "NONE") {
        add(
          AppErrorItem(
            id = "gesture_error",
            title = "Gesture Blocked (${diag.lastInteraction.actionName})",
            message = diag.lastInteraction.detail,
            severity = AppErrorSeverity.ERROR,
            fixInSettings = !diag.accessibilityEnabled,
          )
        )
      }
      if (!diag.overlayPermitted) {
        add(
          AppErrorItem(
            id = "perm_overlay",
            title = "Display Over Other Apps Required",
            message = "Grant Overlay permission in Settings so the floating cursor and camera window can appear.",
            severity = AppErrorSeverity.ERROR,
            fixInSettings = true,
          )
        )
      }
      if (!diag.accessibilityEnabled) {
        add(
          AppErrorItem(
            id = "perm_accessibility",
            title = "Accessibility Service Off",
            message = "Enable Accessibility Service in Settings so clicks, drags, and scrolls work across apps.",
            severity = AppErrorSeverity.WARNING,
            fixInSettings = true,
          )
        )
      }
      if (!diag.cameraPermitted) {
        add(
          AppErrorItem(
            id = "perm_camera",
            title = "Camera Permission Not Granted",
            message = "Required when using Hand-Controlled Mouse mode.",
            severity = AppErrorSeverity.WARNING,
            fixInSettings = true,
          )
        )
      }
      if (diag.lowMemoryOsFlag) {
        add(
          AppErrorItem(
            id = "low_memory",
            title = "Device Low-Memory Alert",
            message = "Android OS reported low available RAM. Enable Low-Memory Mode in Settings to reduce overhead.",
            severity = AppErrorSeverity.WARNING,
            fixInSettings = true,
          )
        )
      }
    }

  fun refreshDiagnostics() {
    val lowMem = uiState.value.settings.lowMemoryMode
    diagnosticsFlow.value = diagnosticsMonitor.captureSnapshot(lowMem)
  }

  fun clearBanner() {
    bannerFlow.value = null
  }

  fun reportModeError(message: String) {
    lastModeErrorFlow.value = message
    bannerFlow.value = message
    refreshDiagnostics()
  }

  fun clearModeError() {
    lastModeErrorFlow.value = null
  }

  fun selectControlMode(mode: MouseControlMode) {
    lastModeErrorFlow.value = null
    when (mode) {
      MouseControlMode.NONE -> {
        handAdapter.stopCameraService()
        handAdapter.clearError()
        viewModelScope.launch(Dispatchers.IO) {
          embeddedServer.stop()
        }
        cursorEngine.stop()
        inputManager.selectAdapter(trackpad.id, autoStart = false)
        bannerFlow.value = "Virtual mouse turned off"
        refreshDiagnostics()
      }

      MouseControlMode.HAND_CAMERA -> {
        viewModelScope.launch(Dispatchers.IO) {
          embeddedServer.stop()
        }
        if (!cursorEngine.overlayController.hasOverlayPermission()) {
          reportModeError("Cannot start Hand-Controlled Mouse: grant 'Display over other apps' permission in Settings.")
          return
        }
        if (!handAdapter.hasCameraPermission()) {
          reportModeError("Cannot start Hand-Controlled Mouse: grant Camera permission in Settings.")
          return
        }
        inputManager.selectAdapter(HandTrackingAdapter.ID, autoStart = false)
        if (!cursorEngine.start()) {
          reportModeError("Cannot start floating cursor overlay. Check Overlay permission in Settings.")
          return
        }
        val started = handAdapter.startCameraServiceIfPermitted()
        if (!started) {
          val err = handAdapter.cameraState.value.lastError ?: "Failed to start CameraX hand tracking."
          reportModeError(err)
          return
        }
        bannerFlow.value = "Hand-Controlled Mouse active"
        refreshDiagnostics()
      }

      MouseControlMode.EXTERNAL_API -> {
        handAdapter.stopCameraService()
        handAdapter.clearError()
        if (!cursorEngine.overlayController.hasOverlayPermission()) {
          reportModeError("Cannot start API Mouse: grant 'Display over other apps' permission in Settings.")
          return
        }
        inputManager.selectAdapter(ExternalNetworkAdapter.ID, autoStart = false)
        if (!cursorEngine.start()) {
          reportModeError("Cannot start floating cursor overlay. Check Overlay permission in Settings.")
          return
        }
        viewModelScope.launch {
          settingsRepo.ensureAuthTokenInitialized()
          val config = settingsRepo.settingsFlow.first().networkConfig
          val ok = withContext(Dispatchers.IO) { embeddedServer.start(config) }
          if (!ok) {
            cursorEngine.stop()
            val err = embeddedServer.state.value.lastError ?: "Failed to start API Mouse server."
            reportModeError(err)
          } else {
            bannerFlow.value = "API Mouse active on ${config.bindMode.hostAddress}:${embeddedServer.state.value.httpWsPort}"
            refreshDiagnostics()
          }
        }
      }
    }
  }

  fun startCursor() {
    val started = cursorEngine.start()
    if (!started) {
      bannerFlow.value = "Grant 'Display over other apps' permission to show the floating cursor."
    } else if (uiState.value.settings.networkConfig.autoStartWithEngine && !uiState.value.networkState.isRunning) {
      startNetworkServer()
    }
    refreshDiagnostics()
  }

  fun stopCursor() {
    cursorEngine.stop()
    refreshDiagnostics()
  }

  fun togglePause() {
    cursorEngine.togglePause()
    refreshDiagnostics()
  }

  fun emergencyStop() {
    handAdapter.stopCameraService()
    viewModelScope.launch(Dispatchers.IO) {
      embeddedServer.stop()
    }
    cursorEngine.emergencyStop()
    lastModeErrorFlow.value = null
    bannerFlow.value = "Emergency Stop activated. All cursor actions halted."
    refreshDiagnostics()
  }

  fun updateAppearance(transform: (CursorAppearanceConfig) -> CursorAppearanceConfig) {
    val updated = transform(uiState.value.settings.appearance)
    viewModelScope.launch { settingsRepo.saveAppearance(updated) }
  }

  fun selectStabilizationPreset(preset: StabilizationPreset) {
    val updated = StabilizationConfig.fromPreset(preset)
    viewModelScope.launch { settingsRepo.saveStabilization(updated) }
  }

  fun updateStabilization(transform: (StabilizationConfig) -> StabilizationConfig) {
    val updated = transform(uiState.value.settings.stabilization).copy(preset = StabilizationPreset.CUSTOM)
    viewModelScope.launch { settingsRepo.saveStabilization(updated) }
  }

  fun updateMapping(transform: (CoordinateMappingConfig) -> CoordinateMappingConfig) {
    val updated = transform(uiState.value.settings.mapping)
    viewModelScope.launch { settingsRepo.saveMapping(updated) }
  }

  fun setLowMemoryMode(enabled: Boolean) {
    viewModelScope.launch {
      settingsRepo.saveLowMemoryMode(enabled)
      refreshDiagnostics()
    }
  }

  fun setWatchdogTimeout(timeoutMs: Long) {
    viewModelScope.launch { settingsRepo.saveWatchdogTimeout(timeoutMs) }
  }

  fun applyProfile(profile: CursorProfile) {
    viewModelScope.launch {
      settingsRepo.applyProfile(profile)
      bannerFlow.value = "Applied profile: ${profile.name}"
    }
  }

  fun saveNewCustomProfile(name: String, description: String) {
    val cleanName = name.trim().ifEmpty { "Custom Profile" }
    val current = uiState.value.settings
    val profile =
      CursorProfile(
        id = "custom_${System.currentTimeMillis()}",
        name = cleanName,
        description = description.trim().ifEmpty { "User-configured cursor & stabilization profile" },
        isBuiltIn = false,
        appearance = current.appearance,
        stabilization = current.stabilization,
        mapping = current.mapping,
      )
    viewModelScope.launch {
      settingsRepo.saveCustomProfile(profile)
      bannerFlow.value = "Saved profile: $cleanName"
    }
  }

  fun deleteCustomProfile(profileId: String) {
    viewModelScope.launch {
      settingsRepo.deleteCustomProfile(profileId)
      bannerFlow.value = "Deleted custom profile"
    }
  }

  fun selectInputSource(sourceId: String) {
    val autoStart = uiState.value.diagnostics.engineState == CursorEngineState.ACTIVE
    val selected = inputManager.selectAdapter(sourceId, autoStart = autoStart)
    if (!selected) {
      bannerFlow.value = "That adapter is scheduled for a future phase."
    }
  }

  // Phase 2: External Network Control API management
  fun startNetworkServer() {
    viewModelScope.launch {
      settingsRepo.ensureAuthTokenInitialized()
      val config = settingsRepo.settingsFlow.first().networkConfig
      val ok = withContext(Dispatchers.IO) { embeddedServer.start(config) }
      if (!ok) {
        bannerFlow.value = embeddedServer.state.value.lastError ?: "Failed to start network server"
      } else {
        bannerFlow.value = "External API listening on ${config.bindMode.hostAddress}:${embeddedServer.state.value.httpWsPort}"
      }
    }
  }

  fun stopNetworkServer() {
    viewModelScope.launch(Dispatchers.IO) {
      embeddedServer.stop()
    }
    bannerFlow.value = "External control server stopped"
  }

  fun updateNetworkConfig(transform: (NetworkServerConfig) -> NetworkServerConfig) {
    val updated = transform(uiState.value.settings.networkConfig)
    viewModelScope.launch {
      settingsRepo.saveNetworkConfig(updated)
      embeddedServer.updateConfig(updated)
    }
  }

  fun regenerateAuthToken() {
    viewModelScope.launch {
      val newToken = settingsRepo.regenerateAuthToken()
      val updatedConfig = uiState.value.settings.networkConfig.copy(authToken = newToken)
      embeddedServer.updateConfig(updatedConfig)
      bannerFlow.value = "Authentication token regenerated"
    }
  }

  fun disconnectNetworkClient(clientId: String) {
    viewModelScope.launch(Dispatchers.IO) {
      embeddedServer.disconnectClient(clientId)
    }
  }

  fun disconnectAllNetworkClients() {
    viewModelScope.launch(Dispatchers.IO) {
      embeddedServer.disconnectAllClients()
    }
    bannerFlow.value = "All connected API clients disconnected"
  }

  fun activateExternalInputSource() {
    val autoStart = uiState.value.diagnostics.engineState == CursorEngineState.ACTIVE
    inputManager.selectAdapter(ExternalNetworkAdapter.ID, autoStart = autoStart)
    bannerFlow.value = "Active input switched to External Network Control"
  }

  // Phases 3-4: CameraX Floating Window & Hand Tracking management
  fun startCameraHandTracking() {
    inputManager.selectAdapter(HandTrackingAdapter.ID, autoStart = false)
    val cursorReady =
      if (uiState.value.diagnostics.engineState == CursorEngineState.STOPPED) {
        cursorEngine.start()
      } else {
        true
      }
    if (!cursorReady) {
      bannerFlow.value = "Grant 'Display over other apps' permission to show the cursor and floating camera."
      refreshDiagnostics()
      return
    }
    val started = handAdapter.startCameraServiceIfPermitted()
    if (!started) {
      bannerFlow.value = handAdapter.cameraState.value.lastError ?: "Grant Camera permission to start tracking"
    } else {
      bannerFlow.value = "Floating hand-tracking camera started"
    }
    refreshDiagnostics()
  }

  fun stopCameraHandTracking() {
    handAdapter.stopCameraService()
    bannerFlow.value = "Camera hand tracking stopped"
    refreshDiagnostics()
  }

  fun activateHandTrackingSource() {
    val autoStart = uiState.value.diagnostics.engineState == CursorEngineState.ACTIVE
    inputManager.selectAdapter(HandTrackingAdapter.ID, autoStart = autoStart)
    bannerFlow.value = "Active input switched to Hand Tracking (CameraX)"
  }

  fun updateHandTrackingConfig(transform: (HandTrackingConfig) -> HandTrackingConfig) {
    container.updateHandTrackingConfig(transform)
  }

  fun calibrateHandSkinTone() {
    handAdapter.requestCalibration()
    bannerFlow.value = "Hold your open hand in the center box for calibration..."
  }

  fun resetHandSkinBaseline() {
    container.updateHandTrackingConfig {
      it.copy(skinCbCenter = 104, skinCrCenter = 154, skinTolerance = 26)
    }
    bannerFlow.value = "Reset skin tone calibration to defaults"
  }

  fun exportSettingsToUri(uri: Uri) {
    viewModelScope.launch {
      val json = settingsRepo.exportSettingsJson(uiState.value.settings)
      val result =
        withContext(Dispatchers.IO) {
          runCatching {
            getApplication<Application>().contentResolver.openOutputStream(uri)?.use { stream ->
              stream.write(json.toByteArray(Charsets.UTF_8))
            } ?: error("Cannot open destination stream")
          }
        }
      bannerFlow.value =
        if (result.isSuccess) "Configuration exported successfully"
        else "Export failed: ${result.exceptionOrNull()?.message}"
    }
  }

  fun importSettingsFromUri(uri: Uri) {
    viewModelScope.launch {
      val textResult =
        withContext(Dispatchers.IO) {
          runCatching {
            getApplication<Application>().contentResolver.openInputStream(uri)?.use { stream ->
              stream.bufferedReader().readText()
            } ?: error("Cannot read selected file")
          }
        }
      val json = textResult.getOrNull()
      if (json == null) {
        bannerFlow.value = "Import failed: ${textResult.exceptionOrNull()?.message}"
        return@launch
      }
      val parsed = settingsRepo.importSettingsJson(json)
      bannerFlow.value =
        if (parsed.isSuccess) "Configuration imported successfully"
        else "Invalid configuration JSON"
    }
  }

  // Trackpad & Interactive Command Tester forwarders
  fun sendTrackpadNormalized(nx: Float, ny: Float) {
    if (uiState.value.diagnostics.engineState.name == "STOPPED") {
      startCursor()
    }
    trackpad.sendNormalizedMove(nx, ny)
  }

  fun sendTrackpadDelta(dx: Float, dy: Float) {
    if (uiState.value.diagnostics.engineState.name == "STOPPED") {
      startCursor()
    }
    trackpad.sendDeltaMove(dx, dy)
  }

  fun testClick() = trackpad.sendClick()
  fun testDoubleClick() = trackpad.sendDoubleClick()
  fun testLongClick() = trackpad.sendLongClick()
  fun testToggleDrag() {
    if (AccessibilityBridge.isDragging.value) {
      trackpad.sendDragEnd()
    } else {
      trackpad.sendDragStart()
    }
  }

  fun testScroll(direction: ScrollDirection) = trackpad.sendScroll(direction)
  fun testSystemAction(action: GlobalSystemAction) = trackpad.sendSystemAction(action)
}
