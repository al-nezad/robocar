package com.example.falldetector

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.falldetector.monitor.AlertStatus
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    private val viewModel: FallViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        viewModel.startIfEnabled()

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                val state by viewModel.state.collectAsStateWithLifecycle()
                // Only the alarm may appear over the lock screen.
                val alarm = state.fallDetected || state.confirmationDeadlineMs != null
                LaunchedEffect(alarm) { showOverLockScreen(alarm) }
                val deadline = state.confirmationDeadlineMs
                if (state.fallDetected) {
                    FallDetectedScreen(alertStatus = state.alertStatus, onReset = viewModel::resetFall)
                } else if (deadline != null) {
                    ConfirmFallScreen(
                        deadlineMs = deadline,
                        onOk = viewModel::confirmOk,
                        onNeedHelp = viewModel::confirmNeedHelp,
                    )
                } else {
                    MonitoringScreen(
                        state = state,
                        onStart = viewModel::startMonitoring,
                        onStop = viewModel::stopMonitoring,
                        onLocationSharingChange = viewModel::setLocationSharing,
                        onPermissionResult = viewModel::refreshSettings,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Settings may have changed in system screens (notifications, battery, full-screen alarm).
        viewModel.refreshSettings()
    }

    @Suppress("DEPRECATION")
    private fun showOverLockScreen(show: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(show)
            setTurnScreenOn(show)
        } else {
            val flags = WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            if (show) window.addFlags(flags) else window.clearFlags(flags)
        }
    }
}

@Composable
fun MonitoringScreen(
    state: FallUiState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onLocationSharingChange: (Boolean) -> Unit,
    onPermissionResult: () -> Unit,
) {
    val context = LocalContext.current
    var showConsentDialog by remember { mutableStateOf(false) }
    var locationDenied by remember { mutableStateOf(false) }
    var askedNotifications by rememberSaveable { mutableStateOf(false) }

    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        val granted = result.values.any { it }
        locationDenied = !granted
        onLocationSharingChange(granted)
    }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { onPermissionResult() }

    // Ask once per screen for notifications: the fall alarm needs them while the app is closed.
    LaunchedEffect(state.notificationsAllowed) {
        if (!state.notificationsAllowed && !askedNotifications && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            askedNotifications = true
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(24.dp))
        Text(
            text = when {
                state.sensorError != null -> "Monitoring unavailable"
                state.monitoring -> "Monitoring for falls"
                else -> "Monitoring stopped"
            },
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = state.sensorError ?: when {
                !state.monitoring -> "Falls are not being detected."
                state.gyroAvailable -> "Accelerometer and gyroscope active, also with the screen off."
                else -> "Gyroscope unavailable — using accelerometer only."
            },
            style = MaterialTheme.typography.bodyLarge,
            color = if (state.sensorError == null) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.error
            },
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = if (state.webhookConfigured) {
                "Fall alerts: AbabilX webhook configured"
            } else {
                "Fall alerts: webhook not configured — alerts will not be sent"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (state.webhookConfigured) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.error
            },
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        if (state.monitoring) {
            OutlinedButton(onClick = onStop) { Text("Stop monitoring") }
        } else {
            Button(onClick = onStart) { Text("Start monitoring") }
        }

        if (!state.notificationsAllowed) {
            SetupCard(
                text = "Notifications are off. The fall alarm cannot appear while the app is closed.",
                action = "Allow notifications",
                onClick = { context.openNotificationSettings() },
            )
        }
        if (!state.fullScreenAlarmAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            SetupCard(
                text = "Allow the full-screen alarm so the red FALL DETECTED screen opens over the lock screen.",
                action = "Allow full-screen alarm",
                onClick = {
                    context.openSettings(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, withPackageUri = true)
                },
            )
        }
        if (!state.silentSwitchAllowed) {
            SetupCard(
                text = "Allow \"Do Not Disturb\" access so the fall alarm can switch the phone from silent to sound. " +
                    "Without it the alarm still rings on the alarm channel.",
                action = "Allow silent-mode switch",
                onClick = { context.openSettings(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, withPackageUri = false) },
            )
        }
        if (!state.batteryUnrestricted) {
            SetupCard(
                text = "Allow unrestricted battery use so Android does not stop fall monitoring in the background.",
                action = "Allow background use",
                onClick = { context.requestUnrestrictedBattery() },
            )
        }

        Spacer(Modifier.height(16.dp))
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Share location with alerts", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (state.locationSharing) {
                                "Location is read only when a fall is detected."
                            } else {
                                "Off — alerts are sent without location."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = state.locationSharing,
                        onCheckedChange = { on ->
                            if (on) showConsentDialog = true else onLocationSharingChange(false)
                        },
                    )
                }
                if (locationDenied && !state.locationSharing) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Location permission denied. Fall alerts will still be sent, marked " +
                            "\"location unavailable\". You can allow location in system settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    TextButton(onClick = {
                        context.openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, withPackageUri = true)
                    }) { Text("Open settings") }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (showConsentDialog) {
        AlertDialog(
            onDismissRequest = { showConsentDialog = false },
            title = { Text("Share your location?") },
            text = {
                Text(
                    "When a fall is detected, Fall Detector can include your GPS location in the " +
                        "emergency alert sent to your AbabilX webhook, so responders can find you.\n\n" +
                        "• Location is read only at the moment a fall is detected.\n" +
                        "• It is never tracked or stored in the background.\n" +
                        "• You can turn this off at any time.\n\n" +
                        "Without it, alerts are still sent, marked \"location unavailable\".",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showConsentDialog = false
                    locationLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                        ),
                    )
                }) { Text("Allow") }
            },
            dismissButton = {
                TextButton(onClick = { showConsentDialog = false }) { Text("Not now") }
            },
        )
    }
}

