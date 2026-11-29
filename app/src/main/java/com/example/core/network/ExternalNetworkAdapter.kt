package com.example.core.network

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
 * Phase 2 InputAdapter bridging validated commands from EmbeddedControlServer
 * (HTTP, WebSocket, UDP) into InputManager -> CoordinateProcessor -> CursorEngine.
 */
class ExternalNetworkAdapter : InputAdapter {
  override val id: String = ID

  private val _status =
    MutableStateFlow(
      InputSourceStatus(
        id = ID,
        displayName = "External Network Control (WS / HTTP / UDP)",
        description = "Token-authenticated local/LAN remote cursor API",
        type = InputSourceType.EXTERNAL_NETWORK,
        isImplemented = true,
        state = InputSourceConnectionState.IDLE,
        confidence = 1.0f,
        lastMessage = "Server ready",
      )
    )
  override val status: StateFlow<InputSourceStatus> = _status.asStateFlow()

  private val _commands =
    MutableSharedFlow<CursorCommand>(
      replay = 0,
      extraBufferCapacity = 128,
      onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
  override val commands: Flow<CursorCommand> = _commands.asSharedFlow()

  private var hzWindowStartNs = 0L
  private var hzCount = 0
  private var active = false

  override fun start() {
    active = true
    hzWindowStartNs = System.nanoTime()
    hzCount = 0
    _status.update {
      it.copy(
        state = InputSourceConnectionState.ACTIVE,
        lastMessage = "Listening for external commands",
      )
    }
  }

  override fun stop() {
    active = false
    _status.update {
      it.copy(
        state = InputSourceConnectionState.IDLE,
        updateHz = 0f,
        lastMessage = "Stopped",
      )
    }
  }

  override fun pause() {
    active = false
    _status.update {
      it.copy(
        state = InputSourceConnectionState.PAUSED,
        updateHz = 0f,
        lastMessage = "Paused",
      )
    }
  }

  override fun resume() {
    active = true
    hzWindowStartNs = System.nanoTime()
    hzCount = 0
    _status.update {
      it.copy(
        state = InputSourceConnectionState.ACTIVE,
        lastMessage = "Listening for external commands",
      )
    }
  }

  fun onExternalCommand(command: CursorCommand, typeName: String) {
    val now = System.nanoTime()
    if (hzWindowStartNs == 0L) hzWindowStartNs = now
    hzCount++
    val elapsed = now - hzWindowStartNs
    val hz =
      if (elapsed >= 500_000_000L) {
        val computed = hzCount * 1_000_000_000f / elapsed.toFloat()
        hzWindowStartNs = now
        hzCount = 0
        computed
      } else {
        _status.value.updateHz
      }

    var x = _status.value.lastX
    var y = _status.value.lastY
    when (command) {
      is CursorCommand.Move -> {
        x = command.x
        y = command.y
      }
      is CursorCommand.MoveDelta -> {
        x += command.dx
        y += command.dy
      }
      else -> Unit
    }

    _status.update {
      it.copy(
        state = if (active) InputSourceConnectionState.ACTIVE else it.state,
        lastX = x,
        lastY = y,
        updateHz = hz,
        lastMessage = typeName,
      )
    }
    _commands.tryEmit(command)
  }

  companion object {
    const val ID = "external_network_api"
  }
}
