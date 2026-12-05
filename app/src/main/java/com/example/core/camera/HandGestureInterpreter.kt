package com.example.core.camera

import com.example.core.model.CoordinateOrigin
import com.example.core.model.CoordinateSpace
import com.example.core.model.CursorCommand
import com.example.core.model.ScrollDirection
import com.example.core.model.SourceFrameMetadata
import kotlin.math.abs

data class GestureInterpretationOutput(
  val commands: List<CursorCommand>,
  val activeLabel: String,
)

/**
 * Pure-Kotlin gesture state machine with temporal hysteresis & hold timers.
 * Converts stabilized HandDetectionResult frames into CursorCommands.
 */
class HandGestureInterpreter {

  private var pinchStreak = 0
  private var openStreak = 0
  private var fistStreak = 0

  private var isPinchActive = false
  private var pinchStartedAtMs = 0L
  private var isDragEngaged = false

  private var fistTriggered = false
  private var fistStartedAtMs = 0L
  private var lastActionAtMs = 0L

  private var prevNormY = -1f
  private var prevNormTimestampMs = 0L
  private var lastScrollAtMs = 0L

  fun reset() {
    pinchStreak = 0
    openStreak = 0
    fistStreak = 0
    isPinchActive = false
    pinchStartedAtMs = 0L
    isDragEngaged = false
    fistTriggered = false
    fistStartedAtMs = 0L
    prevNormY = -1f
    prevNormTimestampMs = 0L
  }

  fun onDetection(
    result: HandDetectionResult,
    config: HandTrackingConfig,
    timestampMs: Long,
    timestampNs: Long = System.nanoTime(),
  ): GestureInterpretationOutput {
    if (!result.handDetected) {
      val cmds = mutableListOf<CursorCommand>()
      if (isDragEngaged) {
        cmds.add(CursorCommand.DragEnd(timestampNs))
        isDragEngaged = false
      }
      isPinchActive = false
      pinchStreak = 0
      openStreak = 0
      fistStreak = 0
      fistTriggered = false
      prevNormY = -1f
      return GestureInterpretationOutput(cmds, "No Hand")
    }

    val commands = mutableListOf<CursorCommand>()
    var label = result.gesture.label

    when (result.gesture) {
      DetectedGestureType.PINCH -> {
        pinchStreak++
        openStreak = 0
        fistStreak = 0
        fistTriggered = false
      }
      DetectedGestureType.FIST -> {
        fistStreak++
        pinchStreak = 0
        openStreak = 0
      }
      DetectedGestureType.OPEN_PALM -> {
        openStreak++
        pinchStreak = 0
        fistStreak = 0
        fistTriggered = false
      }
      DetectedGestureType.NONE -> Unit
    }

    // 1. Enter / maintain / exit Pinch state
    if (!isPinchActive && pinchStreak >= PINCH_CONFIRM_FRAMES) {
      isPinchActive = true
      pinchStartedAtMs = timestampMs
      label = "Pinch Armed"
    } else if (isPinchActive) {
      val heldMs = timestampMs - pinchStartedAtMs
      if (openStreak >= RELEASE_CONFIRM_FRAMES || fistStreak >= FIST_CONFIRM_FRAMES) {
        isPinchActive = false
        if (isDragEngaged) {
          commands.add(CursorCommand.DragEnd(timestampNs))
          isDragEngaged = false
          label = "Drag Drop"
        } else if (heldMs < DRAG_HOLD_THRESHOLD_MS) {
          actionToCommand(config.pinchClickAction, timestampNs)?.let { commands.add(it) }
          label = config.pinchClickAction.displayName
        }
      } else if (!isDragEngaged &&
        config.pinchHoldAction == HandGestureAction.DRAG_HOLD &&
        heldMs >= DRAG_HOLD_THRESHOLD_MS
      ) {
        isDragEngaged = true
        commands.add(CursorCommand.DragStart(timestampNs))
        label = "Dragging"
      } else if (!isDragEngaged &&
        config.pinchHoldAction != HandGestureAction.DRAG_HOLD &&
        config.pinchHoldAction != HandGestureAction.NONE &&
        heldMs >= DRAG_HOLD_THRESHOLD_MS &&
        (timestampMs - lastActionAtMs) >= ACTION_COOLDOWN_MS
      ) {
        actionToCommand(config.pinchHoldAction, timestampNs)?.let { commands.add(it) }
        lastActionAtMs = timestampMs
        label = config.pinchHoldAction.displayName
      }
    }

    // 2. Fist Hold state
    if (fistStreak >= FIST_CONFIRM_FRAMES) {
      if (fistStartedAtMs == 0L) fistStartedAtMs = timestampMs
      val heldMs = timestampMs - fistStartedAtMs
      if (!fistTriggered &&
        heldMs >= FIST_HOLD_THRESHOLD_MS &&
        config.fistHoldAction != HandGestureAction.NONE &&
        (timestampMs - lastActionAtMs) >= ACTION_COOLDOWN_MS
      ) {
        fistTriggered = true
        lastActionAtMs = timestampMs
        if (isDragEngaged) {
          commands.add(CursorCommand.DragEnd(timestampNs))
          isDragEngaged = false
        }
        actionToCommand(config.fistHoldAction, timestampNs)?.let { commands.add(it) }
        label = config.fistHoldAction.displayName
      }
    } else {
      fistStartedAtMs = 0L
    }

    // 3. Optional quick edge-scroll flick when open palm sweeps rapidly vertically near left/right edge
    if (config.edgeScrollEnabled &&
      result.gesture == DetectedGestureType.OPEN_PALM &&
      !isPinchActive &&
      prevNormY >= 0f &&
      (timestampMs - lastScrollAtMs) >= SCROLL_COOLDOWN_MS
    ) {
      val dtSec = ((timestampMs - prevNormTimestampMs).coerceAtLeast(16L)) / 1000f
      val dy = result.pointerNormY - prevNormY
      val velocityY = dy / dtSec
      val inScrollEdge = result.pointerNormX <= 0.14f || result.pointerNormX >= 0.86f
      if (inScrollEdge && abs(velocityY) >= 1.85f && abs(dy) >= 0.08f) {
        val dir = if (dy > 0f) ScrollDirection.DOWN else ScrollDirection.UP
        commands.add(CursorCommand.Scroll(dir, amount = 3, timestampNs = timestampNs))
        lastScrollAtMs = timestampMs
        label = if (dir == ScrollDirection.DOWN) "Edge Scroll Down" else "Edge Scroll Up"
      }
    }
    prevNormY = result.pointerNormY
    prevNormTimestampMs = timestampMs

    // 4. Cursor movement emission (suppressed during fist hold or brief initial pinch click settle)
    val allowMove =
      result.gesture != DetectedGestureType.FIST &&
        (!isPinchActive || isDragEngaged || (timestampMs - pinchStartedAtMs) >= 140L)

    if (allowMove) {
      commands.add(
        0,
        CursorCommand.Move(
          x = result.pointerNormX,
          y = result.pointerNormY,
          coordinateSpace = CoordinateSpace.NORMALIZED,
          sourceMetadata =
            SourceFrameMetadata(
              width = 1f,
              height = 1f,
              origin = CoordinateOrigin.TOP_LEFT,
              mirrorX = config.mirrorX,
              mirrorY = config.mirrorY,
            ),
          confidence = result.confidence,
          timestampNs = timestampNs,
        ),
      )
    }

    return GestureInterpretationOutput(commands, label)
  }

