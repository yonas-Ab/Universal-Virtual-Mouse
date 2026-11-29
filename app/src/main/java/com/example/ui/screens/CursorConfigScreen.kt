package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.model.CoordinateMappingConfig
import com.example.core.model.CursorAppearanceConfig
import com.example.core.model.CursorStyle
import com.example.ui.MainUiState
import com.example.ui.components.SectionHeader
import com.example.ui.components.SettingSliderRow
import com.example.ui.components.SettingToggleRow
import com.example.ui.components.TelemetryCard
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurfaceHigh

private val CursorColorPalette =
  listOf(
    0xFF22D3EE to "Cyan",
    0xFF10B981 to "Emerald",
    0xFFF59E0B to "Amber",
    0xFFF43F5E to "Rose",
    0xFFA78BFA to "Violet",
    0xFFF8FAFC to "White",
  )

@Composable
fun CursorConfigScreen(
  uiState: MainUiState,
  onUpdateAppearance: ((CursorAppearanceConfig) -> CursorAppearanceConfig) -> Unit,
  onUpdateMapping: ((CoordinateMappingConfig) -> CoordinateMappingConfig) -> Unit,
  modifier: Modifier = Modifier,
) {
  val appearance = uiState.settings.appearance
  val mapping = uiState.settings.mapping

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.widthIn(max = 720.dp).fillMaxSize().testTag("cursor_lazy_column"),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      // Live Cursor Preview Card
      item {
        TelemetryCard {
          SectionHeader(
            title = "Live Cursor Preview",
            subtitle = "Real-time appearance preview (${appearance.style.displayName})",
          )
          Spacer(modifier = Modifier.height(12.dp))
          Box(
            modifier =
              Modifier
                .fillMaxWidth()
                .height(130.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(ObsidianBg),
          ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
              val cx = size.width * 0.55f
              val cy = size.height * 0.45f
              val cursorColor = Color(appearance.colorArgb).copy(alpha = appearance.opacity)
              val sz = appearance.sizeDp.dp.toPx()

              // Subtle coordinate grid
              val gridColor = Color(0xFF1E293B)
              for (i in 1..4) {
                val x = size.width * i / 5f
                drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
              }
              for (i in 1..2) {
                val y = size.height * i / 3f
                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
              }

              // Trail preview
              if (appearance.showTrail) {
                for (i in 1..5) {
                  val t = 1f - i / 6f
                  drawCircle(
                    color = cursorColor.copy(alpha = appearance.opacity * t * 0.4f),
                    radius = (sz * 0.14f) * t,
                    center = Offset(cx - i * 18f, cy + i * 7f),
                  )
                }
              }

              // Click ripple preview
              if (appearance.showClickAnimation) {
                drawCircle(
                  color = cursorColor.copy(alpha = 0.45f),
                  radius = sz * 0.9f,
                  center = Offset(cx, cy),
                  style = Stroke(width = 2.dp.toPx()),
                )
              }

              when (appearance.style) {
                CursorStyle.ARROW -> {
                  val path =
                    Path().apply {
                      moveTo(cx, cy)
                      lineTo(cx + sz * 0.72f, cy + sz * 0.52f)
                      lineTo(cx + sz * 0.36f, cy + sz * 0.58f)
                      lineTo(cx + sz * 0.52f, cy + sz * 0.96f)
                      lineTo(cx + sz * 0.34f, cy + sz * 1.03f)
                      lineTo(cx + sz * 0.18f, cy + sz * 0.64f)
                      lineTo(cx, cy + sz * 0.86f)
                      close()
                    }
                  drawPath(path, color = cursorColor)
                }
                CursorStyle.RING_RETICLE -> {
                  drawCircle(cursorColor, radius = sz * 0.55f, center = Offset(cx, cy), style = Stroke(width = 2.5.dp.toPx()))
                  drawCircle(cursorColor, radius = 3.dp.toPx(), center = Offset(cx, cy))
                }
                CursorStyle.CROSSHAIR -> {
                  val arm = sz * 0.6f
                  val gap = sz * 0.16f
                  val strokeW = 2.dp.toPx()
                  drawLine(cursorColor, Offset(cx - arm, cy), Offset(cx - gap, cy), strokeW, StrokeCap.Round)
                  drawLine(cursorColor, Offset(cx + gap, cy), Offset(cx + arm, cy), strokeW, StrokeCap.Round)
                  drawLine(cursorColor, Offset(cx, cy - arm), Offset(cx, cy - gap), strokeW, StrokeCap.Round)
                  drawLine(cursorColor, Offset(cx, cy + gap), Offset(cx, cy + arm), strokeW, StrokeCap.Round)
                  drawCircle(cursorColor, radius = 2.5.dp.toPx(), center = Offset(cx, cy))
                }
                CursorStyle.DOT -> {
                  drawCircle(cursorColor, radius = sz * 0.34f, center = Offset(cx, cy))
                }
              }
            }
          }
        }
      }

      // Style & Color
      item {
        TelemetryCard {
          SectionHeader(title = "Style & Color", subtitle = "Choose pointer geometry and tint")
          Spacer(modifier = Modifier.height(10.dp))
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CursorStyle.entries.take(2).forEach { style ->
              FilterChip(
                selected = appearance.style == style,
                onClick = { onUpdateAppearance { it.copy(style = style) } },
                label = { Text(style.displayName) },
                modifier = Modifier.weight(1f).testTag("cursor_style_${style.name}"),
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
            CursorStyle.entries.drop(2).forEach { style ->
              FilterChip(
                selected = appearance.style == style,
                onClick = { onUpdateAppearance { it.copy(style = style) } },
                label = { Text(style.displayName) },
                modifier = Modifier.weight(1f).testTag("cursor_style_${style.name}"),
                colors =
                  FilterChipDefaults.filterChipColors(
                    selectedContainerColor = DeepTeal,
                    selectedLabelColor = ElectricCyan,
                  ),
              )
            }
          }

          Spacer(modifier = Modifier.height(14.dp))
          Text("Pointer Color", style = MaterialTheme.typography.bodyLarge)
          Spacer(modifier = Modifier.height(8.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            CursorColorPalette.forEach { (argb, name) ->
              val selected = appearance.colorArgb == argb
              Box(
                modifier =
                  Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (selected) SlateSurfaceHigh else Color.Transparent)
                    .clickable { onUpdateAppearance { it.copy(colorArgb = argb) } }
                    .testTag("cursor_color_$name"),
                contentAlignment = Alignment.Center,
              ) {
                Box(
                  modifier =
                    Modifier
                      .size(30.dp)
                      .clip(CircleShape)
                      .background(Color(argb))
                      .then(
                        if (selected) Modifier.border(2.5.dp, Color.White, CircleShape) else Modifier
                      )
                )
              }
            }
          }
        }
      }

      // Dimensions & Behavior
      item {
        TelemetryCard {
          SectionHeader(title = "Sizing & Visual Effects")
          Spacer(modifier = Modifier.height(12.dp))
          SettingSliderRow(
            label = "Cursor Size",
            valueText = "${appearance.sizeDp.toInt()} dp",
            value = appearance.sizeDp,
            valueRange = 16f..56f,
            onValueChange = { v -> onUpdateAppearance { it.copy(sizeDp = v) } },
            testTag = "cursor_size_slider",
          )
          SettingSliderRow(
            label = "Cursor Opacity",
            valueText = "${(appearance.opacity * 100).toInt()}%",
            value = appearance.opacity,
            valueRange = 0.25f..1.0f,
            onValueChange = { v -> onUpdateAppearance { it.copy(opacity = v) } },
            testTag = "cursor_opacity_slider",
          )
          SettingSliderRow(
            label = "Trail Length",
            valueText = "${appearance.trailLength} pts",
            value = appearance.trailLength.toFloat(),
            valueRange = 3f..20f,
            onValueChange = { v -> onUpdateAppearance { it.copy(trailLength = v.toInt()) } },
            testTag = "cursor_trail_length_slider",
          )

          SettingToggleRow(
            label = "Cursor Visible",
            description = "Hide pointer visually while keeping input pipeline ready",
            checked = appearance.visible,
            onCheckedChange = { checked -> onUpdateAppearance { it.copy(visible = checked) } },
            testTag = "cursor_visible_toggle",
          )
          SettingToggleRow(
            label = "Cursor Trails",
            description = "Fixed ring-buffer trail for smooth motion tracking",
            checked = appearance.showTrail,
            onCheckedChange = { checked -> onUpdateAppearance { it.copy(showTrail = checked) } },
            testTag = "cursor_trail_toggle",
          )
          SettingToggleRow(
            label = "Click Ripple Animation",
            description = "Visual pulse ring on tap, double-click, and drag start",
            checked = appearance.showClickAnimation,
            onCheckedChange = { checked -> onUpdateAppearance { it.copy(showClickAnimation = checked) } },
            testTag = "cursor_click_anim_toggle",
          )
          SettingToggleRow(
            label = "Movement Vector Indicator",
            description = "Draw directional velocity vector during motion",
            checked = appearance.showMovementVector,
            onCheckedChange = { checked -> onUpdateAppearance { it.copy(showMovementVector = checked) } },
            testTag = "cursor_vector_toggle",
          )
          SettingToggleRow(
            label = "Floating Quick Emergency Pill",
            description = "Draggable Pause / Emergency Stop pill visible over other apps",
            checked = appearance.showEmergencyPill,
            onCheckedChange = { checked -> onUpdateAppearance { it.copy(showEmergencyPill = checked) } },
            testTag = "cursor_emergency_pill_toggle",
          )
          SettingToggleRow(
            label = "Clamp to Screen Boundaries",
            description = "Keep cursor inside visible screen margins",
            checked = mapping.clampToBoundaries,
            onCheckedChange = { checked -> onUpdateMapping { it.copy(clampToBoundaries = checked) } },
            testTag = "cursor_clamp_toggle",
          )
        }
      }
    }
  }
}
