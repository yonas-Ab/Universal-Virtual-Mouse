package com.example.core.stabilization

import com.example.core.coordinate.ProcessedPoint
import com.example.core.model.StabilizationConfig
import kotlin.math.hypot
import kotlin.math.pow

/**
 * Movement Stabilization Engine combining:
 * 1. Tracking-loss recovery (smoothly re-anchors after long signal gaps)
 * 2. Outlier spike rejection
 * 3. Dead-zone + tremor rejection with soft-knee ramp
 * 4. One Euro adaptive low-pass filtering
 * 5. Velocity-based acceleration & max-speed clamping
 * 6. Optional short-horizon linear prediction
 */
class MovementStabilizer(
  initialConfig: StabilizationConfig = StabilizationConfig(),
) {
  private var config = initialConfig
  private val filterX = OneEuroFilter(initialConfig.minCutoffHz, initialConfig.beta, initialConfig.dCutoffHz)
  private val filterY = OneEuroFilter(initialConfig.minCutoffHz, initialConfig.beta, initialConfig.dCutoffHz)

  private var hasOutput = false
  private var lastOutX = 0f
  private var lastOutY = 0f
  private var lastTimestampNs = 0L
  private var lastVelocityX = 0f
  private var lastVelocityY = 0f
  private var pendingOutlierCount = 0

  fun updateConfig(newConfig: StabilizationConfig) {
    this.config = newConfig
    val effectiveMinCutoff =
      (newConfig.minCutoffHz * (1.25f - newConfig.smoothingStrength * 0.65f)).coerceAtLeast(0.15f)
    val effectiveBeta = (newConfig.beta * (0.4f + newConfig.responsiveness)).coerceAtLeast(0.001f)
    filterX.updateParameters(effectiveMinCutoff, effectiveBeta, newConfig.dCutoffHz)
    filterY.updateParameters(effectiveMinCutoff, effectiveBeta, newConfig.dCutoffHz)
  }

  fun reset(anchorX: Float? = null, anchorY: Float? = null) {
    if (anchorX != null && anchorY != null) {
      hasOutput = true
      lastOutX = anchorX
      lastOutY = anchorY
      filterX.reset(anchorX)
      filterY.reset(anchorY)
    } else {
      hasOutput = false
      lastOutX = 0f
      lastOutY = 0f
      filterX.reset()
      filterY.reset()
    }
    lastTimestampNs = 0L
    lastVelocityX = 0f
    lastVelocityY = 0f
    pendingOutlierCount = 0
  }

  fun stabilizeAbsolute(targetX: Float, targetY: Float, timestampNs: Long): ProcessedPoint {
    if (!hasOutput || lastTimestampNs == 0L) {
      reset(targetX, targetY)
      lastTimestampNs = timestampNs
      return ProcessedPoint(targetX, targetY)
    }

    val rawDt = ((timestampNs - lastTimestampNs).coerceAtLeast(1_000_000L)) / 1_000_000_000f
    lastTimestampNs = timestampNs

    // Tracking loss recovery: after > 250ms gap, re-anchor velocity cleanly without teleporting
    if (rawDt > 0.25f) {
      filterX.reset(lastOutX)
      filterY.reset(lastOutY)
      lastVelocityX = 0f
      lastVelocityY = 0f
      pendingOutlierCount = 0
    }

    val dt = rawDt.coerceIn(0.004f, 0.1f)
    val rawDx = targetX - lastOutX
    val rawDy = targetY - lastOutY
    val rawDist = hypot(rawDx, rawDy)

    // Outlier rejection for sudden single-frame tracking spikes
    val outlierLimit = (config.maxSpeedPxPerFrame * 2.6f).coerceAtLeast(140f)
    if (rawDist > outlierLimit && pendingOutlierCount < 2) {
      pendingOutlierCount++
      return ProcessedPoint(lastOutX, lastOutY)
    }
    pendingOutlierCount = 0

    // Dead zone + tremor rejection
    val effectiveDeadZone =
      (config.deadZonePx + config.tremorRejectionStrength * 4.0f).coerceAtLeast(config.minMovementThresholdPx)

    if (rawDist < effectiveDeadZone) {
      // Decay velocity smoothly while inside dead zone so no residual drift remains
      lastVelocityX *= 0.5f
      lastVelocityY *= 0.5f
      return ProcessedPoint(lastOutX, lastOutY)
    }

    // Soft-knee scale beyond dead zone to avoid sudden jump at boundary
    val adjustedMagnitude = (rawDist - effectiveDeadZone * 0.7f).coerceAtLeast(0f)
    val scale = adjustedMagnitude / rawDist
    val deJitteredX = lastOutX + rawDx * scale
    val deJitteredY = lastOutY + rawDy * scale

    // One Euro adaptive filtering
    var filteredX = filterX.filter(deJitteredX, dt)
    var filteredY = filterY.filter(deJitteredY, dt)

    var stepDx = (filteredX - lastOutX) * config.sensitivity * config.cursorSpeed
    var stepDy = (filteredY - lastOutY) * config.sensitivity * config.cursorSpeed
    var stepDist = hypot(stepDx, stepDy)

    // Velocity-based acceleration / deceleration shaping
    if (stepDist > 0.001f) {
      val normalizedSpeed = (stepDist / (config.maxSpeedPxPerFrame.coerceAtLeast(1f))).coerceIn(0f, 1.5f)
      val accelFactor =
        if (normalizedSpeed > 0.25f) {
          1f + config.acceleration * (normalizedSpeed - 0.25f).pow(1.1f)
        } else {
          (1f - config.deceleration * (0.25f - normalizedSpeed) * 1.4f).coerceAtLeast(0.45f)
        }
      stepDx *= accelFactor
      stepDy *= accelFactor
      stepDist = hypot(stepDx, stepDy)
    }

    // Clamp per-frame step speed
    val maxStep = config.maxSpeedPxPerFrame.coerceAtLeast(5f)
    if (stepDist > maxStep) {
      val clampScale = maxStep / stepDist
      stepDx *= clampScale
      stepDy *= clampScale
    }

    // Minimum movement threshold after shaping
    if (hypot(stepDx, stepDy) < config.minMovementThresholdPx * 0.5f) {
      return ProcessedPoint(lastOutX, lastOutY)
    }

    val instVelX = stepDx / dt
    val instVelY = stepDy / dt
    lastVelocityX = lastVelocityX * 0.4f + instVelX * 0.6f
    lastVelocityY = lastVelocityY * 0.4f + instVelY * 0.6f

    // Short-horizon velocity prediction (capped tightly to avoid overshoot)
    val predictFactor = (config.predictionStrength * 0.012f).coerceIn(0f, 0.015f)
    val predDx = (lastVelocityX * predictFactor).coerceIn(-12f, 12f)
    val predDy = (lastVelocityY * predictFactor).coerceIn(-12f, 12f)

    filteredX = lastOutX + stepDx + predDx
    filteredY = lastOutY + stepDy + predDy

    lastOutX = filteredX
    lastOutY = filteredY
    return ProcessedPoint(filteredX, filteredY)
  }

  fun stabilizeDelta(dx: Float, dy: Float, timestampNs: Long): ProcessedPoint {
    val anchorX = if (hasOutput) lastOutX else 0f
    val anchorY = if (hasOutput) lastOutY else 0f
    return stabilizeAbsolute(anchorX + dx, anchorY + dy, timestampNs)
  }
}
