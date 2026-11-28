package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.VirtualMouseApp
import com.example.core.accessibility.AccessibilityBridge
import com.example.core.model.CoordinateMappingConfig
import com.example.core.model.CursorAppearanceConfig
import com.example.core.model.CursorProfile
import com.example.core.model.DiagnosticsSnapshot
import com.example.core.model.GlobalSystemAction
import com.example.core.model.InputSourceStatus
import com.example.core.model.ScrollDirection
import com.example.core.model.StabilizationConfig
import com.example.core.model.StabilizationPreset
import com.example.core.settings.PersistedSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class MainUiState(
  val settings: PersistedSettings = PersistedSettings(),
  val diagnostics: DiagnosticsSnapshot = DiagnosticsSnapshot(),
  val inputSources: List<InputSourceStatus> = emptyList(),
  val activeInputSourceId: String = "trackpad_local",
  val statusBannerMessage: String? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
  private val container = (application as VirtualMouseApp).container
  private val settingsRepo = container.settingsRepository
  private val cursorEngine = container.cursorEngine
  private val inputManager = container.inputManager
  private val trackpad = container.trackpadAdapter
  private val diagnosticsMonitor = container.diagnosticsMonitor

  private val diagnosticsFlow = MutableStateFlow(DiagnosticsSnapshot())
  private val bannerFlow = MutableStateFlow<String?>(null)

  val uiState: StateFlow<MainUiState> =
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

  fun refreshDiagnostics() {
    val lowMem = uiState.value.settings.lowMemoryMode
    diagnosticsFlow.value = diagnosticsMonitor.captureSnapshot(lowMem)
  }

  fun clearBanner() {
    bannerFlow.value = null
  }

  fun startCursor() {
    val started = cursorEngine.start()
    if (!started) {
      bannerFlow.value = "Grant 'Display over other apps' permission to show the floating cursor."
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
    cursorEngine.emergencyStop()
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
    val selected = inputManager.selectAdapter(sourceId, autoStart = false)
    if (!selected) {
      bannerFlow.value = "That adapter is scheduled for a future phase."
    }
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
