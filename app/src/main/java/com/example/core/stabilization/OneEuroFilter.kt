package com.example.core.stabilization

import kotlin.math.PI
import kotlin.math.abs

/**
 * 1 Euro Filter (Casiez et al., CHI 2012) for low-latency, jitter-free pointer smoothing.
 * Minimizes jitter at low velocities while preserving fast step response at high velocities.
 */
class OneEuroFilter(
  private var minCutoff: Float = 1.4f,
  private var beta: Float = 0.04f,
  private var dCutoff: Float = 1.0f,
) {
  private var initialized = false
  private var prevX = 0f
  private var prevDx = 0f

  fun updateParameters(minCutoff: Float, beta: Float, dCutoff: Float) {
    this.minCutoff = minCutoff.coerceAtLeast(0.05f)
    this.beta = beta.coerceAtLeast(0f)
    this.dCutoff = dCutoff.coerceAtLeast(0.05f)
  }

  fun reset(anchorValue: Float? = null) {
    if (anchorValue != null) {
      initialized = true
      prevX = anchorValue
      prevDx = 0f
    } else {
      initialized = false
      prevX = 0f
      prevDx = 0f
    }
  }

  fun filter(value: Float, dtSeconds: Float): Float {
    if (!initialized) {
      initialized = true
      prevX = value
      prevDx = 0f
      return value
    }

    val safeDt = dtSeconds.coerceIn(0.001f, 0.25f)
    val rawDx = (value - prevX) / safeDt
    val alphaD = alpha(safeDt, dCutoff)
    val filteredDx = lowPass(rawDx, prevDx, alphaD)
    prevDx = filteredDx

    val adaptiveCutoff = minCutoff + beta * abs(filteredDx)
    val alphaX = alpha(safeDt, adaptiveCutoff)
    val filteredX = lowPass(value, prevX, alphaX)
    prevX = filteredX
    return filteredX
  }

  private fun alpha(dt: Float, cutoff: Float): Float {
    val tau = 1f / (2f * PI.toFloat() * cutoff)
    return 1f / (1f + tau / dt)
  }

  private fun lowPass(current: Float, previous: Float, alpha: Float): Float =
    previous + alpha * (current - previous)
}
