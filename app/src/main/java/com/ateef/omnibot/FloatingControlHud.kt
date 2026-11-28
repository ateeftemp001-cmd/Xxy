package com.ateef.omnibot

import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import java.util.Locale
import kotlin.math.roundToInt

class FloatingControlHud(
  private val context: Context,
  private val windowManager: WindowManager,
  private val onToggleActive: () -> Unit,
  private val onAdjustCalibration: (Float) -> Unit,
  private val onStopService: () -> Unit,
  private val onToggleRecording: () -> Unit,
) {
  private var composeView: ComposeView? = null
  private var lifecycleOwner: HudLifecycleOwner? = null
  private var layoutParams: WindowManager.LayoutParams? = null
  private var isAttached = false

  fun show() {
    if (isAttached) return

    val owner = HudLifecycleOwner().apply { onAttach() }
    val params =
      WindowManager.LayoutParams(
          WindowManager.LayoutParams.WRAP_CONTENT,
          WindowManager.LayoutParams.WRAP_CONTENT,
          WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
          WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
          PixelFormat.TRANSLUCENT,
        )
        .apply {
          gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
          x = 0
          y = 96
        }

    val view =
      ComposeView(context).apply {
        setViewTreeLifecycleOwner(owner)
        setViewTreeViewModelStoreOwner(owner)
        setViewTreeSavedStateRegistryOwner(owner)
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        setContent {
          val state by BotStateRepository.uiState.collectAsState()
          HudOverlayCard(
            state = state,
            onDrag = { dx, dy ->
              val currentParams = this@FloatingControlHud.layoutParams ?: return@HudOverlayCard
              currentParams.x += dx.roundToInt()
              currentParams.y += dy.roundToInt()
              try {
                windowManager.updateViewLayout(this, currentParams)
              } catch (_: Throwable) {}
            },
            onToggleActive = onToggleActive,
            onAdjustCalibration = onAdjustCalibration,
            onStopService = onStopService,
            onToggleRecording = onToggleRecording,
          )
        }
      }

    lifecycleOwner = owner
    layoutParams = params
    composeView = view
    windowManager.addView(view, params)
    isAttached = true
  }

  fun dismiss() {
    if (!isAttached) return
    val view = composeView
    composeView = null
    layoutParams = null
    isAttached = false

    if (view != null) {
      try {
        windowManager.removeView(view)
      } catch (_: Throwable) {}
    }
    lifecycleOwner?.onDetach()
    lifecycleOwner = null
  }

  private class HudLifecycleOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    override val viewModelStore: ViewModelStore = ViewModelStore()

    override val lifecycle: Lifecycle
      get() = lifecycleRegistry

    override val savedStateRegistry: SavedStateRegistry
      get() = savedStateController.savedStateRegistry

    fun onAttach() {
      savedStateController.performAttach()
      savedStateController.performRestore(null)
      lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
      lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
      lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun onDetach() {
      lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
      lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
      lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
      viewModelStore.clear()
    }
  }
}

