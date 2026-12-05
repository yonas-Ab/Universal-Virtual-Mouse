package com.example.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TouchApp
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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.CursorEngineState
import com.example.ui.MainUiState
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TelemetryCard
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CrimsonStop
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.SlateSurfaceHigh
import com.example.ui.theme.TextSecondary

@Composable
fun DashboardScreen(
  uiState: MainUiState,
  onStartCursor: () -> Unit,
  onStopCursor: () -> Unit,
  onTogglePause: () -> Unit,
  onEmergencyStop: () -> Unit,
  onSelectProfile: (com.example.core.model.CursorProfile) -> Unit,
  onOpenCalibration: () -> Unit,
  onOpenCamera: () -> Unit,
  onOpenPermissions: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val diag = uiState.diagnostics
  val stateColor =
    when (diag.engineState) {
      CursorEngineState.ACTIVE -> EmeraldActive
      CursorEngineState.PAUSED -> AmberWarning
      CursorEngineState.EMERGENCY_STOPPED -> CrimsonStop
      CursorEngineState.STOPPED -> TextSecondary
    }

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.widthIn(max = 720.dp).fillMaxSize().testTag("dashboard_lazy_column"),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      // Hero Banner Card
      item {
        Box(
          modifier =
            Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(20.dp))
              .background(SlateSurfaceHigh)
        ) {
          Image(
            painter = painterResource(id = R.drawable.img_hero_banner),
            contentDescription = "Universal Virtual Mouse telemetry banner",
            modifier = Modifier.fillMaxWidth().height(176.dp),
            contentScale = ContentScale.Crop,
          )
          Box(
            modifier =
              Modifier
                .matchParentSize()
                .background(
                  Brush.horizontalGradient(
                    colors = listOf(ObsidianBg.copy(alpha = 0.94f), ObsidianBg.copy(alpha = 0.55f))
                  )
                )
          )
          Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              StatusPill(label = diag.engineState.name, color = stateColor)
              Text(
                text = "XY ${diag.cursorX.toInt()}, ${diag.cursorY.toInt()}",
                style = MaterialTheme.typography.labelSmall,
                color = ElectricCyan,
              )
            }
            Text(
              text = "Universal Virtual Mouse",
              style = MaterialTheme.typography.headlineMedium,
              color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
              text = "Offline-first floating cursor & Accessibility gesture engine",
              style = MaterialTheme.typography.bodyMedium,
              color = TextSecondary,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              StatusPill(
                label = if (diag.overlayPermitted) "OVERLAY OK" else "OVERLAY NEEDED",
                color = if (diag.overlayPermitted) EmeraldActive else AmberWarning,
              )
              StatusPill(
                label = if (diag.accessibilityEnabled) "ACCESSIBILITY OK" else "ACCESSIBILITY OFF",
                color = if (diag.accessibilityEnabled) EmeraldActive else AmberWarning,
              )
              if (uiState.networkState.isRunning) {
                StatusPill(
                  label = "API :${uiState.networkState.httpWsPort} (${uiState.networkState.activeClients.size})",
                  color = ElectricCyan,
                )
              }
              if (uiState.cameraState.isCameraRunning) {
                StatusPill(
                  label = "CAM ${uiState.cameraState.lastDetection.activeFps.toInt()}fps",
                  color = EmeraldActive,
                )
              }
            }
          }
        }
      }

      // Permission prompt banner when incomplete
      if (!diag.overlayPermitted || !diag.accessibilityEnabled) {
        item {
          TelemetryCard(borderColor = AmberWarning.copy(alpha = 0.55f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = "Permissions required",
                tint = AmberWarning,
                modifier = Modifier.size(22.dp),
              )
              Spacer(modifier = Modifier.width(10.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Setup Required for System-Wide Control",
                  style = MaterialTheme.typography.titleMedium,
                )
                Text(
                  text = "Enable Display Over Other Apps to render the cursor and Accessibility Service to dispatch clicks and scrolls.",
                  style = MaterialTheme.typography.bodyMedium,
                  color = TextSecondary,
                )
              }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Button(
              onClick = onOpenPermissions,
              modifier = Modifier.fillMaxWidth().height(48.dp).testTag("dashboard_fix_permissions_button"),
            ) {
              Icon(Icons.Filled.Security, contentDescription = null)
              Spacer(modifier = Modifier.width(8.dp))
              Text("Review & Grant Permissions")
            }
          }
        }
      }

      // Primary Cursor Control Deck
      item {
        TelemetryCard {
          SectionHeader(
            title = "Cursor Control Deck",
            subtitle = "Start, pause, or immediately halt floating cursor & touch gestures",
          )
          Spacer(modifier = Modifier.height(12.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            val isRunning =
              diag.engineState == CursorEngineState.ACTIVE || diag.engineState == CursorEngineState.PAUSED
            Button(
              onClick = if (isRunning) onStopCursor else onStartCursor,
              modifier = Modifier.weight(1f).height(50.dp).testTag("dashboard_start_stop_button"),
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = if (isRunning) SlateSurfaceHigh else ElectricCyan,
                  contentColor = if (isRunning) MaterialTheme.colorScheme.onSurface else ObsidianBg,
                ),
            ) {
              Icon(
                imageVector = if (isRunning) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                contentDescription = null,
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(if (isRunning) "Stop" else "Start Cursor", fontWeight = FontWeight.SemiBold)
            }

            OutlinedButton(
              onClick = onTogglePause,
              enabled = isRunning,
              modifier = Modifier.weight(1f).height(50.dp).testTag("dashboard_pause_resume_button"),
            ) {
              Icon(
                imageVector = if (diag.engineState == CursorEngineState.PAUSED) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                contentDescription = null,
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(if (diag.engineState == CursorEngineState.PAUSED) "Resume" else "Pause")
            }
          }

          Spacer(modifier = Modifier.height(10.dp))

          Button(
            onClick = onEmergencyStop,
            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("dashboard_emergency_stop_button"),
            colors = ButtonDefaults.buttonColors(containerColor = CrimsonStop, contentColor = Color.White),
          ) {
            Icon(Icons.Filled.Block, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("EMERGENCY STOP", fontWeight = FontWeight.Bold)
          }

          Spacer(modifier = Modifier.height(10.dp))
          OutlinedButton(
            onClick = onOpenCalibration,
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("dashboard_open_tester_button"),
          ) {
            Icon(Icons.Filled.TouchApp, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Open Interactive Trackpad & Action Tester")
          }
        }
      }

      // Camera Hand Tracking Quick Card
      item {
        TelemetryCard {
          SectionHeader(
            title = "Camera Hand Tracking (Phases 3–4)",
            subtitle =
              if (uiState.cameraState.isCameraRunning)
                "Active at ${uiState.cameraState.lastDetection.activeFps.toInt()} fps • ${uiState.cameraState.activeGestureLabel}"
              else "Floating resizable camera window with on-device pinch, drag & pause gestures",
          )
          Spacer(modifier = Modifier.height(10.dp))
          OutlinedButton(
            onClick = onOpenCamera,
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("dashboard_open_camera_button"),
          ) {
            Icon(Icons.Filled.Videocam, contentDescription = null, tint = ElectricCyan)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Open Camera Hand Tracking")
          }
        }
      }

      // Live Telemetry Summary
      item {
        TelemetryCard {
          SectionHeader(title = "Live System Telemetry", subtitle = "Real-time pipeline metrics")
          Spacer(modifier = Modifier.height(12.dp))
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricBox(
              label = "INPUT SOURCE",
              value = uiState.inputSources.firstOrNull { it.id == uiState.activeInputSourceId }?.displayName ?: "Trackpad",
              modifier = Modifier.weight(1f),
            )
            MetricBox(
              label = "LATENCY / HZ",
              value = "${diag.processingLatencyUs} µs • ${"%.0f".format(diag.inputHz)} Hz",
              modifier = Modifier.weight(1f),
            )
          }
          Spacer(modifier = Modifier.height(10.dp))
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricBox(
              label = "APP / FREE RAM",
              value = "${diag.appPssMb} MB / ${diag.availableRamMb} MB",
              modifier = Modifier.weight(1f),
            )
            MetricBox(
              label = "LAST GESTURE",
              value = "${diag.lastInteraction.actionName} (${if (diag.lastInteraction.succeeded) "OK" else "FAIL"})",
              modifier = Modifier.weight(1f),
            )
          }
        }
      }

      // Quick Profile Strip
      item {
        TelemetryCard {
          SectionHeader(
            title = "Quick Profile Switcher",
            subtitle = "Applies appearance, One Euro filter, and coordinate mapping",
          )
          Spacer(modifier = Modifier.height(10.dp))
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            uiState.settings.profiles.chunked(2).forEach { rowProfiles ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                rowProfiles.forEach { profile ->
                  val selected = profile.id == uiState.settings.activeProfileId
                  FilterChip(
                    selected = selected,
                    onClick = { onSelectProfile(profile) },
                    label = { Text(profile.name, maxLines = 1) },
                    modifier = Modifier.weight(1f).testTag("profile_chip_${profile.id}"),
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
        }
      }

      // Honest Phase Roadmap
      item {
        TelemetryCard(borderColor = SlateBorder) {
          SectionHeader(
            title = "Architecture Implementation Status",
            subtitle = "Staged build progress (zero mock placeholders)",
          )
          Spacer(modifier = Modifier.height(10.dp))
          PhaseRow("Phase 1: Core Virtual Cursor, Accessibility, Profiles & Stabilization", true)
          PhaseRow("Phase 2: Local HTTP / WebSocket / UDP External Control API", true)
          PhaseRow("Phases 3–4: CameraX Floating Window & Hand-Tracking Model", true)
          PhaseRow("Phases 5–7: SAF Model Manager, Checksums & T606 Benchmarking", false)
        }
      }
    }
  }
}

@Composable
private fun MetricBox(
  label: String,
  value: String,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier =
      modifier
        .clip(RoundedCornerShape(12.dp))
        .background(SlateSurfaceHigh)
        .padding(12.dp),
  ) {
    Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
    Spacer(modifier = Modifier.height(4.dp))
    Text(
      text = value,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurface,
      fontWeight = FontWeight.Medium,
    )
  }
}

@Composable
private fun PhaseRow(text: String, complete: Boolean) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = if (complete) Icons.Filled.CheckCircle else Icons.Filled.Pause,
      contentDescription = null,
      tint = if (complete) EmeraldActive else TextSecondary,
      modifier = Modifier.size(16.dp),
    )
    Spacer(modifier = Modifier.width(8.dp))
    Text(
      text = text,
      style = MaterialTheme.typography.bodyMedium,
      color = if (complete) MaterialTheme.colorScheme.onSurface else TextSecondary,
    )
  }
}
