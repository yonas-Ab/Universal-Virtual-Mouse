package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.CursorEngineState
import com.example.ui.AppErrorItem
import com.example.ui.AppErrorSeverity
import com.example.ui.MainUiState
import com.example.ui.MouseControlMode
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
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceHigh
import com.example.ui.theme.TextSecondary

@Composable
fun DashboardScreen(
  uiState: MainUiState,
  onSelectMode: (MouseControlMode) -> Unit,
  onReportModeError: (String) -> Unit,
  onDismissModeError: () -> Unit,
  onTogglePause: () -> Unit,
  onEmergencyStop: () -> Unit,
  onOpenSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val diag = uiState.diagnostics
  val activeMode = uiState.activeControlMode
  val isRunning =
    diag.engineState == CursorEngineState.ACTIVE || diag.engineState == CursorEngineState.PAUSED

  val cameraPermissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestPermission(),
      onResult = { granted ->
        if (granted) {
          onSelectMode(MouseControlMode.HAND_CAMERA)
        } else {
          onReportModeError("Camera permission denied. Enable Camera permission in Settings to use Hand-Controlled Mouse.")
        }
      },
    )

  val modeColor =
    when (activeMode) {
      MouseControlMode.HAND_CAMERA -> EmeraldActive
      MouseControlMode.EXTERNAL_API -> ElectricCyan
      MouseControlMode.NONE -> TextSecondary
    }

  val errorCount = uiState.activeErrors.count { it.severity == AppErrorSeverity.ERROR }

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.widthIn(max = 720.dp).fillMaxSize().testTag("dashboard_lazy_column"),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Compact Status Banner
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
            contentDescription = "Universal Virtual Mouse status banner",
            modifier = Modifier.fillMaxWidth().height(152.dp),
            contentScale = ContentScale.Crop,
          )
          Box(
            modifier =
              Modifier
                .matchParentSize()
                .background(
                  Brush.horizontalGradient(
                    colors = listOf(ObsidianBg.copy(alpha = 0.94f), ObsidianBg.copy(alpha = 0.58f))
                  )
                )
          )
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              StatusPill(
                label =
                  when (activeMode) {
                    MouseControlMode.HAND_CAMERA -> "HAND MOUSE ACTIVE"
                    MouseControlMode.EXTERNAL_API -> "API MOUSE ACTIVE"
                    MouseControlMode.NONE -> "OFF / IDLE"
                  },
                color = modeColor,
              )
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
              text =
                when (activeMode) {
                  MouseControlMode.HAND_CAMERA ->
                    "Camera tracking at ${uiState.cameraState.lastDetection.activeFps.toInt()} fps • Gesture: ${uiState.cameraState.activeGestureLabel}"
                  MouseControlMode.EXTERNAL_API -> {
                    val host =
                      uiState.networkState.reachableIps.firstOrNull { it != "127.0.0.1" }
                        ?: uiState.networkState.reachableIps.firstOrNull()
                        ?: "127.0.0.1"
                    "Listening on $host:${uiState.networkState.httpWsPort} • ${uiState.networkState.activeClients.size} client(s)"
                  }
                  MouseControlMode.NONE -> "Choose Hand-Controlled Mouse, API Mouse, or Nothing (Off)"
                },
              style = MaterialTheme.typography.bodyMedium,
              color = TextSecondary,
            )
          }
        }
      }

      // Section Title: Choose Mode
      item {
        SectionHeader(
          title = "Select Mouse Mode",
          subtitle = "Only one control source runs at a time for low RAM & CPU usage",
        )
      }

      // Option 1: Hand-Controlled Mouse
      item {
        ModeOptionCard(
          title = MouseControlMode.HAND_CAMERA.title,
          subtitle = MouseControlMode.HAND_CAMERA.subtitle,
          icon = Icons.Filled.Videocam,
          selected = activeMode == MouseControlMode.HAND_CAMERA,
          accentColor = EmeraldActive,
          badgeText =
            if (activeMode == MouseControlMode.HAND_CAMERA) {
              "${uiState.cameraState.lastDetection.activeFps.toInt()} FPS"
            } else if (!diag.cameraPermitted) {
              "CAM PERM NEEDED"
            } else {
              null
            },
          testTag = "mode_hand_button",
          onClick = {
            if (!diag.cameraPermitted && diag.overlayPermitted) {
              cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            } else {
              onSelectMode(MouseControlMode.HAND_CAMERA)
            }
          },
        )
      }

      // Option 2: API Mouse
      item {
        ModeOptionCard(
          title = MouseControlMode.EXTERNAL_API.title,
          subtitle = MouseControlMode.EXTERNAL_API.subtitle,
          icon = Icons.Filled.Hub,
          selected = activeMode == MouseControlMode.EXTERNAL_API,
          accentColor = ElectricCyan,
          badgeText =
            if (activeMode == MouseControlMode.EXTERNAL_API) {
              ":${uiState.networkState.httpWsPort}"
            } else {
              null
            },
          testTag = "mode_api_button",
          onClick = { onSelectMode(MouseControlMode.EXTERNAL_API) },
        )
      }

      // Option 3: Nothing (Off)
      item {
        ModeOptionCard(
          title = MouseControlMode.NONE.title,
          subtitle = MouseControlMode.NONE.subtitle,
          icon = Icons.Filled.PowerSettingsNew,
          selected = activeMode == MouseControlMode.NONE && !isRunning,
          accentColor = TextSecondary,
          badgeText = if (activeMode == MouseControlMode.NONE && !isRunning) "OFF" else null,
          testTag = "mode_nothing_button",
          onClick = { onSelectMode(MouseControlMode.NONE) },
        )
      }

      // Quick Pause / Emergency Stop while running
      if (isRunning) {
        item {
          TelemetryCard(borderColor = CrimsonStop.copy(alpha = 0.45f)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              OutlinedButton(
                onClick = onTogglePause,
                modifier = Modifier.weight(1f).height(48.dp).testTag("dashboard_pause_resume_button"),
              ) {
                Icon(
                  imageVector =
                    if (diag.engineState == CursorEngineState.PAUSED) Icons.Filled.PlayArrow
                    else Icons.Filled.Pause,
                  contentDescription = null,
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (diag.engineState == CursorEngineState.PAUSED) "Resume" else "Pause")
              }

              Button(
                onClick = onEmergencyStop,
                modifier = Modifier.weight(1f).height(48.dp).testTag("dashboard_emergency_stop_button"),
                colors = ButtonDefaults.buttonColors(containerColor = CrimsonStop, contentColor = Color.White),
              ) {
                Icon(Icons.Filled.Block, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("STOP ALL", fontWeight = FontWeight.Bold)
              }
            }
          }
        }
      }

      // Errors & Alerts Header
      item {
        SectionHeader(
          title =
            if (uiState.activeErrors.isEmpty()) "System Errors"
            else if (errorCount > 0) "Errors & Alerts ($errorCount error${if (errorCount == 1) "" else "s"})"
            else "Alerts & Setup Warnings (${uiState.activeErrors.size})",
          subtitle = "Live permission, camera, network, and gesture errors",
        )
      }

      if (uiState.activeErrors.isEmpty()) {
        item {
          TelemetryCard(
            borderColor = EmeraldActive.copy(alpha = 0.5f),
            modifier = Modifier.testTag("errors_clear_card"),
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = "No errors",
                tint = EmeraldActive,
                modifier = Modifier.size(22.dp),
              )
              Spacer(modifier = Modifier.width(10.dp))
              Column {
                Text(
                  text = "No Errors — Ready",
                  style = MaterialTheme.typography.titleMedium,
                  color = EmeraldActive,
                )
                Text(
                  text = "Overlay, Accessibility, Camera, and network runtime checks are healthy.",
                  style = MaterialTheme.typography.bodyMedium,
                  color = TextSecondary,
                )
              }
            }
          }
        }
      } else {
        items(uiState.activeErrors, key = { it.id }) { errorItem ->
          ErrorAlertCard(
            errorItem = errorItem,
            onOpenSettings = onOpenSettings,
            onDismiss = if (errorItem.id == "mode_error") onDismissModeError else null,
          )
        }
      }

      // Settings Shortcut Card
      item {
        TelemetryCard {
          OutlinedButton(
            onClick = onOpenSettings,
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("dashboard_open_settings_button"),
          ) {
            Icon(Icons.Filled.Settings, contentDescription = null, tint = ElectricCyan)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Permissions, Camera, API & Cursor Settings")
          }
        }
      }
    }
  }
}