@Composable
private fun SetupCard(text: String, action: String, onClick: () -> Unit) {
    Spacer(Modifier.height(16.dp))
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(text, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onClick) { Text(action) }
        }
    }
}

private fun Context.openSettings(action: String, withPackageUri: Boolean) {
    val intent = Intent(action).apply {
        if (withPackageUri) data = Uri.fromParts("package", packageName, null)
    }
    runCatching { startActivity(intent) }
        .onFailure { openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, withPackageUri = true) }
}

private fun Context.openNotificationSettings() {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
    runCatching { startActivity(intent) }
        .onFailure { openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, withPackageUri = true) }
}

@SuppressLint("BatteryLife") // Continuous fall monitoring is a safety feature that must not be deferred.
private fun Context.requestUnrestrictedBattery() {
    openSettings(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, withPackageUri = true)
}

@Composable
fun FallDetectedScreen(alertStatus: AlertStatus?, onReset: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(FallRed)
            .clickable(onClick = onReset)
            .safeDrawingPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "FALL DETECTED",
            color = Color.White,
            fontSize = 40.sp,
            fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center,
        )
        alertStatus?.let {
            Spacer(Modifier.height(16.dp))
            Text(
                text = it.label(),
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(32.dp))
        Button(
            onClick = onReset,
            colors = ButtonDefaults.buttonColors(
                containerColor = Color.White,
                contentColor = FallRed,
            ),
        ) {
            Text("Reset", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(12.dp))
        Text(text = "Tap anywhere to resume monitoring", color = Color.White)
    }
}

/** Ambiguous event: ask before sending the emergency alert. */
@Composable
fun ConfirmFallScreen(deadlineMs: Long, onOk: () -> Unit, onNeedHelp: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(deadlineMs) {
        while (true) {
            now = System.currentTimeMillis()
            delay(250)
        }
    }
    val secondsLeft = ((deadlineMs - now + 999) / 1000).coerceAtLeast(0)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ConfirmAmber)
            .safeDrawingPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "POSSIBLE FALL",
            color = Color.Black,
            fontSize = 36.sp,
            fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "Are you OK?",
            color = Color.Black,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "An emergency alert is sent in $secondsLeft s unless you respond.",
            color = Color.Black,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(32.dp))
        Button(
            onClick = onOk,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Color.Black, contentColor = Color.White),
        ) { Text("I'm OK", fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = onNeedHelp,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = FallRed, contentColor = Color.White),
        ) { Text("Send alert now", fontWeight = FontWeight.Bold) }
    }
}

private val ConfirmAmber = Color(0xFFFF8F00)

private fun AlertStatus.label(): String = when (this) {
    AlertStatus.NOT_CONFIGURED -> "Alert webhook not configured — no alert sent"
    AlertStatus.PREPARING -> "Preparing emergency alert…"
    AlertStatus.SENDING -> "Sending emergency alert…"
    AlertStatus.RETRYING -> "Network problem — retrying alert…"
    AlertStatus.SENT -> "Emergency alert sent"
    AlertStatus.FAILED -> "Emergency alert could not be sent"
    AlertStatus.TEST_NOT_SENT -> "Test fall — no alert sent"
}

private val FallRed = Color(0xFFD50000)

@Preview
@Composable
private fun MonitoringPreview() {
    MaterialTheme(colorScheme = darkColorScheme()) {
        MonitoringScreen(
            state = FallUiState(monitoring = true, webhookConfigured = true, batteryUnrestricted = false),
            onStart = {},
            onStop = {},
            onLocationSharingChange = {},
            onPermissionResult = {},
        )
    }
}

@Preview
@Composable
private fun FallDetectedPreview() {
    FallDetectedScreen(alertStatus = AlertStatus.SENDING, onReset = {})
}
