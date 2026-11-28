package com.example.core.input

import com.example.core.model.CursorCommand
import com.example.core.model.InputSourceConnectionState
import com.example.core.model.InputSourceStatus
import com.example.core.model.InputSourceType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Arbitrates input sources so only ONE active InputAdapter controls the cursor at a time.
 * Also registers planned Phase 2–4 adapters honestly with unavailable/planned status.
 */
class InputManager(
  private val scope: CoroutineScope,
) {
  private val adapters = LinkedHashMap<String, InputAdapter>()
  private val plannedCatalog = listOf(
    InputSourceStatus(
      id = "hand_tracking_camerax",
      displayName = "Hand Tracking (CameraX)",
      description = "On-device hand landmark & gesture tracking (Scheduled: Phases 3–4)",
      type = InputSourceType.HAND_TRACKING,
      isImplemented = false,
      state = InputSourceConnectionState.PLANNED_NEXT_PHASE,
      lastMessage = "Scheduled for Phases 3–4",
    ),
    InputSourceStatus(
      id = "external_network_api",
      displayName = "External Network Control (WS / HTTP / UDP)",
      description = "Token-authenticated local/LAN remote cursor API (Scheduled: Phase 2)",
      type = InputSourceType.EXTERNAL_NETWORK,
      isImplemented = false,
      state = InputSourceConnectionState.PLANNED_NEXT_PHASE,
      lastMessage = "Scheduled for Phase 2",
    ),
    InputSourceStatus(
      id = "eye_tracking_adapter",
      displayName = "Eye Tracking Adapter",
      description = "Modular gaze-input adapter slot (Future Phase)",
      type = InputSourceType.EYE_TRACKING,
      isImplemented = false,
      state = InputSourceConnectionState.PLANNED_NEXT_PHASE,
      lastMessage = "Adapter interface ready",
    ),
  )

  private val _activeAdapterId = MutableStateFlow(BuiltInTrackpadAdapter.ID)
  val activeAdapterId: StateFlow<String> = _activeAdapterId.asStateFlow()

  private val _sources = MutableStateFlow<List<InputSourceStatus>>(emptyList())
  val sources: StateFlow<List<InputSourceStatus>> = _sources.asStateFlow()

  private val _activeCommands =
    MutableSharedFlow<CursorCommand>(
      replay = 0,
      extraBufferCapacity = 64,
      onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
  val activeCommands: Flow<CursorCommand> = _activeCommands.asSharedFlow()

  private var forwardJob: Job? = null
  private var statusJob: Job? = null
  private var watchdogJob: Job? = null
  private var lastCommandElapsedMs: Long = 0L
  private var watchdogTimeoutMs: Long = 0L // 0 = disabled for manual trackpad; enabled for continuous streams
  private var onWatchdogTimeout: (() -> Unit)? = null

  fun registerAdapter(adapter: InputAdapter) {
    adapters[adapter.id] = adapter
    if (adapters.size == 1 || _activeAdapterId.value == adapter.id) {
      selectAdapter(adapter.id, autoStart = false)
    } else {
      refreshSourcesList()
    }
  }

  fun selectAdapter(adapterId: String, autoStart: Boolean = true): Boolean {
    val next = adapters[adapterId] ?: return false
    val current = adapters[_activeAdapterId.value]
    if (current != null && current.id != next.id) {
      current.stop()
    }
    forwardJob?.cancel()
    statusJob?.cancel()

    _activeAdapterId.value = next.id
    if (autoStart) next.start()

    forwardJob = scope.launch {
      next.commands.collect { cmd ->
        lastCommandElapsedMs = System.currentTimeMillis()
        _activeCommands.tryEmit(cmd)
      }
    }
    statusJob = scope.launch {
      next.status.collect {
        refreshSourcesList()
      }
    }
    refreshSourcesList()
    return true
  }

  fun startActive() {
    adapters[_activeAdapterId.value]?.start()
    startWatchdogIfConfigured()
  }

  fun stopActive() {
    watchdogJob?.cancel()
    adapters[_activeAdapterId.value]?.stop()
  }

  fun pauseActive() {
    adapters[_activeAdapterId.value]?.pause()
  }

  fun resumeActive() {
    adapters[_activeAdapterId.value]?.resume()
  }

  fun configureWatchdog(timeoutMs: Long, onTimeout: () -> Unit) {
    watchdogTimeoutMs = timeoutMs.coerceAtLeast(0L)
    onWatchdogTimeout = onTimeout
    startWatchdogIfConfigured()
  }

  private fun startWatchdogIfConfigured() {
    watchdogJob?.cancel()
    if (watchdogTimeoutMs <= 0L) return
    lastCommandElapsedMs = System.currentTimeMillis()
    watchdogJob = scope.launch {
      while (isActive) {
        delay(250L)
        val now = System.currentTimeMillis()
        if (watchdogTimeoutMs > 0L && lastCommandElapsedMs > 0L && (now - lastCommandElapsedMs) > watchdogTimeoutMs) {
          onWatchdogTimeout?.invoke()
          lastCommandElapsedMs = now
        }
      }
    }
  }

  private fun refreshSourcesList() {
    val live = adapters.values.map { it.status.value }
    _sources.update { live + plannedCatalog.filter { planned -> live.none { it.id == planned.id } } }
  }
}
