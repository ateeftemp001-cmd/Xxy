package com.ateef.omnibot

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager

class DebugOverlayView(context: Context) : View(context) {

  private var geometry: DebugGeometry = DebugGeometry()

  private val scanBandPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.argb(26, 0, 229, 255)
      style = Paint.Style.FILL
    }

  private val scanBandBorderPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.argb(95, 0, 229, 255)
      style = Paint.Style.STROKE
      strokeWidth = 2f
    }

  private val dashedCirclePaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.rgb(0, 229, 255)
      style = Paint.Style.STROKE
      strokeWidth = 4f
      pathEffect = DashPathEffect(floatArrayOf(18f, 12f), 0f)
    }

  private val yellowLinePaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.rgb(255, 214, 0)
      style = Paint.Style.STROKE
      strokeWidth = 4f
    }

  private val pinkDotPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.rgb(255, 64, 129)
      style = Paint.Style.FILL
    }

  private val greenDotPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.rgb(0, 230, 118)
      style = Paint.Style.FILL
    }

  private val orangeDotPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.rgb(255, 160, 0)
      style = Paint.Style.FILL
    }

  fun updateGeometry(newGeometry: DebugGeometry) {
    geometry = newGeometry
    postInvalidate()
  }

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    val w = width.toFloat()
    val h = height.toFloat()
    if (w <= 0f || h <= 0f) return

    // Subtle cyan translucent band highlighting the active Y scan region
    val bandTop = if (geometry.scanTop > 0) geometry.scanTop.toFloat() else h * 0.52f
    val bandBottom = if (geometry.scanBottom > 0) geometry.scanBottom.toFloat() else h * 0.75f
    canvas.drawRect(0f, bandTop, w, bandBottom, scanBandPaint)
    canvas.drawLine(0f, bandTop, w, bandTop, scanBandBorderPaint)
    canvas.drawLine(0f, bandBottom, w, bandBottom, scanBandBorderPaint)

    if (!geometry.hasTarget || geometry.radius <= 0) return

    val sx = geometry.startX.toFloat()
    val tx = geometry.targetX.toFloat()
    val by = geometry.bestY.toFloat()
    val topY = geometry.circleTopY.toFloat()
    val r = geometry.radius.toFloat()

    // Cyan dashed circle centered at (startX, bestY) with radius R
    canvas.drawCircle(sx, by, r, dashedCirclePaint)

    // Vertical yellow guide line from (startX, bestY) up to (startX, circleTopY)
    canvas.drawLine(sx, by, sx, topY, yellowLinePaint)

    // Horizontal yellow line from (startX, bestY) to (bestCenterX, bestY)
    canvas.drawLine(sx, by, tx, by, yellowLinePaint)

    // Pink dot at (startX, circleTopY)
    canvas.drawCircle(sx, topY, 10f, pinkDotPaint)

    // Green dot at startX
    canvas.drawCircle(sx, by, 10f, greenDotPaint)

    // Yellow/orange dot at bestCenterX
    canvas.drawCircle(tx, by, 10f, orangeDotPaint)
  }

  companion object {
    fun createLayoutParams(): WindowManager.LayoutParams {
      return WindowManager.LayoutParams(
          WindowManager.LayoutParams.MATCH_PARENT,
          WindowManager.LayoutParams.MATCH_PARENT,
          WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
          WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
          PixelFormat.TRANSLUCENT,
        )
        .apply {
          gravity = Gravity.TOP or Gravity.START
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode =
              WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
          }
        }
    }
  }
}
