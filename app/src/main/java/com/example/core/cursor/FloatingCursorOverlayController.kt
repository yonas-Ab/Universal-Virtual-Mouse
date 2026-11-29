package com.example.core.cursor

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.example.core.model.CursorAppearanceConfig
import com.example.core.model.CursorEngineState
import com.example.core.model.ScreenBounds
import kotlin.math.abs

class FloatingCursorOverlayController(
  private val context: Context,
  private val onTogglePause: () -> Unit,
  private val onEmergencyStop: () -> Unit,
) {
  private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
  private val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
  private val mainHandler = Handler(Looper.getMainLooper())

  private var cursorView: FloatingCursorOverlayView? = null
  private var pillView: LinearLayout? = null
  private var pillPauseButton: TextView? = null
  private var pillStatusDot: View? = null

  private var latestAppearance = CursorAppearanceConfig()
  private var latestState = CursorEngineState.STOPPED

  fun hasOverlayPermission(): Boolean = Settings.canDrawOverlays(context)

  fun getScreenBounds(): ScreenBounds {
    val densityDpi = context.resources.displayMetrics.densityDpi
    val rotation = displayManager.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: 0
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      val bounds = windowManager.currentWindowMetrics.bounds
      return ScreenBounds(bounds.width(), bounds.height(), densityDpi, rotation)
    }
    @Suppress("DEPRECATION")
    val metrics = DisplayMetrics()
    @Suppress("DEPRECATION")
    windowManager.defaultDisplay?.getRealMetrics(metrics)
    return ScreenBounds(
      widthPx = metrics.widthPixels.coerceAtLeast(1),
      heightPx = metrics.heightPixels.coerceAtLeast(1),
      densityDpi = densityDpi,
      rotation = rotation,
    )
  }

  fun show() {
    mainHandler.post {
      if (!hasOverlayPermission()) return@post
      if (cursorView == null) {
        val view = FloatingCursorOverlayView(context).apply {
          updateAppearance(latestAppearance)
        }
        val params =
          WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
              WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
              WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
              WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
          ).apply {
            gravity = Gravity.TOP or Gravity.START
          }
        runCatching {
          windowManager.addView(view, params)
          cursorView = view
        }
      }
      if (latestAppearance.showEmergencyPill) {
        showEmergencyPillInternal()
      }
    }
  }

  fun hide() {
    mainHandler.post {
      cursorView?.let {
        runCatching { windowManager.removeView(it) }
      }
      cursorView = null
      hideEmergencyPillInternal()
    }
  }

  fun updateAppearance(config: CursorAppearanceConfig) {
    latestAppearance = config
    mainHandler.post {
      cursorView?.updateAppearance(config)
      if (latestState == CursorEngineState.ACTIVE || latestState == CursorEngineState.PAUSED) {
        if (config.showEmergencyPill && hasOverlayPermission()) {
          showEmergencyPillInternal()
        } else {
          hideEmergencyPillInternal()
        }
      }
    }
  }

  fun updateCursor(x: Float, y: Float, state: CursorEngineState, dragging: Boolean) {
    latestState = state
    mainHandler.post {
      cursorView?.updateCursor(x, y, state, dragging)
      updatePillUi(state)
    }
  }

  fun triggerClickPulse() {
    mainHandler.post { cursorView?.triggerClickPulse() }
  }

  private fun overlayWindowType(): Int =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    } else {
      @Suppress("DEPRECATION")
      WindowManager.LayoutParams.TYPE_PHONE
    }

  @SuppressLint("ClickableViewAccessibility")
  private fun showEmergencyPillInternal() {
    if (pillView != null || !hasOverlayPermission()) return
    val density = context.resources.displayMetrics.density
    val padH = (10 * density).toInt()
    val padV = (6 * density).toInt()
    val minTouch = (48 * density).toInt()

    val container =
      LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(padH, padV, padH, padV)
        background =
          GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 28 * density
            setColor(Color.argb(230, 15, 23, 42))
            setStroke((1.5f * density).toInt(), Color.argb(180, 34, 211, 238))
          }
        elevation = 8 * density
      }

    val dot =
      View(context).apply {
        val size = (10 * density).toInt()
        layoutParams =
          LinearLayout.LayoutParams(size, size).apply {
            marginEnd = (8 * density).toInt()
          }
        background =
          GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.rgb(16, 185, 129))
          }
      }

    val pauseBtn =
      TextView(context).apply {
        text = "PAUSE"
        textSize = 11f
        setTextColor(Color.rgb(226, 232, 240))
        gravity = Gravity.CENTER
        minWidth = minTouch
        minHeight = minTouch
        setPadding((8 * density).toInt(), 0, (8 * density).toInt(), 0)
        setOnClickListener { onTogglePause() }
      }

    val stopBtn =
      TextView(context).apply {
        text = "STOP"
        textSize = 11f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        minWidth = minTouch
        minHeight = minTouch
        setPadding((10 * density).toInt(), 0, (10 * density).toInt(), 0)
        background =
          GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 20 * density
            setColor(Color.rgb(220, 38, 38))
          }
        setOnClickListener { onEmergencyStop() }
      }

    val dragHandle =
      ImageView(context).apply {
        setImageResource(android.R.drawable.ic_menu_sort_by_size)
        setColorFilter(Color.rgb(148, 163, 184))
        contentDescription = "Drag floating controls"
        layoutParams =
          LinearLayout.LayoutParams((24 * density).toInt(), minTouch).apply {
            marginEnd = (4 * density).toInt()
          }
      }

    container.addView(dragHandle)
    container.addView(dot)
    container.addView(pauseBtn)
    container.addView(stopBtn)

    val params =
      WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        overlayWindowType(),
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
      ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = (16 * density).toInt()
        y = (120 * density).toInt()
      }

    var startRawX = 0f
    var startRawY = 0f
    var startX = 0
    var startY = 0
    dragHandle.setOnTouchListener { _, event ->
      when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          startRawX = event.rawX
          startRawY = event.rawY
          startX = params.x
          startY = params.y
          true
        }
        MotionEvent.ACTION_MOVE -> {
          val dx = (event.rawX - startRawX).toInt()
          val dy = (event.rawY - startRawY).toInt()
          if (abs(dx) > 2 || abs(dy) > 2) {
            params.x = startX + dx
            params.y = startY + dy
            runCatching { windowManager.updateViewLayout(container, params) }
          }
          true
        }
        else -> false
      }
    }

    runCatching {
      windowManager.addView(container, params)
      pillView = container
      pillPauseButton = pauseBtn
      pillStatusDot = dot
      updatePillUi(latestState)
    }
  }

  private fun hideEmergencyPillInternal() {
    pillView?.let { runCatching { windowManager.removeView(it) } }
    pillView = null
    pillPauseButton = null
    pillStatusDot = null
  }

  private fun updatePillUi(state: CursorEngineState) {
    val dotDrawable = pillStatusDot?.background as? GradientDrawable
    when (state) {
      CursorEngineState.ACTIVE -> {
        dotDrawable?.setColor(Color.rgb(16, 185, 129))
        pillPauseButton?.text = "PAUSE"
      }
      CursorEngineState.PAUSED -> {
        dotDrawable?.setColor(Color.rgb(245, 158, 11))
        pillPauseButton?.text = "RESUME"
      }
      else -> Unit
    }
  }
}