@Composable
private fun ModeOptionCard(
  title: String,
  subtitle: String,
  icon: ImageVector,
  selected: Boolean,
  accentColor: Color,
  badgeText: String?,
  testTag: String,
  onClick: () -> Unit,
) {
  Card(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .clickable(role = Role.Button, onClick = onClick)
        .testTag(testTag),
    shape = RoundedCornerShape(16.dp),
    colors =
      CardDefaults.cardColors(
        containerColor = if (selected) DeepTeal.copy(alpha = 0.72f) else SlateSurface,
      ),
    border =
      BorderStroke(
        width = if (selected) 2.dp else 1.dp,
        color = if (selected) accentColor else SlateBorder,
      ),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
        modifier =
          Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) accentColor.copy(alpha = 0.18f) else SlateSurfaceHigh),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = icon,
          contentDescription = title,
          tint = if (selected) accentColor else TextSecondary,
          modifier = Modifier.size(24.dp),
        )
      }
      Spacer(modifier = Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
          )
          if (badgeText != null) {
            StatusPill(label = badgeText, color = if (selected) accentColor else AmberWarning)
          }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodyMedium,
          color = TextSecondary,
        )
      }
    }
  }
}

@Composable
private fun ErrorAlertCard(
  errorItem: AppErrorItem,
  onOpenSettings: () -> Unit,
  onDismiss: (() -> Unit)? = null,
) {
  val isError = errorItem.severity == AppErrorSeverity.ERROR
  val accent = if (isError) CrimsonStop else AmberWarning

  TelemetryCard(
    borderColor = accent.copy(alpha = 0.65f),
    modifier = Modifier.testTag("error_card_${errorItem.id}"),
  ) {
    Row(verticalAlignment = Alignment.Top) {
      Icon(
        imageVector = if (isError) Icons.Filled.ErrorOutline else Icons.Filled.Warning,
        contentDescription = errorItem.title,
        tint = accent,
        modifier = Modifier.size(22.dp),
      )
      Spacer(modifier = Modifier.width(10.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = errorItem.title,
          style = MaterialTheme.typography.titleMedium,
          color = accent,
          fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = errorItem.message,
          style = MaterialTheme.typography.bodyMedium,
          color = TextSecondary,
        )
      }
      if (onDismiss != null) {
        IconButton(
          onClick = onDismiss,
          modifier = Modifier.size(48.dp).testTag("dismiss_error_${errorItem.id}"),
        ) {
          Icon(
            imageVector = Icons.Filled.Close,
            contentDescription = "Dismiss error",
            tint = TextSecondary,
          )
        }
      }
    }
    if (errorItem.fixInSettings) {
      Spacer(modifier = Modifier.height(8.dp))
      OutlinedButton(
        onClick = onOpenSettings,
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("fix_in_settings_${errorItem.id}"),
      ) {
        Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Open Settings")
      }
    }
  }
}
