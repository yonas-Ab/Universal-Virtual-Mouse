package com.example.core.input

import com.example.core.model.CoordinateSpace
import com.example.core.model.CursorCommand
import com.example.core.model.GlobalSystemAction
import com.example.core.model.InputSourceConnectionState
import com.example.core.model.InputSourceStatus
import com.example.core.model.InputSourceType
import com.example.core.model.ScrollDirection
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Built-in Phase 1 input adapter used by the interactive trackpad, stabilization test arena,
 * and action tester. Emits standardized CursorCommands into InputManager.
 */
class BuiltInTrackpadAdapter : InputAdapter {
  override val id: String = ID

  private val _status =
    MutableStateFlow(
      InputSourceStatus(
        id = ID,
        displayName = "Built-In Trackpad & Tester",
        description = "On-screen relative/absolute touch controller and gesture test console",
        type = InputSourceType.BUILT_IN_TRACKPAD,
        isImplemented = true,
        state = InputSourceConnectionState.IDLE,
        confidence = 1.0f,
        lastMessage = "Ready for input",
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

  private var hzWindowStartNs = 0L
  private var hzCount = 0

  override fun start() {
    hzWindowStartNs = System.nanoTime()
    hzCount = 0
    _status.update {
      it.copy(
        state = InputSourceConnectionState.ACTIVE,
        lastMessage = "Trackpad adapter active",
      )
    }
  }

  override fun stop() {
    _status.update {
      it.copy(
        state = InputSourceConnectionState.IDLE,
        updateHz = 0f,
        lastMessage = "Stopped",
      )
    }
  }

  override fun pause() {
    _status.update {
      it.copy(
        state = InputSourceConnectionState.PAUSED,
        updateHz = 0f,
        lastMessage = "Paused",
      )
    }
  }

  override fun resume() {
    hzWindowStartNs = System.nanoTime()
    hzCount = 0
    _status.update {
      it.copy(
        state = InputSourceConnectionState.ACTIVE,
        lastMessage = "Resumed",
      )
    }
  }

  fun sendNormalizedMove(nx: Float, ny: Float) {
    val now = System.nanoTime()
    recordSample(nx, ny, now, "Move (${"%.2f".format(nx)}, ${"%.2f".format(ny)})")
    _commands.tryEmit(
      CursorCommand.Move(
        x = nx,
        y = ny,
        coordinateSpace = CoordinateSpace.NORMALIZED,
        confidence = 1.0f,
        timestampNs = now,
      )
    )
  }

  fun sendDeltaMove(dx: Float, dy: Float) {
    val now = System.nanoTime()
    recordSample(dx, dy, now, "Delta (${"%.1f".format(dx)}, ${"%.1f".format(dy)})")
    _commands.tryEmit(CursorCommand.MoveDelta(dx = dx, dy = dy, timestampNs = now))
  }

  fun sendClick() = emitAction(CursorCommand.Click(), "Click")
  fun sendDoubleClick() = emitAction(CursorCommand.DoubleClick(), "Double Click")
  fun sendLongClick(durationMs: Long = 550L) = emitAction(CursorCommand.LongClick(durationMs), "Long Click")
  fun sendDragStart() = emitAction(CursorCommand.DragStart(), "Drag Start")
  fun sendDragEnd() = emitAction(CursorCommand.DragEnd(), "Drag End")
  fun sendScroll(direction: ScrollDirection, amount: Int = 3) =
    emitAction(CursorCommand.Scroll(direction, amount), "Scroll ${direction.name}")

  fun sendSystemAction(action: GlobalSystemAction) =
    emitAction(CursorCommand.SystemAction(action), "System ${action.name}")

  private fun emitAction(command: CursorCommand, label: String) {
    _status.update { it.copy(lastMessage = label) }
    _commands.tryEmit(command)
  }

  private fun recordSample(x: Float, y: Float, nowNs: Long, message: String) {
    if (hzWindowStartNs == 0L) hzWindowStartNs = nowNs
    hzCount++
    val elapsedNs = nowNs - hzWindowStartNs
    val computedHz =
      if (elapsedNs >= 500_000_000L) {
        val hz = hzCount * 1_000_000_000f / elapsedNs.toFloat()
        hzWindowStartNs = nowNs
        hzCount = 0
        hz
      } else {
        _status.value.updateHz
      }

    _status.update {
      it.copy(
        lastX = x,
        lastY = y,
        updateHz = computedHz,
        lastMessage = message,
      )
    }
  }

  companion object {
    const val ID = "trackpad_local"
  }
}
