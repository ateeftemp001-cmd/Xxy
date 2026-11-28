package com.ateef.omnibot

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.automirrored.rounded.ScreenShare
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ateef.omnibot.ui.theme.AmberGold
import com.ateef.omnibot.ui.theme.CrimsonDanger
import com.ateef.omnibot.ui.theme.CyanPrimary
import com.ateef.omnibot.ui.theme.EmeraldActive
import com.ateef.omnibot.ui.theme.ObsidianBg
import com.ateef.omnibot.ui.theme.OmniBotTheme
import com.ateef.omnibot.ui.theme.SlateBorder
import com.ateef.omnibot.ui.theme.SlateContainer
import com.ateef.omnibot.ui.theme.SlateSurface
import com.ateef.omnibot.ui.theme.TextPrimary
import com.ateef.omnibot.ui.theme.TextSecondary

class MainActivity : ComponentActivity() {

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    refreshPermissionStates(this)

    setContent {
      OmniBotTheme {
        val uiState by BotStateRepository.uiState.collectAsStateWithLifecycle()
        val context = LocalContext.current
        val lifecycleOwner = LocalLifecycleOwner.current

        val notificationLauncher =
          rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            refreshPermissionStates(context)
          }

        val mediaProjectionLauncher =
          rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            BotStateRepository.setMediaProjectionResult(result.resultCode, result.data)
            if (result.resultCode == Activity.RESULT_OK && result.data != null) {
              Toast.makeText(context, "Screen Capture granted", Toast.LENGTH_SHORT).show()
            } else {
              Toast.makeText(context, "Screen Capture permission denied", Toast.LENGTH_SHORT).show()
            }
          }

        DisposableEffect(lifecycleOwner) {
          val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
              refreshPermissionStates(context)
            }
          }
          lifecycleOwner.lifecycle.addObserver(observer)
          onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        Scaffold(
          modifier = Modifier.fillMaxSize(),
          containerColor = ObsidianBg,
          bottomBar = {
            BottomLaunchBar(
              uiState = uiState,
              onStartOrStopOverlay = {
                if (uiState.isOverlayServiceRunning) {
                  val stopIntent =
                    Intent(context, BotForegroundService::class.java).apply {
                      action = BotForegroundService.ACTION_STOP
                    }
                  context.startService(stopIntent)
                } else {
                  if (
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                      ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS,
                      ) != PackageManager.PERMISSION_GRANTED
                  ) {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                  }

                  val (code, data) = BotStateRepository.getMediaProjectionResult()
                  if (
                    !uiState.isAccessibilityEnabled ||
                      !uiState.isOverlayPermissionGranted ||
                      code != Activity.RESULT_OK ||
                      data == null
                  ) {
                    Toast.makeText(
                        context,
                        "Complete all 3 permissions above before starting",
                        Toast.LENGTH_SHORT,
                      )
                      .show()
                  } else {
                    val startIntent =
                      Intent(context, BotForegroundService::class.java).apply {
                        putExtra(BotForegroundService.EXTRA_RESULT_CODE, code)
                        putExtra(BotForegroundService.EXTRA_RESULT_DATA, data)
                      }
                    ContextCompat.startForegroundService(context, startIntent)
                  }
                }
              },
            )
          },
        ) { innerPadding ->
          OmniBotDashboard(
            uiState = uiState,
            contentPadding = innerPadding,
            onOpenAccessibility = {
              context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            },
            onOpenOverlaySettings = {
              val intent =
                Intent(
                  Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                  Uri.parse("package:${context.packageName}"),
                )
              context.startActivity(intent)
            },
            onRequestScreenCapture = {
              val projectionManager =
                context.getSystemService(Context.MEDIA_PROJECTION_SERVICE)
                  as MediaProjectionManager
              mediaProjectionLauncher.launch(projectionManager.createScreenCaptureIntent())
            },
          )
        }
      }
    }
  }

  private fun refreshPermissionStates(context: Context) {
    val accessibilityOk = isAccessibilityServiceEnabled(context)
    val overlayOk = Settings.canDrawOverlays(context)
    val notificationsOk =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
          PackageManager.PERMISSION_GRANTED
      } else {
        true
      }
    BotStateRepository.updatePermissions(
      accessibilityEnabled = accessibilityOk,
      overlayGranted = overlayOk,
      notificationsGranted = notificationsOk,
    )
  }

  private fun isAccessibilityServiceEnabled(context: Context): Boolean {
    if (BotAccessibilityService.isConnected()) return true
    val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
    val expectedComponent = ComponentName(context, BotAccessibilityService::class.java)
    val enabledServices =
      am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        ?: emptyList()
    if (
      enabledServices.any {
        val info = it.resolveInfo?.serviceInfo
        info != null &&
          info.packageName == expectedComponent.packageName &&
          info.name == expectedComponent.className
      }
    ) {
      return true
    }

    val enabledSetting =
      Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
      ) ?: return false
    return enabledSetting.split(':').any {
      ComponentName.unflattenFromString(it) == expectedComponent
    }
  }
}

