package com.example.core.model

enum class ScrollDirection {
  UP,
  DOWN,
  LEFT,
  RIGHT,
}

enum class GlobalSystemAction {
  BACK,
  HOME,
  RECENTS,
}

sealed interface CursorCommand {
  val version: Int
    get() = 1

  val timestampNs: Long

  data class Move(
    val x: Float,
    val y: Float,
    val coordinateSpace: CoordinateSpace = CoordinateSpace.NORMALIZED,
    val sourceMetadata: SourceFrameMetadata? = null,
    val confidence: Float = 1.0f,
    val bypassStabilizer: Boolean = false,
    override val timestampNs: Long = System.nanoTime(),
  ) : CursorCommand

  data class MoveDelta(
    val dx: Float,
    val dy: Float,
    val confidence: Float = 1.0f,
    override val timestampNs: Long = System.nanoTime(),
  ) : CursorCommand

  data class Click(
    override val timestampNs: Long = System.nanoTime(),
  ) : CursorCommand

  data class DoubleClick(
    override val timestampNs: Long = System.nanoTime(),
  ) : CursorCommand

  data class LongClick(
    val durationMs: Long = 550L,
    override val timestampNs: Long = System.nanoTime(),
  ) : CursorCommand

  data class DragStart(
    override val timestampNs: Long = System.nanoTime(),
  ) : CursorCommand

  data class DragEnd(
    override val timestampNs: Long = System.nanoTime(),
  ) : CursorCommand

  data class Scroll(
    val direction: ScrollDirection,
    val amount: Int = 3,
    override val timestampNs: Long = System.nanoTime(),
  ) : CursorCommand

  data class SystemAction(
    val action: GlobalSystemAction,
    override val timestampNs: Long = System.nanoTime(),
  ) : CursorCommand

  data class Pause(
    override val timestampNs: Long = System.nanoTime(),
  ) : CursorCommand

  data class Resume(
    override val timestampNs: Long = System.nanoTime(),
  ) : CursorCommand

  data class EmergencyStop(
    override val timestampNs: Long = System.nanoTime(),
  ) : CursorCommand
}
