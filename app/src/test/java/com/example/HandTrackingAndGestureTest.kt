package com.example

import com.example.core.camera.DetectedGestureType
import com.example.core.camera.HandDetectionResult
import com.example.core.camera.HandGestureAction
import com.example.core.camera.HandGestureInterpreter
import com.example.core.camera.HandTrackingConfig
import com.example.core.camera.YCbCrHandTracker
import com.example.core.model.CoordinateSpace
import com.example.core.model.CursorCommand
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HandTrackingAndGestureTest {

  private fun buildYuvBuffers(
    width: Int,
    height: Int,
    skinRects: List<IntArray>, // [x0, y0, x1, y1]
    skinY: Int = 160,
    skinCb: Int = 102,
    skinCr: Int = 156,
  ): Triple<ByteBuffer, ByteBuffer, ByteBuffer> {
    val yBytes = ByteArray(width * height) { 60.toByte() }
    val uvW = width / 2
    val uvH = height / 2
    val uBytes = ByteArray(uvW * uvH) { 128.toByte() }
    val vBytes = ByteArray(uvW * uvH) { 128.toByte() }

    for (rect in skinRects) {
      val x0 = rect[0].coerceIn(0, width - 1)
      val y0 = rect[1].coerceIn(0, height - 1)
      val x1 = rect[2].coerceIn(0, width)
      val y1 = rect[3].coerceIn(0, height)
      for (y in y0 until y1) {
        val row = y * width
        for (x in x0 until x1) {
          yBytes[row + x] = skinY.toByte()
          val uvIdx = (y / 2) * uvW + (x / 2)
          uBytes[uvIdx] = skinCb.toByte()
          vBytes[uvIdx] = skinCr.toByte()
        }
      }
    }
    return Triple(ByteBuffer.wrap(yBytes), ByteBuffer.wrap(uBytes), ByteBuffer.wrap(vBytes))
  }

  @Test
  fun `tracker locates hand cluster calibrates skin tone and maps normalized pointer`() {
    val tracker = YCbCrHandTracker()
    val w = 320
    val h = 240
    // Tall hand silhouette near center-right (palm + raised finger)
    val (yBuf, uBuf, vBuf) =
      buildYuvBuffers(
        w,
        h,
        skinRects = listOf(
          intArrayOf(150, 70, 210, 175), // palm
          intArrayOf(165, 36, 185, 75),  // raised index finger
        ),
        skinCb = 98,
        skinCr = 160,
      )

    val result =
      tracker.analyzeYuvPlanes(
        srcWidth = w,
        srcHeight = h,
        rotationDegrees = 0,
        yBuffer = yBuf,
        yRowStride = w,
        yPixelStride = 1,
        uBuffer = uBuf,
        uRowStride = w / 2,
        uPixelStride = 1,
        vBuffer = vBuf,
        vRowStride = w / 2,
        vPixelStride = 1,
        config = HandTrackingConfig(skinCbCenter = 104, skinCrCenter = 154, skinTolerance = 26, roiMarginFraction = 0f),
        calibrateSample = true,
        timestampMs = 100L,
      )

    assertTrue(result.handDetected)
    assertTrue(result.centroidNormX in 0.45f..0.68f)
    assertTrue(result.pointerNormY < result.centroidNormY) // fingertip pulls pointer upward
    assertEquals(DetectedGestureType.OPEN_PALM, result.gesture)
    assertNotNull(result.calibrationSample)
    assertEquals(98, result.calibrationSample?.cbCenter)
    assertEquals(160, result.calibrationSample?.crCenter)
  }

  @Test
  fun `tracker differentiates open palm contraction into pinch and compact fist`() {
    val tracker = YCbCrHandTracker()
    val w = 320
    val h = 240
    val cfg = HandTrackingConfig(roiMarginFraction = 0f)

    // Wide open hand baseline
    val (openY, openU, openV) =
      buildYuvBuffers(
        w,
        h,
        skinRects = listOf(
          intArrayOf(110, 90, 210, 180),
          intArrayOf(115, 45, 138, 92),
          intArrayOf(150, 35, 175, 92),
          intArrayOf(185, 50, 208, 92),
        ),
      )
    val openRes = tracker.analyzeYuvPlanes(w, h, 0, openY, w, 1, openU, w / 2, 1, openV, w / 2, 1, cfg, false, 100L)
    assertEquals(DetectedGestureType.OPEN_PALM, openRes.gesture)

    // Contracted tall pinch silhouette (~68% of open area)
    val (pinchY, pinchU, pinchV) =
      buildYuvBuffers(
        w,
        h,
        skinRects = listOf(
          intArrayOf(130, 95, 195, 180),
          intArrayOf(150, 45, 176, 98),
        ),
      )
    val pinchRes = tracker.analyzeYuvPlanes(w, h, 0, pinchY, w, 1, pinchU, w / 2, 1, pinchV, w / 2, 1, cfg, false, 150L)
    assertEquals(DetectedGestureType.PINCH, pinchRes.gesture)

    // Compact square fist
    val (fistY, fistU, fistV) = buildYuvBuffers(w, h, skinRects = listOf(intArrayOf(125, 100, 195, 168)))
    val fistRes = tracker.analyzeYuvPlanes(w, h, 0, fistY, w, 1, fistU, w / 2, 1, fistV, w / 2, 1, cfg, false, 200L)
    assertEquals(DetectedGestureType.FIST, fistRes.gesture)
  }

  @Test
  fun `tracker ignores tiny isolated noise and handles 90 degree rotation`() {
    val tracker = YCbCrHandTracker()
    val w = 320
    val h = 240
    val (noiseY, noiseU, noiseV) = buildYuvBuffers(w, h, listOf(intArrayOf(10, 10, 16, 16)))

    val noHand =
      tracker.analyzeYuvPlanes(
        srcWidth = w,
        srcHeight = h,
        rotationDegrees = 0,
        yBuffer = noiseY,
        yRowStride = w,
        yPixelStride = 1,
        uBuffer = noiseU,
        uRowStride = w / 2,
        uPixelStride = 1,
        vBuffer = noiseV,
        vRowStride = w / 2,
        vPixelStride = 1,
        config = HandTrackingConfig(),
        calibrateSample = false,
        timestampMs = 100L,
      )
    assertFalse(noHand.handDetected)

    // Place hand at top-left of raw image (x ~ 20..80, y ~ 20..80); rotated 90 deg CW -> moves to top-right
    val (rotY, rotU, rotV) = buildYuvBuffers(w, h, listOf(intArrayOf(20, 20, 90, 90)))
    val rotated =
      tracker.analyzeYuvPlanes(
        srcWidth = w,
        srcHeight = h,
        rotationDegrees = 90,
        yBuffer = rotY,
        yRowStride = w,
        yPixelStride = 1,
        uBuffer = rotU,
        uRowStride = w / 2,
        uPixelStride = 1,
        vBuffer = rotV,
        vRowStride = w / 2,
        vPixelStride = 1,
        config = HandTrackingConfig(roiMarginFraction = 0f),
        calibrateSample = false,
        timestampMs = 200L,
      )
    assertTrue(rotated.handDetected)
    assertTrue("Expected rotated X on right half, got ${rotated.centroidNormX}", rotated.centroidNormX > 0.65f)
    assertTrue("Expected rotated Y on top half, got ${rotated.centroidNormY}", rotated.centroidNormY < 0.35f)
  }

  @Test
  fun `interpreter handles quick pinch click hold-drag and fist pause safely`() {
    val interpreter = HandGestureInterpreter()
    val config =
      HandTrackingConfig(
        mirrorX = true,
        pinchClickAction = HandGestureAction.CLICK,
        pinchHoldAction = HandGestureAction.DRAG_HOLD,
        fistHoldAction = HandGestureAction.PAUSE_RESUME,
      )

    fun det(gesture: DetectedGestureType, x: Float = 0.5f, y: Float = 0.5f) =
      HandDetectionResult(
        handDetected = gesture != DetectedGestureType.NONE,
        pointerNormX = x,
        pointerNormY = y,
        confidence = 0.9f,
        gesture = gesture,
      )

    // 1. Open palm moves cursor
    val moveOut = interpreter.onDetection(det(DetectedGestureType.OPEN_PALM, 0.3f, 0.4f), config, 100L)
    assertTrue(moveOut.commands.first() is CursorCommand.Move)
    val moveCmd = moveOut.commands.first() as CursorCommand.Move
    assertEquals(CoordinateSpace.NORMALIZED, moveCmd.coordinateSpace)
    assertEquals(true, moveCmd.sourceMetadata?.mirrorX)

    // 2. Quick pinch (< 420 ms) -> Click on release
    interpreter.onDetection(det(DetectedGestureType.PINCH), config, 200L)
    interpreter.onDetection(det(DetectedGestureType.PINCH), config, 240L) // confirmed pinch
    interpreter.onDetection(det(DetectedGestureType.OPEN_PALM), config, 340L)
    val clickOut = interpreter.onDetection(det(DetectedGestureType.OPEN_PALM), config, 380L)
    assertTrue(clickOut.commands.any { it is CursorCommand.Click })

    // 3. Sustained pinch (>= 420 ms) -> DragStart, then DragEnd on hand loss
    interpreter.onDetection(det(DetectedGestureType.PINCH), config, 500L)
    interpreter.onDetection(det(DetectedGestureType.PINCH), config, 540L) // started at 540
    val dragStartOut = interpreter.onDetection(det(DetectedGestureType.PINCH, 0.6f, 0.6f), config, 1000L)
    assertTrue(dragStartOut.commands.any { it is CursorCommand.DragStart })

    val dropOnLoss = interpreter.onDetection(det(DetectedGestureType.NONE), config, 1100L)
    assertTrue(dropOnLoss.commands.any { it is CursorCommand.DragEnd })

    // 4. Sustained fist hold -> Pause
    var pauseTriggered = false
    for (step in 0..10) {
      val out = interpreter.onDetection(det(DetectedGestureType.FIST), config, 2000L + step * 100L)
      if (out.commands.any { it is CursorCommand.Pause }) pauseTriggered = true
    }
    assertTrue(pauseTriggered)
  }
}
