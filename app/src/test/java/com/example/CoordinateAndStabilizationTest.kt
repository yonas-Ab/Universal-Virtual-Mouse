package com.example

import com.example.core.coordinate.CoordinateProcessor
import com.example.core.input.BuiltInTrackpadAdapter
import com.example.core.input.InputManager
import com.example.core.model.CoordinateMappingConfig
import com.example.core.model.CoordinateOrigin
import com.example.core.model.CoordinateSpace
import com.example.core.model.CursorCommand
import com.example.core.model.ScreenBounds
import com.example.core.model.SourceFrameMetadata
import com.example.core.model.StabilizationConfig
import com.example.core.model.StabilizationPreset
import com.example.core.settings.SettingsRepository
import com.example.core.stabilization.MovementStabilizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoordinateAndStabilizationTest {

  private val tecnoPop8Bounds = ScreenBounds(widthPx = 720, heightPx = 1612, densityDpi = 320)

  @Test
  fun `normalized coordinates map accurately to TECNO Pop 8 screen pixels`() {
    val processor = CoordinateProcessor()
    val point =
      processor.processAbsolute(
        rawX = 0.5f,
        rawY = 0.25f,
        coordinateSpace = CoordinateSpace.NORMALIZED,
        sourceMetadata = null,
        screenBounds = tecnoPop8Bounds,
        mapping = CoordinateMappingConfig(),
      )
    assertEquals(360f, point.x, 0.5f)
    assertEquals(403f, point.y, 0.5f)
  }

  @Test
  fun `custom source coordinates with bottom-left origin and mirrorX convert accurately`() {
    val processor = CoordinateProcessor()
    val point =
      processor.processAbsolute(
        rawX = 160f,
        rawY = 120f,
        coordinateSpace = CoordinateSpace.CUSTOM_SOURCE,
        sourceMetadata =
          SourceFrameMetadata(
            width = 640f,
            height = 480f,
            origin = CoordinateOrigin.BOTTOM_LEFT,
            mirrorX = true,
          ),
        screenBounds = tecnoPop8Bounds,
        mapping = CoordinateMappingConfig(),
      )
    assertEquals(540f, point.x, 0.5f)
    assertEquals(1209f, point.y, 0.5f)
  }

  @Test
  fun `coordinate mapping supports inversion scaling offset and clamping`() {
    val processor = CoordinateProcessor()
    val point =
      processor.processAbsolute(
        rawX = 1.0f,
        rawY = 1.0f,
        coordinateSpace = CoordinateSpace.NORMALIZED,
        sourceMetadata = null,
        screenBounds = tecnoPop8Bounds,
        mapping =
          CoordinateMappingConfig(
            invertX = true,
            invertY = false,
            scaleX = 1.2f,
            scaleY = 1.2f,
            offsetX = -50f,
            offsetY = 50f,
            clampToBoundaries = true,
            boundaryMarginPx = 10f,
          ),
      )
    // X inverted and scaled beyond 0 -> clamped at boundaryMarginPx = 10f
    // Y scaled beyond height -> clamped at height - 10 = 1602f
    assertEquals(10f, point.x, 0.5f)
    assertEquals(1602f, point.y, 0.5f)
  }

  @Test
  fun `stabilizer suppresses micro-tremor inside dead zone`() {
    val stabilizer = MovementStabilizer(StabilizationConfig.fromPreset(StabilizationPreset.STABLE))
    val t0 = 1_000_000_000L
    val first = stabilizer.stabilizeAbsolute(360f, 800f, t0)
    assertEquals(360f, first.x, 0.01f)
    assertEquals(800f, first.y, 0.01f)

    val jittered = stabilizer.stabilizeAbsolute(361.5f, 801.2f, t0 + 16_000_000L)
    assertEquals(360f, jittered.x, 0.01f)
    assertEquals(800f, jittered.y, 0.01f)
  }

  @Test
  fun `stabilizer responds smoothly to intentional movement and rejects single-frame outlier`() {
    val stabilizer = MovementStabilizer(StabilizationConfig.fromPreset(StabilizationPreset.BALANCED))
    var ts = 1_000_000_000L
    stabilizer.stabilizeAbsolute(100f, 100f, ts)

    ts += 16_000_000L
    val outlierResult = stabilizer.stabilizeAbsolute(600f, 600f, ts)
    assertEquals(100f, outlierResult.x, 0.1f)
    assertEquals(100f, outlierResult.y, 0.1f)

    var lastX = outlierResult.x
    for (i in 1..10) {
      ts += 16_000_000L
      val moved = stabilizer.stabilizeAbsolute(100f + i * 25f, 100f, ts)
      assertTrue(moved.x >= lastX)
      lastX = moved.x
    }
    assertTrue("Cursor should advance significantly on sustained motion", lastX > 180f)
  }

  @Test
  fun `stabilizer presets differentiate responsiveness and damping`() {
    val responsive = StabilizationConfig.fromPreset(StabilizationPreset.RESPONSIVE)
    val precision = StabilizationConfig.fromPreset(StabilizationPreset.PRECISION)
    assertTrue(responsive.minCutoffHz > precision.minCutoffHz)
    assertTrue(precision.deadZonePx > responsive.deadZonePx)
    assertTrue(precision.tremorRejectionStrength > responsive.tremorRejectionStrength)
  }

  @Test
  fun `built-in profiles include low memory T606 profile`() {
    val profiles = SettingsRepository.builtInProfiles()
    assertTrue(profiles.any { it.id == "low_memory" && !it.appearance.showTrail })
  }

  @Test
  fun `input manager enforces implemented adapter selection and forwards commands`() = runBlocking {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    try {
      val manager = InputManager(scope)
      val trackpad = BuiltInTrackpadAdapter()
      manager.registerAdapter(trackpad)

      assertFalse(manager.selectAdapter("hand_tracking_camerax"))
      assertTrue(manager.selectAdapter(BuiltInTrackpadAdapter.ID, autoStart = true))

      var received: CursorCommand? = null
      val job = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
        received = manager.activeCommands.first()
      }
      trackpad.sendClick()
      kotlinx.coroutines.withTimeout(1_000L) {
        job.join()
      }
      assertTrue(received is CursorCommand.Click)
    } finally {
      scope.cancel()
    }
  }
}
