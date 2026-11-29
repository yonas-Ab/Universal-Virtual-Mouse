package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.core.model.CoordinateMappingConfig
import com.example.core.model.GlobalSystemAction
import com.example.core.model.ScrollDirection
import com.example.core.model.StabilizationConfig
import com.example.core.model.StabilizationPreset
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
fun CalibrationScreen(
  uiState: MainUiState,
  onSendNormalized: (Float, Float) -> Unit,
  onSendDelta: (Float, Float) -> Unit,
  onClickAction: () -> Unit,
  onDoubleClickAction: () -> Unit,
  onLongClickAction: () -> Unit,
  onToggleDragAction: () -> Unit,
  onScrollAction: (ScrollDirection) -> Unit,
  onSystemAction: (GlobalSystemAction) -> Unit,
  onSelectPreset: (StabilizationPreset) -> Unit,
  onUpdateStabilization: ((StabilizationConfig) -> StabilizationConfig) -> Unit,
  onUpdateMapping: ((CoordinateMappingConfig) -> CoordinateMappingConfig) -> Unit,
  modifier: Modifier = Modifier,
) {
  val stab = uiState.settings.stabilization
  val mapping = uiState.settings.mapping
  val diag = uiState.diagnostics

  var relativeMode by remember { mutableStateOf(true) }
  var padSize by remember { mutableStateOf(IntSize.Zero) }
  var lastRawNorm by remember { mutableStateOf(Offset(0.5f, 0.5f)) }

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.widthIn(max = 720.dp).fillMaxSize().testTag("calibration_lazy_column"),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      // Live Trackpad & Stabilization Test Pad
      item {
        TelemetryCard {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            SectionHeader(
              title = "Interactive Calibration Trackpad",
              subtitle = "Drag below to drive the system cursor through stabilization",
              modifier = Modifier.weight(1f),
            )
            StatusPill(
              label = if (diag.isDragging) "DRAGGING" else "${diag.processingLatencyUs} µs",
              color = if (diag.isDragging) EmeraldActive else ElectricCyan,
            )
          }

          Spacer(modifier = Modifier.height(10.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
              selected = relativeMode,
              onClick = { relativeMode = true },
              label = { Text("Relative Trackpad") },
              modifier = Modifier.weight(1f).testTag("pad_mode_relative"),
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = DeepTeal,
                  selectedLabelColor = ElectricCyan,
                ),
            )
            FilterChip(
              selected = !relativeMode,
              onClick = { relativeMode = false },
              label = { Text("Absolute (0..1)") },
              modifier = Modifier.weight(1f).testTag("pad_mode_absolute"),
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = DeepTeal,
                  selectedLabelColor = ElectricCyan,
                ),
            )
          }

          Spacer(modifier = Modifier.height(10.dp))

          val normCursorX = (diag.cursorX / diag.screenWidthPx.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
          val normCursorY = (diag.cursorY / diag.screenHeightPx.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)

          Box(
            modifier =
              Modifier
                .fillMaxWidth()
                .height(210.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(ObsidianBg)
                .border(1.dp, SlateBorder, RoundedCornerShape(16.dp))
                .onSizeChanged { padSize = it }
                .pointerInput(relativeMode) {
                  detectTapGestures(
                    onTap = { pos ->
                      if (!relativeMode && padSize.width > 0 && padSize.height > 0) {
                        val nx = (pos.x / padSize.width.toFloat()).coerceIn(0f, 1f)
                        val ny = (pos.y / padSize.height.toFloat()).coerceIn(0f, 1f)
                        lastRawNorm = Offset(nx, ny)
                        onSendNormalized(nx, ny)
                      } else {
                        onClickAction()
                      }
                    },
                    onDoubleTap = { onDoubleClickAction() },
                    onLongPress = { onLongClickAction() },
                  )
                }
                .pointerInput(relativeMode) {
                  detectDragGestures { change, dragAmount ->
                    change.consume()
                    if (relativeMode) {
                      onSendDelta(dragAmount.x * 1.35f, dragAmount.y * 1.35f)
                    } else if (padSize.width > 0 && padSize.height > 0) {
                      val nx = (change.position.x / padSize.width.toFloat()).coerceIn(0f, 1f)
                      val ny = (change.position.y / padSize.height.toFloat()).coerceIn(0f, 1f)
                      lastRawNorm = Offset(nx, ny)
                      onSendNormalized(nx, ny)
                    }
                  }
                }
                .testTag("calibration_trackpad_surface"),
          ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
              val grid = Color(0xFF1E293B)
              for (i in 1..3) {
                drawLine(grid, Offset(size.width * i / 4f, 0f), Offset(size.width * i / 4f, size.height))
                drawLine(grid, Offset(0f, size.height * i / 4f), Offset(size.width, size.height * i / 4f))
              }
              if (!relativeMode) {
                drawCircle(
                  color = AmberWarning.copy(alpha = 0.7f),
                  radius = 12.dp.toPx(),
                  center = Offset(lastRawNorm.x * size.width, lastRawNorm.y * size.height),
                  style = Stroke(width = 2.dp.toPx()),
                )
              }
              drawCircle(
                color = ElectricCyan,
                radius = 7.dp.toPx(),
                center = Offset(normCursorX * size.width, normCursorY * size.height),
              )
            }
            Text(
              text =
                if (relativeMode) "Drag: Move Cursor • Tap: Click • Double Tap • Long Press"
                else "Amber Ring: Raw Input • Cyan Dot: Stabilized Output",
              style = MaterialTheme.typography.labelSmall,
              color = TextSecondary,
              modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
            )
          }

          Spacer(modifier = Modifier.height(10.dp))
          Text(
            text = "Accessibility Action Console (dispatched at current cursor XY)",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
          )
          Spacer(modifier = Modifier.height(8.dp))
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(
              onClick = onClickAction,
              modifier = Modifier.weight(1f).height(48.dp).testTag("test_click_button"),
            ) { Text("Click") }
            OutlinedButton(
              onClick = onDoubleClickAction,
              modifier = Modifier.weight(1f).height(48.dp).testTag("test_double_click_button"),
            ) { Text("2× Click") }
            OutlinedButton(
              onClick = onLongClickAction,
              modifier = Modifier.weight(1f).height(48.dp).testTag("test_long_click_button"),
            ) { Text("Long") }
          }
          Spacer(modifier = Modifier.height(6.dp))
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(
              onClick = onToggleDragAction,
              modifier = Modifier.weight(1f).height(48.dp).testTag("test_drag_toggle_button"),
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = if (diag.isDragging) EmeraldActive else SlateSurfaceHigh,
                  contentColor = if (diag.isDragging) ObsidianBg else MaterialTheme.colorScheme.onSurface,
                ),
            ) {
              Text(if (diag.isDragging) "Drop (End Drag)" else "Drag Hold")
            }
            OutlinedButton(
              onClick = { onScrollAction(ScrollDirection.UP) },
              modifier = Modifier.weight(1f).height(48.dp).testTag("test_scroll_up_button"),
            ) { Text("Scroll ↑") }
            OutlinedButton(
              onClick = { onScrollAction(ScrollDirection.DOWN) },
              modifier = Modifier.weight(1f).height(48.dp).testTag("test_scroll_down_button"),
            ) { Text("Scroll ↓") }
          }
          Spacer(modifier = Modifier.height(6.dp))
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(
              onClick = { onScrollAction(ScrollDirection.LEFT) },
              modifier = Modifier.weight(1f).height(48.dp).testTag("test_scroll_left_button"),
            ) { Text("Scroll ←") }
            OutlinedButton(
              onClick = { onScrollAction(ScrollDirection.RIGHT) },
              modifier = Modifier.weight(1f).height(48.dp).testTag("test_scroll_right_button"),
            ) { Text("Scroll →") }
            OutlinedButton(
              onClick = { onSystemAction(GlobalSystemAction.BACK) },
              modifier = Modifier.weight(1f).height(48.dp).testTag("test_back_button"),
            ) { Text("Back") }
          }
          Spacer(modifier = Modifier.height(6.dp))
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(
              onClick = { onSystemAction(GlobalSystemAction.HOME) },
              modifier = Modifier.weight(1f).height(48.dp).testTag("test_home_button"),
            ) { Text("Home") }
            OutlinedButton(
              onClick = { onSystemAction(GlobalSystemAction.RECENTS) },
              modifier = Modifier.weight(1f).height(48.dp).testTag("test_recents_button"),
            ) { Text("Recents") }
          }
        }
      }

      // Stabilization Presets
      item {
        TelemetryCard {
          SectionHeader(
            title = "Stabilization Presets",
            subtitle = "Active: ${stab.preset.displayName} — ${stab.preset.summary}",
          )
          Spacer(modifier = Modifier.height(10.dp))
          val presets =
            listOf(
              StabilizationPreset.RESPONSIVE,
              StabilizationPreset.BALANCED,
              StabilizationPreset.STABLE,
              StabilizationPreset.PRECISION,
            )
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            presets.take(2).forEach { preset ->
              FilterChip(
                selected = stab.preset == preset,
                onClick = { onSelectPreset(preset) },
                label = { Text(preset.displayName) },
                modifier = Modifier.weight(1f).testTag("preset_${preset.name}"),
                colors =
                  FilterChipDefaults.filterChipColors(
                    selectedContainerColor = DeepTeal,
                    selectedLabelColor = ElectricCyan,
                  ),
              )
            }
          }
          Spacer(modifier = Modifier.height(6.dp))
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            presets.drop(2).forEach { preset ->
              FilterChip(
                selected = stab.preset == preset,
                onClick = { onSelectPreset(preset) },
                label = { Text(preset.displayName) },
                modifier = Modifier.weight(1f).testTag("preset_${preset.name}"),
                colors =
                  FilterChipDefaults.filterChipColors(
                    selectedContainerColor = DeepTeal,
                    selectedLabelColor = ElectricCyan,
                  ),
              )
            }
          }
        }
      }

      // Advanced Stabilization Tuning
      item {
        TelemetryCard {
          SectionHeader(
            title = "Movement & One Euro Stabilization",
            subtitle = "Fine-tune tremor rejection, dead zones, speed, and latency",
          )
          Spacer(modifier = Modifier.height(12.dp))
          SettingSliderRow(
            label = "Sensitivity",
            valueText = "${"%.2f".format(stab.sensitivity)}×",
            value = stab.sensitivity,
            valueRange = 0.3f..2.5f,
            onValueChange = { v -> onUpdateStabilization { it.copy(sensitivity = v) } },
            testTag = "stab_sensitivity_slider",
          )
          SettingSliderRow(
            label = "Cursor Speed",
            valueText = "${"%.2f".format(stab.cursorSpeed)}×",
            value = stab.cursorSpeed,
            valueRange = 0.3f..2.5f,
            onValueChange = { v -> onUpdateStabilization { it.copy(cursorSpeed = v) } },
            testTag = "stab_speed_slider",
          )
          SettingSliderRow(
            label = "Smoothing Strength",
            valueText = "${(stab.smoothingStrength * 100).toInt()}%",
            value = stab.smoothingStrength,
            valueRange = 0.0f..0.95f,
            onValueChange = { v -> onUpdateStabilization { it.copy(smoothingStrength = v) } },
            testTag = "stab_smoothing_slider",
          )
          SettingSliderRow(
            label = "Dead-Zone Size",
            valueText = "${"%.1f".format(stab.deadZonePx)} px",
            value = stab.deadZonePx,
            valueRange = 0.0f..18.0f,
            onValueChange = { v -> onUpdateStabilization { it.copy(deadZonePx = v) } },
            testTag = "stab_deadzone_slider",
          )
          SettingSliderRow(
            label = "Tremor Rejection",
            valueText = "${(stab.tremorRejectionStrength * 100).toInt()}%",
            value = stab.tremorRejectionStrength,
            valueRange = 0.0f..1.0f,
            onValueChange = { v -> onUpdateStabilization { it.copy(tremorRejectionStrength = v) } },
            testTag = "stab_tremor_slider",
          )
          SettingSliderRow(
            label = "Acceleration",
            valueText = "${(stab.acceleration * 100).toInt()}%",
            value = stab.acceleration,
            valueRange = 0.0f..1.0f,
            onValueChange = { v -> onUpdateStabilization { it.copy(acceleration = v) } },
            testTag = "stab_acceleration_slider",
          )
          SettingSliderRow(
            label = "Prediction Strength",
            valueText = "${(stab.predictionStrength * 100).toInt()}%",
            value = stab.predictionStrength,
            valueRange = 0.0f..0.6f,
            onValueChange = { v -> onUpdateStabilization { it.copy(predictionStrength = v) } },
            testTag = "stab_prediction_slider",
          )
          SettingSliderRow(
            label = "Max Speed Clamp",
            valueText = "${stab.maxSpeedPxPerFrame.toInt()} px/frame",
            value = stab.maxSpeedPxPerFrame,
            valueRange = 20f..180f,
            onValueChange = { v -> onUpdateStabilization { it.copy(maxSpeedPxPerFrame = v) } },
            testTag = "stab_max_speed_slider",
          )
        }
      }

      // Coordinate Mapping Calibration
      item {
        TelemetryCard {
          SectionHeader(
            title = "Coordinate Mapping & Offsets",
            subtitle = "Applies to normalized, screen_pixels, and custom_source inputs",
          )
          Spacer(modifier = Modifier.height(10.dp))
          SettingToggleRow(
            label = "Invert X Axis",
            checked = mapping.invertX,
            onCheckedChange = { c -> onUpdateMapping { it.copy(invertX = c) } },
            testTag = "mapping_invert_x_toggle",
          )
          SettingToggleRow(
            label = "Invert Y Axis",
            checked = mapping.invertY,
            onCheckedChange = { c -> onUpdateMapping { it.copy(invertY = c) } },
            testTag = "mapping_invert_y_toggle",
          )
          SettingSliderRow(
            label = "Scale X",
            valueText = "${"%.2f".format(mapping.scaleX)}×",
            value = mapping.scaleX,
            valueRange = 0.5f..2.0f,
            onValueChange = { v -> onUpdateMapping { it.copy(scaleX = v) } },
            testTag = "mapping_scale_x_slider",
          )
          SettingSliderRow(
            label = "Scale Y",
            valueText = "${"%.2f".format(mapping.scaleY)}×",
            value = mapping.scaleY,
            valueRange = 0.5f..2.0f,
            onValueChange = { v -> onUpdateMapping { it.copy(scaleY = v) } },
            testTag = "mapping_scale_y_slider",
          )
          SettingSliderRow(
            label = "Offset X",
            valueText = "${mapping.offsetX.toInt()} px",
            value = mapping.offsetX,
            valueRange = -200f..200f,
            onValueChange = { v -> onUpdateMapping { it.copy(offsetX = v) } },
            testTag = "mapping_offset_x_slider",
          )
          SettingSliderRow(
            label = "Offset Y",
            valueText = "${mapping.offsetY.toInt()} px",
            value = mapping.offsetY,
            valueRange = -200f..200f,
            onValueChange = { v -> onUpdateMapping { it.copy(offsetY = v) } },
            testTag = "mapping_offset_y_slider",
          )
        }
      }
    }
  }
}
