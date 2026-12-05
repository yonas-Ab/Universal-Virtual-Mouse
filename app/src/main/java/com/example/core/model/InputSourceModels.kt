package com.example.core.model

enum class CursorEngineState {
  STOPPED,
  ACTIVE,
  PAUSED,
  EMERGENCY_STOPPED,
}

enum class InputSourceType {
  BUILT_IN_TRACKPAD,
  HAND_TRACKING,
  EXTERNAL_NETWORK,
  EYE_TRACKING,
}

enum class InputSourceConnectionState {
  IDLE,
  ACTIVE,
  PAUSED,
  ERROR,
  PLANNED_NEXT_PHASE,
}

data class InputSourceStatus(
  val id: String,
  val displayName: String,
  val description: String,
  val type: InputSourceType,
  val isImplemented: Boolean,
  val state: InputSourceConnectionState = InputSourceConnectionState.IDLE,
  val lastX: Float = 0f,
  val lastY: Float = 0f,
  val updateHz: Float = 0f,
  val confidence: Float = 0f,
  val lastMessage: String = "Ready",
)

data class InteractionFeedback(
  val timestampMs: Long = 0L,
  val actionName: String = "None",
  val succeeded: Boolean = true,
  val detail: String = "No gestures dispatched yet",
)

data class DiagnosticsSnapshot(
  val usedRamMb: Long = 0L,
  val totalRamMb: Long = 0L,
  val availableRamMb: Long = 0L,
  val lowMemoryOsFlag: Boolean = false,
  val appPssMb: Long = 0L,
  val screenWidthPx: Int = 0,
  val screenHeightPx: Int = 0,
  val screenDensityDpi: Int = 0,
  val cursorX: Float = 0f,
  val cursorY: Float = 0f,
  val rawInputX: Float = 0f,
  val rawInputY: Float = 0f,
  val engineState: CursorEngineState = CursorEngineState.STOPPED,
  val isDragging: Boolean = false,
  val overlayPermitted: Boolean = false,
  val accessibilityEnabled: Boolean = false,
  val notificationPermitted: Boolean = false,
  val cameraPermitted: Boolean = false,
  val foregroundServiceRunning: Boolean = false,
  val cameraServiceRunning: Boolean = false,
  val activeInputSourceId: String = "trackpad_local",
  val inputHz: Float = 0f,
  val processingLatencyUs: Long = 0L,
  val droppedCommands: Long = 0L,
  val lowMemoryMode: Boolean = false,
  val lastInteraction: InteractionFeedback = InteractionFeedback(),
)
