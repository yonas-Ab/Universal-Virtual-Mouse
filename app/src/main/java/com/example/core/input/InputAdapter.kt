package com.example.core.input

import com.example.core.model.CursorCommand
import com.example.core.model.InputSourceStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Decoupled input adapter contract.
 * Any input system (Built-in Trackpad, Hand Tracking, Network API, Eye Tracking)
 * implements this interface and emits standardized CursorCommand events.
 */
interface InputAdapter {
  val id: String
  val status: StateFlow<InputSourceStatus>
  val commands: Flow<CursorCommand>

  fun start()
  fun stop()
  fun pause()
  fun resume()
}
