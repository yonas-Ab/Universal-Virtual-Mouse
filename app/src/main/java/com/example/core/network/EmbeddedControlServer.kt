package com.example.core.network

import com.example.core.model.CursorCommand
import com.example.core.model.ScreenBounds
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

data class ServerRuntimeSnapshot(
  val engineState: String,
  val activeInputSourceId: String,
  val cursorX: Float,
  val cursorY: Float,
  val bounds: ScreenBounds,
  val accessibilityConnected: Boolean,
  val overlayPermitted: Boolean,
)

/**
 * Lightweight embedded HTTP/1.1 + WebSocket (RFC 6455) + optional UDP server.
 * Enforces token authentication, IP allowlist, rate limiting, and structured command validation.
 */
class EmbeddedControlServer(
  private val scope: CoroutineScope,
  private val getRuntimeSnapshot: () -> ServerRuntimeSnapshot,
  private val onCommandAccepted: (CursorCommand, String) -> Unit,
  private val onAllClientsDisconnected: () -> Unit,
) {
  private val _state = MutableStateFlow(NetworkServerState())
  val state: StateFlow<NetworkServerState> = _state.asStateFlow()

  private var config = NetworkServerConfig()
  private var httpServerSocket: ServerSocket? = null
  private var udpSocket: DatagramSocket? = null
  private var httpAcceptJob: Job? = null
  private var udpJob: Job? = null

  private data class ClientHandle(
    val socket: Socket,
    var info: ConnectedClientInfo,
  )

  private val activeClients = ConcurrentHashMap<String, ClientHandle>()
  private val clientIdSeq = AtomicLong(0L)
  private val acceptedCounter = AtomicLong(0L)
  private val rejectedCounter = AtomicLong(0L)
  private val rateLimitedCounter = AtomicLong(0L)

  // Sliding 1-second rate limiter
  private var rateWindowStartMs = 0L
  private var rateWindowCount = 0

  fun updateConfig(newConfig: NetworkServerConfig) {
    val restartNeeded =
      _state.value.isRunning &&
        (config.httpWsPort != newConfig.httpWsPort ||
          config.bindMode != newConfig.bindMode ||
          config.udpEnabled != newConfig.udpEnabled ||
          config.udpPort != newConfig.udpPort)
    config = newConfig
    if (restartNeeded) {
      stop()
      start(newConfig)
    }
  }

  fun start(startConfig: NetworkServerConfig = config): Boolean {
    config = startConfig
    if (_state.value.isRunning) return true

    if (config.authToken.isBlank()) {
      _state.update { it.copy(lastError = "Cannot start server without an authentication token") }
      return false
    }

    return runCatching {
      val bindInet = InetAddress.getByName(config.bindMode.hostAddress)
      val server = ServerSocket(config.httpWsPort.coerceIn(1024, 65535), 16, bindInet)
      httpServerSocket = server

      var udpActive = false
      if (config.udpEnabled) {
        val dgram = DatagramSocket(config.udpPort.coerceIn(1024, 65535), bindInet)
        udpSocket = dgram
        udpActive = true
        udpJob = scope.launch(Dispatchers.IO) { runUdpLoop(dgram) }
      }

      val ips = resolveReachableIps(config.bindMode)
      _state.update {
        it.copy(
          isRunning = true,
          udpRunning = udpActive,
          bindAddress = config.bindMode.hostAddress,
          reachableIps = ips,
          httpWsPort = server.localPort,
          udpPort = udpSocket?.localPort ?: config.udpPort,
          lastEvent = "Listening on ${config.bindMode.hostAddress}:${server.localPort}",
          lastError = null,
        )
      }

      httpAcceptJob = scope.launch(Dispatchers.IO) { runAcceptLoop(server) }
      true
    }.getOrElse { err ->
      stop()
      _state.update {
        it.copy(
          isRunning = false,
          udpRunning = false,
          lastError = err.message ?: "Failed to bind server port",
          lastEvent = "Start failed",
        )
      }
      false
    }
  }

  fun stop() {
    httpAcceptJob?.cancel()
    udpJob?.cancel()
    httpAcceptJob = null
    udpJob = null

    runCatching { httpServerSocket?.close() }
    runCatching { udpSocket?.close() }
    httpServerSocket = null
    udpSocket = null

    disconnectAllClients()
    _state.update {
      it.copy(
        isRunning = false,
        udpRunning = false,
        activeClients = emptyList(),
        lastEvent = "Server stopped",
      )
    }
  }

  fun disconnectClient(clientId: String) {
    val handle = activeClients.remove(clientId) ?: return
    runCatching { handle.socket.close() }
    publishClients()
    if (activeClients.isEmpty()) {
      onAllClientsDisconnected()
    }
  }

  fun disconnectAllClients() {
    val keys = activeClients.keys.toList()
    keys.forEach { key ->
      activeClients.remove(key)?.let { runCatching { it.socket.close() } }
    }
    publishClients()
    onAllClientsDisconnected()
  }

  private fun runAcceptLoop(server: ServerSocket) {
    while (scope.isActive && !server.isClosed) {
      val socket =
        try {
          server.accept()
        } catch (_: SocketException) {
          break
        } catch (_: Throwable) {
          continue
        }
      scope.launch(Dispatchers.IO) {
        handleTcpClient(socket)
      }
    }
  }

  private fun handleTcpClient(socket: Socket) {
    val remoteIp = socket.inetAddress?.hostAddress ?: "unknown"
    if (!isIpAllowed(remoteIp)) {
      rejectedCounter.incrementAndGet()
      runCatching {
        writeHttpResponse(
          socket.getOutputStream(),
          403,
          "Forbidden",
          CommandProtocolParser.buildErrorJson("ip_not_allowed", "Client IP $remoteIp is not in allowed list"),
        )
      }
      runCatching { socket.close() }
      syncCounters("Rejected IP $remoteIp")
      return
    }

    socket.soTimeout = 15_000
    try {
      val input = BufferedInputStream(socket.getInputStream(), 8192)
      val output = socket.getOutputStream()

      val requestLine = readAsciiLine(input) ?: return
      val parts = requestLine.split(' ')
      if (parts.size < 2) {
        writeHttpResponse(
          output,
          400,
          "Bad Request",
          CommandProtocolParser.buildErrorJson("bad_request", "Malformed HTTP request line"),
        )
        return
      }
      val method = parts[0].uppercase()
      val fullTarget = parts[1]
      val path = fullTarget.substringBefore('?')
      val query = fullTarget.substringAfter('?', "")

      val headers = LinkedHashMap<String, String>()
      while (true) {
        val line = readAsciiLine(input) ?: break
        if (line.isEmpty()) break
        val idx = line.indexOf(':')
        if (idx > 0) {
          headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
        }
      }

      if (method == "OPTIONS") {
        writeHttpResponse(output, 204, "No Content", "")
        return
      }

      val isUpgradeWs =
        headers["upgrade"]?.equals("websocket", ignoreCase = true) == true &&
          headers["connection"]?.contains("upgrade", ignoreCase = true) == true

      val providedToken = extractToken(headers, query)
      if (!isTokenValid(providedToken)) {
        rejectedCounter.incrementAndGet()
        writeHttpResponse(
          output,
          401,
          "Unauthorized",
          CommandProtocolParser.buildErrorJson("unauthorized", "Missing or invalid authentication token"),
        )
        syncCounters("Unauthorized request from $remoteIp")
        return
      }

      if (isUpgradeWs) {
        val wsKey = headers["sec-websocket-key"]
        if (wsKey.isNullOrBlank()) {
          writeHttpResponse(
            output,
            400,
            "Bad Request",
            CommandProtocolParser.buildErrorJson("missing_ws_key", "Missing Sec-WebSocket-Key"),
          )
          return
        }
        val accept = WebSocketProtocol.computeAcceptKey(wsKey)
        val upgradeResp =
          "HTTP/1.1 101 Switching Protocols\r\n" +
            "Upgrade: websocket\r\n" +
            "Connection: Upgrade\r\n" +
            "Sec-WebSocket-Accept: $accept\r\n\r\n"
        output.write(upgradeResp.toByteArray(Charsets.ISO_8859_1))
        output.flush()
        runWebSocketSession(socket, input, output, remoteIp)
        return
      }

      // Standard HTTP API handling
      when {
        method == "GET" && path == "/api/v1/status" -> {
          val snap = getRuntimeSnapshot()
          val json =
            CommandProtocolParser.buildStatusJson(
              engineState = snap.engineState,
              activeInputSourceId = snap.activeInputSourceId,
              cursorX = snap.cursorX,
              cursorY = snap.cursorY,
              bounds = snap.bounds,
              accessibilityConnected = snap.accessibilityConnected,
              overlayPermitted = snap.overlayPermitted,
            )
          writeHttpResponse(output, 200, "OK", json)
        }
        method == "GET" && path == "/api/v1/protocol" -> {
          writeHttpResponse(output, 200, "OK", CommandProtocolParser.buildProtocolDocJson())
        }
        method == "POST" && path == "/api/v1/command" -> {
          val contentLen = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 64 * 1024) ?: 0
          val bodyBytes = ByteArray(contentLen)
          var offset = 0
          while (offset < contentLen) {
            val read = input.read(bodyBytes, offset, contentLen - offset)
            if (read == -1) break
            offset += read
          }
          val body = String(bodyBytes, 0, offset, Charsets.UTF_8)
          val (statusCode, responseJson) = executeCommandPayload(body, remoteIp)
          val reason =
            when (statusCode) {
              200 -> "OK"
              429 -> "Too Many Requests"
              else -> "Bad Request"
            }
          writeHttpResponse(output, statusCode, reason, responseJson)
        }
        else -> {
          writeHttpResponse(
            output,
            404,
            "Not Found",
            CommandProtocolParser.buildErrorJson("not_found", "Unknown endpoint '$path'"),
          )
        }
      }
    } catch (_: Throwable) {
      // Connection closed or timed out cleanly
    } finally {
      runCatching { socket.close() }
    }
  }

  private fun runWebSocketSession(
    socket: Socket,
    input: InputStream,
    output: OutputStream,
    remoteIp: String,
  ) {
    socket.soTimeout = 0 // Persistent WebSocket stream; watchdog handles stale input if configured
    val clientId = "ws_${clientIdSeq.incrementAndGet()}"
    val now = System.currentTimeMillis()
    val handle =
      ClientHandle(
        socket = socket,
        info =
          ConnectedClientInfo(
            id = clientId,
            remoteAddress = remoteIp,
            protocol = "WebSocket",
            connectedAtMs = now,
            lastCommandAtMs = now,
            commandCount = 0L,
          ),
      )
    activeClients[clientId] = handle
    publishClients()
    syncCounters("WebSocket connected: $remoteIp")

    try {
      while (scope.isActive && !socket.isClosed) {
        val frame = WebSocketProtocol.readFrame(input) ?: break
        when (frame.opcode) {
          WebSocketProtocol.OPCODE_TEXT -> {
            val text = String(frame.payload, Charsets.UTF_8)
            val (_, responseJson) = executeCommandPayload(text, remoteIp, clientId)
            WebSocketProtocol.writeTextFrame(output, responseJson)
          }
          WebSocketProtocol.OPCODE_PING -> {
            WebSocketProtocol.writePongFrame(output, frame.payload)
          }
          WebSocketProtocol.OPCODE_CLOSE -> {
            runCatching { WebSocketProtocol.writeCloseFrame(output) }
            break
          }
          else -> {
            WebSocketProtocol.writeTextFrame(
              output,
              CommandProtocolParser.buildErrorJson("unsupported_frame", "Only UTF-8 text JSON frames are supported"),
            )
          }
        }
      }
    } catch (_: Throwable) {
      // Disconnected
    } finally {
      activeClients.remove(clientId)
      publishClients()
      if (activeClients.isEmpty()) {
        onAllClientsDisconnected()
      }
      syncCounters("WebSocket disconnected: $remoteIp")
    }
  }

  private fun runUdpLoop(socket: DatagramSocket) {
    val buffer = ByteArray(4096)
    while (scope.isActive && !socket.isClosed) {
      val packet = DatagramPacket(buffer, buffer.size)
      try {
        socket.receive(packet)
      } catch (_: SocketException) {
        break
      } catch (_: Throwable) {
        continue
      }

      val remoteIp = packet.address?.hostAddress ?: "unknown"
      if (!isIpAllowed(remoteIp)) {
        rejectedCounter.incrementAndGet()
        continue
      }

      val payload = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
      val json = runCatching { JSONObject(payload) }.getOrNull()
      val token = json?.optString("token", "")
      if (!isTokenValid(token)) {
        rejectedCounter.incrementAndGet()
        syncCounters("Rejected UDP packet from $remoteIp")
        continue
      }

      val (_, responseJson) = executeCommandPayload(payload, remoteIp)
      val respBytes = responseJson.toByteArray(Charsets.UTF_8)
      runCatching {
        socket.send(DatagramPacket(respBytes, respBytes.size, packet.address, packet.port))
      }
    }
  }

  private fun executeCommandPayload(
    rawJson: String,
    remoteIp: String,
    wsClientId: String? = null,
  ): Pair<Int, String> {
    val reqId = runCatching { JSONObject(rawJson).optString("id", "").ifBlank { null } }.getOrNull()

    if (!tryAcquireRateSlot()) {
      rateLimitedCounter.incrementAndGet()
      syncCounters("Rate limit exceeded ($remoteIp)")
      return 429 to CommandProtocolParser.buildErrorJson("rate_limited", "Command rate limit exceeded", reqId)
    }

    return when (val parsed = CommandProtocolParser.parse(rawJson)) {
      is ParsedCommandResult.Error -> {
        rejectedCounter.incrementAndGet()
        syncCounters("Invalid cmd from $remoteIp: ${parsed.code}")
        400 to CommandProtocolParser.buildErrorJson(parsed.code, parsed.message, reqId)
      }
      is ParsedCommandResult.Success -> {
        onCommandAccepted(parsed.command, parsed.type)
        acceptedCounter.incrementAndGet()
        if (wsClientId != null) {
          activeClients[wsClientId]?.let { handle ->
            handle.info =
              handle.info.copy(
                lastCommandAtMs = System.currentTimeMillis(),
                commandCount = handle.info.commandCount + 1L,
              )
            publishClients()
          }
        }
        val snap = getRuntimeSnapshot()
        syncCounters("${parsed.type} from $remoteIp")
        200 to
          CommandProtocolParser.buildAckJson(
            type = parsed.type,
            cursorX = snap.cursorX,
            cursorY = snap.cursorY,
            engineState = snap.engineState,
            id = reqId,
          )
      }
    }
  }

  @Synchronized
  private fun tryAcquireRateSlot(): Boolean {
    val now = System.currentTimeMillis()
    if (now - rateWindowStartMs >= 1_000L) {
      rateWindowStartMs = now
      rateWindowCount = 0
    }
    val limit = config.rateLimitPerSec.coerceIn(10, 500)
    if (rateWindowCount >= limit) return false
    rateWindowCount++
    return true
  }

  private fun isTokenValid(provided: String?): Boolean {
    val expected = config.authToken
    if (expected.isBlank() || provided.isNullOrBlank()) return false
    return MessageDigest.isEqual(
      expected.toByteArray(Charsets.UTF_8),
      provided.trim().toByteArray(Charsets.UTF_8),
    )
  }

  private fun isIpAllowed(ip: String): Boolean {
    val csv = config.allowedIpsCsv.trim()
    if (csv.isEmpty()) return true
    val allowed = csv.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    if (allowed.isEmpty()) return true
    return allowed.any { it == ip }
  }

  private fun extractToken(headers: Map<String, String>, query: String): String? {
    val auth = headers["authorization"]
    if (!auth.isNullOrBlank() && auth.startsWith("Bearer ", ignoreCase = true)) {
      return auth.substring(7).trim()
    }
    val xToken = headers["x-auth-token"]
    if (!xToken.isNullOrBlank()) return xToken.trim()
    if (query.isNotBlank()) {
      for (pair in query.split('&')) {
        val k = pair.substringBefore('=')
        if (k == "token") {
          val v = pair.substringAfter('=', "")
          return runCatching { URLDecoder.decode(v, "UTF-8") }.getOrDefault(v)
        }
      }
    }
    return null
  }

  private fun writeHttpResponse(output: OutputStream, status: Int, reason: String, body: String) {
    val bodyBytes = body.toByteArray(Charsets.UTF_8)
    val header =
      buildString {
        append("HTTP/1.1 ").append(status).append(' ').append(reason).append("\r\n")
        append("Content-Type: application/json; charset=utf-8\r\n")
        append("Content-Length: ").append(bodyBytes.size).append("\r\n")
        append("Access-Control-Allow-Origin: *\r\n")
        append("Access-Control-Allow-Headers: Authorization, Content-Type, X-Auth-Token\r\n")
        append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
        append("Connection: close\r\n\r\n")
      }
    output.write(header.toByteArray(Charsets.ISO_8859_1))
    if (bodyBytes.isNotEmpty()) output.write(bodyBytes)
    output.flush()
  }

  private fun readAsciiLine(input: InputStream): String? {
    val out = ByteArrayOutputStream(128)
    var b = input.read()
    if (b == -1) return null
    while (b != -1) {
      if (b == '\n'.code) break
      if (b != '\r'.code) {
        out.write(b)
        if (out.size() > 8192) throw IllegalArgumentException("HTTP header line too long")
      }
      b = input.read()
    }
    return out.toString("ISO-8859-1")
  }

  private fun publishClients() {
    val list = activeClients.values.map { it.info }.sortedByDescending { it.connectedAtMs }
    _state.update { it.copy(activeClients = list) }
  }

  private fun syncCounters(lastEvent: String) {
    _state.update {
      it.copy(
        commandsAccepted = acceptedCounter.get(),
        commandsRejected = rejectedCounter.get(),
        rateLimitedCount = rateLimitedCounter.get(),
        lastEvent = lastEvent,
      )
    }
  }

  private fun resolveReachableIps(mode: NetworkBindMode): List<String> {
    if (mode == NetworkBindMode.LOCALHOST_ONLY) return listOf("127.0.0.1")
    val ips = mutableListOf("127.0.0.1")
    runCatching {
      val interfaces = NetworkInterface.getNetworkInterfaces()
      while (interfaces.hasMoreElements()) {
        val ni = interfaces.nextElement()
        if (!ni.isUp || ni.isLoopback) continue
        val addrs = ni.inetAddresses
        while (addrs.hasMoreElements()) {
          val addr = addrs.nextElement()
          if (addr is Inet4Address && !addr.isLoopbackAddress) {
            addr.hostAddress?.let { ips.add(it) }
          }
        }
      }
    }
    return ips.distinct()
  }
}
