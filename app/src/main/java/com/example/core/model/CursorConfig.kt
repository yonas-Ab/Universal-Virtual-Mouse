package com.example.core.model

enum class CursorStyle(val displayName: String) {
  ARROW("Vector Arrow"),
  RING_RETICLE("Target Reticle"),
  CROSSHAIR("Precision Crosshair"),
  DOT("Minimal Dot"),
}

enum class StabilizationPreset(val displayName: String, val summary: String) {
  RESPONSIVE("Responsive", "Low latency, fast tracking for quick navigation"),
  BALANCED("Balanced", "Natural cursor feel with subtle jitter damping"),
  STABLE("Stable", "Strong tremor rejection for noisy hand/camera feeds"),
  PRECISION("Precision", "High damping & fine micro-control for small targets"),
  CUSTOM("Custom", "User-tuned filter and acceleration parameters"),
}

data class CursorAppearanceConfig(
  val sizeDp: Float = 28f,
  val opacity: Float = 0.92f,
  val colorArgb: Long = 0xFF22D3EE,
  val style: CursorStyle = CursorStyle.ARROW,
  val showTrail: Boolean = true,
  val trailLength: Int = 10,
  val showClickAnimation: Boolean = true,
  val showMovementVector: Boolean = false,
  val visible: Boolean = true,
  val showEmergencyPill: Boolean = true,
)

data class StabilizationConfig(
  val preset: StabilizationPreset = StabilizationPreset.BALANCED,
  val sensitivity: Float = 1.0f,
  val cursorSpeed: Float = 1.0f,
  val acceleration: Float = 0.35f,
  val deceleration: Float = 0.25f,
  val smoothingStrength: Float = 0.45f,
  val deadZonePx: Float = 3.5f,
  val tremorRejectionStrength: Float = 0.4f,
  val predictionStrength: Float = 0.12f,
  val maxSpeedPxPerFrame: Float = 90f,
  val minMovementThresholdPx: Float = 1.2f,
  val responsiveness: Float = 0.7f,
  val minCutoffHz: Float = 1.4f,
  val beta: Float = 0.04f,
  val dCutoffHz: Float = 1.0f,
) {
  companion object {
    fun fromPreset(preset: StabilizationPreset): StabilizationConfig =
      when (preset) {
        StabilizationPreset.RESPONSIVE ->
          StabilizationConfig(
            preset = preset,
            sensitivity = 1.15f,
            cursorSpeed = 1.15f,
            acceleration = 0.45f,
            deceleration = 0.15f,
            smoothingStrength = 0.20f,
            deadZonePx = 1.5f,
            tremorRejectionStrength = 0.15f,
            predictionStrength = 0.18f,
            maxSpeedPxPerFrame = 120f,
            minMovementThresholdPx = 0.6f,
            responsiveness = 0.90f,
            minCutoffHz = 2.6f,
            beta = 0.08f,
            dCutoffHz = 1.2f,
          )
        StabilizationPreset.BALANCED ->
          StabilizationConfig(preset = preset)
        StabilizationPreset.STABLE ->
          StabilizationConfig(
            preset = preset,
            sensitivity = 0.95f,
            cursorSpeed = 0.95f,
            acceleration = 0.25f,
            deceleration = 0.35f,
            smoothingStrength = 0.65f,
            deadZonePx = 6.0f,
            tremorRejectionStrength = 0.68f,
            predictionStrength = 0.08f,
            maxSpeedPxPerFrame = 75f,
            minMovementThresholdPx = 2.0f,
            responsiveness = 0.50f,
            minCutoffHz = 0.85f,
            beta = 0.02f,
            dCutoffHz = 0.9f,
          )
        StabilizationPreset.PRECISION ->
          StabilizationConfig(
            preset = preset,
            sensitivity = 0.72f,
            cursorSpeed = 0.78f,
            acceleration = 0.15f,
            deceleration = 0.50f,
            smoothingStrength = 0.78f,
            deadZonePx = 8.0f,
            tremorRejectionStrength = 0.80f,
            predictionStrength = 0.03f,
            maxSpeedPxPerFrame = 55f,
            minMovementThresholdPx = 2.5f,
            responsiveness = 0.38f,
            minCutoffHz = 0.55f,
            beta = 0.01f,
            dCutoffHz = 0.8f,
          )
        StabilizationPreset.CUSTOM ->
          StabilizationConfig(preset = StabilizationPreset.CUSTOM)
      }
  }
}

data class CoordinateMappingConfig(
  val invertX: Boolean = false,
  val invertY: Boolean = false,
  val scaleX: Float = 1.0f,
  val scaleY: Float = 1.0f,
  val offsetX: Float = 0f,
  val offsetY: Float = 0f,
  val clampToBoundaries: Boolean = true,
  val boundaryMarginPx: Float = 6f,
)

data class CursorProfile(
  val id: String,
  val name: String,
  val description: String,
  val isBuiltIn: Boolean = false,
  val appearance: CursorAppearanceConfig = CursorAppearanceConfig(),
  val stabilization: StabilizationConfig = StabilizationConfig(),
  val mapping: CoordinateMappingConfig = CoordinateMappingConfig(),
)
