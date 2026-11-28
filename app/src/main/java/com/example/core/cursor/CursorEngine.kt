package com.example.core.cursor

import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.core.accessibility.AccessibilityBridge
import com.example.core.coordinate.CoordinateProcessor
import com.example.core.input.InputManager
import com.example.core.model.CoordinateMappingConfig
import com.example.core.model.CursorAppearanceConfig
import com.example.core.model.CursorCommand
import com.example.core.model.CursorEngineState
import com.example.core.model.StabilizationConfig
import com.example.core.stabilization.MovementStabilizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CursorTelemetry(
  val state: CursorEngineState = CursorEngineState.STOPPED,
  val cursorX: Float = 0f,
  val cursorY: Float = 0f,
  val rawX: Float = 0f,
  val rawY: Float = 0f,
  val processingLatencyUs: Long = 0L,
  val droppedCommands: Long = 0L,
)

class CursorEngine(
  private val context: Context,
  private val scope: CoroutineScope,
  private val inputManager: InputManager,
) {
  private val coordinateProcessor = CoordinateProcessor()
  private val stabilizer = MovementStabilizer()

  val overlayController =
    FloatingCursorOverlayController(
      context = context,
      onTogglePause = { togglePause() },
      onEmergencyStop = { emergencyStop() },
    )

  private val _telemetry = MutableStateFlow(CursorTelemetry())
  val telemetry: StateFlow<CursorTelemetry> = _telemetry.asStateFlow()

  private var appearanceConfig = CursorAppearanceConfig()
  private var mappingConfig = CoordinateMappingConfig()
  private var stabilizationConfig = StabilizationConfig()
  private var commandJob: Job? = null

  init {
    val bounds = overlayController.getScreenBounds()
    val startX = bounds.widthPx * 0.5f
    val startY = bounds.heightPx * 0.5f
    stabilizer.reset(startX, startY)
    _telemetry.update { it.copy(cursorX = startX, cursorY = startY, rawX = startX, rawY = startY) }
  }

  fun start(): Boolean {
    if (!overlayController.hasOverlayPermission()) {
      AccessibilityBridge.reportFeedback("Start Cursor", false, "Overlay permission required")
      return false
    }

    val bounds = overlayController.getScreenBounds()
    val currentX = _telemetry.value.cursorX.coerceIn(0f, bounds.widthPx.toFloat())
    val currentY = _telemetry.value.cursorY.coerceIn(0f, bounds.heightPx.toFloat())
    stabilizer.reset(currentX, currentY)

    _telemetry.update { it.copy(state = CursorEngineState.ACTIVE, cursorX = currentX, cursorY = currentY) }
    overlayController.show()
    overlayController.updateCursor(currentX, currentY, CursorEngineState.ACTIVE, AccessibilityBridge.isDragging.value)

    startForegroundServiceSafe()
    inputManager.startActive()
    ensureCommandCollector()
    return true
  }

  fun stop() {
    AccessibilityBridge.cancelActiveDrag()
    inputManager.stopActive()
    commandJob?.cancel()
    commandJob = null
    _telemetry.update { it.copy(state = CursorEngineState.STOPPED) }
    overlayController.hide()
    stopForegroundServiceSafe()
  }

  fun pause() {
    if (_telemetry.value.state != CursorEngineState.ACTIVE) return
    AccessibilityBridge.cancelActiveDrag()
    inputManager.pauseActive()
    _telemetry.update { it.copy(state = CursorEngineState.PAUSED) }
    overlayController.updateCursor(
      _telemetry.value.cursorX,
      _telemetry.value.cursorY,
      CursorEngineState.PAUSED,
      false,
    )
    updateForegroundNotificationIfRunning()
  }

  fun resume() {
    if (_telemetry.value.state != CursorEngineState.PAUSED &&
      _telemetry.value.state != CursorEngineState.EMERGENCY_STOPPED
    ) {
      return
    }
    if (!overlayController.hasOverlayPermission()) return
    _telemetry.update { it.copy(state = CursorEngineState.ACTIVE) }
    overlayController.show()
    overlayController.updateCursor(
      _telemetry.value.cursorX,
      _telemetry.value.cursorY,
      CursorEngineState.ACTIVE,
      AccessibilityBridge.isDragging.value,
    )
    inputManager.resumeActive()
    ensureCommandCollector()
    startForegroundServiceSafe()
  }

  fun togglePause() {
    when (_telemetry.value.state) {
      CursorEngineState.ACTIVE -> pause()
      CursorEngineState.PAUSED, CursorEngineState.EMERGENCY_STOPPED -> resume()
      CursorEngineState.STOPPED -> start()
    }
  }

  fun emergencyStop() {
    AccessibilityBridge.cancelActiveDrag()
    inputManager.stopActive()
    commandJob?.cancel()
    commandJob = null
    _telemetry.update { it.copy(state = CursorEngineState.EMERGENCY_STOPPED) }
    overlayController.hide()
    stopForegroundServiceSafe()
    AccessibilityBridge.reportFeedback("Emergency Stop", true, "Cursor interactions halted immediately")
  }

  fun updateAppearance(config: CursorAppearanceConfig) {
    appearanceConfig = config
    overlayController.updateAppearance(config)
  }

  fun updateStabilization(config: StabilizationConfig) {
    stabilizationConfig = config
    stabilizer.updateConfig(config)
  }

  fun updateMapping(config: CoordinateMappingConfig) {
    mappingConfig = config
  }

  private fun ensureCommandCollector() {
    if (commandJob?.isActive == true) return
    commandJob = scope.launch {
      inputManager.activeCommands.collect { command ->
        processCommand(command)
      }
    }
  }

  fun processCommand(command: CursorCommand) {
    val startNs = System.nanoTime()
    val currentState = _telemetry.value.state

    when (command) {
      is CursorCommand.EmergencyStop -> {
        emergencyStop()
        return
      }
      is CursorCommand.Pause -> {
        pause()
        return
      }
      is CursorCommand.Resume -> {
        resume()
        return
      }
      else -> Unit
    }

    if (currentState != CursorEngineState.ACTIVE) {
      _telemetry.update { it.copy(droppedCommands = it.droppedCommands + 1L) }
      return
    }

    val bounds = overlayController.getScreenBounds()

    when (command) {
      is CursorCommand.Move -> {
        val mapped =
          coordinateProcessor.processAbsolute(
            rawX = command.x,
            rawY = command.y,
            coordinateSpace = command.coordinateSpace,
            sourceMetadata = command.sourceMetadata,
            screenBounds = bounds,
            mapping = mappingConfig,
          )
        val stabilized =
          if (command.bypassStabilizer) {
            stabilizer.reset(mapped.x, mapped.y)
            mapped
          } else {
            stabilizer.stabilizeAbsolute(mapped.x, mapped.y, command.timestampNs)
          }
        val finalPoint = coordinateProcessor.clampIfEnabled(stabilized.x, stabilized.y, bounds, mappingConfig)
        applyCursorPosition(finalPoint.x, finalPoint.y, mapped.x, mapped.y, startNs)
      }

      is CursorCommand.MoveDelta -> {
        val current = _telemetry.value
        val mapped =
          coordinateProcessor.processDelta(
            currentX = current.cursorX,
            currentY = current.cursorY,
            dx = command.dx,
            dy = command.dy,
            screenBounds = bounds,
            mapping = mappingConfig,
          )
        val stabilized = stabilizer.stabilizeAbsolute(mapped.x, mapped.y, command.timestampNs)
        val finalPoint = coordinateProcessor.clampIfEnabled(stabilized.x, stabilized.y, bounds, mappingConfig)
        applyCursorPosition(finalPoint.x, finalPoint.y, mapped.x, mapped.y, startNs)
      }

      is CursorCommand.Click -> {
        overlayController.triggerClickPulse()
        AccessibilityBridge.click(_telemetry.value.cursorX, _telemetry.value.cursorY)
      }

      is CursorCommand.DoubleClick -> {
        overlayController.triggerClickPulse()
        AccessibilityBridge.doubleClick(_telemetry.value.cursorX, _telemetry.value.cursorY)
      }

      is CursorCommand.LongClick -> {
        overlayController.triggerClickPulse()
        AccessibilityBridge.longClick(_telemetry.value.cursorX, _telemetry.value.cursorY, command.durationMs)
      }

      is CursorCommand.DragStart -> {
        overlayController.triggerClickPulse()
        AccessibilityBridge.dragStart(_telemetry.value.cursorX, _telemetry.value.cursorY)
        overlayController.updateCursor(
          _telemetry.value.cursorX,
          _telemetry.value.cursorY,
          CursorEngineState.ACTIVE,
          AccessibilityBridge.isDragging.value,
        )
      }

      is CursorCommand.DragEnd -> {
        AccessibilityBridge.dragEnd(_telemetry.value.cursorX, _telemetry.value.cursorY)
        overlayController.updateCursor(
          _telemetry.value.cursorX,
          _telemetry.value.cursorY,
          CursorEngineState.ACTIVE,
          false,
        )
      }

      is CursorCommand.Scroll -> {
        AccessibilityBridge.scroll(
          _telemetry.value.cursorX,
          _telemetry.value.cursorY,
          command.direction,
          command.amount,
          bounds,
        )
      }

      is CursorCommand.SystemAction -> {
        AccessibilityBridge.systemAction(command.action)
      }

      is CursorCommand.Pause,
      is CursorCommand.Resume,
      is CursorCommand.EmergencyStop -> Unit
    }
  }

  private fun applyCursorPosition(
    x: Float,
    y: Float,
    rawX: Float,
    rawY: Float,
    startNs: Long,
  ) {
    val latencyUs = ((System.nanoTime() - startNs) / 1000L).coerceAtLeast(1L)
    _telemetry.update {
      it.copy(
        cursorX = x,
        cursorY = y,
        rawX = rawX,
        rawY = rawY,
        processingLatencyUs = latencyUs,
      )
    }
    if (AccessibilityBridge.isDragging.value) {
      AccessibilityBridge.dragMove(x, y)
    }
    overlayController.updateCursor(x, y, CursorEngineState.ACTIVE, AccessibilityBridge.isDragging.value)
  }

  private fun startForegroundServiceSafe() {
    val intent = Intent(context, CursorForegroundService::class.java).apply {
      action = CursorForegroundService.ACTION_START_OR_UPDATE
    }
    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
      } else {
        context.startService(intent)
      }
    }
  }

  private fun updateForegroundNotificationIfRunning() {
    if (!CursorForegroundService.isRunningFlow.value) return
    startForegroundServiceSafe()
  }

  private fun stopForegroundServiceSafe() {
    runCatching {
      context.stopService(Intent(context, CursorForegroundService::class.java))
    }
  }
}
