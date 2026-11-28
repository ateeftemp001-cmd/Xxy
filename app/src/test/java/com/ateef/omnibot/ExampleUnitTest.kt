package com.ateef.omnibot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
  @Test
  fun goldenYellowDetection_matchesTargetSlitHsvThresholds() {
    // Pure ARGB hex colors so this unit test runs cleanly on the host JVM without Android mocks
    val brightGold = 0xFFFFD700.toInt() // Hue ~51, Sat 1.0, Val 1.0
    val paleGold = 0xFFE6C880.toInt() // Hue ~42, Sat 0.44, Val 0.90
    val darkPillar = 0xFF202428.toInt() // Dark pillar body
    val cyanHud = 0xFF00E5FF.toInt() // Cyan overlay

    assertTrue(StickBridgeStrategy.isGoldenYellow(brightGold))
    assertTrue(StickBridgeStrategy.isGoldenYellow(paleGold))
    assertFalse(StickBridgeStrategy.isGoldenYellow(darkPillar))
    assertFalse(StickBridgeStrategy.isGoldenYellow(cyanHud))
    assertTrue(StickBridgeStrategy.averageRgbBrightness(darkPillar) < 75)
  }

  @Test
  fun calibrationStepper_stepsCleanlyWithoutFloatDrift() {
    BotStateRepository.adjustCalibration(0.02f)
    assertEquals(1.22f, BotStateRepository.uiState.value.calibrationMultiplier, 0.0001f)
    BotStateRepository.adjustCalibration(-0.02f)
    assertEquals(1.20f, BotStateRepository.uiState.value.calibrationMultiplier, 0.0001f)
  }
}
