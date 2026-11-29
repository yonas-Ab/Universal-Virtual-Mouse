package com.example

import com.example.core.network.WebSocketProtocol
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebSocketProtocolTest {

  @Test
  fun `computeAcceptKey matches RFC 6455 specification test vector`() {
    val clientKey = "dGhlIHNhbXBsZSBub25jZQ=="
    val expectedAccept = "s3pPLMBiTxaQ9kYGzzhZRbK+xOo="
    assertEquals(expectedAccept, WebSocketProtocol.computeAcceptKey(clientKey))
  }

  @Test
  fun `readFrame decodes masked client frame and writeTextFrame encodes unmasked server frame`() {
    val message = """{"version":1,"type":"cursor.click"}"""
    val payload = message.toByteArray(Charsets.UTF_8)
    val mask = byteArrayOf(0x12, 0x34, 0x56, 0x78)

    val clientWire = ByteArrayOutputStream()
    clientWire.write(0x81) // FIN + TEXT
    clientWire.write(0x80 or payload.size) // MASKED + len
    clientWire.write(mask)
    for (i in payload.indices) {
      clientWire.write((payload[i].toInt() xor mask[i % 4].toInt()) and 0xFF)
    }

    val decoded = WebSocketProtocol.readFrame(ByteArrayInputStream(clientWire.toByteArray()))
    assertNotNull(decoded)
    assertEquals(WebSocketProtocol.OPCODE_TEXT, decoded!!.opcode)
    assertEquals(message, String(decoded.payload, Charsets.UTF_8))

    val serverWire = ByteArrayOutputStream()
    WebSocketProtocol.writeTextFrame(serverWire, message)
    val roundTrip = WebSocketProtocol.readFrame(ByteArrayInputStream(serverWire.toByteArray()))
    assertNotNull(roundTrip)
    assertEquals(WebSocketProtocol.OPCODE_TEXT, roundTrip!!.opcode)
    assertEquals(message, String(roundTrip.payload, Charsets.UTF_8))
  }

  @Test
  fun `readFrame and writeFrame handle 16-bit extended length payloads`() {
    val largeText = "a".repeat(300)
    val serverWire = ByteArrayOutputStream()
    WebSocketProtocol.writeTextFrame(serverWire, largeText)

    val bytes = serverWire.toByteArray()
    assertEquals(126, bytes[1].toInt() and 0x7F)

    val decoded = WebSocketProtocol.readFrame(ByteArrayInputStream(bytes))
    assertNotNull(decoded)
    assertEquals(largeText, String(decoded!!.payload, Charsets.UTF_8))
  }

  @Test
  fun `readFrame rejects oversized frames above 64 KB cap`() {
    // FIN + TEXT, unmasked, len=127 -> 64-bit length = 100_000 bytes
    val header = byteArrayOf(
      0x81.toByte(),
      127.toByte(),
      0, 0, 0, 0, 0, 1, 0x86.toByte(), 0xA0.toByte(),
    )
    val thrown =
      runCatching { WebSocketProtocol.readFrame(ByteArrayInputStream(header)) }.exceptionOrNull()
    assertTrue(thrown is IllegalArgumentException)
  }
}
