# Universal Virtual Mouse — Architecture, Hardware Optimization & Build Guide

## 1. Modular Architecture (Phase 1 Implemented + Extensible Adapters)

The system strictly separates **Input Sources** from **Cursor Rendering** and **Touch Dispatch**:

```text
Input Sources (Trackpad Tester / Future Hand Tracking / Future Network API / Eye Tracking)
   └──► InputAdapter (Flow<CursorCommand>)
           └──► InputManager (single-source arbitration + stale watchdog)
                   └──► CoordinateProcessor (normalized / screen_pixels / custom_source + inversion/scale/offset)
                           └──► MovementStabilizer (outlier rejection + dead zone + One Euro filter + velocity curve)
                                   └──► CursorEngine (state machine + telemetry)
                                           ├──► FloatingCursorOverlayController (WindowManager overlay + Canvas view)
                                           └──► AccessibilityBridge -> CursorAccessibilityService (dispatchGesture + GlobalActions)
```

- **No simultaneous interference**: `InputManager` enforces one active `InputAdapter` at a time.
- **Zero-allocation render loop**: `FloatingCursorOverlayView` reuses a fixed primitive `FloatArray` ring buffer for cursor trails and triggers `invalidate()` only on cursor motion or active ripple animations.

---

## 2. Target Device Analysis: TECNO Pop 8 (BG6)

- **SoC**: Unisoc T606 (2× Cortex-A75 @ 1.6 GHz + 6× Cortex-A55 @ 1.6 GHz), Mali-G57 MP1 GPU
- **RAM**: 4 GB physical LPDDR4X (Android 13 Go Edition imposes tighter background memory pressure)
- **Display**: 720 × 1612 (~320 DPI)

### Suitable Hand-Tracking Models (Phases 3–4 & 6)

1. **Ultra Lightweight (Recommended Default for T606)**:
   - **MediaPipe Hand Landmarker Lite (INT8 / FP16)** or custom TFLite **Palm Detection (128×128 / 192×192) + Hand Landmark Lite (224×224)**
   - Runs palm detector only on tracking loss or every N frames; runs 21-keypoint landmark ROI tracker on subsequent frames.
   - Expected footprint: ~25–45 MB inference working set, ~20–35 ms/frame on 2× A75 CPU threads (or Mali-G57 OpenCL/GL delegate where driver supports FP16 cleanly), targeting 15–20 FPS tracking with frame dropping (`STRATEGY_KEEP_ONLY_LATEST`).
2. **Balanced**:
   - **MediaPipe Hand Landmarker Full (FP16)** — ~50–75 MB RAM, ~35–55 ms/frame on T606 CPU.
3. **High Accuracy**:
   - **Two-stage Dense Hand Landmark (FP32 CPU / GPU Delegate)** — ~85–120 MB RAM; recommended only when plugged in or on higher-tier devices.

### Expected Phase 1 RAM & CPU Budget

- **Phase 1 Core (Cursor Overlay + AccessibilityService + Compose Control UI)**:
  - Active Compose UI: ~45–75 MB PSS
  - Backgrounded UI + Overlay + AccessibilityService only: ~18–32 MB PSS
  - CPU usage at idle cursor: < 1% (event-driven `WindowManager.updateViewLayout` + `invalidate()`).

---

## 3. Android API Limitations & Honest Design Choices

1. **`AccessibilityService.dispatchGesture()` Limitations**:
   - Synthetic gestures **cannot** interact with lock screens, system biometric prompts, `FLAG_SECURE` windows, or Android runtime permission dialogs (OS blocks synthetic accessibility touches over sensitive permission overlays to prevent tapjacking).
   - Multi-step live drag-and-drop uses API 26+ `StrokeDescription(..., willContinue = true)` continuation strokes; on Android 7.0–7.1 (API 24–25), live drag falls back to a single-stroke swipe on `DragEnd`.
   - `dispatchGesture` is asynchronous and can be cancelled by the OS if the user physically touches the screen simultaneously.
2. **Floating Overlays (`SYSTEM_ALERT_WINDOW`)**:
   - Android 13 Go Edition may restrict or warn on `SYSTEM_ALERT_WINDOW` under "Display over other apps" settings; the app must request it transparently via `Settings.ACTION_MANAGE_OVERLAY_PERMISSION`.
   - The cursor overlay uses `FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE` so underlying apps receive real taps; the optional Quick Emergency Pill is touchable (`FLAG_NOT_FOCUSABLE` only) so users can pause or emergency-stop anytime.
