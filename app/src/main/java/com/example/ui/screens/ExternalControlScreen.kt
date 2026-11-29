package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.CursorEngineState
import com.example.core.network.ExternalNetworkAdapter
import com.example.core.network.NetworkBindMode
import com.example.core.network.NetworkServerConfig
import com.example.ui.MainUiState
import com.example.ui.components.SectionHeader
import com.example.ui.components.SettingSliderRow
import com.example.ui.components.SettingToggleRow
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
fun ExternalControlScreen(
  uiState: MainUiState,
  onStartServer: () -> Unit,
  onStopServer: () -> Unit,
  onUpdateConfig: ((NetworkServerConfig) -> NetworkServerConfig) -> Unit,
  onRegenerateToken: () -> Unit,
  onDisconnectClient: (String) -> Unit,
  onDisconnectAllClients: () -> Unit,
  onActivateExternalSource: () -> Unit,
  onStartCursor: () -> Unit,
  onEnableWatchdog: (Long) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val netConfig = uiState.settings.networkConfig
  val netState = uiState.networkState
  val isExternalSourceActive = uiState.activeInputSourceId == ExternalNetworkAdapter.ID
  val isCursorStopped = uiState.diagnostics.engineState == CursorEngineState.STOPPED

  var showToken by remember { mutableStateOf(false) }
  var showLanWarningDialog by remember { mutableStateOf(false) }
  var httpPortDraft by remember(netConfig.httpWsPort) { mutableStateOf(netConfig.httpWsPort.toString()) }
  var udpPortDraft by remember(netConfig.udpPort) { mutableStateOf(netConfig.udpPort.toString()) }
  var allowedIpsDraft by remember(netConfig.allowedIpsCsv) { mutableStateOf(netConfig.allowedIpsCsv) }

  LaunchedEffect(netConfig.httpWsPort) { httpPortDraft = netConfig.httpWsPort.toString() }
  LaunchedEffect(netConfig.udpPort) { udpPortDraft = netConfig.udpPort.toString() }
  LaunchedEffect(netConfig.allowedIpsCsv) { allowedIpsDraft = netConfig.allowedIpsCsv }

  val primaryHost = netState.reachableIps.firstOrNull { it != "127.0.0.1" } ?: netState.reachableIps.firstOrNull() ?: "127.0.0.1"
  val wsUrl = "ws://$primaryHost:${netState.httpWsPort}/ws"
  val httpUrl = "http://$primaryHost:${netState.httpWsPort}/api/v1/command"

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.widthIn(max = 720.dp).fillMaxSize().testTag("external_lazy_column"),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      // Input source & cursor readiness banners
      if (!isExternalSourceActive || isCursorStopped) {
        item {
          TelemetryCard(borderColor = AmberWarning.copy(alpha = 0.6f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = "Action required",
                tint = AmberWarning,
                modifier = Modifier.size(22.dp),
              )
              Spacer(modifier = Modifier.width(10.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text =
                    if (!isExternalSourceActive) "External Network Input Not Active"
                    else "Cursor Engine is Stopped",
                  style = MaterialTheme.typography.titleMedium,
                )
                Text(
                  text =
                    if (!isExternalSourceActive) {
                      "InputManager enforces one active source at a time. Switch active input to External Network Control so remote commands move the cursor."
                    } else {
                      "Start the floating cursor overlay so incoming API commands can move and click."
                    },
                  style = MaterialTheme.typography.bodyMedium,
                  color = TextSecondary,
                )
              }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              if (!isExternalSourceActive) {
                Button(
                  onClick = onActivateExternalSource,
                  modifier = Modifier.weight(1f).height(48.dp).testTag("external_activate_source_button"),
                ) {
                  Icon(Icons.Filled.Hub, contentDescription = null)
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Use External API")
                }
              }
              if (isCursorStopped) {
                OutlinedButton(
                  onClick = onStartCursor,
                  modifier = Modifier.weight(1f).height(48.dp).testTag("external_start_cursor_button"),
                ) {
                  Icon(Icons.Filled.PlayArrow, contentDescription = null)
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Start Cursor")
                }
              }
            }
          }
        }
      }

      // Server Control & Network Binding Card
      item {
        TelemetryCard {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            SectionHeader(
              title = "External Control Server",
              subtitle = "Embedded HTTP/1.1, WebSocket (RFC 6455) & optional UDP",
              modifier = Modifier.weight(1f),
            )
            StatusPill(
              label = if (netState.isRunning) "LISTENING" else "STOPPED",
              color = if (netState.isRunning) EmeraldActive else TextSecondary,
            )
          }

          Spacer(modifier = Modifier.height(12.dp))

          Button(
            onClick = if (netState.isRunning) onStopServer else onStartServer,
            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("external_server_toggle_button"),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = if (netState.isRunning) SlateSurfaceHigh else ElectricCyan,
                contentColor = if (netState.isRunning) MaterialTheme.colorScheme.onSurface else ObsidianBg,
              ),
          ) {
            Icon(
              imageVector = if (netState.isRunning) Icons.Filled.Stop else Icons.Filled.PlayArrow,
              contentDescription = null,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = if (netState.isRunning) "Stop Control Server" else "Start Control Server",
              fontWeight = FontWeight.SemiBold,
            )
          }

          if (netState.lastError != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
              text = "Error: ${netState.lastError}",
              style = MaterialTheme.typography.bodyMedium,
              color = CrimsonStop,
            )
          }

          Spacer(modifier = Modifier.height(12.dp))
          Text("Network Binding Mode", style = MaterialTheme.typography.labelLarge)
          Spacer(modifier = Modifier.height(6.dp))
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
              selected = netConfig.bindMode == NetworkBindMode.LOCALHOST_ONLY,
              onClick = { onUpdateConfig { it.copy(bindMode = NetworkBindMode.LOCALHOST_ONLY) } },
              label = { Text("Localhost (127.0.0.1)", maxLines = 1) },
              modifier = Modifier.weight(1f).testTag("bind_mode_localhost_chip"),
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = DeepTeal,
                  selectedLabelColor = ElectricCyan,
                ),
            )
            FilterChip(
              selected = netConfig.bindMode == NetworkBindMode.LAN_ALL_INTERFACES,
              onClick = {
                if (netConfig.bindMode != NetworkBindMode.LAN_ALL_INTERFACES) {
                  showLanWarningDialog = true
                }
              },
              label = { Text("LAN / VPN (0.0.0.0)", maxLines = 1) },
              modifier = Modifier.weight(1f).testTag("bind_mode_lan_chip"),
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = DeepTeal,
                  selectedLabelColor = AmberWarning,
                ),
            )
          }

          if (netConfig.bindMode == NetworkBindMode.LAN_ALL_INTERFACES) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
              text = "LAN/VPN exposure active. Traffic on local Wi-Fi is unencrypted HTTP/WS; prefer WireGuard/Tailscale/ADB tunnel on untrusted networks.",
              style = MaterialTheme.typography.bodySmall,
              color = AmberWarning,
            )
          }

          Spacer(modifier = Modifier.height(10.dp))
          Column(
            modifier =
              Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(SlateSurfaceHigh)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Text("ENDPOINTS", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            netState.reachableIps.forEach { ip ->
              Text(
                text = "WS:   ws://$ip:${netState.httpWsPort}/ws",
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = ElectricCyan,
              )
              Text(
                text = "HTTP: http://$ip:${netState.httpWsPort}/api/v1/command",
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface,
              )
              if (netConfig.udpEnabled) {
                Text(
                  text = "UDP:  udp://$ip:${netState.udpPort}",
                  style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                  color = EmeraldActive,
                )
              }
            }
            Spacer(modifier = Modifier.height(4.dp))
            OutlinedButton(
              onClick = { copyToClipboard(context, "WebSocket URL", wsUrl) },
              modifier = Modifier.height(40.dp).testTag("external_copy_ws_url_button"),
            ) {
              Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Copy WebSocket URL")
            }
          }

          Spacer(modifier = Modifier.height(8.dp))
          SettingToggleRow(
            label = "Auto-start Server with Cursor",
            description = "Automatically starts the local API server whenever the cursor starts",
            checked = netConfig.autoStartWithEngine,
            onCheckedChange = { enabled -> onUpdateConfig { it.copy(autoStartWithEngine = enabled) } },
            testTag = "external_autostart_switch",
          )
        }
      }

      // Security, Auth Token, Ports & Rate Limit Card
      item {
        TelemetryCard {
          SectionHeader(
            title = "Authentication, Ports & Guardrails",
            subtitle = "Every HTTP, WebSocket, and UDP command requires the bearer token",
          )
          Spacer(modifier = Modifier.height(12.dp))

          Row(
            modifier =
              Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(SlateSurfaceHigh)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Filled.Key, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text("BEARER TOKEN", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
              Text(
                text =
                  when {
                    netConfig.authToken.isBlank() -> "Initializing..."
                    showToken -> netConfig.authToken
                    else -> "•".repeat(12) + netConfig.authToken.takeLast(6)
                  },
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
            IconButton(
              onClick = { showToken = !showToken },
              modifier = Modifier.testTag("external_toggle_token_visibility"),
            ) {
              Icon(
                imageVector = if (showToken) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                contentDescription = if (showToken) "Hide token" else "Show token",
              )
            }
            IconButton(
              onClick = { copyToClipboard(context, "Virtual Mouse Token", netConfig.authToken) },
              modifier = Modifier.testTag("external_copy_token_button"),
            ) {
              Icon(Icons.Filled.ContentCopy, contentDescription = "Copy token")
            }
            IconButton(
              onClick = onRegenerateToken,
              modifier = Modifier.testTag("external_regen_token_button"),
            ) {
              Icon(Icons.Filled.Refresh, contentDescription = "Regenerate token")
            }
          }

          Spacer(modifier = Modifier.height(12.dp))
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = httpPortDraft,
              onValueChange = { httpPortDraft = it.filter { ch -> ch.isDigit() }.take(5) },
              label = { Text("HTTP/WS Port") },
              singleLine = true,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              modifier = Modifier.weight(1f).testTag("external_http_port_input"),
            )
            OutlinedTextField(
              value = udpPortDraft,
              onValueChange = { udpPortDraft = it.filter { ch -> ch.isDigit() }.take(5) },
              label = { Text("UDP Port") },
              singleLine = true,
              enabled = netConfig.udpEnabled,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              modifier = Modifier.weight(1f).testTag("external_udp_port_input"),
            )
          }

          Spacer(modifier = Modifier.height(6.dp))
          SettingToggleRow(
            label = "Enable Low-Latency UDP Datagrams",
            description = "Accepts JSON command packets with embedded \"token\" field",
            checked = netConfig.udpEnabled,
            onCheckedChange = { enabled -> onUpdateConfig { it.copy(udpEnabled = enabled) } },
            testTag = "external_udp_switch",
          )

          OutlinedButton(
            onClick = {
              val hPort = httpPortDraft.toIntOrNull()?.coerceIn(1024, 65535) ?: netConfig.httpWsPort
              val uPort = udpPortDraft.toIntOrNull()?.coerceIn(1024, 65535) ?: netConfig.udpPort
              onUpdateConfig { it.copy(httpWsPort = hPort, udpPort = uPort) }
              Toast.makeText(context, "Ports updated ($hPort / UDP $uPort)", Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("external_apply_ports_button"),
          ) {
            Text("Apply Ports")
          }

          Spacer(modifier = Modifier.height(12.dp))
          OutlinedTextField(
            value = allowedIpsDraft,
            onValueChange = { allowedIpsDraft = it },
            label = { Text("IP Allowlist (comma-separated, blank = any)") },
            placeholder = { Text("e.g. 127.0.0.1, 192.168.1.42") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("external_allowlist_input"),
          )
          Spacer(modifier = Modifier.height(8.dp))
          OutlinedButton(
            onClick = {
              onUpdateConfig { it.copy(allowedIpsCsv = allowedIpsDraft.trim()) }
              Toast.makeText(context, "IP allowlist saved", Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("external_apply_allowlist_button"),
          ) {
            Text("Save IP Allowlist")
          }

          Spacer(modifier = Modifier.height(12.dp))
          SettingSliderRow(
            label = "Rate Limit",
            valueText = "${netConfig.rateLimitPerSec} cmd/s",
            value = netConfig.rateLimitPerSec.toFloat(),
            valueRange = 10f..300f,
            onValueChange = { value -> onUpdateConfig { it.copy(rateLimitPerSec = value.toInt()) } },
            testTag = "external_rate_limit_slider",
            helperText = "Caps command bursts to protect accessibility gesture queue on low-RAM devices",
          )

          Spacer(modifier = Modifier.height(8.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text =
                if (uiState.settings.watchdogTimeoutMs == 0L) "Stream Watchdog: Disabled"
                else "Stream Watchdog: ${"%.1f".format(uiState.settings.watchdogTimeoutMs / 1000f)} s",
              style = MaterialTheme.typography.bodyMedium,
              color = TextSecondary,
            )
            if (uiState.settings.watchdogTimeoutMs == 0L) {
              TextButton(onClick = { onEnableWatchdog(2_000L) }) {
                Text("Enable 2.0s Safety Watchdog")
              }
            }
          }
        }
      }

      // Live Connections & Telemetry Counters Card
      item {
        TelemetryCard {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            SectionHeader(
              title = "Connected Clients & Traffic",
              subtitle = netState.lastEvent,
              modifier = Modifier.weight(1f),
            )
            if (netState.activeClients.isNotEmpty()) {
              TextButton(
                onClick = onDisconnectAllClients,
                modifier = Modifier.testTag("external_disconnect_all_button"),
              ) {
                Text("Disconnect All", color = CrimsonStop)
              }
            }
          }

          Spacer(modifier = Modifier.height(10.dp))
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CounterChip("ACCEPTED", netState.commandsAccepted.toString(), EmeraldActive, Modifier.weight(1f))
            CounterChip("REJECTED", netState.commandsRejected.toString(), AmberWarning, Modifier.weight(1f))
            CounterChip("RATE LIM", netState.rateLimitedCount.toString(), CrimsonStop, Modifier.weight(1f))
          }

          Spacer(modifier = Modifier.height(10.dp))
          if (netState.activeClients.isEmpty()) {
            Text(
              text = "No persistent WebSocket clients connected. Stateless HTTP POST and UDP commands are logged in the counters above.",
              style = MaterialTheme.typography.bodyMedium,
              color = TextSecondary,
            )
          } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              netState.activeClients.forEach { client ->
                Row(
                  modifier =
                    Modifier
                      .fillMaxWidth()
                      .clip(RoundedCornerShape(10.dp))
                      .background(SlateSurfaceHigh)
                      .padding(horizontal = 12.dp, vertical = 8.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = "${client.protocol} • ${client.remoteAddress}",
                      style = MaterialTheme.typography.bodyMedium,
                      fontWeight = FontWeight.Medium,
                    )
                    Text(
                      text = "Commands: ${client.commandCount} • ID: ${client.id}",
                      style = MaterialTheme.typography.labelSmall,
                      color = TextSecondary,
                    )
                  }
                  IconButton(onClick = { onDisconnectClient(client.id) }) {
                    Icon(Icons.Filled.Close, contentDescription = "Disconnect client", tint = CrimsonStop)
                  }
                }
              }
            }
          }
        }
      }

      // JSON Protocol Documentation & Quick Snippets Card
      item {
        TelemetryCard(borderColor = SlateBorder) {
          SectionHeader(
            title = "JSON Protocol v1 Reference",
            subtitle = "Supports normalized (0..1), screen_pixels, and custom_source_coordinates",
          )
          Spacer(modifier = Modifier.height(10.dp))

          val moveSample =
            """{"version":1,"type":"cursor.move","x":0.5,"y":0.4,"coordinate_space":"normalized"}"""
          val customSample =
            """{"version":1,"type":"cursor.move","x":320,"y":180,"coordinate_space":"custom_source_coordinates","source_width":640,"source_height":480,"origin":"bottom_left","mirror_x":true}"""
          val actionsSample =
            """{"version":1,"type":"cursor.click"} | cursor.double_click | cursor.long_click | cursor.drag (start/end) | cursor.scroll (up/down/left/right) | system.back | cursor.pause"""

          val curlSnippet =
            """curl -X POST $httpUrl -H "Authorization: Bearer ${netConfig.authToken}" -H "Content-Type: application/json" -d '$moveSample'"""

          ProtocolCodeBlock("Move (Normalized 0..1)", moveSample, context)
          Spacer(modifier = Modifier.height(8.dp))
          ProtocolCodeBlock("Custom Source Coordinates (Camera / Model)", customSample, context)
          Spacer(modifier = Modifier.height(8.dp))
          ProtocolCodeBlock("Other Supported Commands", actionsSample, context)
          Spacer(modifier = Modifier.height(8.dp))
          ProtocolCodeBlock("Quick curl Example", curlSnippet, context)
        }
      }
    }
  }

  if (showLanWarningDialog) {
    AlertDialog(
      onDismissRequest = { showLanWarningDialog = false },
      title = { Text("Expose Control Server to LAN / VPN?") },
      text = {
        Text(
          "Binding to 0.0.0.0 allows external devices on your local Wi-Fi or VPN to control the virtual cursor if they possess the Bearer token. Local traffic uses plain HTTP/WebSocket without TLS — use an encrypted VPN (WireGuard/Tailscale) or IP allowlist on shared networks.",
          style = MaterialTheme.typography.bodyMedium,
        )
      },
      confirmButton = {
        Button(
          onClick = {
            onUpdateConfig { it.copy(bindMode = NetworkBindMode.LAN_ALL_INTERFACES) }
            showLanWarningDialog = false
          },
          modifier = Modifier.testTag("confirm_lan_bind_button"),
        ) {
          Text("Enable 0.0.0.0")
        }
      },
      dismissButton = {
        TextButton(onClick = { showLanWarningDialog = false }) { Text("Cancel") }
      },
    )
  }
}

@Composable
private fun CounterChip(
  label: String,
  value: String,
  color: Color,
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
      style = MaterialTheme.typography.titleMedium,
      color = color,
      fontWeight = FontWeight.Bold,
    )
  }
}

@Composable
private fun ProtocolCodeBlock(
  title: String,
  code: String,
  context: Context,
) {
  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(10.dp))
        .background(SlateSurfaceHigh)
        .padding(10.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(title, style = MaterialTheme.typography.labelSmall, color = ElectricCyan)
      IconButton(
        onClick = { copyToClipboard(context, title, code) },
        modifier = Modifier.size(32.dp),
      ) {
        Icon(
          Icons.Filled.ContentCopy,
          contentDescription = "Copy $title",
          modifier = Modifier.size(16.dp),
          tint = TextSecondary,
        )
      }
    }
    Text(
      text = code,
      style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
      color = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.horizontalScroll(rememberScrollState()),
    )
  }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
  val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
  clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
  Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
}
