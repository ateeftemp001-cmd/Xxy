package com.ateef.omnibot

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class BotForegroundService : Service() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val mainHandler = Handler(Looper.getMainLooper())

  private lateinit var windowManager: WindowManager
  private lateinit var screenCaptureManager: ScreenCaptureManager
  private var debugOverlayView: DebugOverlayView? = null
  private var floatingHud: FloatingControlHud? = null

  private val strategy: GameStrategy = StickBridgeStrategy()
  private var botLoopJob: Job? = null
  private var recordingTimerJob: Job? = null

  override fun onCreate() {
    super.onCreate()
    windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    createNotificationChannel()
    screenCaptureManager =
      ScreenCaptureManager(
        context = this,
        onProjectionStopped = {
          mainHandler.post {
            BotStateRepository.updateStatus("Screen capture ended")
            stopServiceCleanly()
          }
        },
      )
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      stopServiceCleanly()
      return START_NOT_STICKY
    }

    startForegroundWithProjectionType()

    val (repoCode, repoData) = BotStateRepository.getMediaProjectionResult()
    val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, repoCode) ?: repoCode
    val resultData =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java) ?: repoData
      } else {
        @Suppress("DEPRECATION")
        intent?.getParcelableExtra<Intent>(EXTRA_RESULT_DATA) ?: repoData
      }

    if (resultCode != Activity.RESULT_OK || resultData == null) {
      Toast.makeText(this, "Screen capture permission required", Toast.LENGTH_SHORT).show()
      stopServiceCleanly()
      return START_NOT_STICKY
    }

    if (!screenCaptureManager.isProjectionActive) {
      val started = screenCaptureManager.startCapture(resultCode, resultData)
      if (!started) {
        Toast.makeText(this, "Failed to initialize MediaProjection", Toast.LENGTH_SHORT).show()
        stopServiceCleanly()
        return START_NOT_STICKY
      }
    }

    attachOverlaysIfNeeded()
    BotStateRepository.setServiceRunning(true)
    startBotWorkerLoop()

    return START_NOT_STICKY
  }

  private fun startForegroundWithProjectionType() {
    val notification = buildNotification()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      startForeground(
        NOTIFICATION_ID,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
      )
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }
  }

  private fun attachOverlaysIfNeeded() {
    if (debugOverlayView == null) {
      val overlay = DebugOverlayView(this)
      windowManager.addView(overlay, DebugOverlayView.createLayoutParams())
      debugOverlayView = overlay
    }

    if (floatingHud == null) {
      val hud =
        FloatingControlHud(
          context = this,
          windowManager = windowManager,
          onToggleActive = {
            val nowActive = BotStateRepository.toggleBotActive()
            if (!nowActive) {
              BotAccessibilityService.instance?.releaseHold()
              strategy.reset()
              debugOverlayView?.updateGeometry(DebugGeometry())
            }
          },
          onAdjustCalibration = { delta -> BotStateRepository.adjustCalibration(delta) },
          onStopService = { stopServiceCleanly() },
          onToggleRecording = { handleToggleRecording() },
        )
      hud.show()
      floatingHud = hud
    }
  }

  private fun startBotWorkerLoop() {
    if (botLoopJob?.isActive == true) return
    botLoopJob =
      serviceScope.launch(Dispatchers.Default) {
        while (isActive) {
          val state = BotStateRepository.uiState.value
          if (!state.isBotActive) {
            delay(100L)
            continue
          }

          val accessibility = BotAccessibilityService.instance
          if (accessibility == null) {
            BotStateRepository.setBotActive(false)
            BotStateRepository.updateStatus("Accessibility service disconnected")
            mainHandler.post {
              Toast.makeText(
                  this@BotForegroundService,
                  "Enable OmniBot Accessibility Service first",
                  Toast.LENGTH_SHORT,
                )
                .show()
            }
            delay(300L)
            continue
          }

          strategy.executeCycle(
            captureFrame = { screenCaptureManager.acquireLatestBitmap() },
            accessibilityService = accessibility,
            calibrationMultiplier = BotStateRepository.uiState.value.calibrationMultiplier,
            isActive = {
              isActive &&
                BotStateRepository.uiState.value.isBotActive &&
                screenCaptureManager.isProjectionActive
            },
            onTelemetry = { startX, targetX, targetY, holdMs, status, incrementTurn ->
              BotStateRepository.updateTelemetry(
                startX = startX,
                targetX = targetX,
                targetY = targetY,
                holdMs = holdMs,
                status = status,
                incrementTurn = incrementTurn,
              )
            },
            onDebugGeometry = { geometry ->
              BotStateRepository.updateDebugGeometry(geometry)
              debugOverlayView?.updateGeometry(geometry)
            },
          )
        }
      }
  }

  private fun handleToggleRecording() {
    if (screenCaptureManager.isRecording) {
      recordingTimerJob?.cancel()
      recordingTimerJob = null
      val saved = screenCaptureManager.stopRecording(saveIfValid = true)
      BotStateRepository.setRecordingState(false, 0L)
      if (saved) {
        val msg = getString(R.string.saved_video_toast)
        BotStateRepository.setLastSavedVideoMessage(msg)
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        serviceScope.launch {
          delay(3500L)
          BotStateRepository.setLastSavedVideoMessage(null)
        }
      }
    } else {
      BotStateRepository.setLastSavedVideoMessage(null)
      val started = screenCaptureManager.startRecording()
      if (started) {
        BotStateRepository.setRecordingState(true, 0L)
        recordingTimerJob?.cancel()
        recordingTimerJob =
          serviceScope.launch {
            var seconds = 0L
            while (isActive && screenCaptureManager.isRecording) {
              delay(1000L)
              seconds++
              BotStateRepository.setRecordingState(true, seconds)
            }
          }
      } else {
        Toast.makeText(this, "Unable to start screen recording", Toast.LENGTH_SHORT).show()
      }
    }
  }

  private fun stopServiceCleanly() {
    BotStateRepository.setBotActive(false)
    BotAccessibilityService.instance?.releaseHold()

    botLoopJob?.cancel()
    botLoopJob = null

    recordingTimerJob?.cancel()
    recordingTimerJob = null

    if (screenCaptureManager.isRecording) {
      val saved = screenCaptureManager.stopRecording(saveIfValid = true)
      BotStateRepository.setRecordingState(false, 0L)
      if (saved) {
        mainHandler.post {
          Toast.makeText(this, getString(R.string.saved_video_toast), Toast.LENGTH_SHORT).show()
        }
      }
    }

    floatingHud?.dismiss()
    floatingHud = null

    debugOverlayView?.let { view ->
      try {
        windowManager.removeView(view)
      } catch (_: Throwable) {}
    }
    debugOverlayView = null

    screenCaptureManager.releaseAll()
    BotStateRepository.clearMediaProjectionResult()
    BotStateRepository.setServiceRunning(false)

    stopForeground(STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  override fun onDestroy() {
    BotAccessibilityService.instance?.releaseHold()
    botLoopJob?.cancel()
    recordingTimerJob?.cancel()
    floatingHud?.dismiss()
    floatingHud = null
    debugOverlayView?.let { view ->
      try {
        windowManager.removeView(view)
      } catch (_: Throwable) {}
    }
    debugOverlayView = null
    screenCaptureManager.releaseAll()
    BotStateRepository.setServiceRunning(false)
    serviceScope.cancel()
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  private fun createNotificationChannel() {
    val channel =
      NotificationChannel(
          CHANNEL_ID,
          getString(R.string.notification_channel_name),
          NotificationManager.IMPORTANCE_LOW,
        )
        .apply { description = getString(R.string.notification_channel_description) }
    val manager = getSystemService(NotificationManager::class.java)
    manager?.createNotificationChannel(channel)
  }

  private fun buildNotification(): Notification {
    val openIntent =
      PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )

    val stopIntent =
      PendingIntent.getService(
        this,
        1,
        Intent(this, BotForegroundService::class.java).apply { action = ACTION_STOP },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(android.R.drawable.ic_menu_compass)
      .setContentTitle(getString(R.string.notification_title))
      .setContentText(getString(R.string.notification_text))
      .setContentIntent(openIntent)
      .setOngoing(true)
      .addAction(0, getString(R.string.action_stop), stopIntent)
      .build()
  }

  companion object {
    const val CHANNEL_ID = "omnibot_service_channel"
    const val NOTIFICATION_ID = 4101
    const val ACTION_STOP = "com.ateef.omnibot.ACTION_STOP"
    const val EXTRA_RESULT_CODE = "extra_result_code"
    const val EXTRA_RESULT_DATA = "extra_result_data"
  }
}
