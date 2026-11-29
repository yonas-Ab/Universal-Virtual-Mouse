package com.example

import com.example.core.model.CoordinateOrigin
import com.example.core.model.CoordinateSpace
import com.example.core.model.CursorCommand
import com.example.core.model.ScreenBounds
import com.example.core.model.ScrollDirection
import com.example.core.network.CommandProtocolParser
import com.example.core.network.EmbeddedControlServer
import com.example.core.network.NetworkBindMode
import com.example.core.network.NetworkServerConfig
import com.example.core.network.ParsedCommandResult
import com.example.core.network.ServerRuntimeSnapshot
import com.example.core.network.WebSocketProtocol
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NetworkProtocolAndServerTest {

  @Test
  fun `parser validates version and rejects malformed payloads`() {
    val missingVer = CommandProtocolParser.parse("""{"type":"cursor.click"}""")
    assertTrue(missingVer is ParsedCommandResult.Error)
    assertEquals("missing_version", (missingVer as ParsedCommandResult.Error).code)

    val badVer = CommandProtocolParser.parse("""{"version":99,"type":"cursor.click"}""")
    assertTrue(badVer is ParsedCommandResult.Error)
    assertEquals("unsupported_version", (badVer as ParsedCommandResult.Error).code)

    val badCoords = CommandProtocolParser.parse("""{"version":1,"type":"cursor.move","x":0.5}""")
    assertTrue(badCoords is ParsedCommandResult.Error)
    assertEquals("missing_coordinates", (badCoords as ParsedCommandResult.Error).code)
  }

  @Test
  fun `parser handles normalized screen_pixels custom_source and action commands`() {
    val norm =
      CommandProtocolParser.parse(
        """{"version":1,"type":"cursor.move","x":0.25,"y":0.75,"coordinate_space":"normalized"}"""
      ) as ParsedCommandResult.Success
    val normCmd = norm.command as CursorCommand.Move
    assertEquals(CoordinateSpace.NORMALIZED, normCmd.coordinateSpace)
    assertEquals(0.25f, normCmd.x, 0.001f)
    assertEquals(0.75f, normCmd.y, 0.001f)

    val custom =
      CommandProtocolParser.parse(
        """{"version":1,"type":"cursor.move","x":320,"y":120,"coordinate_space":"custom_source_coordinates","source_width":640,"source_height":480,"origin":"bottom_left","mirror_x":true}"""
      ) as ParsedCommandResult.Success
    val customCmd = custom.command as CursorCommand.Move
    assertEquals(CoordinateSpace.CUSTOM_SOURCE, customCmd.coordinateSpace)
    assertEquals(CoordinateOrigin.BOTTOM_LEFT, customCmd.sourceMetadata?.origin)
    assertEquals(true, customCmd.sourceMetadata?.mirrorX)
    assertEquals(640f, customCmd.sourceMetadata?.width ?: 0f, 0.01f)

    val scroll =
      CommandProtocolParser.parse(
        """{"version":1,"type":"cursor.scroll","direction":"left","amount":5}"""
      ) as ParsedCommandResult.Success
    val scrollCmd = scroll.command as CursorCommand.Scroll
    assertEquals(ScrollDirection.LEFT, scrollCmd.direction)
    assertEquals(5, scrollCmd.amount)
  }

  @Test
  fun `embedded server enforces token auth handles HTTP POST and upgrades WebSocket`() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val accepted = CopyOnWriteArrayList<CursorCommand>()
    val server =
      EmbeddedControlServer(
        scope = scope,
        getRuntimeSnapshot = {
          ServerRuntimeSnapshot(
            engineState = "ACTIVE",
            activeInputSourceId = "external_network_api",
            cursorX = 360f,
            cursorY = 806f,
            bounds = ScreenBounds(720, 1612, 320),
            accessibilityConnected = true,
            overlayPermitted = true,
          )
        },
        onCommandAccepted = { cmd, _ -> accepted.add(cmd) },
        onAllClientsDisconnected = {},
      )

    try {
      // Bind ephemeral port by picking a high port likely free, or retry if busy
      var started = false
      var port = 18765
      for (candidate in 18765..18780) {
        started =
          server.start(
            NetworkServerConfig(
              httpWsPort = candidate,
              bindMode = NetworkBindMode.LOCALHOST_ONLY,
              authToken = "SecretToken123456",
              rateLimitPerSec = 100,
            )
          )
        if (started) {
          port = server.state.value.httpWsPort
          break
        }
      }
      assertTrue("EmbeddedControlServer should bind to localhost", started)

      // 1. Unauthorized HTTP request -> 401
      val unauthConn = (URL("http://127.0.0.1:$port/api/v1/status").openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 2_000
        readTimeout = 2_000
      }
      assertEquals(401, unauthConn.responseCode)
      unauthConn.disconnect()

      // 2. Authorized HTTP POST -> 200 ACK & command dispatched
      val postConn = (URL("http://127.0.0.1:$port/api/v1/command").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        doOutput = true
        setRequestProperty("Authorization", "Bearer SecretToken123456")
        setRequestProperty("Content-Type", "application/json")
        connectTimeout = 2_000
        readTimeout = 2_000
      }
      val payload = """{"version":1,"id":"req1","type":"cursor.move","x":0.5,"y":0.5,"coordinate_space":"normalized"}"""
      postConn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
      assertEquals(200, postConn.responseCode)
      val respBody = postConn.inputStream.bufferedReader().readText()
      val ackJson = JSONObject(respBody)
      assertTrue(ackJson.getBoolean("ok"))
      assertEquals("req1", ackJson.getString("id"))
      postConn.disconnect()

      // 3. WebSocket upgrade + masked text frame -> ACK frame
      Socket("127.0.0.1", port).use { wsSocket ->
        wsSocket.soTimeout = 3_000
        val out = wsSocket.getOutputStream()
        val inp = wsSocket.getInputStream()
        val key = "dGhlIHNhbXBsZSBub25jZQ=="
        val handshake =
          "GET /ws HTTP/1.1\r\n" +
            "Host: 127.0.0.1:$port\r\n" +
            "Upgrade: websocket\r\n" +
            "Connection: Upgrade\r\n" +
            "Sec-WebSocket-Key: $key\r\n" +
            "Sec-WebSocket-Version: 13\r\n" +
            "Authorization: Bearer SecretToken123456\r\n\r\n"
        out.write(handshake.toByteArray(Charsets.ISO_8859_1))
        out.flush()

        val headerBuf = ByteArrayOutputStream()
        var bPrev = -1
        var consecutiveCrLf = 0
        while (true) {
          val b = inp.read()
          if (b == -1) break
          headerBuf.write(b)
          if (bPrev == '\r'.code && b == '\n'.code) {
            consecutiveCrLf++
            if (consecutiveCrLf == 2) break
          } else if (b != '\r'.code) {
            consecutiveCrLf = 0
          }
          bPrev = b
        }
        val handshakeResp = headerBuf.toString("ISO-8859-1")
        assertTrue(handshakeResp.contains("101 Switching Protocols"))
        assertTrue(handshakeResp.contains("s3pPLMBiTxaQ9kYGzzhZRbK+xOo="))

        // Send masked WebSocket command frame
        val wsMsg = """{"version":1,"id":"ws1","type":"cursor.click"}""".toByteArray(Charsets.UTF_8)
        val mask = byteArrayOf(1, 2, 3, 4)
        out.write(0x81)
        out.write(0x80 or wsMsg.size)
        out.write(mask)
        for (i in wsMsg.indices) {
          out.write((wsMsg[i].toInt() xor mask[i % 4].toInt()) and 0xFF)
        }
        out.flush()

        val ackFrame = WebSocketProtocol.readFrame(inp)!!
        val wsAck = JSONObject(String(ackFrame.payload, Charsets.UTF_8))
        assertTrue(wsAck.getBoolean("ok"))
        assertEquals("cursor.click", wsAck.getString("type"))
        assertEquals("ws1", wsAck.getString("id"))
      }

      assertTrue(accepted.any { it is CursorCommand.Move })
      assertTrue(accepted.any { it is CursorCommand.Click })
    } finally {
      server.stop()
      scope.cancel()
    }
  }
}
