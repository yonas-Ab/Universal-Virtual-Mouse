package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.camera.CameraLensFacing
import com.example.core.camera.CameraResolutionPreset
import com.example.core.camera.HandGestureAction
import com.example.core.camera.HandTrackingAdapter
import com.example.core.camera.HandTrackingConfig
import com.example.ui.MainUiState
import com.example.ui.components.SectionHeader
import com.example.ui.components.SettingSliderRow
import com.example.ui.components.SettingToggleRow
import com.example.ui.components.StatusPill
import com.example.ui.components.TelemetryCard
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.SlateSurfaceHigh
import com.example.ui.theme.TextSecondary

@Composable
fun CameraTrackingScreen(
  uiState: MainUiState,
  onStartCamera: () -> Unit,
  onStopCamera: () -> Unit,
  onUpdateConfig: ((HandTrackingConfig) -> HandTrackingConfig) -> Unit,
  onCalibrateHand: () -> Unit,
  onResetSkinDefaults: () -> Unit,
  onActivateSource: () -> Unit,
  onRefreshDiagnostics: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val diag = uiState.diagnostics
  val camState = uiState.cameraState
  val config = uiState.settings.handTrackingConfig
  val isHandSourceActive = uiState.activeInputSourceId == HandTrackingAdapter.ID

  val cameraPermissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestPermission(),
      onResult = { granted ->
        onRefreshDiagnostics()
        if (granted) onStartCamera()
      },
    )

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.widthIn(max = 720.dp).fillMaxSize().testTag("camera_lazy_column"),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      // Permission Prompt if CAMERA or OVERLAY missing
      if (!diag.cameraPermitted || !diag.overlayPermitted) {
        item {
          TelemetryCard(borderColor = AmberWarning.copy(alpha = 0.6f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = "Permissions needed",
                tint = AmberWarning,
                modifier = Modifier.size(22.dp),
              )
              Spacer(modifier = Modifier.width(10.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text("Permissions Required for Camera Hand Tracking", style = MaterialTheme.typography.titleMedium)
                Text(
                  text = "Camera access runs strictly on-device with zero network streaming or recording. Display Over Other Apps lets the resizable camera window float over other apps.",
                  style = MaterialTheme.typography.bodyMedium,
                  color = TextSecondary,
                )
              }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              if (!diag.cameraPermitted) {
                Button(
                  onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                  modifier = Modifier.weight(1f).height(48.dp).testTag("camera_grant_permission_button"),
                ) {
                  Icon(Icons.Filled.Videocam, contentDescription = null)
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Allow Camera")
                }
              }
              if (!diag.overlayPermitted) {
                OutlinedButton(
                  onClick = {
                    context.startActivity(
                      Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:${context.packageName}"),
                      )
                    )
                  },
                  modifier = Modifier.weight(1f).height(48.dp).testTag("camera_grant_overlay_button"),
                ) {
                  Text("Grant Overlay")
                }
              }
            }
          }
        }
      }

      // Main CameraX & Hand Tracker Control Deck
      item {
        TelemetryCard {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            SectionHeader(
              title = "CameraX Hand Tracking",
              subtitle = "On-device YCbCr fingertip & gesture engine (T606 optimized)",
              modifier = Modifier.weight(1f),
            )
            StatusPill(
              label =
                when {
                  camState.isCameraRunning && camState.isMinimized -> "MINIMIZED"
                  camState.isCameraRunning -> "TRACKING"
                  else -> "STOPPED"
                },
              color = if (camState.isCameraRunning) EmeraldActive else TextSecondary,
            )
          }

          Spacer(modifier = Modifier.height(12.dp))

          Button(
            onClick = {
              if (camState.isCameraRunning) {
                onStopCamera()
              } else if (!diag.cameraPermitted) {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
              } else {
                onStartCamera()
              }
            },
            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("camera_toggle_button"),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = if (camState.isCameraRunning) SlateSurfaceHigh else ElectricCyan,
                contentColor = if (camState.isCameraRunning) MaterialTheme.colorScheme.onSurface else ObsidianBg,
              ),
          ) {
            Icon(
              imageVector = if (camState.isCameraRunning) Icons.Filled.Stop else Icons.Filled.PlayArrow,
              contentDescription = null,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = if (camState.isCameraRunning) "Stop Floating Camera" else "Start Floating Camera & Tracking",
              fontWeight = FontWeight.SemiBold,
            )
          }

          if (!isHandSourceActive) {
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
              onClick = onActivateSource,
              modifier = Modifier.fillMaxWidth().height(46.dp).testTag("camera_activate_source_button"),
            ) {
              Text("Switch Active Input Source to Hand Tracking")
            }
          }

          if (camState.lastError != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = camState.lastError, style = MaterialTheme.typography.bodyMedium, color = AmberWarning)
          }
        }
      }

      // Live Camera Metrics Card
      item {
        TelemetryCard {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CamMetric(
              label = "FPS / LATENCY",
              value = "${camState.lastDetection.activeFps.toInt()} fps • ${"%.1f".format(camState.lastDetection.analysisTimeMs)} ms",
              modifier = Modifier.weight(1f),
            )
            CamMetric(
              label = "GESTURE / CONF",
              value = "${camState.activeGestureLabel} (${(camState.lastDetection.confidence * 100).toInt()}%)",
              modifier = Modifier.weight(1f),
            )
          }
        }
      }

      // Skin Calibration Card
      item {
        TelemetryCard {
          SectionHeader(
            title = "Lighting & Skin Calibration",
            subtitle = "Cb=${config.skinCbCenter}, Cr=${config.skinCrCenter} (±${config.skinTolerance})",
          )
          Spacer(modifier = Modifier.height(10.dp))
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
              onClick = onCalibrateHand,
              enabled = camState.isCameraRunning,
              modifier = Modifier.weight(1f).height(48.dp).testTag("camera_calibrate_button"),
            ) {
              Icon(Icons.Filled.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(if (camState.isCalibratingHand) "Sampling..." else "Calibrate Hand")
            }
            TextButton(
              onClick = onResetSkinDefaults,
              modifier = Modifier.height(48.dp),
            ) {
              Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("Reset Skin")
            }
          }
          Spacer(modifier = Modifier.height(6.dp))
          Text(
            text = "Hold your palm inside the amber center box and tap Calibrate Hand to adapt to room lighting.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
          )
        }
      }

      // Camera Hardware & T606 Performance Tuning Card
      item {
        TelemetryCard {
          SectionHeader(
            title = "CameraX Sensor & Floating Window",
            subtitle = "Keep resolution at 320×240 on 4 GB Go devices for lowest thermal & RAM load",
          )
          Spacer(modifier = Modifier.height(10.dp))

          Text("Camera Lens", style = MaterialTheme.typography.labelLarge)
          Spacer(modifier = Modifier.height(6.dp))
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CameraLensFacing.entries.forEach { lens ->
              val selected = config.lensFacing == lens
              FilterChip(
                selected = selected,
                onClick = {
                  onUpdateConfig {
                    it.copy(lensFacing = lens, mirrorX = lens == CameraLensFacing.FRONT)
                  }
                },
                label = { Text(lens.displayName, maxLines = 1) },
                modifier = Modifier.weight(1f).testTag("camera_lens_${lens.name}"),
                colors =
                  FilterChipDefaults.filterChipColors(
                    selectedContainerColor = DeepTeal,
                    selectedLabelColor = ElectricCyan,
                  ),
              )
            }
          }

          Spacer(modifier = Modifier.height(10.dp))
          Text("Analysis Resolution", style = MaterialTheme.typography.labelLarge)
          Spacer(modifier = Modifier.height(6.dp))
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CameraResolutionPreset.entries.forEach { preset ->
              val selected = config.resolutionPreset == preset
              FilterChip(
                selected = selected,
                onClick = { onUpdateConfig { it.copy(resolutionPreset = preset) } },
                label = { Text("${preset.width}×${preset.height}", maxLines = 1) },
                modifier = Modifier.weight(1f).testTag("camera_res_${preset.name}"),
                colors =
                  FilterChipDefaults.filterChipColors(
                    selectedContainerColor = DeepTeal,
                    selectedLabelColor = ElectricCyan,
                  ),
              )
            }
          }

          Spacer(modifier = Modifier.height(10.dp))
          SettingSliderRow(
            label = "Target Analysis Rate",
            valueText = "${config.targetFps} FPS",
            value = config.targetFps.toFloat(),
            valueRange = 10f..30f,
            onValueChange = { fps -> onUpdateConfig { it.copy(targetFps = fps.toInt()) } },
            testTag = "camera_fps_slider",
          )

          SettingToggleRow(
            label = "Show Floating Camera Preview",
            description = "Uncheck or tap '_' on the window to run headless pill mode and save GPU load",
            checked = config.showFloatingPreview,
            onCheckedChange = { show -> onUpdateConfig { it.copy(showFloatingPreview = show) } },
            testTag = "camera_show_preview_switch",
          )

          SettingToggleRow(
            label = "Start Minimized as Compact Pill",
            description = "Launches minimized while keeping hand analysis active",
            checked = config.startMinimized,
            onCheckedChange = { min -> onUpdateConfig { it.copy(startMinimized = min) } },
            testTag = "camera_start_minimized_switch",
          )

          SettingSliderRow(
            label = "Floating Window Width",
            valueText = "${config.previewWidthDp} dp",
            value = config.previewWidthDp.toFloat(),
            valueRange = 112f..260f,
            onValueChange = { w -> onUpdateConfig { it.copy(previewWidthDp = w.toInt()) } },
            testTag = "camera_width_slider",
          )

          SettingSliderRow(
            label = "Window Opacity",
            valueText = "${(config.previewOpacity * 100).toInt()}%",
            value = config.previewOpacity,
            valueRange = 0.35f..1.0f,
            onValueChange = { op -> onUpdateConfig { it.copy(previewOpacity = op) } },
            testTag = "camera_opacity_slider",
          )

          SettingSliderRow(
            label = "Active Tracking Box Margin (ROI)",
            valueText = "${(config.roiMarginFraction * 100).toInt()}%",
            value = config.roiMarginFraction,
            valueRange = 0.0f..0.35f,
            onValueChange = { m -> onUpdateConfig { it.copy(roiMarginFraction = m) } },
            testTag = "camera_roi_slider",
            helperText = "Higher margin reaches all screen corners with smaller hand movements",
          )

          SettingToggleRow(
            label = "Mirror Horizontal Axis (Front Cam)",
            description = "Aligns cursor left/right with natural selfie mirror motion",
            checked = config.mirrorX,
            onCheckedChange = { mx -> onUpdateConfig { it.copy(mirrorX = mx) } },
            testTag = "camera_mirror_x_switch",
          )
        }
      }

      // Gesture Mapping & Sensitivity Card
      item {
        TelemetryCard(borderColor = SlateBorder) {
          SectionHeader(
            title = "Hand Gesture Mapping",
            subtitle = "Temporal hysteresis prevents accidental triggers while pointing",
          )
          Spacer(modifier = Modifier.height(10.dp))

          GestureActionPicker(
            title = "Quick Pinch Release (< 420 ms)",
            selected = config.pinchClickAction,
            options = listOf(
              HandGestureAction.CLICK,
              HandGestureAction.DOUBLE_CLICK,
              HandGestureAction.LONG_CLICK,
              HandGestureAction.NONE,
            ),
            onSelect = { act -> onUpdateConfig { it.copy(pinchClickAction = act) } },
          )

          Spacer(modifier = Modifier.height(10.dp))

          GestureActionPicker(
            title = "Hold Pinch (>= 420 ms)",
            selected = config.pinchHoldAction,
            options = listOf(
              HandGestureAction.DRAG_HOLD,
              HandGestureAction.LONG_CLICK,
              HandGestureAction.NONE,
            ),
            onSelect = { act -> onUpdateConfig { it.copy(pinchHoldAction = act) } },
          )

          Spacer(modifier = Modifier.height(10.dp))

          GestureActionPicker(
            title = "Closed Fist Hold (>= 650 ms)",
            selected = config.fistHoldAction,
            options = listOf(
              HandGestureAction.PAUSE_RESUME,
              HandGestureAction.EMERGENCY_STOP,
              HandGestureAction.CLICK,
              HandGestureAction.NONE,
            ),
            onSelect = { act -> onUpdateConfig { it.copy(fistHoldAction = act) } },
          )

          Spacer(modifier = Modifier.height(10.dp))
          SettingSliderRow(
            label = "Pinch Detection Sensitivity",
            valueText = "${(config.pinchSensitivity * 100).toInt()}%",
            value = config.pinchSensitivity,
            valueRange = 0.25f..0.85f,
            onValueChange = { s -> onUpdateConfig { it.copy(pinchSensitivity = s) } },
            testTag = "camera_pinch_sensitivity_slider",
          )

          SettingSliderRow(
            label = "Skin Color Tolerance (±Cb/Cr)",
            valueText = "±${config.skinTolerance}",
            value = config.skinTolerance.toFloat(),
            valueRange = 10f..55f,
            onValueChange = { tol -> onUpdateConfig { it.copy(skinTolerance = tol.toInt()) } },
            testTag = "camera_skin_tolerance_slider",
          )

          SettingToggleRow(
            label = "Edge Vertical Flick Scroll",
            description = "Quick vertical swipe near the left/right border of the camera box scrolls",
            checked = config.edgeScrollEnabled,
            onCheckedChange = { enabled -> onUpdateConfig { it.copy(edgeScrollEnabled = enabled) } },
            testTag = "camera_edge_scroll_switch",
          )
        }
      }
    }
  }
}

