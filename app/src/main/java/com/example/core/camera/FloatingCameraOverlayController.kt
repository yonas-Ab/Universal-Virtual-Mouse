package com.example.core.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.camera.view.PreviewView
import kotlin.math.abs

/**
 * Manages a draggable, resizable, minimizable floating CameraX preview + hand-tracking overlay
 * using WindowManager TYPE_APPLICATION_OVERLAY.
 */
class FloatingCameraOverlayController(
  private val context: Context,
  private val onToggleMinimize: (Boolean) -> Unit,
  private val onFlipCamera: () -> Unit,
  private val onRequestCalibrate: () -> Unit,
  private val onStopCamera: () -> Unit,
  private val onResizeWidthDp: (Int) -> Unit,
) {
  private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
  private val mainHandler = Handler(Looper.getMainLooper())
  private val density = context.resources.displayMetrics.density

  private var rootContainer: LinearLayout? = null
  private var windowParams: WindowManager.LayoutParams? = null
  private var expandedPanel: LinearLayout? = null
  private var minimizedPill: LinearLayout? = null
  private var previewFrame: FrameLayout? = null
  private var previewView: PreviewView? = null
  private var overlayCanvas: HandTrackingOverlayCanvas? = null
  private var statusLabel: TextView? = null
  private var minimizedLabel: TextView? = null

  private var isShowing = false
  private var isMinimized = false
  private var currentWidthDp = 156
  private var latestConfig = HandTrackingConfig()

  fun hasOverlayPermission(): Boolean = Settings.canDrawOverlays(context)

  fun getPreviewView(): PreviewView? = previewView

  fun show(config: HandTrackingConfig, minimized: Boolean, onReady: (PreviewView?) -> Unit) {
    latestConfig = config
    currentWidthDp = config.previewWidthDp.coerceIn(112, 260)
    isMinimized = minimized

    mainHandler.post {
      if (!hasOverlayPermission()) {
        onReady(null)
        return@post
      }
      if (!isShowing) {
        buildAndAttachWindow()
      }
      applyConfigVisuals(config)
      applyMinimizedUi(minimized)
      onReady(if (!minimized && config.showFloatingPreview) previewView else null)
    }
  }

  fun hide() {
    mainHandler.post {
      rootContainer?.let { runCatching { windowManager.removeView(it) } }
      rootContainer = null
      windowParams = null
      expandedPanel = null
      minimizedPill = null
      previewFrame = null
      previewView = null
      overlayCanvas = null
      statusLabel = null
      minimizedLabel = null
      isShowing = false
    }
  }

  fun setMinimized(minimized: Boolean) {
    isMinimized = minimized
    mainHandler.post {
      applyMinimizedUi(minimized)
    }
  }

  fun updateConfig(config: HandTrackingConfig) {
    latestConfig = config
    currentWidthDp = config.previewWidthDp.coerceIn(112, 260)
    mainHandler.post {
      applyConfigVisuals(config)
    }
  }

  fun updateTelemetry(
    detection: HandDetectionResult,
    gestureLabel: String,
    calibrating: Boolean,
  ) {
    mainHandler.post {
      overlayCanvas?.updateState(detection, latestConfig, calibrating)
      val fpsText = if (detection.activeFps > 0f) "${detection.activeFps.toInt()}fps" else "--fps"
      val text =
        if (calibrating) "CALIBRATING..."
        else "$fpsText • $gestureLabel"
      statusLabel?.text = text
      minimizedLabel?.text = "CAM $fpsText"
    }
  }

  @SuppressLint("ClickableViewAccessibility")
  private fun buildAndAttachWindow() {
    val minTouch = (40 * density).toInt()
    val pad = (6 * density).toInt()

    val root =
      LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
      }

    // 1. Expanded Floating Camera Card
    val expanded =
      LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background =
          GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 14f * density
            setColor(Color.argb(235, 15, 23, 42))
            setStroke((1.5f * density).toInt(), Color.argb(190, 34, 211, 238))
          }
        elevation = 10f * density
      }

    // Header strip (drag + controls)
    val header =
      LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(pad, (2 * density).toInt(), pad, (2 * density).toInt())
      }

    val dragGrip =
      ImageView(context).apply {
        setImageResource(android.R.drawable.ic_menu_sort_by_size)
        setColorFilter(Color.rgb(148, 163, 184))
        contentDescription = "Drag camera window"
        layoutParams = LinearLayout.LayoutParams((22 * density).toInt(), minTouch)
      }

    val titleTxt =
      TextView(context).apply {
        text = "HAND"
        textSize = 10f
        setTextColor(Color.rgb(34, 211, 238))
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
          marginStart = (4 * density).toInt()
        }
      }

    val flipBtn =
      makeActionText("CAM", Color.rgb(226, 232, 240)) {
        onFlipCamera()
      }
    val calBtn =
      makeActionText("CAL", Color.rgb(245, 158, 11)) {
        onRequestCalibrate()
      }
    val minBtn =
      makeActionText("_", Color.rgb(226, 232, 240)) {
        onToggleMinimize(true)
      }
    val closeBtn =
      makeActionText("X", Color.rgb(239, 68, 68)) {
        onStopCamera()
      }

    header.addView(dragGrip)
    header.addView(titleTxt)
    header.addView(flipBtn)
    header.addView(calBtn)
    header.addView(minBtn)
    header.addView(closeBtn)

    // Preview + Canvas Stack
    val widthPx = (currentWidthDp * density).toInt()
    val heightPx = (widthPx * 4f / 3f).toInt()

    val frame =
      FrameLayout(context).apply {
        layoutParams = LinearLayout.LayoutParams(widthPx, heightPx)
        setBackgroundColor(Color.BLACK)
      }

    val pv =
      PreviewView(context).apply {
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        scaleType = PreviewView.ScaleType.FILL_CENTER
        layoutParams = FrameLayout.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.MATCH_PARENT,
        )
      }

    val canvas =
      HandTrackingOverlayCanvas(context).apply {
        layoutParams = FrameLayout.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.MATCH_PARENT,
        )
      }

    frame.addView(pv)
    frame.addView(canvas)

    // Footer status + resize toggle
    val footer =
      LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(pad, (2 * density).toInt(), pad, (4 * density).toInt())
      }

    val status =
      TextView(context).apply {
        text = "Starting camera..."
        textSize = 10f
        setTextColor(Color.rgb(203, 213, 225))
        maxLines = 1
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
      }

    val resizeBtn =
      makeActionText("SIZE", Color.rgb(34, 211, 238)) {
        val nextWidth =
          when {
            currentWidthDp < 145 -> 164
            currentWidthDp < 195 -> 212
            else -> 124
          }
        currentWidthDp = nextWidth
        applyFrameDimensions()
        onResizeWidthDp(nextWidth)
      }

    footer.addView(status)
    footer.addView(resizeBtn)

    expanded.addView(header)
    expanded.addView(frame)
    expanded.addView(footer)

    // 2. Minimized Floating Pill
    val pill =
      LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding((10 * density).toInt(), (4 * density).toInt(), (8 * density).toInt(), (4 * density).toInt())
        background =
          GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 24f * density
            setColor(Color.argb(235, 15, 23, 42))
            setStroke((1.5f * density).toInt(), Color.argb(190, 16, 185, 129))
          }
        elevation = 8f * density
        visibility = View.GONE
      }

    val pillDrag =
      ImageView(context).apply {
        setImageResource(android.R.drawable.ic_menu_sort_by_size)
        setColorFilter(Color.rgb(148, 163, 184))
        contentDescription = "Drag minimized camera"
        layoutParams = LinearLayout.LayoutParams((20 * density).toInt(), (36 * density).toInt())
      }

    val pillTxt =
      TextView(context).apply {
        text = "CAM"
        textSize = 11f
        setTextColor(Color.rgb(34, 211, 238))
        setPadding((6 * density).toInt(), 0, (6 * density).toInt(), 0)
      }

    val pillExpand =
      makeActionText("OPEN", Color.rgb(16, 185, 129)) {
        onToggleMinimize(false)
      }
    val pillStop =
      makeActionText("X", Color.rgb(239, 68, 68)) {
        onStopCamera()
      }

    pill.addView(pillDrag)
    pill.addView(pillTxt)
    pill.addView(pillExpand)
    pill.addView(pillStop)

    root.addView(expanded)
    root.addView(pill)

    val params =
      WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        overlayWindowType(),
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
      ).apply {
        gravity = Gravity.TOP or Gravity.END
        x = (14 * density).toInt()
        y = (110 * density).toInt()
      }

    attachDragBehavior(header, root, params, isGravityEnd = true)
    attachDragBehavior(pillDrag, root, params, isGravityEnd = true)

    runCatching {
      windowManager.addView(root, params)
      rootContainer = root
      windowParams = params
      expandedPanel = expanded
      minimizedPill = pill
      previewFrame = frame
      previewView = pv
      overlayCanvas = canvas
      statusLabel = status
      minimizedLabel = pillTxt
      isShowing = true
    }
  }

  private fun makeActionText(label: String, textColor: Int, onClick: () -> Unit): TextView =
    TextView(context).apply {
      text = label
      textSize = 10f
      setTextColor(textColor)
      gravity = Gravity.CENTER
      minWidth = (30 * density).toInt()
      minHeight = (36 * density).toInt()
      setPadding((5 * density).toInt(), 0, (5 * density).toInt(), 0)
      setOnClickListener { onClick() }
    }

  @SuppressLint("ClickableViewAccessibility")
  private fun attachDragBehavior(
    handle: View,
    root: View,
    params: WindowManager.LayoutParams,
    isGravityEnd: Boolean,
  ) {
    var startRawX = 0f
    var startRawY = 0f
    var startX = 0
    var startY = 0
    handle.setOnTouchListener { _, event ->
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
            params.x = if (isGravityEnd) startX - dx else startX + dx
            params.y = startY + dy
            runCatching { windowManager.updateViewLayout(root, params) }
          }
          true
        }
        else -> false
      }
    }
  }

  private fun applyConfigVisuals(config: HandTrackingConfig) {
    rootContainer?.alpha = config.previewOpacity.coerceIn(0.35f, 1.0f)
    applyFrameDimensions()
  }

  private fun applyFrameDimensions() {
    val frame = previewFrame ?: return
    val widthPx = (currentWidthDp * density).toInt()
    val heightPx = (widthPx * 4f / 3f).toInt()
    frame.layoutParams = LinearLayout.LayoutParams(widthPx, heightPx)
    frame.requestLayout()
  }

  private fun applyMinimizedUi(minimized: Boolean) {
    val showExpanded = !minimized && latestConfig.showFloatingPreview
    expandedPanel?.visibility = if (showExpanded) View.VISIBLE else View.GONE
    minimizedPill?.visibility = if (showExpanded) View.GONE else View.VISIBLE
  }

  private fun overlayWindowType(): Int =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    } else {
      @Suppress("DEPRECATION")
      WindowManager.LayoutParams.TYPE_PHONE
    }
}