@Composable
private fun OmniBotDashboard(
  uiState: BotUiState,
  contentPadding: PaddingValues,
  onOpenAccessibility: () -> Unit,
  onOpenOverlaySettings: () -> Unit,
  onRequestScreenCapture: () -> Unit,
) {
  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    Column(
      modifier =
        Modifier.widthIn(max = 600.dp)
          .fillMaxSize()
          .verticalScroll(rememberScrollState())
          .padding(contentPadding)
          .padding(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      HeroStatusBanner(uiState = uiState)

      Text(
        text = "SYSTEM PERMISSIONS",
        style = MaterialTheme.typography.labelMedium,
        color = CyanPrimary,
        modifier = Modifier.padding(top = 4.dp),
      )

      PermissionSetupCard(
        icon = Icons.Rounded.AccessibilityNew,
        title = "Accessibility Gesture Engine",
        subtitle = "Allows OmniBot to perform timed hold & release strokes without root.",
        isGranted = uiState.isAccessibilityEnabled,
        buttonLabel = if (uiState.isAccessibilityEnabled) "Configured" else "Enable Service",
        testTag = "btn_accessibility_permission",
        onClick = onOpenAccessibility,
      )

      PermissionSetupCard(
        icon = Icons.Rounded.Layers,
        title = "Display Over Other Apps",
        subtitle = "Renders the floating control HUD and live circle-arc debug canvas.",
        isGranted = uiState.isOverlayPermissionGranted,
        buttonLabel = if (uiState.isOverlayPermissionGranted) "Granted" else "Allow Overlay",
        testTag = "btn_overlay_permission",
        onClick = onOpenOverlaySettings,
      )

      PermissionSetupCard(
        icon = Icons.AutoMirrored.Rounded.ScreenShare,
        title = "Screen Capture & MP4 Recorder",
        subtitle = "Captures real-time game frames via MediaProjection & saves 720p MP4 clips.",
        isGranted = uiState.isMediaProjectionGranted,
        buttonLabel =
          if (uiState.isMediaProjectionGranted) "Token Ready" else "Grant Screen Capture",
        testTag = "btn_projection_permission",
        onClick = onRequestScreenCapture,
      )

      TelemetrySummaryCard(uiState = uiState)
      Spacer(modifier = Modifier.height(8.dp))
    }
  }
}

