package com.ateef.omnibot

data class DebugGeometry(
  val startX: Int = 0,
  val targetX: Int = 0,
  val bestY: Int = 0,
  val circleTopY: Int = 0,
  val triggerY: Int = 0,
  val radius: Int = 0,
  val scanTop: Int = 0,
  val scanBottom: Int = 0,
  val hasTarget: Boolean = false,
)

data class BotUiState(
  val isAccessibilityEnabled: Boolean = false,
  val isOverlayPermissionGranted: Boolean = false,
  val isMediaProjectionGranted: Boolean = false,
  val isNotificationsGranted: Boolean = true,
  val isOverlayServiceRunning: Boolean = false,
  val isBotActive: Boolean = false,
  val currentStrategyName: String = "DAY 1: STICK BRIDGE",
  val calibrationMultiplier: Float = 1.20f,
  val startX: Int = 0,
  val targetX: Int = 0,
  val targetY: Int = 0,
  val lastHoldMs: Long = 0L,
  val turnsCompleted: Int = 0,
  val statusMessage: String = "Standby",
  val debugGeometry: DebugGeometry = DebugGeometry(),
  val isRecording: Boolean = false,
  val recordingDurationSec: Long = 0L,
  val lastSavedVideoMessage: String? = null,
) {
  val allPermissionsReady: Boolean
    get() = isAccessibilityEnabled && isOverlayPermissionGranted && isMediaProjectionGranted
}
