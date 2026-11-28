package com.example.core.cursor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.view.View
import com.example.core.model.CursorAppearanceConfig
import com.example.core.model.CursorEngineState
import com.example.core.model.CursorStyle
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Hardware-accelerated, allocation-free floating cursor Canvas view.
 * Designed for low-RAM devices (e.g., TECNO Pop 8 / Unisoc T606).
 */
class FloatingCursorOverlayView(context: Context) : View(context) {

  private val density = context.resources.displayMetrics.density
  private var appearance = CursorAppearanceConfig()
  private var engineState = CursorEngineState.STOPPED
  private var isDragging = false

  private var cursorX = 360f
  private var cursorY = 700f
  private var prevX = 360f
  private var prevY = 700f

  // Fixed-size primitive ring buffer for zero-GC trails
  private val maxTrailCapacity = 24
  private val trailX = FloatArray(maxTrailCapacity)
  private val trailY = FloatArray(maxTrailCapacity)
  private var trailHead = 0
  private var trailCount = 0

  private var clickPulseStartMs = 0L
  private val clickPulseDurationMs = 340L

  private val fillPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
    }
  private val strokePaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeCap = Paint.Cap.ROUND
      strokeJoin = Paint.Join.ROUND
    }
  private val trailPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
    }
  private val arrowPath = Path()

  fun updateAppearance(newAppearance: CursorAppearanceConfig) {
    appearance = newAppearance
    if (!newAppearance.showTrail) {
      trailCount = 0
    }
    invalidate()
  }

  fun updateCursor(
    x: Float,
    y: Float,
    state: CursorEngineState,
    dragging: Boolean,
  ) {
    prevX = cursorX
    prevY = cursorY
    cursorX = x
    cursorY = y
    engineState = state
    isDragging = dragging

    if (appearance.showTrail && state == CursorEngineState.ACTIVE && hypot(x - prevX, y - prevY) >= 2f) {
      trailX[trailHead] = x
      trailY[trailHead] = y
      trailHead = (trailHead + 1) % maxTrailCapacity
      if (trailCount < maxTrailCapacity) trailCount++
    }
    postInvalidateOnAnimation()
  }

  fun triggerClickPulse() {
    if (!appearance.showClickAnimation) return
    clickPulseStartMs = SystemClock.uptimeMillis()
    postInvalidateOnAnimation()
  }

  fun clearTrail() {
    trailCount = 0
    trailHead = 0
    postInvalidateOnAnimation()
  }

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    if (!appearance.visible ||
      engineState == CursorEngineState.STOPPED ||
      engineState == CursorEngineState.EMERGENCY_STOPPED
    ) {
      return
    }

    val baseColor =
      if (engineState == CursorEngineState.PAUSED) {
        Color.rgb(245, 158, 11) // Amber while paused
      } else if (isDragging) {
        Color.rgb(16, 185, 129) // Emerald while dragging
      } else {
        appearance.colorArgb.toInt()
      }

    val alphaInt = (appearance.opacity.coerceIn(0.15f, 1f) * 255).toInt()
    val sizePx = appearance.sizeDp.coerceIn(14f, 64f) * density

    // 1. Optional cursor trail
    if (appearance.showTrail && trailCount > 1) {
      val desired = appearance.trailLength.coerceIn(2, maxTrailCapacity)
      val drawCount = minOf(trailCount, desired)
      for (i in 0 until drawCount) {
        val idx = (trailHead - 1 - i + maxTrailCapacity) % maxTrailCapacity
        val fraction = 1f - (i.toFloat() / drawCount.toFloat())
        trailPaint.color = baseColor
        trailPaint.alpha = (alphaInt * fraction * 0.35f).toInt()
        val radius = (sizePx * 0.16f) * fraction
        if (radius > 0.6f) {
          canvas.drawCircle(trailX[idx], trailY[idx], radius, trailPaint)
        }
      }
    }

    // 2. Optional movement vector indicator
    if (appearance.showMovementVector) {
      val dx = cursorX - prevX
      val dy = cursorY - prevY
      if (hypot(dx, dy) > 1.5f) {
        strokePaint.color = baseColor
        strokePaint.alpha = (alphaInt * 0.65f).toInt()
        strokePaint.strokeWidth = 2f * density
        val angle = atan2(dy, dx)
        val vecLen = (hypot(dx, dy) * 2.5f).coerceAtMost(sizePx * 2f)
        canvas.drawLine(
          cursorX,
          cursorY,
          cursorX + cos(angle) * vecLen,
          cursorY + sin(angle) * vecLen,
          strokePaint,
        )
      }
    }

    // 3. Optional click ripple pulse
    if (clickPulseStartMs > 0L) {
      val elapsed = SystemClock.uptimeMillis() - clickPulseStartMs
      if (elapsed in 0..clickPulseDurationMs) {
        val progress = elapsed.toFloat() / clickPulseDurationMs.toFloat()
        strokePaint.color = baseColor
        strokePaint.alpha = ((1f - progress) * 230).toInt()
        strokePaint.strokeWidth = (2.5f * density) * (1f - progress * 0.5f)
        canvas.drawCircle(cursorX, cursorY, sizePx * (0.45f + progress * 1.15f), strokePaint)
        postInvalidateOnAnimation()
      } else {
        clickPulseStartMs = 0L
      }
    }

    // 4. Cursor shape centered/anchored at (cursorX, cursorY)
    when (appearance.style) {
      CursorStyle.ARROW -> drawArrowCursor(canvas, cursorX, cursorY, sizePx, baseColor, alphaInt)
      CursorStyle.RING_RETICLE -> drawReticleCursor(canvas, cursorX, cursorY, sizePx, baseColor, alphaInt)
      CursorStyle.CROSSHAIR -> drawCrosshairCursor(canvas, cursorX, cursorY, sizePx, baseColor, alphaInt)
      CursorStyle.DOT -> drawDotCursor(canvas, cursorX, cursorY, sizePx, baseColor, alphaInt)
    }
  }

  private fun drawArrowCursor(
    canvas: Canvas,
    x: Float,
    y: Float,
    sizePx: Float,
    color: Int,
    alpha: Int,
  ) {
    arrowPath.reset()
    arrowPath.moveTo(x, y)
    arrowPath.lineTo(x + sizePx * 0.72f, y + sizePx * 0.52f)
    arrowPath.lineTo(x + sizePx * 0.36f, y + sizePx * 0.58f)
    arrowPath.lineTo(x + sizePx * 0.52f, y + sizePx * 0.96f)
    arrowPath.lineTo(x + sizePx * 0.34f, y + sizePx * 1.03f)
    arrowPath.lineTo(x + sizePx * 0.18f, y + sizePx * 0.64f)
    arrowPath.lineTo(x, y + sizePx * 0.86f)
    arrowPath.close()

    // Subtle dark outline for contrast over light wallpapers/apps
    strokePaint.color = Color.rgb(7, 11, 20)
    strokePaint.alpha = alpha
    strokePaint.strokeWidth = 3.2f * density
    canvas.drawPath(arrowPath, strokePaint)

    fillPaint.color = color
    fillPaint.alpha = alpha
    canvas.drawPath(arrowPath, fillPaint)
  }

  private fun drawReticleCursor(
    canvas: Canvas,
    x: Float,
    y: Float,
    sizePx: Float,
    color: Int,
    alpha: Int,
  ) {
    val radius = sizePx * 0.55f
    strokePaint.color = Color.rgb(7, 11, 20)
    strokePaint.alpha = (alpha * 0.85f).toInt()
    strokePaint.strokeWidth = 4f * density
    canvas.drawCircle(x, y, radius, strokePaint)

    strokePaint.color = color
    strokePaint.alpha = alpha
    strokePaint.strokeWidth = 2.2f * density
    canvas.drawCircle(x, y, radius, strokePaint)

    fillPaint.color = color
    fillPaint.alpha = alpha
    canvas.drawCircle(x, y, 2.8f * density, fillPaint)
  }

  private fun drawCrosshairCursor(
    canvas: Canvas,
    x: Float,
    y: Float,
    sizePx: Float,
    color: Int,
    alpha: Int,
  ) {
    val arm = sizePx * 0.6f
    val gap = sizePx * 0.16f

    strokePaint.color = Color.rgb(7, 11, 20)
    strokePaint.alpha = (alpha * 0.85f).toInt()
    strokePaint.strokeWidth = 3.8f * density
    drawCrosshairLines(canvas, x, y, arm, gap)

    strokePaint.color = color
    strokePaint.alpha = alpha
    strokePaint.strokeWidth = 2.0f * density
    drawCrosshairLines(canvas, x, y, arm, gap)

    fillPaint.color = color
    fillPaint.alpha = alpha
    canvas.drawCircle(x, y, 2.4f * density, fillPaint)
  }

  private fun drawCrosshairLines(canvas: Canvas, x: Float, y: Float, arm: Float, gap: Float) {
    canvas.drawLine(x - arm, y, x - gap, y, strokePaint)
    canvas.drawLine(x + gap, y, x + arm, y, strokePaint)
    canvas.drawLine(x, y - arm, x, y - gap, strokePaint)
    canvas.drawLine(x, y + gap, x, y + arm, strokePaint)
  }

  private fun drawDotCursor(
    canvas: Canvas,
    x: Float,
    y: Float,
    sizePx: Float,
    color: Int,
    alpha: Int,
  ) {
    val r = sizePx * 0.34f
    fillPaint.color = Color.rgb(7, 11, 20)
    fillPaint.alpha = (alpha * 0.85f).toInt()
    canvas.drawCircle(x, y, r + 2f * density, fillPaint)

    fillPaint.color = color
    fillPaint.alpha = alpha
    canvas.drawCircle(x, y, r, fillPaint)
  }
}
