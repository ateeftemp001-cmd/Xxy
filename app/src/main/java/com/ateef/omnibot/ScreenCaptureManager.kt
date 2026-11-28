package com.ateef.omnibot

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.view.WindowManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ScreenCaptureManager(
  private val context: Context,
  private val onProjectionStopped: () -> Unit,
) {
  private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
  private val projectionManager =
    context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
  private val mainHandler = Handler(Looper.getMainLooper())

  private val captureLock = Any()
  private val recordLock = Any()

  private var mediaProjection: MediaProjection? = null
  private var projectionCallback: MediaProjection.Callback? = null
  private var imageReader: ImageReader? = null
  private var captureVirtualDisplay: VirtualDisplay? = null

  private var mediaRecorder: MediaRecorder? = null
  private var recorderVirtualDisplay: VirtualDisplay? = null
  private var recorderPfd: ParcelFileDescriptor? = null
  private var recorderUri: Uri? = null

  @Volatile var isProjectionActive: Boolean = false
    private set

  @Volatile var isRecording: Boolean = false
    private set

  var screenWidth: Int = 1080
    private set

  var screenHeight: Int = 2400
    private set

  private var densityDpi: Int = DisplayMetrics.DENSITY_DEFAULT

  init {
    refreshDisplayMetrics()
  }

  private fun refreshDisplayMetrics() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      val bounds = windowManager.maximumWindowMetrics.bounds
      screenWidth = bounds.width().coerceAtLeast(1)
      screenHeight = bounds.height().coerceAtLeast(1)
      densityDpi = context.resources.configuration.densityDpi
    } else {
      @Suppress("DEPRECATION")
      val metrics = DisplayMetrics().also { windowManager.defaultDisplay.getRealMetrics(it) }
      screenWidth = metrics.widthPixels.coerceAtLeast(1)
      screenHeight = metrics.heightPixels.coerceAtLeast(1)
      densityDpi = metrics.densityDpi
    }
  }

  fun startCapture(resultCode: Int, data: Intent): Boolean {
    synchronized(captureLock) {
      releaseCaptureOnly()
      refreshDisplayMetrics()

      val projection = projectionManager.getMediaProjection(resultCode, data) ?: return false
      val callback =
        object : MediaProjection.Callback() {
          override fun onStop() {
            isProjectionActive = false
            stopRecording(saveIfValid = true)
            releaseCaptureOnly()
            onProjectionStopped()
          }
        }
      projection.registerCallback(callback, mainHandler)

      val reader = ImageReader.newInstance(screenWidth, screenHeight, PixelFormat.RGBA_8888, 2)
      val virtualDisplay =
        projection.createVirtualDisplay(
          "OmniBotCapture",
          screenWidth,
          screenHeight,
          densityDpi,
          DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
          reader.surface,
          null,
          mainHandler,
        )

      mediaProjection = projection
      projectionCallback = callback
      imageReader = reader
      captureVirtualDisplay = virtualDisplay
      isProjectionActive = true
      return true
    }
  }

  fun acquireLatestBitmap(): Bitmap? {
    synchronized(captureLock) {
      val reader = imageReader ?: return null
      if (!isProjectionActive) return null
      val image = reader.acquireLatestImage() ?: return null
      var paddedBitmap: Bitmap? = null
      try {
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        if (pixelStride <= 0) return null

        val rowPadding = rowStride - pixelStride * screenWidth
        val bitmapWidth = screenWidth + rowPadding / pixelStride
        paddedBitmap = Bitmap.createBitmap(bitmapWidth, screenHeight, Bitmap.Config.ARGB_8888)
        paddedBitmap.copyPixelsFromBuffer(buffer)

        return if (rowPadding == 0) {
          val result = paddedBitmap
          paddedBitmap = null
          result
        } else {
          Bitmap.createBitmap(paddedBitmap, 0, 0, screenWidth, screenHeight)
        }
      } catch (_: Throwable) {
        return null
      } finally {
        paddedBitmap?.recycle()
        image.close()
      }
    }
  }

  fun startRecording(): Boolean {
    synchronized(recordLock) {
      if (isRecording) return true
      val projection = mediaProjection ?: return false
      if (!isProjectionActive) return false

      val recWidth = 720
      val recHeight = 1600
      val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
      val displayName = "OmniBot_$timestamp.mp4"

      val values =
        ContentValues().apply {
          put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
          put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
          put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/OmniBot")
          put(MediaStore.Video.Media.IS_PENDING, 1)
        }

      val resolver = context.contentResolver
      val uri =
        resolver.insert(
          MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
          values,
        ) ?: return false

      var pfd: ParcelFileDescriptor? = null
      var recorder: MediaRecorder? = null
      var recDisplay: VirtualDisplay? = null

      try {
        pfd = resolver.openFileDescriptor(uri, "rw") ?: throw IllegalStateException("No PFD")
        recorder =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
          } else {
            @Suppress("DEPRECATION") MediaRecorder()
          }

        recorder.apply {
          setVideoSource(MediaRecorder.VideoSource.SURFACE)
          setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
          setVideoEncoder(MediaRecorder.VideoEncoder.H264)
          setVideoSize(recWidth, recHeight)
          setVideoFrameRate(30)
          setVideoEncodingBitRate(4_000_000)
          setOutputFile(pfd.fileDescriptor)
          prepare()
        }

        recDisplay =
          projection.createVirtualDisplay(
            "OmniBotRecorder",
            recWidth,
            recHeight,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            recorder.surface,
            null,
            mainHandler,
          )

        recorder.start()

        mediaRecorder = recorder
        recorderVirtualDisplay = recDisplay
        recorderPfd = pfd
        recorderUri = uri
        isRecording = true
        return true
      } catch (_: Throwable) {
        try {
          recDisplay?.release()
        } catch (_: Throwable) {}
        try {
          recorder?.reset()
          recorder?.release()
        } catch (_: Throwable) {}
        try {
          pfd?.close()
        } catch (_: Throwable) {}
        try {
          resolver.delete(uri, null, null)
        } catch (_: Throwable) {}
        return false
      }
    }
  }

  fun stopRecording(saveIfValid: Boolean = true): Boolean {
    synchronized(recordLock) {
      if (!isRecording && mediaRecorder == null) return false

      var saved = false
      val recorder = mediaRecorder
      val recDisplay = recorderVirtualDisplay
      val pfd = recorderPfd
      val uri = recorderUri

      mediaRecorder = null
      recorderVirtualDisplay = null
      recorderPfd = null
      recorderUri = null
      isRecording = false

      try {
        if (saveIfValid) {
          recorder?.stop()
          saved = true
        }
      } catch (_: RuntimeException) {
        saved = false
      } finally {
        try {
          recorder?.reset()
        } catch (_: Throwable) {}
        try {
          recorder?.release()
        } catch (_: Throwable) {}
        try {
          recDisplay?.release()
        } catch (_: Throwable) {}
        try {
          pfd?.close()
        } catch (_: Throwable) {}
      }

      if (uri != null) {
        try {
          if (saved) {
            val doneValues = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
            context.contentResolver.update(uri, doneValues, null, null)
          } else {
            context.contentResolver.delete(uri, null, null)
          }
        } catch (_: Throwable) {
          saved = false
        }
      }
      return saved
    }
  }

  private fun releaseCaptureOnly() {
    try {
      captureVirtualDisplay?.release()
    } catch (_: Throwable) {}
    captureVirtualDisplay = null

    try {
      imageReader?.close()
    } catch (_: Throwable) {}
    imageReader = null

    val projection = mediaProjection
    val callback = projectionCallback
    mediaProjection = null
    projectionCallback = null
    isProjectionActive = false

    if (projection != null) {
      if (callback != null) {
        try {
          projection.unregisterCallback(callback)
        } catch (_: Throwable) {}
      }
      try {
        projection.stop()
      } catch (_: Throwable) {}
    }
  }

  fun releaseAll() {
    stopRecording(saveIfValid = true)
    synchronized(captureLock) { releaseCaptureOnly() }
  }
}
