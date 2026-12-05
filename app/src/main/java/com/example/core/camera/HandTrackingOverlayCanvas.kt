package com.example.core.camera

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/**
 * Lightweight transparent overlay drawn over CameraX PreviewView inside the
 * floating camera window to show active ROI box, hand bounding box, fingertip, and calibration reticle.
 */
class HandTrackingOverlayCanvas(context: Context) : View(context) {

  private val density = context.resources.displayMetrics.density
  private var detection = HandDetectionResult()
  private var config = HandTrackingConfig()
  private var calibrating = false

  private val roiPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = 1.5f * density
      color = Color.argb(130, 148, 163, 184)
    }

  private val bboxPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = 2.2f * density
    }

  private val dotPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
    }

  private val rectF = RectF()

  fun updateState(
    detection: HandDetectionResult,
    config: HandTrackingConfig,
    calibrating: Boolean,
  ) {
    this.detection = detection
    this.config = config
    this.calibrating = calibrating
    postInvalidateOnAnimation()
  }

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    val w = width.toFloat()
    val h = height.toFloat()
    if (w <= 1f || h <= 1f) return

    // 1. Active tracking ROI guide
    val m = config.roiMarginFraction.coerceIn(0f, 0.35f)
    rectF.set(m * w, m * h, (1f - m) * w, (1f - m) * h)
    roiPaint.color =
      if (calibrating) Color.argb(230, 34, 211, 238) else Color.argb(120, 148, 163, 184)
    roiPaint.strokeWidth = if (calibrating) 2.5f * density else 1.2f * density
    canvas.drawRect(rectF, roiPaint)

    if (calibrating) {
      rectF.set(0.30f * w, 0.25f * h, 0.70f * w, 0.75f * h)
      roiPaint.color = Color.argb(240, 245, 158, 11)
      canvas.drawRect(rectF, roiPaint)
    }

    if (!detection.handDetected) return

    val mirrorX = config.mirrorX
    val mirrorY = config.mirrorY

    val left = if (mirrorX) 1f - detection.bboxRight else detection.bboxLeft
    val right = if (mirrorX) 1f - detection.bboxLeft else detection.bboxRight
    val top = if (mirrorY) 1f - detection.bboxBottom else detection.bboxTop
    val bottom = if (mirrorY) 1f - detection.bboxTop else detection.bboxBottom

    val gestureColor =
      when (detection.gesture) {
        DetectedGestureType.PINCH -> Color.rgb(16, 185, 129)
        DetectedGestureType.FIST -> Color.rgb(245, 158, 11)
        DetectedGestureType.OPEN_PALM -> Color.rgb(34, 211, 238)
        DetectedGestureType.NONE -> Color.GRAY
      }

    bboxPaint.color = gestureColor
    rectF.set(left * w, top * h, right * w, bottom * h)
    canvas.drawRoundRect(rectF, 8f * density, 8f * density, bboxPaint)

    // Centroid dot
    val cx = (if (mirrorX) 1f - detection.centroidNormX else detection.centroidNormX) * w
    val cy = (if (mirrorY) 1f - detection.centroidNormY else detection.centroidNormY) * h
    dotPaint.color = Color.argb(180, 248, 250, 252)
    canvas.drawCircle(cx, cy, 4f * density, dotPaint)

    // Fingertip / ROI pointer reticle (convert ROI-normalized back to preview box or show inside ROI)
    val span = (1f - 2f * m).coerceAtLeast(0.25f)
    val rawPtrX = m + detection.pointerNormX * span
    val rawPtrY = m + detection.pointerNormY * span
    val px = (if (mirrorX) 1f - rawPtrX else rawPtrX) * w
    val py = (if (mirrorY) 1f - rawPtrY else rawPtrY) * h
    dotPaint.color = gestureColor
    canvas.drawCircle(px, py, 6f * density, dotPaint)
  }
}
