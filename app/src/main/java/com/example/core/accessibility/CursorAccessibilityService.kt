package com.example.core.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import com.example.core.model.ScreenBounds
import com.example.core.model.ScrollDirection
import kotlin.math.hypot

class CursorAccessibilityService : AccessibilityService() {

  private var activeDragStroke: GestureDescription.StrokeDescription? = null
  private var lastDragX: Float = 0f
  private var lastDragY: Float = 0f
  private var lastDragDispatchMs: Long = 0L
  private var dragContinuationBusy: Boolean = false

  override fun onServiceConnected() {
    super.onServiceConnected()
    AccessibilityBridge.attachService(this)
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    // Intentionally minimal: we only listen to minimal window state changes and never scrape user content.
  }

  override fun onInterrupt() {
    cancelDragGesture()
    AccessibilityBridge.reportFeedback("Accessibility Service", false, "Service interrupted by system")
  }

  override fun onUnbind(intent: android.content.Intent?): Boolean {
    cancelDragGesture()
    AccessibilityBridge.detachService(this)
    return super.onUnbind(intent)
  }

  override fun onDestroy() {
    cancelDragGesture()
    AccessibilityBridge.detachService(this)
    super.onDestroy()
  }

  fun performClick(x: Float, y: Float): Boolean {
    val safeX = x.coerceAtLeast(0f)
    val safeY = y.coerceAtLeast(0f)
    val path = Path().apply { moveTo(safeX, safeY) }
    val stroke = GestureDescription.StrokeDescription(path, 0L, 45L)
    return dispatchSingleGesture("Click", GestureDescription.Builder().addStroke(stroke).build())
  }

  fun performDoubleClick(x: Float, y: Float): Boolean {
    val safeX = x.coerceAtLeast(0f)
    val safeY = y.coerceAtLeast(0f)
    val p1 = Path().apply { moveTo(safeX, safeY) }
    val p2 = Path().apply { moveTo(safeX, safeY) }
    val s1 = GestureDescription.StrokeDescription(p1, 0L, 40L)
    val s2 = GestureDescription.StrokeDescription(p2, 110L, 40L)
    val gesture = GestureDescription.Builder().addStroke(s1).addStroke(s2).build()
    return dispatchSingleGesture("Double Click", gesture)
  }

  fun performLongClick(x: Float, y: Float, durationMs: Long): Boolean {
    val safeX = x.coerceAtLeast(0f)
    val safeY = y.coerceAtLeast(0f)
    val holdMs = durationMs.coerceIn(450L, 2500L)
    val path = Path().apply { moveTo(safeX, safeY) }
    val stroke = GestureDescription.StrokeDescription(path, 0L, holdMs)
    return dispatchSingleGesture("Long Click", GestureDescription.Builder().addStroke(stroke).build())
  }

