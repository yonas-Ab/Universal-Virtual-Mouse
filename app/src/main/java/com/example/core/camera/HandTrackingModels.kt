package com.example.core.camera

enum class CameraLensFacing(val displayName: String) {
  FRONT("Front Camera"),
  BACK("Rear Camera"),
}

enum class CameraResolutionPreset(
  val displayName: String,
  val width: Int,
  val height: Int,
) {
  LOW_POWER("320×240 (T606 Go)", 320, 240),
  BALANCED("480×360 (Balanced)", 480, 360),
  DETAIL("640×480 (High Detail)", 640, 480),
}

enum class HandGestureAction(val displayName: String) {
  NONE("Disabled"),
  CLICK("Single Click"),
  DOUBLE_CLICK("Double Click"),
  LONG_CLICK("Long Press"),
  DRAG_HOLD("Hold = Drag & Drop"),
  SCROLL_DOWN("Scroll Down"),
  SCROLL_UP("Scroll Up"),
  PAUSE_RESUME("Pause / Resume Cursor"),
  EMERGENCY_STOP("Emergency Stop"),
}

enum class DetectedGestureType(val label: String) {
  NONE("No Hand"),
  OPEN_PALM("Open Hand"),
  PINCH("Pinch"),
  FIST("Closed Fist"),
}

data class HandTrackingConfig(
  val lensFacing: CameraLensFacing = CameraLensFacing.FRONT,
  val resolutionPreset: CameraResolutionPreset = CameraResolutionPreset.LOW_POWER,
  val targetFps: Int = 20,
  val mirrorX: Boolean = true,
  val mirrorY: Boolean = false,
  val showFloatingPreview: Boolean = true,
  val startMinimized: Boolean = false,
  val previewWidthDp: Int = 156,
  val previewOpacity: Float = 0.92f,
  val roiMarginFraction: Float = 0.14f,
  val skinCbCenter: Int = 104,
  val skinCrCenter: Int = 154,
  val skinTolerance: Int = 26,
  val minAreaFraction: Float = 0.015f,
  val pinchSensitivity: Float = 0.58f,
  val pinchClickAction: HandGestureAction = HandGestureAction.CLICK,
  val pinchHoldAction: HandGestureAction = HandGestureAction.DRAG_HOLD,
  val fistHoldAction: HandGestureAction = HandGestureAction.PAUSE_RESUME,
  val edgeScrollEnabled: Boolean = true,
)

data class SkinCalibrationSample(
  val cbCenter: Int,
  val crCenter: Int,
  val sampleCount: Int,
)

data class HandDetectionResult(
  val handDetected: Boolean = false,
  val pointerNormX: Float = 0.5f,
  val pointerNormY: Float = 0.5f,
  val centroidNormX: Float = 0.5f,
  val centroidNormY: Float = 0.5f,
  val bboxLeft: Float = 0f,
  val bboxTop: Float = 0f,
  val bboxRight: Float = 0f,
  val bboxBottom: Float = 0f,
  val confidence: Float = 0f,
  val areaFraction: Float = 0f,
  val fillRatio: Float = 0f,
  val gesture: DetectedGestureType = DetectedGestureType.NONE,
  val analysisTimeMs: Float = 0f,
  val activeFps: Float = 0f,
  val calibrationSample: SkinCalibrationSample? = null,
)

data class CameraTrackingState(
  val isCameraRunning: Boolean = false,
  val isMinimized: Boolean = false,
  val isCalibratingHand: Boolean = false,
  val activeGestureLabel: String = "Idle",
  val lastDetection: HandDetectionResult = HandDetectionResult(),
  val lastError: String? = null,
)
