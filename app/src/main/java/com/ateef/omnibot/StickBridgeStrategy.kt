package com.ateef.omnibot

import android.graphics.Bitmap
import android.os.SystemClock
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

class StickBridgeStrategy : GameStrategy {

  override val name: String = "DAY 1: STICK BRIDGE"

  private var consecutiveMissingPillarFrames = 0
  private var firstMissingFrameMs = 0L

  private var rowPixelBuffer = IntArray(0)
  private var livePatchBuffer = IntArray(0)

  override fun reset() {
    consecutiveMissingPillarFrames = 0
    firstMissingFrameMs = 0L
  }

  override suspend fun executeCycle(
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
  ) {
    if (!isActive()) {
      delay(100L)
      return
    }

    val frame = captureFrame()
    if (frame == null) {
      delay(60L)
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
    var fallenBridgeDetected = false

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

      // 3. Fallen-Bridge Ignore Guard
      if (startX > 0 && bestCenterX > startX + 25) {
        val midX = (startX + bestCenterX) / 2
        val gapLeft = (midX - 15).coerceAtLeast(0)
        val gapRight = (midX + 15).coerceAtMost(screenW - 1)
        val gapTop = (bestY - 4).coerceAtLeast(0)
        val gapBottom = (bestY + 4).coerceAtMost(screenH - 1)
        val gapW = gapRight - gapLeft + 1
        val gapH = gapBottom - gapTop + 1

        var bridgeYellowCount = 0
        for (gy in gapTop..gapBottom) {
          frame.getPixels(rowPixelBuffer, 0, screenW, gapLeft, gy, gapW, 1)
          for (i in 0 until gapW) {
            if (isGoldenYellow(rowPixelBuffer[i])) {
              bridgeYellowCount++
              if (bridgeYellowCount >= 4) {
                fallenBridgeDetected = true
                break
              }
            }
          }
          if (fallenBridgeDetected) break
        }
      }
    } finally {
      frame.recycle()
    }

    // 5. Safe Game-Over Auto-Replay Detection (only when pillar detection fails)
    if (bestCenterX <= 0 || startX <= 0 || bestCenterX <= startX + 25) {
      onDebugGeometry(DebugGeometry(scanTop = scanTop, scanBottom = scanBottom, hasTarget = false))
      if (consecutiveMissingPillarFrames == 0) {
        firstMissingFrameMs = SystemClock.elapsedRealtime()
      }
      consecutiveMissingPillarFrames++

      val elapsedMissingMs = SystemClock.elapsedRealtime() - firstMissingFrameMs
      if (consecutiveMissingPillarFrames >= 3 && elapsedMissingMs >= 600L) {
        accessibilityService.tap(screenW * 0.50f, screenH * 0.62f)
        consecutiveMissingPillarFrames = 0
        firstMissingFrameMs = 0L
        onTelemetry(0, 0, 0, 0L, "Game Over -> Auto-Replay", false)
        delay(1400L)
      } else {
        delay(200L)
      }
      return
    }

    // Active pillars detected -> reset Game-Over counter immediately
    consecutiveMissingPillarFrames = 0
    firstMissingFrameMs = 0L

    if (fallenBridgeDetected) {
      onDebugGeometry(DebugGeometry(scanTop = scanTop, scanBottom = scanBottom, hasTarget = false))
      onTelemetry(startX, bestCenterX, bestY, 0L, "Bridge crossing in progress...", false)
      delay(250L)
      return
    }

    // 4. Circle-Arc Geometry & Live Rising-Stick Top-Touch Release
    val rawRadius = bestCenterX - startX
    val radius = (rawRadius * (calibrationMultiplier / 1.20f)).roundToInt().coerceAtLeast(10)
    val circleTopY = max(20, bestY - radius)
    val maxTriggerY = max(20, bestY - 48)
    val triggerY = (circleTopY + 22).coerceIn(20, maxTriggerY)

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

    val maxSafeHoldMs = (radius * 1.45f).toLong().coerceIn(220L, 2400L)
    val holdStarted =
      accessibilityService.startHold(screenW * 0.50f, screenH * 0.80f, maxSafeHoldMs)
    if (!holdStarted) {
      delay(120L)
      return
    }

    val holdStartNs = System.nanoTime()
    val scanPatchLeft = (startX - 10).coerceIn(0, screenW - 1)
    val scanPatchRight = (startX + 16).coerceIn(scanPatchLeft, screenW - 1)
    val scanPatchTop = (triggerY - 8).coerceIn(0, screenH - 1)
    val scanPatchBottom = (triggerY + 8).coerceIn(scanPatchTop, screenH - 1)
    val patchW = scanPatchRight - scanPatchLeft + 1
    val patchH = scanPatchBottom - scanPatchTop + 1
    ensureLivePatchBuffer(patchW * patchH)

    var released = false
    try {
      while (isActive()) {
        val elapsedMs = (System.nanoTime() - holdStartNs) / 1_000_000L
        if (elapsedMs >= maxSafeHoldMs) {
          break
        }

        val liveFrame = captureFrame()
        var touchedTop = false
        if (liveFrame != null) {
          try {
            liveFrame.getPixels(
              livePatchBuffer,
              0,
              patchW,
              scanPatchLeft,
              scanPatchTop,
              patchW,
              patchH,
            )
            for (idx in 0 until (patchW * patchH)) {
              if (isGoldenYellow(livePatchBuffer[idx])) {
                touchedTop = true
                break
              }
            }
          } finally {
            liveFrame.recycle()
          }
        }

        if (touchedTop) {
          accessibilityService.releaseHold()
          released = true
          val actualHoldMs = ((System.nanoTime() - holdStartNs) / 1_000_000L).coerceAtLeast(1L)
          onTelemetry(
            startX,
            bestCenterX,
            bestY,
            actualHoldMs,
            "Released at ${actualHoldMs}ms",
            true,
          )
          delay(actualHoldMs + 3200L)
          return
        }

        delay(16L)
      }
    } finally {
      if (!released) {
        accessibilityService.releaseHold()
      }
    }

    val fallbackHoldMs = ((System.nanoTime() - holdStartNs) / 1_000_000L).coerceAtLeast(1L)
    onTelemetry(
      startX,
      bestCenterX,
      bestY,
      fallbackHoldMs,
      if (isActive()) "Max hold cap (${fallbackHoldMs}ms)" else "Paused",
      isActive(),
    )
    if (isActive()) {
      delay(fallbackHoldMs + 3200L)
    }
  }

  private fun ensureRowBuffer(minSize: Int) {
    if (rowPixelBuffer.size < minSize) {
      rowPixelBuffer = IntArray(minSize)
    }
  }

  private fun ensureLivePatchBuffer(minSize: Int) {
    if (livePatchBuffer.size < minSize) {
      livePatchBuffer = IntArray(minSize)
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