  fun performDragStart(x: Float, y: Float): Boolean {
    val safeX = x.coerceAtLeast(0f)
    val safeY = y.coerceAtLeast(0f)
    lastDragX = safeX
    lastDragY = safeY
    lastDragDispatchMs = System.currentTimeMillis()

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val path = Path().apply { moveTo(safeX, safeY) }
      val stroke = GestureDescription.StrokeDescription(path, 0L, 60L, true)
      activeDragStroke = stroke
      dragContinuationBusy = true
      val gesture = GestureDescription.Builder().addStroke(stroke).build()
      val queued =
        dispatchGesture(
          gesture,
          object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
              dragContinuationBusy = false
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
              dragContinuationBusy = false
              activeDragStroke = null
              AccessibilityBridge.reportFeedback(
                "Drag Start",
                false,
                "Cancelled by system or protected window",
              )
            }
          },
          null,
        )
      if (!queued) {
        dragContinuationBusy = false
        activeDragStroke = null
      } else {
        AccessibilityBridge.reportFeedback("Drag Start", true, "Holding touch at (${safeX.toInt()}, ${safeY.toInt()})")
      }
      return queued
    } else {
      AccessibilityBridge.reportFeedback("Drag Start", true, "API 24–25 fallback: swipe will run on Drag End")
      return true
    }
  }

  fun performDragMove(x: Float, y: Float) {
    val safeX = x.coerceAtLeast(0f)
    val safeY = y.coerceAtLeast(0f)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val currentStroke = activeDragStroke ?: return
    if (dragContinuationBusy) return

    val now = System.currentTimeMillis()
    val dist = hypot(safeX - lastDragX, safeY - lastDragY)
    if (dist < 6f || (now - lastDragDispatchMs) < 35L) return

    val path =
      Path().apply {
        moveTo(lastDragX, lastDragY)
        lineTo(safeX, safeY)
      }
    val nextStroke = currentStroke.continueStroke(path, 0L, 35L, true)
    activeDragStroke = nextStroke
    lastDragX = safeX
    lastDragY = safeY
    lastDragDispatchMs = now
    dragContinuationBusy = true

    val queued =
      dispatchGesture(
        GestureDescription.Builder().addStroke(nextStroke).build(),
        object : GestureResultCallback() {
          override fun onCompleted(gestureDescription: GestureDescription?) {
            dragContinuationBusy = false
          }

          override fun onCancelled(gestureDescription: GestureDescription?) {
            dragContinuationBusy = false
            activeDragStroke = null
          }
        },
        null,
      )
    if (!queued) {
      dragContinuationBusy = false
    }
  }

  fun performDragEnd(x: Float, y: Float): Boolean {
    val safeX = x.coerceAtLeast(0f)
    val safeY = y.coerceAtLeast(0f)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val currentStroke = activeDragStroke
      activeDragStroke = null
      dragContinuationBusy = false
      if (currentStroke == null) {
        return performClick(safeX, safeY)
      }
      val path =
        Path().apply {
          moveTo(lastDragX, lastDragY)
          lineTo(safeX, safeY)
        }
      val endStroke = currentStroke.continueStroke(path, 0L, 45L, false)
      return dispatchSingleGesture("Drag End", GestureDescription.Builder().addStroke(endStroke).build())
    } else {
      val path =
        Path().apply {
          moveTo(lastDragX, lastDragY)
          lineTo(safeX, safeY)
        }
      val stroke = GestureDescription.StrokeDescription(path, 0L, 260L)
      return dispatchSingleGesture("Drag Swipe", GestureDescription.Builder().addStroke(stroke).build())
    }
  }

  fun cancelDragGesture() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val currentStroke = activeDragStroke
      activeDragStroke = null
      dragContinuationBusy = false
      if (currentStroke != null) {
        val path = Path().apply { moveTo(lastDragX, lastDragY) }
        val endStroke = currentStroke.continueStroke(path, 0L, 20L, false)
        dispatchGesture(GestureDescription.Builder().addStroke(endStroke).build(), null, null)
      }
    }
  }

  fun performScroll(
    cursorX: Float,
    cursorY: Float,
    direction: ScrollDirection,
    amount: Int,
    bounds: ScreenBounds,
  ): Boolean {
    val w = bounds.widthPx.coerceAtLeast(100).toFloat()
    val h = bounds.heightPx.coerceAtLeast(100).toFloat()
    val marginX = w * 0.08f
    val marginY = h * 0.12f

    val clampedX = cursorX.coerceIn(marginX, w - marginX)
    val clampedY = cursorY.coerceIn(marginY, h - marginY)
    val distance = (minOf(w, h) * 0.14f * amount.coerceIn(1, 6)).coerceAtMost(minOf(w, h) * 0.55f)

    // Scroll DOWN moves finger UP on screen; Scroll UP moves finger DOWN, etc.
    val (dx, dy) =
      when (direction) {
        ScrollDirection.DOWN -> 0f to -distance
        ScrollDirection.UP -> 0f to distance
        ScrollDirection.RIGHT -> -distance to 0f
        ScrollDirection.LEFT -> distance to 0f
      }

    val startX = (clampedX - dx * 0.4f).coerceIn(marginX, w - marginX)
    val startY = (clampedY - dy * 0.4f).coerceIn(marginY, h - marginY)
    val endX = (startX + dx).coerceIn(marginX, w - marginX)
    val endY = (startY + dy).coerceIn(marginY, h - marginY)

    val path =
      Path().apply {
        moveTo(startX, startY)
        lineTo(endX, endY)
      }
    val stroke = GestureDescription.StrokeDescription(path, 0L, 240L)
    return dispatchSingleGesture(
      "Scroll ${direction.name}",
      GestureDescription.Builder().addStroke(stroke).build(),
    )
  }

  private fun dispatchSingleGesture(label: String, gesture: GestureDescription): Boolean {
    val queued =
      dispatchGesture(
        gesture,
        object : GestureResultCallback() {
          override fun onCompleted(gestureDescription: GestureDescription?) {
            AccessibilityBridge.reportFeedback(label, true, "Gesture dispatched successfully")
          }

          override fun onCancelled(gestureDescription: GestureDescription?) {
            AccessibilityBridge.reportFeedback(
              label,
              false,
              "Blocked or cancelled by OS / secure window / concurrent touch",
            )
          }
        },
        null,
      )
    if (!queued) {
      AccessibilityBridge.reportFeedback(label, false, "Gesture queue rejected by AccessibilityService")
    }
    return queued
  }
}
