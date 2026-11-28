package com.ateef.omnibot

import android.graphics.Bitmap

interface GameStrategy {
  val name: String

  suspend fun executeCycle(
    captureFrame: () -> Bitmap?,
    accessibilityService: BotAccessibilityService,
    calibrationMultiplier: Float,
    isActive: () -> Boolean,
    onTelemetry:
      (
        startX: Int,
        targetX: Int,
        targetY: Int,
        holdMs: Long,
        status: String,
        incrementTurn: Boolean,
      ) -> Unit,
    onDebugGeometry: (DebugGeometry) -> Unit,
  )

  fun reset()
}
