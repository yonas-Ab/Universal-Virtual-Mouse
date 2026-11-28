package com.example.core.coordinate

import com.example.core.model.CoordinateMappingConfig
import com.example.core.model.CoordinateOrigin
import com.example.core.model.CoordinateSpace
import com.example.core.model.ScreenBounds
import com.example.core.model.SourceFrameMetadata

data class ProcessedPoint(
  val x: Float,
  val y: Float,
)

class CoordinateProcessor {

  fun processAbsolute(
    rawX: Float,
    rawY: Float,
    coordinateSpace: CoordinateSpace,
    sourceMetadata: SourceFrameMetadata?,
    screenBounds: ScreenBounds,
    mapping: CoordinateMappingConfig,
  ): ProcessedPoint {
    val width = screenBounds.widthPx.coerceAtLeast(1).toFloat()
    val height = screenBounds.heightPx.coerceAtLeast(1).toFloat()

    val (baseX, baseY) =
      when (coordinateSpace) {
        CoordinateSpace.NORMALIZED -> {
          var nx = rawX.coerceIn(0f, 1f)
          var ny = rawY.coerceIn(0f, 1f)
          if (sourceMetadata != null) {
            if (sourceMetadata.origin == CoordinateOrigin.BOTTOM_LEFT) {
              ny = 1f - ny
            }
            if (sourceMetadata.mirrorX) nx = 1f - nx
            if (sourceMetadata.mirrorY) ny = 1f - ny
          }
          (nx * width) to (ny * height)
        }
        CoordinateSpace.SCREEN_PIXELS -> {
          rawX to rawY
        }
        CoordinateSpace.CUSTOM_SOURCE -> {
          val srcW = (sourceMetadata?.width ?: width).coerceAtLeast(1f)
          val srcH = (sourceMetadata?.height ?: height).coerceAtLeast(1f)
          var nx = (rawX / srcW).coerceIn(0f, 1f)
          var ny = (rawY / srcH).coerceIn(0f, 1f)
          if (sourceMetadata != null) {
            if (sourceMetadata.origin == CoordinateOrigin.BOTTOM_LEFT) {
              ny = 1f - ny
            }
            if (sourceMetadata.mirrorX) nx = 1f - nx
            if (sourceMetadata.mirrorY) ny = 1f - ny
          }
          (nx * width) to (ny * height)
        }
      }

    val centerX = width * 0.5f
    val centerY = height * 0.5f

    var mappedX = (baseX - centerX) * mapping.scaleX
    var mappedY = (baseY - centerY) * mapping.scaleY

    if (mapping.invertX) mappedX = -mappedX
    if (mapping.invertY) mappedY = -mappedY

    val finalX = centerX + mappedX + mapping.offsetX
    val finalY = centerY + mappedY + mapping.offsetY

    return clampIfEnabled(finalX, finalY, screenBounds, mapping)
  }

  fun processDelta(
    currentX: Float,
    currentY: Float,
    dx: Float,
    dy: Float,
    screenBounds: ScreenBounds,
    mapping: CoordinateMappingConfig,
  ): ProcessedPoint {
    val effDx = (if (mapping.invertX) -dx else dx) * mapping.scaleX
    val effDy = (if (mapping.invertY) -dy else dy) * mapping.scaleY
    return clampIfEnabled(currentX + effDx, currentY + effDy, screenBounds, mapping)
  }

  fun clampIfEnabled(
    x: Float,
    y: Float,
    screenBounds: ScreenBounds,
    mapping: CoordinateMappingConfig,
  ): ProcessedPoint {
    if (!mapping.clampToBoundaries) {
      return ProcessedPoint(x, y)
    }
    val width = screenBounds.widthPx.coerceAtLeast(1).toFloat()
    val height = screenBounds.heightPx.coerceAtLeast(1).toFloat()
    val margin = mapping.boundaryMarginPx.coerceIn(0f, (minOf(width, height) * 0.25f))
    return ProcessedPoint(
      x = x.coerceIn(margin, (width - margin).coerceAtLeast(margin)),
      y = y.coerceIn(margin, (height - margin).coerceAtLeast(margin)),
    )
  }
}
