package com.example.core.network

import com.example.core.model.CoordinateOrigin
import com.example.core.model.CoordinateSpace
import com.example.core.model.CursorCommand
import com.example.core.model.GlobalSystemAction
import com.example.core.model.ScreenBounds
import com.example.core.model.ScrollDirection
import com.example.core.model.SourceFrameMetadata
import org.json.JSONArray
import org.json.JSONObject

sealed interface ParsedCommandResult {
  data class Success(
    val command: CursorCommand,
    val type: String,
  ) : ParsedCommandResult

  data class Error(
    val code: String,
    val message: String,
  ) : ParsedCommandResult
}

object CommandProtocolParser {
  const val PROTOCOL_VERSION = 1

  fun parse(rawJson: String): ParsedCommandResult {
    val json =
      runCatching { JSONObject(rawJson.trim()) }.getOrElse {
        return ParsedCommandResult.Error("invalid_json", "Payload must be a valid JSON object")
      }

    if (!json.has("version")) {
      return ParsedCommandResult.Error("missing_version", "Field 'version' is required (expected $PROTOCOL_VERSION)")
    }
    val version = json.optInt("version", -1)
    if (version != PROTOCOL_VERSION) {
      return ParsedCommandResult.Error("unsupported_version", "Unsupported protocol version $version; expected $PROTOCOL_VERSION")
    }

    val type = json.optString("type", "").trim()
    if (type.isEmpty()) {
      return ParsedCommandResult.Error("missing_type", "Field 'type' is required")
    }

    val now = System.nanoTime()
    return when (type) {
      "cursor.move" -> parseMove(json, now)
      "cursor.move_delta" -> parseMoveDelta(json, now)
      "cursor.click" -> ParsedCommandResult.Success(CursorCommand.Click(now), type)
      "cursor.double_click" -> ParsedCommandResult.Success(CursorCommand.DoubleClick(now), type)
      "cursor.long_click" -> {
        val duration = json.optLong("duration_ms", 550L).coerceIn(450L, 2500L)
        ParsedCommandResult.Success(CursorCommand.LongClick(duration, now), type)
      }
      "cursor.drag" -> {
        when (json.optString("state", "").lowercase()) {
          "start" -> ParsedCommandResult.Success(CursorCommand.DragStart(now), type)
          "end" -> ParsedCommandResult.Success(CursorCommand.DragEnd(now), type)
          else -> ParsedCommandResult.Error("invalid_drag_state", "cursor.drag requires state 'start' or 'end'")
        }
      }
      "cursor.scroll" -> {
        val dir =
          when (json.optString("direction", "down").lowercase()) {
            "up" -> ScrollDirection.UP
            "down" -> ScrollDirection.DOWN
            "left" -> ScrollDirection.LEFT
            "right" -> ScrollDirection.RIGHT
            else -> return ParsedCommandResult.Error("invalid_direction", "Scroll direction must be up, down, left, or right")
          }
        val amount = json.optInt("amount", 3).coerceIn(1, 10)
        ParsedCommandResult.Success(CursorCommand.Scroll(dir, amount, now), type)
      }
      "system.back" -> ParsedCommandResult.Success(CursorCommand.SystemAction(GlobalSystemAction.BACK, now), type)
      "system.home" -> ParsedCommandResult.Success(CursorCommand.SystemAction(GlobalSystemAction.HOME, now), type)
      "system.recents" -> ParsedCommandResult.Success(CursorCommand.SystemAction(GlobalSystemAction.RECENTS, now), type)
      "cursor.pause" -> ParsedCommandResult.Success(CursorCommand.Pause(now), type)
      "cursor.resume" -> ParsedCommandResult.Success(CursorCommand.Resume(now), type)
      "cursor.emergency_stop" -> ParsedCommandResult.Success(CursorCommand.EmergencyStop(now), type)
      else -> ParsedCommandResult.Error("unknown_command", "Unknown command type '$type'")
    }
  }

