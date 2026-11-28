package com.example.core.model

enum class CoordinateSpace {
  NORMALIZED,
  SCREEN_PIXELS,
  CUSTOM_SOURCE,
}

enum class CoordinateOrigin {
  TOP_LEFT,
  BOTTOM_LEFT,
}

data class SourceFrameMetadata(
  val width: Float = 1f,
  val height: Float = 1f,
  val origin: CoordinateOrigin = CoordinateOrigin.TOP_LEFT,
  val mirrorX: Boolean = false,
  val mirrorY: Boolean = false,
  val rotationDegrees: Int = 0,
)

data class ScreenBounds(
  val widthPx: Int,
  val heightPx: Int,
  val densityDpi: Int = 320,
  val rotation: Int = 0,
)
