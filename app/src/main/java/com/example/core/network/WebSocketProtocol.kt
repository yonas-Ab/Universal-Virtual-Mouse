package com.example.core.network

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

data class WebSocketFrame(
  val opcode: Int,
  val payload: ByteArray,
)

/**
 * Lightweight RFC 6455 WebSocket handshake & frame codec.
 */
object WebSocketProtocol {
  private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
  private const val MAX_PAYLOAD_BYTES = 64 * 1024 // Cap incoming control frames at 64 KB to prevent OOM
  private const val BASE64_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

  const val OPCODE_CONTINUATION = 0x0
  const val OPCODE_TEXT = 0x1
  const val OPCODE_BINARY = 0x2
  const val OPCODE_CLOSE = 0x8
  const val OPCODE_PING = 0x9
  const val OPCODE_PONG = 0xA

  fun computeAcceptKey(secWebSocketKey: String): String {
    val digest = MessageDigest.getInstance("SHA-1")
    val hash = digest.digest((secWebSocketKey.trim() + WS_GUID).toByteArray(Charsets.ISO_8859_1))
    return encodeBase64(hash)
  }

  private fun encodeBase64(data: ByteArray): String {
    val sb = StringBuilder(((data.size + 2) / 3) * 4)
    var i = 0
    while (i < data.size) {
      val b0 = data[i].toInt() and 0xFF
      val b1 = if (i + 1 < data.size) data[i + 1].toInt() and 0xFF else -1
      val b2 = if (i + 2 < data.size) data[i + 2].toInt() and 0xFF else -1

      sb.append(BASE64_ALPHABET[b0 ushr 2])
      if (b1 >= 0) {
        sb.append(BASE64_ALPHABET[((b0 and 0x03) shl 4) or (b1 ushr 4)])
        if (b2 >= 0) {
          sb.append(BASE64_ALPHABET[((b1 and 0x0F) shl 2) or (b2 ushr 6)])
          sb.append(BASE64_ALPHABET[b2 and 0x3F])
        } else {
          sb.append(BASE64_ALPHABET[(b1 and 0x0F) shl 2])
          sb.append('=')
        }
      } else {
        sb.append(BASE64_ALPHABET[(b0 and 0x03) shl 4])
        sb.append("==")
      }
      i += 3
    }
    return sb.toString()
  }

  fun readFrame(input: InputStream): WebSocketFrame? {
    val b0 = input.read()
    if (b0 == -1) return null
    val b1 = input.read()
    if (b1 == -1) throw EOFException("Unexpected EOF reading WebSocket frame header")

    val opcode = b0 and 0x0F
    val masked = (b1 and 0x80) != 0
    var payloadLen = (b1 and 0x7F).toLong()

    if (payloadLen == 126L) {
      val lenBytes = readExact(input, 2)
      payloadLen = (((lenBytes[0].toInt() and 0xFF) shl 8) or (lenBytes[1].toInt() and 0xFF)).toLong()
    } else if (payloadLen == 127L) {
      val lenBytes = readExact(input, 8)
      payloadLen = 0L
      for (i in 0 until 8) {
        payloadLen = (payloadLen shl 8) or (lenBytes[i].toInt() and 0xFF).toLong()
      }
    }

    if (payloadLen < 0 || payloadLen > MAX_PAYLOAD_BYTES) {
      throw IllegalArgumentException("WebSocket frame exceeds max allowed size ($MAX_PAYLOAD_BYTES bytes)")
    }

    val maskKey = if (masked) readExact(input, 4) else null
    val payload = readExact(input, payloadLen.toInt())
    if (maskKey != null) {
      for (i in payload.indices) {
        payload[i] = (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
      }
    }
    return WebSocketFrame(opcode = opcode, payload = payload)
  }

  fun writeTextFrame(output: OutputStream, text: String) {
    writeFrame(output, OPCODE_TEXT, text.toByteArray(Charsets.UTF_8))
  }

  fun writePongFrame(output: OutputStream, payload: ByteArray) {
    writeFrame(output, OPCODE_PONG, payload)
  }

  fun writeCloseFrame(output: OutputStream) {
    writeFrame(output, OPCODE_CLOSE, ByteArray(0))
  }

  fun writeFrame(output: OutputStream, opcode: Int, payload: ByteArray) {
    val header = ByteArrayOutputStream(10)
    header.write(0x80 or (opcode and 0x0F))
    val len = payload.size
    when {
      len <= 125 -> header.write(len)
      len <= 65535 -> {
        header.write(126)
        header.write((len ushr 8) and 0xFF)
        header.write(len and 0xFF)
      }
      else -> {
        header.write(127)
        val lenLong = len.toLong()
        for (shift in 56 downTo 0 step 8) {
          header.write(((lenLong ushr shift) and 0xFFL).toInt())
        }
      }
    }
    synchronized(output) {
      output.write(header.toByteArray())
      if (payload.isNotEmpty()) output.write(payload)
      output.flush()
    }
  }

  private fun readExact(input: InputStream, count: Int): ByteArray {
    val buffer = ByteArray(count)
    var offset = 0
    while (offset < count) {
      val read = input.read(buffer, offset, count - offset)
      if (read == -1) throw EOFException("Unexpected EOF while reading $count bytes")
      offset += read
    }
    return buffer
  }
}
