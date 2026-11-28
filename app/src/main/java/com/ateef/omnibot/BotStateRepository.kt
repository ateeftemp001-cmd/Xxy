package com.ateef.omnibot

import android.app.Activity
import android.content.Intent
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object BotStateRepository {
  private val _uiState = MutableStateFlow(BotUiState())
  val uiState: StateFlow<BotUiState> = _uiState.asStateFlow()

  @Volatile private var pendingProjectionResultCode: Int = Activity.RESULT_CANCELED

  @Volatile private var pendingProjectionData: Intent? = null

  fun setMediaProjectionResult(resultCode: Int, data: Intent?) {
    pendingProjectionResultCode = resultCode
    pendingProjectionData = data
    _uiState.update {
      it.copy(
        isMediaProjectionGranted = (resultCode == Activity.RESULT_OK && data != null),
        statusMessage =
          if (resultCode == Activity.RESULT_OK && data != null) {
            "Screen capture ready"
          } else {
            "Screen capture denied"
          },
      )
    }
  }

  fun getMediaProjectionResult(): Pair<Int, Intent?> =
    pendingProjectionResultCode to pendingProjectionData

  fun clearMediaProjectionResult() {
    pendingProjectionResultCode = Activity.RESULT_CANCELED
    pendingProjectionData = null
    _uiState.update { it.copy(isMediaProjectionGranted = false) }
  }

  fun updatePermissions(
    accessibilityEnabled: Boolean,
    overlayGranted: Boolean,
    notificationsGranted: Boolean,
  ) {
    _uiState.update { state ->
      state.copy(
        isAccessibilityEnabled = accessibilityEnabled,
        isOverlayPermissionGranted = overlayGranted,
        isNotificationsGranted = notificationsGranted,
      )
    }
  }

  fun setServiceRunning(running: Boolean) {
    _uiState.update { state ->
      if (running) {
        state.copy(
          isOverlayServiceRunning = true,
          isBotActive = false,
          statusMessage = "HUD Ready (Paused)",
        )
      } else {
        state.copy(
          isOverlayServiceRunning = false,
          isBotActive = false,
          isRecording = false,
          recordingDurationSec = 0L,
          debugGeometry = DebugGeometry(),
          statusMessage = "Standby",
        )
      }
    }
  }

  fun setBotActive(active: Boolean) {
    _uiState.update { state ->
      state.copy(
        isBotActive = active,
        statusMessage = if (active) "Scanning Stick-Bridge..." else "Paused",
      )
    }
  }

  fun toggleBotActive(): Boolean {
    var nowActive = false
    _uiState.update { state ->
      nowActive = !state.isBotActive
      state.copy(
        isBotActive = nowActive,
        statusMessage = if (nowActive) "Scanning Stick-Bridge..." else "Paused",
      )
    }
    return nowActive
  }

  fun adjustCalibration(delta: Float) {
    _uiState.update { state ->
      val stepped = ((state.calibrationMultiplier + delta) * 100f).roundToInt() / 100f
      state.copy(calibrationMultiplier = stepped.coerceIn(0.60f, 2.00f))
    }
  }

  fun updateTelemetry(
    startX: Int,
    targetX: Int,
    targetY: Int,
    holdMs: Long,
    status: String? = null,
    incrementTurn: Boolean = false,
  ) {
    _uiState.update { state ->
      state.copy(
        startX = startX,
        targetX = targetX,
        targetY = targetY,
        lastHoldMs = holdMs,
        turnsCompleted = if (incrementTurn) state.turnsCompleted + 1 else state.turnsCompleted,
        statusMessage = status ?: state.statusMessage,
      )
    }
  }

  fun updateDebugGeometry(geometry: DebugGeometry) {
    _uiState.update { it.copy(debugGeometry = geometry) }
  }

  fun updateStatus(status: String) {
    _uiState.update { it.copy(statusMessage = status) }
  }

  fun setRecordingState(recording: Boolean, durationSec: Long = 0L) {
    _uiState.update { it.copy(isRecording = recording, recordingDurationSec = durationSec) }
  }

  fun setLastSavedVideoMessage(message: String?) {
    _uiState.update { it.copy(lastSavedVideoMessage = message) }
  }
}