@Composable
private fun GestureActionPicker(
  title: String,
  selected: HandGestureAction,
  options: List<HandGestureAction>,
  onSelect: (HandGestureAction) -> Unit,
) {
  Column(modifier = Modifier.fillMaxWidth()) {
    Text(title, style = MaterialTheme.typography.labelLarge)
    Spacer(modifier = Modifier.height(6.dp))
    options.chunked(2).forEach { row ->
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        row.forEach { action ->
          FilterChip(
            selected = action == selected,
            onClick = { onSelect(action) },
            label = { Text(action.displayName, maxLines = 1) },
            modifier = Modifier.weight(1f),
            colors =
              FilterChipDefaults.filterChipColors(
                selectedContainerColor = DeepTeal,
                selectedLabelColor = ElectricCyan,
              ),
          )
        }
        if (row.size == 1) {
          Spacer(modifier = Modifier.weight(1f))
        }
      }
    }
  }
}

@Composable
private fun CamMetric(
  label: String,
  value: String,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier =
      modifier
        .clip(RoundedCornerShape(10.dp))
        .background(SlateSurfaceHigh)
        .padding(10.dp),
  ) {
    Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
    Spacer(modifier = Modifier.height(2.dp))
    Text(
      text = value,
      style = MaterialTheme.typography.bodyMedium,
      color = Color.White,
      fontWeight = FontWeight.Medium,
    )
  }
}