  private fun actionToCommand(action: HandGestureAction, timestampNs: Long): CursorCommand? =
    when (action) {
      HandGestureAction.NONE,
      HandGestureAction.DRAG_HOLD -> null
      HandGestureAction.CLICK -> CursorCommand.Click(timestampNs)
      HandGestureAction.DOUBLE_CLICK -> CursorCommand.DoubleClick(timestampNs)
      HandGestureAction.LONG_CLICK -> CursorCommand.LongClick(timestampNs = timestampNs)
      HandGestureAction.SCROLL_DOWN -> CursorCommand.Scroll(ScrollDirection.DOWN, 3, timestampNs)
      HandGestureAction.SCROLL_UP -> CursorCommand.Scroll(ScrollDirection.UP, 3, timestampNs)
      HandGestureAction.PAUSE_RESUME -> CursorCommand.Pause(timestampNs)
      HandGestureAction.EMERGENCY_STOP -> CursorCommand.EmergencyStop(timestampNs)
    }

  companion object {
    const val PINCH_CONFIRM_FRAMES = 2
    const val RELEASE_CONFIRM_FRAMES = 2
    const val FIST_CONFIRM_FRAMES = 4
    const val DRAG_HOLD_THRESHOLD_MS = 420L
    const val FIST_HOLD_THRESHOLD_MS = 650L
    const val ACTION_COOLDOWN_MS = 1200L
    const val SCROLL_COOLDOWN_MS = 650L
  }
}
