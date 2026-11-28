package com.example.core.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.text.TextUtils
import com.example.core.model.GlobalSystemAction
import com.example.core.model.InteractionFeedback
import com.example.core.model.ScreenBounds
import com.example.core.model.ScrollDirection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Decoupled bridge between CursorEngine and CursorAccessibilityService.
 */
object AccessibilityBridge {
  private var service: CursorAccessibilityService? = null

  private val _isConnected = MutableStateFlow(false)
  val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

  private val _isDragging = MutableStateFlow(false)
  val isDragging: StateFlow<Boolean> = _isDragging.asStateFlow()

  private val _lastFeedback = MutableStateFlow(InteractionFeedback())
  val lastFeedback: StateFlow<InteractionFeedback> = _lastFeedback.asStateFlow()

  fun attachService(instance: CursorAccessibilityService) {
    service = instance
    _isConnected.value = true
    reportFeedback("Accessibility Service", true, "Connected and ready for touch gestures")
  }

  fun detachService(instance: CursorAccessibilityService) {
    if (service === instance) {
      service = null
      _isConnected.value = false
      _isDragging.value = false
      reportFeedback("Accessibility Service", false, "Service disconnected")
    }
  }

  fun isServiceEnabledInSettings(context: Context): Boolean {
    val expected = ComponentName(context, CursorAccessibilityService::class.java).flattenToString()
    val enabledServices =
      Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
      ) ?: return false

    val splitter = TextUtils.SimpleStringSplitter(':')
    splitter.setString(enabledServices)
    while (splitter.hasNext()) {
      if (splitter.next().equals(expected, ignoreCase = true)) {
        return true
      }
    }
    return false
  }

  fun click(x: Float, y: Float): Boolean {
    val svc = requireService("Click") ?: return false
    return svc.performClick(x, y)
  }

  fun doubleClick(x: Float, y: Float): Boolean {
    val svc = requireService("Double Click") ?: return false
    return svc.performDoubleClick(x, y)
  }

  fun longClick(x: Float, y: Float, durationMs: Long = 550L): Boolean {
    val svc = requireService("Long Click") ?: return false
    return svc.performLongClick(x, y, durationMs)
  }

  fun dragStart(x: Float, y: Float): Boolean {
    val svc = requireService("Drag Start") ?: return false
    val started = svc.performDragStart(x, y)
    if (started) _isDragging.value = true
    return started
  }

  fun dragMove(x: Float, y: Float) {
    if (!_isDragging.value) return
    service?.performDragMove(x, y)
  }

  fun dragEnd(x: Float, y: Float): Boolean {
    val svc = requireService("Drag End") ?: run {
      _isDragging.value = false
      return false
    }
    val ended = svc.performDragEnd(x, y)
    _isDragging.value = false
    return ended
  }

  fun cancelActiveDrag() {
    if (_isDragging.value) {
      service?.cancelDragGesture()
      _isDragging.value = false
      reportFeedback("Drag Cancelled", true, "Active drag released safely")
    }
  }

  fun scroll(x: Float, y: Float, direction: ScrollDirection, amount: Int, bounds: ScreenBounds): Boolean {
    val svc = requireService("Scroll ${direction.name}") ?: return false
    return svc.performScroll(x, y, direction, amount, bounds)
  }

  fun systemAction(action: GlobalSystemAction): Boolean {
    val svc = requireService("System ${action.name}") ?: return false
    val globalId =
      when (action) {
        GlobalSystemAction.BACK -> AccessibilityService.GLOBAL_ACTION_BACK
        GlobalSystemAction.HOME -> AccessibilityService.GLOBAL_ACTION_HOME
        GlobalSystemAction.RECENTS -> AccessibilityService.GLOBAL_ACTION_RECENTS
      }
    val ok = svc.performGlobalAction(globalId)
    reportFeedback(
      "System ${action.name}",
      ok,
      if (ok) "Global action executed" else "Global action rejected by system",
    )
    return ok
  }

  internal fun reportFeedback(action: String, succeeded: Boolean, detail: String) {
    _lastFeedback.value =
      InteractionFeedback(
        timestampMs = System.currentTimeMillis(),
        actionName = action,
        succeeded = succeeded,
        detail = detail,
      )
  }

  private fun requireService(action: String): CursorAccessibilityService? {
    val svc = service
    if (svc == null) {
      reportFeedback(action, false, "Enable Virtual Mouse in Android Accessibility Settings first")
    }
    return svc
  }
}
