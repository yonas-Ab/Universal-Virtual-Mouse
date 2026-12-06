package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.MainUiState
import com.example.ui.components.SectionHeader
import com.example.ui.components.SettingToggleRow
import com.example.ui.components.StatusPill
import com.example.ui.components.TelemetryCard
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceHigh
import com.example.ui.theme.TextSecondary

@Composable
fun SettingsScreen(
  uiState: MainUiState,
  onSetLowMemoryMode: (Boolean) -> Unit,
  onRefreshDiagnostics: () -> Unit,
  onOpenCameraSettings: () -> Unit,
  onOpenApiSettings: () -> Unit,
  onOpenCursorSettings: () -> Unit,
  onOpenCalibration: () -> Unit,
  onOpenProfiles: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val diag = uiState.diagnostics

  val notificationLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestPermission(),
      onResult = { onRefreshDiagnostics() },
    )
  val cameraLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestPermission(),
      onResult = { onRefreshDiagnostics() },
    )

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.widthIn(max = 720.dp).fillMaxSize().testTag("settings_lazy_column"),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Settings Header
      item {
        TelemetryCard {
          SectionHeader(
            title = "Settings & Permissions",
            subtitle = "Manage system permissions, Hand & API mouse options, cursor styling, and diagnostics",
          )
        }
      }

      // Section 1: Permissions
      item {
        SectionHeader(
          title = "Permissions & System Access",
          subtitle = "Grant required Android access so Universal Virtual Mouse can draw and tap safely",
        )
      }

      item {
        TelemetryCard {
          PermissionRow(
            title = "1. Display Over Other Apps",
            explanation = "Required to render the floating cursor and camera window above other apps.",
            granted = diag.overlayPermitted,
            buttonLabel = if (diag.overlayPermitted) "Manage" else "Grant Overlay",
            testTag = "perm_overlay_button",
            onClick = {
              val intent =
                Intent(
                  Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                  Uri.parse("package:${context.packageName}"),
                )
              context.startActivity(intent)
            },
          )
        }
      }

      item {
        TelemetryCard {
          PermissionRow(
            title = "2. Accessibility Service",
            explanation = "Required to dispatch tap, double-tap, long-press, drag, scroll, Back, Home, and Recents gestures. Never reads passwords or scrapes text.\n\nAndroid 13+ APK tip: if greyed out as 'Restricted setting', tap 'Open App Info' → ⋮ → 'Allow restricted settings'.",
            granted = diag.accessibilityEnabled,
            buttonLabel = if (diag.accessibilityEnabled) "Settings" else "Enable Service",
            testTag = "perm_accessibility_button",
            onClick = {
              context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            },
            secondaryButtonLabel = if (!diag.accessibilityEnabled) "Open App Info" else null,
            secondaryTestTag = "perm_app_info_button",
            onSecondaryClick = {
              val intent =
                Intent(
                  Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                  Uri.parse("package:${context.packageName}"),
                )
              context.startActivity(intent)
            },
          )
        }
      }

      item {
        TelemetryCard {
          PermissionRow(
            title = "3. Notifications (Android 13+)",
            explanation = "Displays ongoing status with Pause and Emergency Stop actions.",
            granted = diag.notificationPermitted,
            buttonLabel = if (diag.notificationPermitted) "Granted" else "Allow Notifications",
            testTag = "perm_notification_button",
            onClick = {
              if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !diag.notificationPermitted) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
              } else {
                val intent =
                  Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                  }
                context.startActivity(intent)
              }
            },
          )
        }
      }

      item {
        TelemetryCard {
          PermissionRow(
            title = "4. Camera (Hand-Controlled Mouse)",
            explanation = "Processed strictly in memory on-device — never recorded or uploaded.",
            granted = diag.cameraPermitted,
            buttonLabel = if (diag.cameraPermitted) "Granted" else "Allow Camera",
            testTag = "perm_camera_button",
            onClick = {
              if (!diag.cameraPermitted) {
                cameraLauncher.launch(Manifest.permission.CAMERA)
              } else {
                val intent =
                  Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:${context.packageName}"),
                  )
                context.startActivity(intent)
              }
            },
          )
        }
      }

      // Section 2: Mouse & Input Configuration Pages
      item {
        SectionHeader(
          title = "Mouse & Input Configuration",
          subtitle = "Configure Hand tracking, API server, cursor appearance, and calibration",
        )
      }

      item {
        SettingsNavCard(
          title = "Hand-Controlled Mouse Settings",
          subtitle = "Lens (${uiState.settings.handTrackingConfig.lensFacing.displayName}), ${uiState.settings.handTrackingConfig.resolutionPreset.width}×${uiState.settings.handTrackingConfig.resolutionPreset.height}, skin calibration & gestures",
          icon = Icons.Filled.Videocam,
          testTag = "settings_nav_camera",
          onClick = onOpenCameraSettings,
        )
      }

      item {
        SettingsNavCard(
          title = "API Mouse Settings",
          subtitle = "HTTP/WebSocket port ${uiState.settings.networkConfig.httpWsPort}, bind mode, token & allowlist",
          icon = Icons.Filled.Hub,
          testTag = "settings_nav_external",
          onClick = onOpenApiSettings,
        )
      }

      item {
        SettingsNavCard(
          title = "Cursor Appearance & Mapping",
          subtitle = "Size, style (${uiState.settings.appearance.style.displayName}), speed, deadzone & aspect mapping",
          icon = Icons.Filled.Mouse,
          testTag = "settings_nav_cursor",
          onClick = onOpenCursorSettings,
        )
      }

      item {
        SettingsNavCard(
          title = "Trackpad, Calibration & Stabilization",
          subtitle = "Test gestures manually and tune One Euro filter smoothing (${uiState.settings.stabilization.preset.displayName})",
          icon = Icons.Filled.Tune,
          testTag = "settings_nav_calibration",
          onClick = onOpenCalibration,
        )
      }

      item {
        SettingsNavCard(
          title = "Profiles & Config Backup",
          subtitle = "Switch or save profiles and export/import JSON configuration",
          icon = Icons.Filled.ViewModule,
          testTag = "settings_nav_profiles",
          onClick = onOpenProfiles,
        )
      }

      // Section 3: Performance & Diagnostics
      item {
        TelemetryCard {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            SectionHeader(
              title = "Hardware & Pipeline Diagnostics",
              subtitle = "Low-overhead telemetry",
              modifier = Modifier.weight(1f),
            )
            OutlinedButton(
              onClick = onRefreshDiagnostics,
              modifier = Modifier.testTag("refresh_diagnostics_button"),
            ) {
              Text("Refresh")
            }
          }

          Spacer(modifier = Modifier.height(10.dp))
          DiagLine("System RAM Used / Total", "${diag.usedRamMb} MB / ${diag.totalRamMb} MB (Free: ${diag.availableRamMb} MB)")
          DiagLine("App Process PSS", "${diag.appPssMb} MB (OS Low-Memory Flag: ${diag.lowMemoryOsFlag})")
          DiagLine("Display Geometry", "${diag.screenWidthPx} × ${diag.screenHeightPx} px @ ${diag.screenDensityDpi} dpi")
          DiagLine("Cursor Position", "(${diag.cursorX.toInt()}, ${diag.cursorY.toInt()}) • Raw (${diag.rawInputX.toInt()}, ${diag.rawInputY.toInt()})")
          DiagLine("Pipeline Latency", "${diag.processingLatencyUs} µs • Input Rate: ${"%.1f".format(diag.inputHz)} Hz")
          DiagLine("Dropped Commands", "${diag.droppedCommands} • Cursor FGS: ${diag.foregroundServiceRunning} • Camera FGS: ${diag.cameraServiceRunning}")
          DiagLine("Last Gesture Result", "${diag.lastInteraction.actionName}: ${diag.lastInteraction.detail}")

          Spacer(modifier = Modifier.height(10.dp))
          SettingToggleRow(
            label = "Low-Memory Mode (4 GB Go Devices)",
            description = "Disables cursor trail, movement vector, and click ripple animations to minimize allocations",
            checked = uiState.settings.lowMemoryMode,
            onCheckedChange = onSetLowMemoryMode,
            testTag = "low_memory_mode_toggle",
          )
        }
      }

      // Honest Android Limitations Card
      item {
        TelemetryCard(borderColor = AmberWarning.copy(alpha = 0.5f)) {
          SectionHeader(
            title = "Android API Limitations",
            subtitle = "Important behavior on Android 13 / HiOS Go Edition",
          )
          Spacer(modifier = Modifier.height(8.dp))
          Text(
            text =
              "• Android blocks synthetic Accessibility gestures over lock screens, biometric prompts, runtime permission dialogs, and FLAG_SECURE windows.\n" +
                "• Live multi-step Drag & Drop uses API 26+ stroke continuation; Android 7.x falls back to single-stroke swipe on Drop.\n" +
                "• On HiOS 13 Go Edition, disabling battery optimization for Virtual Mouse may be needed if the OS terminates background services under heavy RAM pressure.",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
          )
        }
      }
    }
  }
}

