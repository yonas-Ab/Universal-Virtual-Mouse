package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.model.CursorProfile
import com.example.core.model.InputSourceConnectionState
import com.example.ui.MainUiState
import com.example.ui.components.SectionHeader
import com.example.ui.components.SettingSliderRow
import com.example.ui.components.StatusPill
import com.example.ui.components.TelemetryCard
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.TextSecondary

@Composable
fun ProfilesAndInputsScreen(
  uiState: MainUiState,
  onSelectInputSource: (String) -> Unit,
  onSetWatchdogTimeout: (Long) -> Unit,
  onApplyProfile: (CursorProfile) -> Unit,
  onSaveCustomProfile: (String, String) -> Unit,
  onDeleteCustomProfile: (String) -> Unit,
  onExportSettings: (Uri) -> Unit,
  onImportSettings: (Uri) -> Unit,
  onOpenCamera: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  var showCreateDialog by remember { mutableStateOf(false) }

  val exportLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.CreateDocument("application/json"),
      onResult = { uri -> uri?.let(onExportSettings) },
    )
  val importLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.OpenDocument(),
      onResult = { uri -> uri?.let(onImportSettings) },
    )

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.widthIn(max = 720.dp).fillMaxSize().testTag("profiles_lazy_column"),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      // Input Source Arbitration
      item {
        TelemetryCard {
          SectionHeader(
            title = "Input Source Manager",
            subtitle = "Single active source enforced to prevent conflicting cursor commands",
          )
          Spacer(modifier = Modifier.height(10.dp))
          uiState.inputSources.forEach { source ->
            val isActive = source.id == uiState.activeInputSourceId
            val statusColor =
              when (source.state) {
                InputSourceConnectionState.ACTIVE -> EmeraldActive
                InputSourceConnectionState.PAUSED -> AmberWarning
                InputSourceConnectionState.IDLE -> ElectricCyan
                InputSourceConnectionState.PLANNED_NEXT_PHASE -> TextSecondary
                InputSourceConnectionState.ERROR -> AmberWarning
              }
            TelemetryCard(
              borderColor = if (isActive) ElectricCyan.copy(alpha = 0.6f) else SlateBorder,
              modifier = Modifier.padding(vertical = 4.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                  Text(source.displayName, style = MaterialTheme.typography.titleMedium)
                  Text(source.description, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                  Spacer(modifier = Modifier.height(4.dp))
                  Text(
                    text =
                      if (source.isImplemented)
                        "Last: (${"%.2f".format(source.lastX)}, ${"%.2f".format(source.lastY)}) • ${"%.0f".format(source.updateHz)} Hz • ${source.lastMessage}"
                      else source.lastMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                  )
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  StatusPill(
                    label = if (isActive) "SELECTED" else source.state.name.replace('_', ' '),
                    color = statusColor,
                  )
                  if (source.isImplemented && !isActive) {
                    OutlinedButton(onClick = { onSelectInputSource(source.id) }) {
                      Text("Activate")
                    }
                  }
                  if (source.id == com.example.core.camera.HandTrackingAdapter.ID) {
                    OutlinedButton(onClick = onOpenCamera) {
                      Text("Camera UI")
                    }
                  }
                }
              }
            }
          }

          Spacer(modifier = Modifier.height(10.dp))
          val timeoutSec = uiState.settings.watchdogTimeoutMs / 1000f
          SettingSliderRow(
            label = "Input Watchdog Timeout",
            valueText = if (uiState.settings.watchdogTimeoutMs == 0L) "Disabled (manual)" else "${"%.1f".format(timeoutSec)} s",
            value = timeoutSec,
            valueRange = 0f..10f,
            onValueChange = { sec -> onSetWatchdogTimeout((sec * 1000f).toLong()) },
            testTag = "watchdog_timeout_slider",
            helperText = "Auto-pauses cursor and releases active drag if continuous stream stalls",
          )
        }
      }

      // Profiles Header + SAF Backup
      item {
        TelemetryCard {
          SectionHeader(
            title = "Configuration Profiles & Backup",
            subtitle = "Save and switch full cursor, stabilization, and mapping presets",
          )
          Spacer(modifier = Modifier.height(10.dp))
          Button(
            onClick = { showCreateDialog = true },
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("create_profile_button"),
          ) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Save Current Settings as New Profile")
          }
          Spacer(modifier = Modifier.height(8.dp))
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
              onClick = { exportLauncher.launch("virtual-mouse-config.json") },
              modifier = Modifier.weight(1f).height(48.dp).testTag("export_config_button"),
            ) {
              Icon(Icons.Filled.Upload, contentDescription = null)
              Spacer(modifier = Modifier.width(6.dp))
              Text("Export JSON")
            }
            OutlinedButton(
              onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
              modifier = Modifier.weight(1f).height(48.dp).testTag("import_config_button"),
            ) {
              Icon(Icons.Filled.Download, contentDescription = null)
              Spacer(modifier = Modifier.width(6.dp))
              Text("Import JSON")
            }
          }
        }
      }

      // Profile Cards
      items(uiState.settings.profiles, key = { it.id }) { profile ->
        val isActive = profile.id == uiState.settings.activeProfileId
        TelemetryCard(borderColor = if (isActive) ElectricCyan else SlateBorder) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(profile.name, style = MaterialTheme.typography.titleMedium)
                if (isActive) {
                  StatusPill(label = "ACTIVE", color = EmeraldActive)
                }
              }
              Spacer(modifier = Modifier.height(4.dp))
              Text(profile.description, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
              Spacer(modifier = Modifier.height(4.dp))
              Text(
                text = "Preset: ${profile.stabilization.preset.displayName} • Style: ${profile.appearance.style.displayName}",
                style = MaterialTheme.typography.labelSmall,
                color = ElectricCyan,
              )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
              if (!profile.isBuiltIn) {
                IconButton(
                  onClick = { onDeleteCustomProfile(profile.id) },
                  modifier = Modifier.testTag("delete_profile_${profile.id}"),
                ) {
                  Icon(Icons.Filled.Delete, contentDescription = "Delete custom profile")
                }
              }
              Button(
                onClick = { onApplyProfile(profile) },
                enabled = !isActive,
                modifier = Modifier.testTag("apply_profile_${profile.id}"),
              ) {
                Text(if (isActive) "Applied" else "Apply")
              }
            }
          }
        }
      }
    }
  }

  if (showCreateDialog) {
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showCreateDialog = false },
      title = { Text("Save Custom Profile") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Profile Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("new_profile_name_input"),
          )
          OutlinedTextField(
            value = desc,
            onValueChange = { desc = it },
            label = { Text("Description (optional)") },
            modifier = Modifier.fillMaxWidth().testTag("new_profile_desc_input"),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onSaveCustomProfile(name, desc)
            showCreateDialog = false
          },
          modifier = Modifier.testTag("confirm_save_profile_button"),
        ) {
          Text("Save")
        }
      },
      dismissButton = {
        TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
      },
    )
  }
}
