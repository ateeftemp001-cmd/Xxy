package com.ateef.omnibot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent

class BotAccessibilityService : AccessibilityService() {

  private val gestureLock = Any()

  @Volatile private var activeStroke: GestureDescription.StrokeDescription? = null

  @Volatile private var holdActive: Boolean = false

  @Volatile private var holdX: Float = 0f

  @Volatile private var holdY: Float = 0f

  override fun onServiceConnected() {
    super.onServiceConnected()
    instance = this
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    // Vision-driven via MediaProjection; no window event parsing needed.
  }

  override fun onInterrupt() {
    releaseHold()
  }

  override fun onUnbind(intent: android.content.Intent?): Boolean {
    releaseHold()
    if (instance === this) {
      instance = null
    }
    return super.onUnbind(intent)
  }

  override fun onDestroy() {
    releaseHold()
    if (instance === this) {
      instance = null
    }
    super.onDestroy()
  }

  fun startHold(x: Float, y: Float, maxDurationMs: Long): Boolean {
    synchronized(gestureLock) {
      val path = Path().apply { moveTo(x, y) }
      val safeDuration = maxDurationMs.coerceIn(50L, 60_000L)
      val stroke = GestureDescription.StrokeDescription(path, 0L, safeDuration, true)
      val gesture = GestureDescription.Builder().addStroke(stroke).build()

      holdX = x
      holdY = y
      activeStroke = stroke
      holdActive = true

      val dispatched =
        dispatchGesture(
          gesture,
          object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
              synchronized(gestureLock) {
                if (activeStroke === stroke) {
                  holdActive = false
                  activeStroke = null
                }
              }
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
              synchronized(gestureLock) {
                if (activeStroke === stroke) {
                  holdActive = false
                  activeStroke = null
                }
              }
            }
          },
          null,
        )

      if (!dispatched) {
        holdActive = false
        activeStroke = null
      }
      return dispatched
    }
  }

  fun releaseHold() {
    synchronized(gestureLock) {
      val currentStroke = activeStroke ?: return
      if (!holdActive) {
        activeStroke = null
        return
      }
      try {
        val releasePath = Path().apply { moveTo(holdX, holdY) }
        val endStroke = currentStroke.continueStroke(releasePath, 0L, 16L, false)
        val releaseGesture = GestureDescription.Builder().addStroke(endStroke).build()
        dispatchGesture(releaseGesture, null, null)
      } catch (_: IllegalStateException) {
        // Stroke already completed or invalidated by the framework.
      } finally {
        holdActive = false
        activeStroke = null
      }
    }
  }

  fun tap(x: Float, y: Float, durationMs: Long = 50L): Boolean {
    val path = Path().apply { moveTo(x, y) }
    val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(20L, 500L), false)
    val gesture = GestureDescription.Builder().addStroke(stroke).build()
    return dispatchGesture(gesture, null, null)
  }

  companion object {
    @Volatile var instance: BotAccessibilityService? = null
      private set

    fun isConnected(): Boolean = instance != null
  }
}
