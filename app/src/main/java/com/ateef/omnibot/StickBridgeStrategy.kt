package com.ateef.omnibot

import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

class StickBridgeStrategy : GameStrategy {

  override val name: String = "DAY 1: STICK BRIDGE"

  private var rowPixelBuffer = IntArray(0)

  override fun reset() {
    // Visual circle tracking only; no gesture state to clear.
  }

  override suspend fun executeCycle(
    captureFrame: () -> Bitmap?,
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
  ) {
    if (!isActive()) {
      delay(100L)
      return
    }

    val frame = captureFrame()
    if (frame == null) {
      delay(40L)
      return
    }

    val screenW: Int
    val screenH: Int
    val scanTop: Int
    val scanBottom: Int
    var bestY = -1
    var bestCenterX = -1
    var bestRowCount = 0
    var startX = -1

    try {
      screenW = frame.width
      screenH = frame.height
      if (screenW < 100 || screenH < 100) {
        delay(80L)
        return
      }

      // 1. Next Pillar Target Slit Detection (TargetX, TargetY)
      scanTop = (screenH * 0.52f).toInt().coerceIn(0, screenH - 1)
      scanBottom = (screenH * 0.75f).toInt().coerceIn(scanTop, screenH - 1)
      val scanLeft = (screenW * 0.34f).toInt().coerceIn(0, screenW - 1)
      val scanRight = (screenW * 0.96f).toInt().coerceIn(scanLeft, screenW - 1)
      val roiWidth = scanRight - scanLeft + 1

      ensureRowBuffer(screenW)

      for (y in scanTop..scanBottom) {
        frame.getPixels(rowPixelBuffer, 0, screenW, scanLeft, y, roiWidth, 1)

        var runCount = 0
        var runStartX = -1
        var runSumX = 0L
        var rowBestCount = 0
        var rowBestCenterX = -1

        for (i in 0 until roiWidth) {
          val x = scanLeft + i
          if (isGoldenYellow(rowPixelBuffer[i])) {
            if (runCount == 0) {
              runStartX = x
            }
            runCount++
            runSumX += x
          } else if (runCount > 0) {
            val runWidth = x - runStartX
            if (runCount in 3..34 && runWidth in 3..36 && runCount > rowBestCount) {
              rowBestCount = runCount
              rowBestCenterX = (runSumX / runCount).toInt()
            }
            runCount = 0
            runSumX = 0L
          }
        }
        if (runCount > 0) {
          val runWidth = (scanRight + 1) - runStartX
          if (runCount in 3..34 && runWidth in 3..36 && runCount > rowBestCount) {
            rowBestCount = runCount
            rowBestCenterX = (runSumX / runCount).toInt()
          }
        }

        if (rowBestCount > bestRowCount) {
          bestRowCount = rowBestCount
          bestY = y
          bestCenterX = rowBestCenterX
        }
      }

      // 2. Left Pillar Right-Edge Detection (StartX)
      if (bestY > 0 && bestCenterX > 0) {
        val pillarBodyY = (bestY + 12).coerceAtMost(screenH - 1)
        val leftScanStart = (screenW * 0.05f).toInt().coerceIn(0, screenW - 1)
        val leftScanEnd =
          min(bestCenterX - 30, (screenW * 0.50f).toInt()).coerceIn(leftScanStart, screenW - 1)

        if (leftScanEnd > leftScanStart) {
          val leftWidth = leftScanEnd - leftScanStart + 1
          frame.getPixels(rowPixelBuffer, 0, screenW, leftScanStart, pillarBodyY, leftWidth, 1)

          var foundDarkPillar = false
          for (i in 0 until leftWidth) {
            val brightness = averageRgbBrightness(rowPixelBuffer[i])
            if (brightness < 75) {
              foundDarkPillar = true
              startX = leftScanStart + i
            } else if (foundDarkPillar && brightness > 85) {
              break
            }
          }
        }
      }
    } finally {
      frame.recycle()
    }

    if (bestCenterX <= 0 || startX <= 0 || bestCenterX <= startX + 25) {
      onDebugGeometry(DebugGeometry(scanTop = scanTop, scanBottom = scanBottom, hasTarget = false))
      onTelemetry(0, 0, 0, 0L, "Scanning for pillars...", false)
      delay(60L)
      return
    }

    // 3. Accurate Circle-Arc Geometry Overlay (visual guide only, no auto-touch)
    val rawRadius = bestCenterX - startX
    val radius = (rawRadius * (calibrationMultiplier / 1.20f)).roundToInt().coerceAtLeast(10)
    val circleTopY = max(20, bestY - radius)
    val maxTriggerY = max(20, bestY - 48)
    val triggerY = (circleTopY + 22).coerceIn(20, maxTriggerY)
    val estimatedHoldMs = (radius * 1.45f).toLong().coerceIn(220L, 2400L)

    onDebugGeometry(
      DebugGeometry(
        startX = startX,
        targetX = bestCenterX,
        bestY = bestY,
        circleTopY = circleTopY,
        triggerY = triggerY,
        radius = radius,
        scanTop = scanTop,
        scanBottom = scanBottom,
        hasTarget = true,
      )
    )
    onTelemetry(
      startX,
      bestCenterX,
      bestY,
      estimatedHoldMs,
      "Circle locked (R=${radius}px)",
      false,
    )

    delay(33L)
  }

  private fun ensureRowBuffer(minSize: Int) {
    if (rowPixelBuffer.size < minSize) {
      rowPixelBuffer = IntArray(minSize)
    }
  }

  companion object {
    internal fun averageRgbBrightness(pixel: Int): Int {
      val r = (pixel ushr 16) and 0xFF
      val g = (pixel ushr 8) and 0xFF
      val b = pixel and 0xFF
      return (r + g + b) / 3
    }

    internal fun isGoldenYellow(pixel: Int): Boolean {
      val r = ((pixel ushr 16) and 0xFF) / 255f
      val g = ((pixel ushr 8) and 0xFF) / 255f
      val b = (pixel and 0xFF) / 255f

      val max = max(r, max(g, b))
      val min = min(r, min(g, b))
      val value = max
      if (value <= 0.78f) return false

      val delta = max - min
      val saturation = if (max == 0f) 0f else delta / max
      if (saturation <= 0.25f) return false

      if (delta == 0f) return false
      var hue =
        when (max) {
          r -> 60f * (((g - b) / delta) % 6f)
          g -> 60f * (((b - r) / delta) + 2f)
          else -> 60f * (((r - g) / delta) + 4f)
        }
      if (hue < 0f) hue += 360f

      return hue in 25f..65f
    }
  }
}