@Composable
private fun HeroStatusBanner(uiState: BotUiState) {
  Card(
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = SlateSurface),
    border = BorderStroke(1.dp, SlateBorder),
  ) {
    Column {
      Box(modifier = Modifier.fillMaxWidth().height(156.dp)) {
        Image(
          painter = painterResource(id = R.drawable.img_omnibot_banner_1795860650581),
          contentDescription = stringResource(R.string.hero_banner_cd),
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
        Box(
          modifier =
            Modifier.fillMaxSize()
              .background(
                Brush.verticalGradient(
                  colors = listOf(Color.Transparent, Color(0xCC0B1120), SlateSurface)
                )
              )
        )
        Row(
          modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(16.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.Bottom,
        ) {
          Column {
            Text(
              text = "OMNIBOT",
              style = MaterialTheme.typography.headlineMedium,
              color = TextPrimary,
              letterSpacing = 1.4.sp,
            )
            Text(
              text = uiState.currentStrategyName,
              style = MaterialTheme.typography.labelMedium,
              color = AmberGold,
            )
          }

          val badgeColor =
            when {
              uiState.isBotActive -> EmeraldActive
              uiState.isOverlayServiceRunning -> AmberGold
              else -> TextSecondary
            }
          val badgeLabel =
            when {
              uiState.isBotActive -> "ACTIVE"
              uiState.isOverlayServiceRunning -> "HUD READY"
              else -> "STANDBY"
            }
          Surface(
            shape = RoundedCornerShape(50),
            color = badgeColor.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.6f)),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(badgeColor))
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = badgeLabel,
                color = badgeColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun PermissionSetupCard(
  icon: ImageVector,
  title: String,
  subtitle: String,
  isGranted: Boolean,
  buttonLabel: String,
  testTag: String,
  onClick: () -> Unit,
) {
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = SlateSurface),
    border =
      BorderStroke(
        1.dp,
        if (isGranted) EmeraldActive.copy(alpha = 0.45f) else SlateBorder,
      ),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(
        modifier =
          Modifier.size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
              if (isGranted) EmeraldActive.copy(alpha = 0.14f) else SlateContainer
            ),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = icon,
          contentDescription = title,
          tint = if (isGranted) EmeraldActive else CyanPrimary,
          modifier = Modifier.size(22.dp),
        )
      }

      Column(modifier = Modifier.weight(1f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
            modifier = Modifier.weight(1f, fill = false),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Icon(
            imageVector =
              if (isGranted) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
            contentDescription =
              if (isGranted) stringResource(R.string.status_ready)
              else stringResource(R.string.status_missing),
            tint = if (isGranted) EmeraldActive else AmberGold,
            modifier = Modifier.size(16.dp),
          )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
          onClick = onClick,
          modifier = Modifier.height(40.dp).testTag(testTag),
          shape = RoundedCornerShape(10.dp),
          border =
            BorderStroke(
              1.dp,
              if (isGranted) EmeraldActive.copy(alpha = 0.6f) else CyanPrimary.copy(alpha = 0.7f),
            ),
          colors =
            ButtonDefaults.outlinedButtonColors(
              contentColor = if (isGranted) EmeraldActive else CyanPrimary
            ),
        ) {
          Text(text = buttonLabel, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
      }
    }
  }
}

@Composable
private fun TelemetrySummaryCard(uiState: BotUiState) {
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = SlateContainer),
    border = BorderStroke(1.dp, SlateBorder),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = Icons.Rounded.Tune,
          contentDescription = "Engine Telemetry",
          tint = AmberGold,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "VISION & PHYSICS ENGINE",
          style = MaterialTheme.typography.labelMedium,
          color = TextPrimary,
        )
      }
      Spacer(modifier = Modifier.height(8.dp))
      Text(
        text =
          "StartX: ${uiState.startX} | TargetX: ${uiState.targetX} | Hold: ${uiState.lastHoldMs}ms",
        fontFamily = FontFamily.Monospace,
        fontSize = 12.sp,
        color = CyanPrimary,
      )
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = "Status: ${uiState.statusMessage}  •  Turns: ${uiState.turnsCompleted}",
        style = MaterialTheme.typography.bodyMedium,
        color = TextSecondary,
      )
      if (uiState.isRecording) {
        Spacer(modifier = Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Rounded.RadioButtonChecked,
            contentDescription = "Recording active",
            tint = CrimsonDanger,
            modifier = Modifier.size(14.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = "Recording MP4 (${uiState.recordingDurationSec}s) -> Movies/OmniBot",
            style = MaterialTheme.typography.bodyMedium,
            color = CrimsonDanger,
          )
        }
      }
    }
  }
}

@Composable
private fun BottomLaunchBar(uiState: BotUiState, onStartOrStopOverlay: () -> Unit) {
  Surface(
    color = SlateSurface,
    border = BorderStroke(1.dp, SlateBorder),
    shadowElevation = 10.dp,
  ) {
    Box(
      modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
      contentAlignment = Alignment.Center,
    ) {
      val isRunning = uiState.isOverlayServiceRunning
      val ready = uiState.allPermissionsReady
      Button(
        onClick = onStartOrStopOverlay,
        modifier =
          Modifier.widthIn(max = 568.dp)
            .fillMaxWidth()
            .height(54.dp)
            .testTag("btn_start_omnibot_overlay"),
        shape = RoundedCornerShape(14.dp),
        colors =
          ButtonDefaults.buttonColors(
            containerColor =
              when {
                isRunning -> CrimsonDanger
                ready -> CyanPrimary
                else -> SlateContainer
              },
            contentColor =
              when {
                isRunning -> Color.White
                ready -> ObsidianBg
                else -> TextSecondary
              },
          ),
      ) {
        Icon(
          imageVector = if (isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
          contentDescription = null,
          modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = if (isRunning) "STOP OMNIBOT OVERLAY" else "START OMNIBOT OVERLAY",
          fontSize = 15.sp,
          fontWeight = FontWeight.ExtraBold,
          letterSpacing = 0.6.sp,
        )
      }
    }
  }
}