  private fun parseMove(json: JSONObject, timestampNs: Long): ParsedCommandResult {
    if (!json.has("x") || !json.has("y")) {
      return ParsedCommandResult.Error("missing_coordinates", "cursor.move requires numeric 'x' and 'y'")
    }
    val x = json.optDouble("x", Double.NaN).toFloat()
    val y = json.optDouble("y", Double.NaN).toFloat()
    if (!x.isFinite() || !y.isFinite()) {
      return ParsedCommandResult.Error("invalid_coordinates", "Coordinates 'x' and 'y' must be finite numbers")
    }

    val spaceStr = json.optString("coordinate_space", "normalized").lowercase()
    val space =
      when (spaceStr) {
        "normalized" -> CoordinateSpace.NORMALIZED
        "screen_pixels" -> CoordinateSpace.SCREEN_PIXELS
        "custom_source_coordinates", "custom_source" -> CoordinateSpace.CUSTOM_SOURCE
        else ->
          return ParsedCommandResult.Error(
            "invalid_coordinate_space",
            "coordinate_space must be 'normalized', 'screen_pixels', or 'custom_source_coordinates'",
          )
      }

    val hasMetadata =
      json.has("source_width") ||
        json.has("source_height") ||
        json.has("origin") ||
        json.has("mirror_x") ||
        json.has("mirror_y")

    val metadata =
      if (hasMetadata || space == CoordinateSpace.CUSTOM_SOURCE) {
        val srcW = json.optDouble("source_width", 1.0).toFloat()
        val srcH = json.optDouble("source_height", 1.0).toFloat()
        if (space == CoordinateSpace.CUSTOM_SOURCE && (!srcW.isFinite() || !srcH.isFinite() || srcW <= 0f || srcH <= 0f)) {
          return ParsedCommandResult.Error(
            "invalid_source_dimensions",
            "custom_source_coordinates requires positive source_width and source_height",
          )
        }
        val origin =
          when (json.optString("origin", "top_left").lowercase()) {
            "bottom_left" -> CoordinateOrigin.BOTTOM_LEFT
            else -> CoordinateOrigin.TOP_LEFT
          }
        SourceFrameMetadata(
          width = srcW.coerceAtLeast(1f),
          height = srcH.coerceAtLeast(1f),
          origin = origin,
          mirrorX = json.optBoolean("mirror_x", false),
          mirrorY = json.optBoolean("mirror_y", false),
        )
      } else {
        null
      }

    val confidence = json.optDouble("confidence", 1.0).toFloat().coerceIn(0f, 1f)
    val bypass = json.optBoolean("bypass_stabilizer", false)

    return ParsedCommandResult.Success(
      CursorCommand.Move(
        x = x,
        y = y,
        coordinateSpace = space,
        sourceMetadata = metadata,
        confidence = confidence,
        bypassStabilizer = bypass,
        timestampNs = timestampNs,
      ),
      "cursor.move",
    )
  }

  private fun parseMoveDelta(json: JSONObject, timestampNs: Long): ParsedCommandResult {
    if (!json.has("dx") || !json.has("dy")) {
      return ParsedCommandResult.Error("missing_delta", "cursor.move_delta requires numeric 'dx' and 'dy'")
    }
    val dx = json.optDouble("dx", Double.NaN).toFloat()
    val dy = json.optDouble("dy", Double.NaN).toFloat()
    if (!dx.isFinite() || !dy.isFinite()) {
      return ParsedCommandResult.Error("invalid_delta", "Delta values 'dx' and 'dy' must be finite numbers")
    }
    return ParsedCommandResult.Success(
      CursorCommand.MoveDelta(dx = dx, dy = dy, timestampNs = timestampNs),
      "cursor.move_delta",
    )
  }

  fun buildAckJson(
    type: String,
    cursorX: Float,
    cursorY: Float,
    engineState: String,
    id: String? = null,
  ): String =
    JSONObject()
      .apply {
        put("version", PROTOCOL_VERSION)
        put("ok", true)
        put("type", type)
        if (!id.isNullOrBlank()) put("id", id)
        put("state", engineState)
        put(
          "cursor",
          JSONObject().apply {
            put("x", cursorX.toDouble())
            put("y", cursorY.toDouble())
          },
        )
      }
      .toString()

  fun buildErrorJson(code: String, message: String, id: String? = null): String =
    JSONObject()
      .apply {
        put("version", PROTOCOL_VERSION)
        put("ok", false)
        put("error", code)
        put("message", message)
        if (!id.isNullOrBlank()) put("id", id)
      }
      .toString()

  fun buildStatusJson(
    engineState: String,
    activeInputSourceId: String,
    cursorX: Float,
    cursorY: Float,
    bounds: ScreenBounds,
    accessibilityConnected: Boolean,
    overlayPermitted: Boolean,
  ): String =
    JSONObject()
      .apply {
        put("version", PROTOCOL_VERSION)
        put("ok", true)
        put("engine_state", engineState)
        put("active_input_source", activeInputSourceId)
        put("accessibility_connected", accessibilityConnected)
        put("overlay_permitted", overlayPermitted)
        put(
          "cursor",
          JSONObject().apply {
            put("x", cursorX.toDouble())
            put("y", cursorY.toDouble())
          },
        )
        put(
          "screen",
          JSONObject().apply {
            put("width_px", bounds.widthPx)
            put("height_px", bounds.heightPx)
            put("density_dpi", bounds.densityDpi)
            put("rotation", bounds.rotation)
          },
        )
      }
      .toString()

  fun buildProtocolDocJson(): String =
    JSONObject()
      .apply {
        put("version", PROTOCOL_VERSION)
        put("auth", "Send 'Authorization: Bearer <token>' (HTTP/WS), '?token=<token>' (WS), or '{\"token\":\"...\", ...}' (UDP)")
        put(
          "endpoints",
          JSONArray().apply {
            put("GET /api/v1/status")
            put("GET /api/v1/protocol")
            put("POST /api/v1/command")
            put("WS /ws")
            put("UDP :<udpPort> (optional)")
          },
        )
        put(
          "commands",
          JSONArray().apply {
            put("cursor.move (x, y, coordinate_space: normalized|screen_pixels|custom_source_coordinates)")
            put("cursor.move_delta (dx, dy)")
            put("cursor.click")
            put("cursor.double_click")
            put("cursor.long_click (duration_ms)")
            put("cursor.drag (state: start|end)")
            put("cursor.scroll (direction: up|down|left|right, amount)")
            put("system.back | system.home | system.recents")
            put("cursor.pause | cursor.resume | cursor.emergency_stop")
          },
        )
      }
      .toString()
}
