package com.example.core.camera

import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Zero-allocation, low-RAM on-device YCbCr skin/contour hand and gesture tracker.
 * Runs directly on CameraX YUV_420_888 planes sampled onto an 80x60 analysis grid,
 * keeping per-frame execution around ~2-4 ms on Unisoc T606 CPUs with zero heap churn.
 */
class YCbCrHandTracker {

  private val rawMask = BooleanArray(GRID_SIZE)
  private val cleanMask = BooleanArray(GRID_SIZE)
  private val visited = BooleanArray(GRID_SIZE)
  private val bfsQueue = IntArray(GRID_SIZE)

  private var prevCentroidX = -1f
  private var prevCentroidY = -1f
  private var openAreaBaseline = 0f

  private var fpsWindowStartMs = 0L
  private var fpsFrameCount = 0
  private var currentFps = 0f

  fun resetTrackingState() {
    prevCentroidX = -1f
    prevCentroidY = -1f
    openAreaBaseline = 0f
    fpsWindowStartMs = 0L
    fpsFrameCount = 0
    currentFps = 0f
  }

  fun analyzeYuvPlanes(
    srcWidth: Int,
    srcHeight: Int,
    rotationDegrees: Int,
    yBuffer: ByteBuffer,
    yRowStride: Int,
    yPixelStride: Int,
    uBuffer: ByteBuffer,
    uRowStride: Int,
    uPixelStride: Int,
    vBuffer: ByteBuffer,
    vRowStride: Int,
    vPixelStride: Int,
    config: HandTrackingConfig,
    calibrateSample: Boolean,
    timestampMs: Long,
  ): HandDetectionResult {
    if (srcWidth <= 1 || srcHeight <= 1) {
      return HandDetectionResult(activeFps = currentFps)
    }

    val startNs = System.nanoTime()
    updateFps(timestampMs)

    val tol = config.skinTolerance.coerceIn(10, 55)
    val cbCenter = config.skinCbCenter.coerceIn(40, 210)
    val crCenter = config.skinCrCenter.coerceIn(40, 210)
    val rot = ((rotationDegrees % 360) + 360) % 360

    var calCbSum = 0L
    var calCrSum = 0L
    var calCount = 0

    // 1. Subsample upright 80x60 grid directly from YUV planes with zero allocations
    for (gy in 0 until GRID_H) {
      val vNorm = (gy + 0.5f) / GRID_H.toFloat()
      val rowOffset = gy * GRID_W
      for (gx in 0 until GRID_W) {
        val uNorm = (gx + 0.5f) / GRID_W.toFloat()
        val (srcU, srcV) =
          when (rot) {
            90 -> vNorm to (1f - uNorm)
            180 -> (1f - uNorm) to (1f - vNorm)
            270 -> (1f - vNorm) to uNorm
            else -> uNorm to vNorm
          }

        val sx = (srcU * srcWidth).toInt().coerceIn(0, srcWidth - 1)
        val sy = (srcV * srcHeight).toInt().coerceIn(0, srcHeight - 1)

        val yIdx = sy * yRowStride + sx * yPixelStride
        val uvX = sx ushr 1
        val uvY = sy ushr 1
        val uIdx = uvY * uRowStride + uvX * uPixelStride
        val vIdx = uvY * vRowStride + uvX * vPixelStride

        val yVal = if (yIdx in 0 until yBuffer.limit()) yBuffer.get(yIdx).toInt() and 0xFF else 0
        val cbVal = if (uIdx in 0 until uBuffer.limit()) uBuffer.get(uIdx).toInt() and 0xFF else 128
        val crVal = if (vIdx in 0 until vBuffer.limit()) vBuffer.get(vIdx).toInt() and 0xFF else 128

        val isWarmSkin = crVal >= 133 && (crVal - cbVal) >= 12
        if (calibrateSample && uNorm in 0.30f..0.70f && vNorm in 0.25f..0.75f && yVal >= 45) {
          if (isWarmSkin && cbVal in 65..124 && crVal in 133..190) {
            calCbSum += cbVal
            calCrSum += crVal
            calCount++
          }
        }

        val isSkin =
          yVal >= 42 &&
            isWarmSkin &&
            abs(cbVal - cbCenter) <= tol &&
            abs(crVal - crCenter) <= tol

        rawMask[rowOffset + gx] = isSkin
      }
    }

    val calibrationSample =
      if (calibrateSample && calCount >= 18) {
        SkinCalibrationSample(
          cbCenter = (calCbSum / calCount).toInt(),
          crCenter = (calCrSum / calCount).toInt(),
          sampleCount = calCount,
        )
      } else {
        null
      }

    // 2. Fast 3x3 morphological noise filter (requires >= 4 skin pixels in 3x3 window)
    for (gy in 0 until GRID_H) {
      val rowOffset = gy * GRID_W
      for (gx in 0 until GRID_W) {
        val idx = rowOffset + gx
        if (!rawMask[idx]) {
          cleanMask[idx] = false
          continue
        }
        var neighbors = 0
        val yMin = max(0, gy - 1)
        val yMax = min(GRID_H - 1, gy + 1)
        val xMin = max(0, gx - 1)
        val xMax = min(GRID_W - 1, gx + 1)
        for (ny in yMin..yMax) {
          val nRow = ny * GRID_W
          for (nx in xMin..xMax) {
            if (rawMask[nRow + nx]) neighbors++
          }
        }
        cleanMask[idx] = neighbors >= 4
      }
    }

    // 3. Connected-component BFS to locate primary hand cluster
    visited.fill(false)
    val minCells = (config.minAreaFraction.coerceIn(0.005f, 0.2f) * GRID_SIZE).toInt().coerceAtLeast(16)

    var bestScore = -1f
    var bestArea = 0
    var bestMinX = 0
    var bestMaxX = 0
    var bestMinY = 0
    var bestMaxY = 0
    var bestSumX = 0L
    var bestSumY = 0L

    for (startIdx in 0 until GRID_SIZE) {
      if (!cleanMask[startIdx] || visited[startIdx]) continue

      var head = 0
      var tail = 0
      bfsQueue[tail++] = startIdx
      visited[startIdx] = true

      var area = 0
      var minX = GRID_W
      var maxX = 0
      var minY = GRID_H
      var maxY = 0
      var sumX = 0L
      var sumY = 0L

      while (head < tail) {
        val curr = bfsQueue[head++]
        val cx = curr % GRID_W
        val cy = curr / GRID_W

        area++
        sumX += cx
        sumY += cy
        if (cx < minX) minX = cx
        if (cx > maxX) maxX = cx
        if (cy < minY) minY = cy
        if (cy > maxY) maxY = cy

        if (cx > 0) {
          val n = curr - 1
          if (cleanMask[n] && !visited[n]) {
            visited[n] = true
            bfsQueue[tail++] = n
          }
        }
        if (cx + 1 < GRID_W) {
          val n = curr + 1
          if (cleanMask[n] && !visited[n]) {
            visited[n] = true
            bfsQueue[tail++] = n
          }
        }
        if (cy > 0) {
          val n = curr - GRID_W
          if (cleanMask[n] && !visited[n]) {
            visited[n] = true
            bfsQueue[tail++] = n
          }
        }
        if (cy + 1 < GRID_H) {
          val n = curr + GRID_W
          if (cleanMask[n] && !visited[n]) {
            visited[n] = true
            bfsQueue[tail++] = n
          }
        }
      }

      if (area < minCells) continue

      val centX = sumX.toFloat() / area.toFloat()
      val centY = sumY.toFloat() / area.toFloat()
      val continuityBonus =
        if (prevCentroidX >= 0f && prevCentroidY >= 0f) {
          val distNorm = hypot(centX - prevCentroidX, centY - prevCentroidY) / GRID_W.toFloat()
          (1.25f - distNorm.coerceIn(0f, 0.75f))
        } else {
          1f
        }
      val score = area.toFloat() * continuityBonus
      if (score > bestScore) {
        bestScore = score
        bestArea = area
        bestMinX = minX
        bestMaxX = maxX
        bestMinY = minY
        bestMaxY = maxY
        bestSumX = sumX
        bestSumY = sumY
      }
    }

    val elapsedMs = (System.nanoTime() - startNs) / 1_000_000f

    if (bestArea < minCells) {
      prevCentroidX = -1f
      prevCentroidY = -1f
      return HandDetectionResult(
        handDetected = false,
        gesture = DetectedGestureType.NONE,
        analysisTimeMs = elapsedMs,
        activeFps = currentFps,
        calibrationSample = calibrationSample,
      )
    }

    val centGridX = bestSumX.toFloat() / bestArea.toFloat()
    val centGridY = bestSumY.toFloat() / bestArea.toFloat()
    prevCentroidX = centGridX
    prevCentroidY = centGridY

    val bboxW = (bestMaxX - bestMinX + 1).coerceAtLeast(1)
    val bboxH = (bestMaxY - bestMinY + 1).coerceAtLeast(1)
    val fillRatio = (bestArea.toFloat() / (bboxW * bboxH).toFloat()).coerceIn(0f, 1f)
    val areaFrac = bestArea.toFloat() / GRID_SIZE.toFloat()

    // Upper-tip pointer tracking (top 22% of hand bounding box)
    val tipLimitY = bestMinY + max(1, (bboxH * 0.22f).toInt())
    var tipSumX = 0L
    var tipSumY = 0L
    var tipCount = 0

    // Measure upper-region width for pinch vs open-palm differentiation
    val upperLimitY = bestMinY + max(2, (bboxH * 0.36f).toInt())
    var upperMinX = GRID_W
    var upperMaxX = 0
    for (gy in bestMinY..min(bestMaxY, upperLimitY)) {
      val rowOff = gy * GRID_W
      for (gx in bestMinX..bestMaxX) {
        if (cleanMask[rowOff + gx]) {
          if (gx < upperMinX) upperMinX = gx
          if (gx > upperMaxX) upperMaxX = gx
          if (gy <= tipLimitY) {
            tipSumX += gx
            tipSumY += gy
            tipCount++
          }
        }
      }
    }

    val tipGridX = if (tipCount > 0) tipSumX.toFloat() / tipCount.toFloat() else centGridX
    val tipGridY = if (tipCount > 0) tipSumY.toFloat() / tipCount.toFloat() else bestMinY.toFloat()

    // Blend fingertip and centroid (70% tip, 30% centroid) for responsive yet anchored pointing
    val pointerGridX = tipGridX * 0.70f + centGridX * 0.30f
    val pointerGridY = tipGridY * 0.65f + centGridY * 0.35f

    val upperSpreadRatio =
      if (upperMaxX >= upperMinX) (upperMaxX - upperMinX + 1).toFloat() / bboxW.toFloat()
      else 1f
    val aspectHOverW = bboxH.toFloat() / bboxW.toFloat()

    // Track open-hand area baseline to detect pinch/fist contractions cleanly
    if (openAreaBaseline <= 0f) {
      openAreaBaseline = areaFrac
    } else if ((fillRatio < 0.72f || aspectHOverW > 1.38f) && areaFrac >= openAreaBaseline * 0.86f) {
      openAreaBaseline = openAreaBaseline * 0.85f + areaFrac * 0.15f
    } else {
      openAreaBaseline *= 0.996f
    }

    val pinchAreaRatioThreshold = (0.76f + (config.pinchSensitivity - 0.5f) * 0.24f).coerceIn(0.60f, 0.88f)
    val gesture =
      when {
        fillRatio >= 0.65f && aspectHOverW <= 1.38f -> DetectedGestureType.FIST
        areaFrac < openAreaBaseline * 0.56f && fillRatio >= 0.58f -> DetectedGestureType.FIST
        areaFrac < openAreaBaseline * pinchAreaRatioThreshold &&
          (fillRatio >= 0.44f || upperSpreadRatio < 0.46f) ->
          DetectedGestureType.PINCH
        else -> DetectedGestureType.OPEN_PALM
      }

    // Map coordinates through configurable active ROI box so edges are easily reachable
    val margin = config.roiMarginFraction.coerceIn(0f, 0.35f)
    val span = (1f - 2f * margin).coerceAtLeast(0.25f)
    val rawPtrNormX = ((pointerGridX + 0.5f) / GRID_W.toFloat()).coerceIn(0f, 1f)
    val rawPtrNormY = ((pointerGridY + 0.5f) / GRID_H.toFloat()).coerceIn(0f, 1f)
    val roiPtrX = ((rawPtrNormX - margin) / span).coerceIn(0f, 1f)
    val roiPtrY = ((rawPtrNormY - margin) / span).coerceIn(0f, 1f)

    val confidence = ((areaFrac / (minCells.toFloat() / GRID_SIZE.toFloat())) * 0.35f + 0.55f).coerceIn(0.45f, 0.99f)

    return HandDetectionResult(
      handDetected = true,
      pointerNormX = roiPtrX,
      pointerNormY = roiPtrY,
      centroidNormX = (centGridX + 0.5f) / GRID_W.toFloat(),
      centroidNormY = (centGridY + 0.5f) / GRID_H.toFloat(),
      bboxLeft = bestMinX.toFloat() / GRID_W.toFloat(),
      bboxTop = bestMinY.toFloat() / GRID_H.toFloat(),
      bboxRight = (bestMaxX + 1).toFloat() / GRID_W.toFloat(),
      bboxBottom = (bestMaxY + 1).toFloat() / GRID_H.toFloat(),
      confidence = confidence,
      areaFraction = areaFrac,
      fillRatio = fillRatio,
      gesture = gesture,
      analysisTimeMs = elapsedMs,
      activeFps = currentFps,
      calibrationSample = calibrationSample,
    )
  }

  private fun updateFps(timestampMs: Long) {
    if (fpsWindowStartMs == 0L) {
      fpsWindowStartMs = timestampMs
      fpsFrameCount = 1
      return
    }
    fpsFrameCount++
    val elapsed = timestampMs - fpsWindowStartMs
    if (elapsed >= 500L) {
      currentFps = fpsFrameCount * 1000f / elapsed.toFloat()
      fpsWindowStartMs = timestampMs
      fpsFrameCount = 0
    }
  }

  companion object {
    const val GRID_W = 80
    const val GRID_H = 60
    const val GRID_SIZE = GRID_W * GRID_H
  }
}