@Composable
private fun HudOverlayCard(
  state: BotUiState,
  onDrag: (Float, Float) -> Unit,
  onToggleActive: () -> Unit,
  onAdjustCalibration: (Float) -> Unit,
  onStopService: () -> Unit,
  onToggleRecording: () -> Unit,
) {
  val cardBg = Color(0xF2111827)
  val borderStroke = Color(0xFF334155)
  val telemetryBg = Color(0xFF090D16)
  val activeGreen = Color(0xFF10B981)
  val pausedAmber = Color(0xFFF59E0B)
  val stopRed = Color(0xFFEF4444)
  val recSolidRed = Color(0xFFDC2626)

  Surface(
    modifier = Modifier.widthIn(min = 324.dp, max = 358.dp).padding(horizontal = 4.dp),
    shape = RoundedCornerShape(16.dp),
    color = cardBg,
    border = BorderStroke(1.dp, borderStroke),
    shadowElevation = 12.dp,
  ) {
    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
      // Header Row + Telemetry draggable zone
      Column(
        modifier =
          Modifier.fillMaxWidth().pointerInput(Unit) {
            detectDragGestures { change, dragAmount ->
              change.consume()
              onDrag(dragAmount.x, dragAmount.y)
            }
          }
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f).padding(end = 6.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Menu,
              contentDescription = "Drag HUD",
              tint = Color(0xFF00E5FF),
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "OMNIBOT",
              color = Color(0xFFF8FAFC),
              fontSize = 12.sp,
              fontWeight = FontWeight.ExtraBold,
              letterSpacing = 0.8.sp,
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = state.currentStrategyName,
              color = Color(0xFF94A3B8),
              fontSize = 10.sp,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          val badgeColor = if (state.isBotActive) activeGreen else pausedAmber
          Box(
            modifier =
              Modifier.clip(RoundedCornerShape(6.dp))
                .background(badgeColor.copy(alpha = 0.18f))
                .border(1.dp, badgeColor.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 3.dp)
          ) {
            Text(
              text = if (state.isBotActive) "ACTIVE" else "PAUSED",
              color = badgeColor,
              fontSize = 10.sp,
              fontWeight = FontWeight.Bold,
              letterSpacing = 0.6.sp,
            )
          }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Telemetry Box
        Box(
          modifier =
            Modifier.fillMaxWidth()
              .clip(RoundedCornerShape(8.dp))
              .background(telemetryBg)
              .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(8.dp))
              .padding(horizontal = 10.dp, vertical = 7.dp)
        ) {
          Text(
            text =
              "StartX: ${state.startX} | TargetX: ${state.targetX} | Hold: ${state.lastHoldMs}ms",
            color = Color(0xFF38BDF8),
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      AnimatedVisibility(visible = state.lastSavedVideoMessage != null) {
        Text(
          text = state.lastSavedVideoMessage ?: "",
          color = activeGreen,
          fontSize = 11.sp,
          fontWeight = FontWeight.Medium,
          modifier = Modifier.padding(top = 5.dp),
        )
      }

      Spacer(modifier = Modifier.height(9.dp))

      // Single Clean Horizontal Action Controls Row
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        // 1. PAUSE / PLAY toggle button (yellow when active, green when paused)
        val toggleBg = if (state.isBotActive) pausedAmber else activeGreen
        Button(
          onClick = onToggleActive,
          modifier = Modifier.height(36.dp).testTag("hud_toggle_button"),
          shape = RoundedCornerShape(8.dp),
          colors =
            ButtonDefaults.buttonColors(containerColor = toggleBg, contentColor = Color(0xFF090D16)),
          contentPadding = PaddingValues(horizontal = 9.dp, vertical = 0.dp),
        ) {
          Icon(
            imageVector =
              if (state.isBotActive) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            contentDescription = if (state.isBotActive) "Pause bot" else "Play bot",
            modifier = Modifier.size(15.dp),
          )
          Spacer(modifier = Modifier.width(3.dp))
          Text(
            text = if (state.isBotActive) "PAUSE" else "PLAY",
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
          )
        }

        // 2. - / 1.20 / + fine-tuning stepper (±0.02)
        Row(
          modifier =
            Modifier.height(36.dp)
              .clip(RoundedCornerShape(8.dp))
              .background(Color(0xFF1E293B))
              .border(1.dp, Color(0xFF334155), RoundedCornerShape(8.dp)),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier =
              Modifier.size(width = 28.dp, height = 36.dp)
                .clickable { onAdjustCalibration(-0.02f) }
                .testTag("hud_cal_minus"),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = "-",
              color = Color(0xFFE2E8F0),
              fontSize = 15.sp,
              fontWeight = FontWeight.Bold,
            )
          }

          Text(
            text = String.format(Locale.US, "%.2f", state.calibrationMultiplier),
            color = Color(0xFFF8FAFC),
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 3.dp),
          )

          Box(
            modifier =
              Modifier.size(width = 28.dp, height = 36.dp)
                .clickable { onAdjustCalibration(0.02f) }
                .testTag("hud_cal_plus"),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = "+",
              color = Color(0xFFE2E8F0),
              fontSize = 15.sp,
              fontWeight = FontWeight.Bold,
            )
          }
        }

        // 3. STOP button (red)
        Button(
          onClick = onStopService,
          modifier = Modifier.height(36.dp).testTag("hud_stop_button"),
          shape = RoundedCornerShape(8.dp),
          colors =
            ButtonDefaults.buttonColors(containerColor = stopRed, contentColor = Color.White),
          contentPadding = PaddingValues(horizontal = 9.dp, vertical = 0.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Stop,
            contentDescription = "Stop OmniBot",
            modifier = Modifier.size(14.dp),
          )
          Spacer(modifier = Modifier.width(2.dp))
          Text(text = "STOP", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
        }

        // 4. REC button (dark pill with red REC text; solid red with ■ MM:SS while recording)
        Button(
          onClick = onToggleRecording,
          modifier = Modifier.weight(1f).height(36.dp).testTag("hud_rec_button"),
          shape = RoundedCornerShape(8.dp),
          colors =
            ButtonDefaults.buttonColors(
              containerColor = if (state.isRecording) recSolidRed else Color(0xFF1E293B),
              contentColor = if (state.isRecording) Color.White else stopRed,
            ),
          border =
            if (state.isRecording) null else BorderStroke(1.dp, stopRed.copy(alpha = 0.55f)),
          contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
        ) {
          if (state.isRecording) {
            val mins = state.recordingDurationSec / 60L
            val secs = state.recordingDurationSec % 60L
            Text(
              text = String.format(Locale.US, "■ %02d:%02d", mins, secs),
              fontFamily = FontFamily.Monospace,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
            )
          } else {
            Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(stopRed))
            Spacer(modifier = Modifier.width(4.dp))
            Text(text = "REC", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
          }
        }
      }
    }
  }
}
