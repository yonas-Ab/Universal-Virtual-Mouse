package com.example.core.network

enum class NetworkBindMode(val displayName: String, val hostAddress: String) {
  LOCALHOST_ONLY("Localhost Only (127.0.0.1)", "127.0.0.1"),
  LAN_ALL_INTERFACES("LAN / VPN Interfaces (0.0.0.0)", "0.0.0.0"),
}

data class NetworkServerConfig(
  val httpWsPort: Int = 8765,
  val udpEnabled: Boolean = false,
  val udpPort: Int = 8766,
  val bindMode: NetworkBindMode = NetworkBindMode.LOCALHOST_ONLY,
  val authToken: String = "",
  val allowedIpsCsv: String = "",
  val rateLimitPerSec: Int = 120,
  val autoStartWithEngine: Boolean = false,
)

data class ConnectedClientInfo(
  val id: String,
  val remoteAddress: String,
  val protocol: String,
  val connectedAtMs: Long,
  val lastCommandAtMs: Long,
  val commandCount: Long,
)

data class NetworkServerState(
  val isRunning: Boolean = false,
  val udpRunning: Boolean = false,
  val bindAddress: String = "127.0.0.1",
  val reachableIps: List<String> = listOf("127.0.0.1"),
  val httpWsPort: Int = 8765,
  val udpPort: Int = 8766,
  val activeClients: List<ConnectedClientInfo> = emptyList(),
  val commandsAccepted: Long = 0L,
  val commandsRejected: Long = 0L,
  val rateLimitedCount: Long = 0L,
  val lastEvent: String = "Server stopped",
  val lastError: String? = null,
)
