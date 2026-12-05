package com.example.core.diagnostics

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Debug
import androidx.core.content.ContextCompat
import com.example.core.accessibility.AccessibilityBridge
import com.example.core.cursor.CursorEngine
import com.example.core.cursor.CursorForegroundService
import com.example.core.input.InputManager
import com.example.core.model.DiagnosticsSnapshot

class DiagnosticsMonitor(
  private val context: Context,
  private val cursorEngine: CursorEngine,
  private val inputManager: InputManager,
  private val isCameraRunningProvider: () -> Boolean = { false },
) {
  private val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager

  fun captureSnapshot(lowMemoryMode: Boolean): DiagnosticsSnapshot {
    val memInfo = ActivityManager.MemoryInfo()
    activityManager.getMemoryInfo(memInfo)

    val totalMb = memInfo.totalMem / (1024L * 1024L)
    val availMb = memInfo.availMem / (1024L * 1024L)
    val usedMb = (totalMb - availMb).coerceAtLeast(0L)

    val pssKb = Debug.getPss()
    val appPssMb = (pssKb / 1024L).coerceAtLeast(1L)

    val bounds = cursorEngine.overlayController.getScreenBounds()
    val telemetry = cursorEngine.telemetry.value
    val activeSourceId = inputManager.activeAdapterId.value
    val activeSource = inputManager.sources.value.firstOrNull { it.id == activeSourceId }

    val notificationPermitted =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
          PackageManager.PERMISSION_GRANTED
      } else {
        true
      }

    val cameraPermitted =
      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED

    return DiagnosticsSnapshot(
      usedRamMb = usedMb,
      totalRamMb = totalMb,
      availableRamMb = availMb,
      lowMemoryOsFlag = memInfo.lowMemory,
      appPssMb = appPssMb,
      screenWidthPx = bounds.widthPx,
      screenHeightPx = bounds.heightPx,
      screenDensityDpi = bounds.densityDpi,
      cursorX = telemetry.cursorX,
      cursorY = telemetry.cursorY,
      rawInputX = telemetry.rawX,
      rawInputY = telemetry.rawY,
      engineState = telemetry.state,
      isDragging = AccessibilityBridge.isDragging.value,
      overlayPermitted = cursorEngine.overlayController.hasOverlayPermission(),
      accessibilityEnabled = AccessibilityBridge.isConnected.value,
      notificationPermitted = notificationPermitted,
      cameraPermitted = cameraPermitted,
      foregroundServiceRunning = CursorForegroundService.isRunningFlow.value,
      cameraServiceRunning = isCameraRunningProvider(),
      activeInputSourceId = activeSourceId,
      inputHz = activeSource?.updateHz ?: 0f,
      processingLatencyUs = telemetry.processingLatencyUs,
      droppedCommands = telemetry.droppedCommands,
      lowMemoryMode = lowMemoryMode,
      lastInteraction = AccessibilityBridge.lastFeedback.value,
    )
  }
}