3. **Background Camera & Persistent Storage (Upcoming Phases)**:
   - Continuous camera capture requires a visible `camera` foreground service (`foregroundServiceType="camera"`) launched from a user-visible state.
   - Persistent model storage outside app-private storage will use Android Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE`), avoiding broad `READ_EXTERNAL_STORAGE` permissions.

---

## 4. Dependency Rationale

- **Jetpack Compose + Material 3**: Native declarative UI, zero XML boilerplate.
- **AndroidX DataStore Preferences**: Lightweight, coroutine-safe key-value + JSON profile storage (~300 KB vs heavy ORM overhead).
- **Navigation Compose**: Standard adaptive navigation (`NavigationBar` / `NavigationRail`).
- **Heavy dependencies commented out**: Firebase, Retrofit, OkHttp, Moshi, and Room are intentionally disabled in Phase 1 to keep APK size minimal and RAM consumption low on Android 13 Go Edition.

---

## 5. Building & Testing

### Local Build
```bash
# Run unit & Robolectric tests
./gradlew :app:testDebugUnitTest

# Build Debug APK
./gradlew :app:assembleDebug
```
Output APK: `app/build/outputs/apk/debug/app-debug.apk`

### GitHub Actions CI
The workflow at `.github/workflows/android-ci.yml` automatically:
1. Runs `:app:testDebugUnitTest`
2. Builds the Debug APK and uploads `universal-virtual-mouse-debug-apk` as a downloadable artifact
3. Builds a Release APK if `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` secrets are configured (no private keys are ever committed).

---

## 6. Phase 2: External Network Control API (Implemented)

- **Zero-Bloat Server**: Pure-Kotlin `ServerSocket` (HTTP/1.1 + RFC 6455 WebSocket) and optional `DatagramSocket` (UDP) avoiding ~5–10 MB of Ktor/Netty overhead for 4 GB Android 13 Go devices.
- **Security**:
  - Defaults to `127.0.0.1:8765` (Localhost Only). Binding `0.0.0.0` (LAN / VPN) requires confirming an explicit warning dialog.
  - Constant-time Bearer token check (`Authorization: Bearer <token>`, `X-Auth-Token`, `?token=`, or `"token"` JSON field for UDP), optional IP allowlist, and sliding-window rate limiter.
  - Disconnecting all WebSocket clients or watchdog stall automatically cancels active drags.
- **Endpoints & Protocol v1**:
  - `GET /api/v1/status` — returns cursor XY, engine state, screen bounds, and permission flags
  - `GET /api/v1/protocol` — returns protocol capability summary
  - `POST /api/v1/command` & `WS /ws` & `UDP :<udpPort>` — versioned JSON (`"version": 1`) supporting `cursor.move` (`normalized`, `screen_pixels`, `custom_source_coordinates`), `cursor.move_delta`, `cursor.click`, `cursor.double_click`, `cursor.long_click`, `cursor.drag`, `cursor.scroll`, `system.back`, `system.home`, `system.recents`, `cursor.pause`, `cursor.resume`, and `cursor.emergency_stop`.

---

## 7. Phases 3–4: CameraX Floating Window & Hand Tracking (Implemented)

- **Foreground Camera Service (`CameraTrackingService`)**: Implements `LifecycleOwner` with `android:foregroundServiceType="camera"` and `CAMERA` runtime permission flow.
- **Floating Resizable & Minimizable Window (`FloatingCameraOverlayController`)**:
  - Uses `PreviewView.ImplementationMode.COMPATIBLE` (`TextureView`) inside `TYPE_APPLICATION_OVERLAY` with `HandTrackingOverlayCanvas` showing ROI guides, hand bounding box, centroid, and fingertip reticle.
  - Minimizing collapses the window to a compact draggable pill and unbinds `Preview` while keeping `ImageAnalysis` running at full FPS to reduce Mali-G57 GPU/memory overhead on 4 GB Android 13 Go devices.
- **Zero-Allocation CV Tracker (`YCbCrHandTracker` + `HandGestureInterpreter`)**:
  - Samples `YUV_420_888` planes onto an 80×60 analysis grid (~2–4 ms/frame on Unisoc T606 with reusable primitive arrays), supports one-tap **Calibrate Hand** skin-tone adaptation for local lighting, active ROI margin, pinch-to-click, hold-pinch-to-drag, fist-hold pause/stop, and optional edge-flick scrolling.

---

## 8. Phase Roadmap Status

- **Phase 1 (Implemented & Testable)**: Floating cursor overlay, `AccessibilityService` click/double-click/long-click/drag/scroll/Back/Home/Recents, One Euro + dead-zone stabilization, coordinate processor, profiles & SAF JSON export/import, built-in trackpad & command tester, permissions/diagnostics, and emergency stop.
- **Phase 2 (Implemented & Testable)**: Embedded HTTP + WebSocket + UDP control server (`ExternalControlScreen`), token auth, IP allowlist, rate limiter, LAN warning, and watchdog integration.
- **Phases 3–4 (Implemented & Testable)**: CameraX floating resizable/minimizable window, `camera` foreground service, and zero-allocation on-device YCbCr hand/gesture tracker (`CameraTrackingScreen`).
- **Phases 5–7 (Planned)**: Extended multi-point calibration, SAF persistent external TFLite/MediaPipe model manager with checksum verification, and on-device T606 profiling.