@Composable
private fun SettingsNavCard(
  title: String,
  subtitle: String,
  icon: ImageVector,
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
    colors = CardDefaults.cardColors(containerColor = SlateSurface),
    border = BorderStroke(1.dp, SlateBorder),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
        modifier =
          Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(SlateSurfaceHigh),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = icon,
          contentDescription = title,
          tint = ElectricCyan,
          modifier = Modifier.size(22.dp),
        )
      }
      Spacer(modifier = Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Medium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodyMedium,
          color = TextSecondary,
        )
      }
      Icon(
        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = "Open $title",
        tint = TextSecondary,
      )
    }
  }
}

@Composable
private fun PermissionRow(
  title: String,
  explanation: String,
  granted: Boolean,
  buttonLabel: String,
  testTag: String,
  onClick: () -> Unit,
  secondaryButtonLabel: String? = null,
  secondaryTestTag: String? = null,
  onSecondaryClick: (() -> Unit)? = null,
) {
  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
      StatusPill(
        label = if (granted) "GRANTED" else "REQUIRED",
        color = if (granted) EmeraldActive else AmberWarning,
      )
    }
    Spacer(modifier = Modifier.height(4.dp))
    Text(explanation, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
    Spacer(modifier = Modifier.height(8.dp))
    Button(
      onClick = onClick,
      modifier = Modifier.fillMaxWidth().height(48.dp).testTag(testTag),
    ) {
      Text(buttonLabel)
    }
    if (secondaryButtonLabel != null && onSecondaryClick != null) {
      Spacer(modifier = Modifier.height(6.dp))
      OutlinedButton(
        onClick = onSecondaryClick,
        modifier =
          Modifier
            .fillMaxWidth()
            .height(48.dp)
            .let { if (secondaryTestTag != null) it.testTag(secondaryTestTag) else it },
      ) {
        Text(secondaryButtonLabel)
      }
    }
  }
}

@Composable
private fun DiagLine(label: String, value: String) {
  Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = ElectricCyan)
    Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
  }
}
