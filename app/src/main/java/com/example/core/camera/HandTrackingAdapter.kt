package com.example.core.camera

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.core.input.InputAdapter
import com.example.core.model.CursorCommand
import com.example.core.model.InputSourceConnectionState
import com.example.core.model.InputSourceStatus
import com.example.core.model.InputSourceType
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Phase 3-4 InputAdapter connecting CameraTrackingService (CameraX + YCbCrHandTracker)
 * and HandGestureInterpreter into InputManager -> CoordinateProcessor -> CursorEngine.
 */
class HandTrackingAdapter(
  private val context: Context,
) : InputAdapter {
  override val id: String = ID

  private val interpreter = HandGestureInterpreter()
  private var paused = false

  private val _cameraState = MutableStateFlow(CameraTrackingState())
  val cameraState: StateFlow<CameraTrackingState> = _cameraState.asStateFlow()

  private val _status =
    MutableStateFlow(
      InputSourceStatus(
        id = ID,
        displayName = "Hand Tracking (CameraX)",
        description = "On-device YCbCr fingertip & pinch/fist gesture control",
        type = InputSourceType.HAND_TRACKING,
        isImplemented = true,
        state = InputSourceConnectionState.IDLE,
        confidence = 0f,
        lastMessage = "Camera ready",
      )
    )
  override val status: StateFlow<InputSourceStatus> = _status.asStateFlow()

  private val _commands =
    MutableSharedFlow<CursorCommand>(
      replay = 0,
      extraBufferCapacity = 64,
      onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
  override val commands: Flow<CursorCommand> = _commands.asSharedFlow()

  override fun start() {
    paused = false
    interpreter.reset()
    startCameraServiceIfPermitted()
  }

  override fun stop() {
    paused = false
    interpreter.reset()
    stopCameraService()
    _status.update {
      it.copy(
        state = InputSourceConnectionState.IDLE,
        updateHz = 0f,
        confidence = 0f,
        lastMessage = "Camera stopped",
      )
    }
  }

  override fun pause() {
    paused = true
    interpreter.reset()
    _status.update {
      it.copy(
        state = InputSourceConnectionState.PAUSED,
        lastMessage = "Hand tracking paused",
      )
    }
  }

  override fun resume() {
    paused = false
    interpreter.reset()
    if (!_cameraState.value.isCameraRunning) {
      startCameraServiceIfPermitted()
    } else {
      _status.update {
        it.copy(
          state = InputSourceConnectionState.ACTIVE,
          lastMessage = "Hand tracking active",
        )
      }
    }
  }

  fun hasCameraPermission(): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
      PackageManager.PERMISSION_GRANTED

  fun clearError() {
    _cameraState.update { it.copy(lastError = null) }
  }

  fun startCameraServiceIfPermitted(): Boolean {
    if (!hasCameraPermission()) {
      reportCameraError("Grant Camera permission before starting hand tracking.")
      return false
    }
    if (!Settings.canDrawOverlays(context)) {
      reportCameraError("Grant 'Display over other apps' permission for the floating camera window.")
      return false
    }

    val intent = Intent(context, CameraTrackingService::class.java).apply {
      action = CameraTrackingService.ACTION_START_CAMERA
    }
    val started =
      runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          context.startForegroundService(intent)
        } else {
          context.startService(intent)
        }
      }
    if (started.isFailure) {
      reportCameraError(started.exceptionOrNull()?.message ?: "Failed to start camera service")
      return false
    }
    return true
  }

  fun stopCameraService() {
    runCatching {
      context.stopService(Intent(context, CameraTrackingService::class.java))
    }
  }

  fun notifyConfigUpdated() {
    if (!_cameraState.value.isCameraRunning) return
    val intent = Intent(context, CameraTrackingService::class.java).apply {
      action = CameraTrackingService.ACTION_UPDATE_CONFIG
    }
    runCatching { context.startService(intent) }
  }

  fun requestCalibration() {
    if (!_cameraState.value.isCameraRunning) return
    val intent = Intent(context, CameraTrackingService::class.java).apply {
      action = CameraTrackingService.ACTION_CALIBRATE_HAND
    }
    runCatching { context.startService(intent) }
  }

  fun onCameraStarted(minimized: Boolean) {
    _cameraState.update {
      it.copy(
        isCameraRunning = true,
        isMinimized = minimized,
        lastError = null,
        activeGestureLabel = "Scanning...",
      )
    }
    _status.update {
      it.copy(
        state = if (paused) InputSourceConnectionState.PAUSED else InputSourceConnectionState.ACTIVE,
        lastMessage = "CameraX live stream active",
      )
    }
  }

  fun onCameraStopped() {
    _cameraState.update {
      it.copy(
        isCameraRunning = false,
        isCalibratingHand = false,
        activeGestureLabel = "Idle",
        lastDetection = HandDetectionResult(),
      )
    }
    _status.update {
      it.copy(
        state = InputSourceConnectionState.IDLE,
        updateHz = 0f,
        confidence = 0f,
        lastMessage = "Camera stopped",
      )
    }
  }

  fun setMinimized(minimized: Boolean) {
    _cameraState.update { it.copy(isMinimized = minimized) }
  }

  fun setCalibrating(calibrating: Boolean) {
    _cameraState.update { it.copy(isCalibratingHand = calibrating) }
  }

  fun reportCameraError(message: String) {
    _cameraState.update { it.copy(isCameraRunning = false, lastError = message, activeGestureLabel = "Error") }
    _status.update { it.copy(state = InputSourceConnectionState.ERROR, lastMessage = message) }
  }

  fun onDetectionFrame(
    detection: HandDetectionResult,
    config: HandTrackingConfig,
    timestampMs: Long,
  ): String {
    if (paused) {
      _cameraState.update {
        it.copy(lastDetection = detection, activeGestureLabel = "Paused")
      }
      return "Paused"
    }

    val output = interpreter.onDetection(detection, config, timestampMs)
    output.commands.forEach { cmd ->
      _commands.tryEmit(cmd)
    }

    _cameraState.update {
      it.copy(
        lastDetection = detection,
        activeGestureLabel = output.activeLabel,
      )
    }
    _status.update {
      it.copy(
        state = InputSourceConnectionState.ACTIVE,
        lastX = detection.pointerNormX,
        lastY = detection.pointerNormY,
        updateHz = detection.activeFps,
        confidence = detection.confidence,
        lastMessage = output.activeLabel,
      )
    }
    return output.activeLabel
  }

  companion object {
    const val ID = "hand_tracking_camerax"
  }
}
