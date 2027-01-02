package com.touchmapper.alpha

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.touchmapper.alpha.model.MappingProfile
import com.touchmapper.alpha.service.MapperForegroundService
import com.touchmapper.alpha.shizuku.ShizukuManager
import com.touchmapper.alpha.ui.theme.RusttouchmapperstudioTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var shizukuManager: ShizukuManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        shizukuManager = ShizukuManager.getInstance(this)
        enableEdgeToEdge()

        setContent {
            RusttouchmapperstudioTheme {
                MainScreen(shizukuManager = shizukuManager)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        shizukuManager.checkStatus()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(shizukuManager: ShizukuManager) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val shizukuState by shizukuManager.state.collectAsState()

    var overlayPermissionGranted by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var isOverlayServiceRunning by remember { mutableStateOf(false) }
    var isPinging by remember { mutableStateOf(false) }
    var pingResultText by remember { mutableStateOf<String?>(null) }
    var isEngineRunning by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        shizukuManager.checkStatus()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "RustTouch Mapper 2",
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp
                        )
                        Text(
                            text = "Shizuku + Evdev Input Engine",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Shizuku Service Status Card
            ShizukuStatusCard(
                state = shizukuState,
                onCheckStatus = { shizukuManager.checkStatus() },
                onRequestPermission = { shizukuManager.requestPermission() },
                onBindService = { shizukuManager.bindUserService() }
            )

            // 2. Rust IPC Engine Card (Ping & Controls)
            EngineTestCard(
                isPinging = isPinging,
                pingResultText = pingResultText,
                isEngineRunning = isEngineRunning,
                onPing = {
                    coroutineScope.launch {
                        isPinging = true
                        pingResultText = null
                        val result = shizukuManager.pingServiceWithTimeout(2000L)
                        isPinging = false
                        pingResultText = if (result.isSuccess) {
                            "Pong! RustTouchUserService response OK"
                        } else {
                            "Ping Failed: ${result.exceptionOrNull()?.message}"
                        }
                    }
                },
                onLoadProfile = {
                    coroutineScope.launch {
                        val profile = MappingProfile()
                        val res = shizukuManager.updateProfile(profile)
                        if (res.isSuccess) {
                            Toast.makeText(context, "Profile updated via Shizuku Service!", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Failed to update profile: ${res.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                },
                onStartEngine = {
                    coroutineScope.launch {
                        val res = shizukuManager.startMapping()
                        if (res.isSuccess) {
                            isEngineRunning = true
                            Toast.makeText(context, "Touch mapping engine started!", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Start failed: ${res.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                },
                onStopEngine = {
                    coroutineScope.launch {
                        val res = shizukuManager.stopMapping()
                        if (res.isSuccess) {
                            isEngineRunning = false
                            Toast.makeText(context, "Touch mapping engine stopped!", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Stop failed: ${res.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            )

            // 3. Overlay Window & Service Controls
            OverlayControlCard(
                overlayPermissionGranted = overlayPermissionGranted,
                isOverlayServiceRunning = isOverlayServiceRunning,
                onRequestOverlayPermission = {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:${context.packageName}")
                    )
                    context.startActivity(intent)
                },
                onToggleOverlayService = { enable ->
                    if (enable) {
                        if (Settings.canDrawOverlays(context)) {
                            MapperForegroundService.startService(context)
                            isOverlayServiceRunning = true
                        } else {
                            Toast.makeText(context, "Please grant Overlay permission first", Toast.LENGTH_LONG).show()
                        }
                    } else {
                        MapperForegroundService.stopService(context)
                        isOverlayServiceRunning = false
                    }
                }
            )

            // 4. Active Profile Preview Card
            ActiveProfileCard(profile = MappingProfile())

            // 5. SELinux & Diagnostics Card
            DiagnosticsCard()
        }
    }
}

@Composable
fun ShizukuStatusCard(
    state: ShizukuManager.ShizukuState,
    onCheckStatus: () -> Unit,
    onRequestPermission: () -> Unit,
    onBindService: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Security,
                        contentDescription = "Security",
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Shizuku Status",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                StatusChip(state = state)
            }

            Spacer(modifier = Modifier.height(12.dp))

            val statusDescription = when (state) {
                is ShizukuManager.ShizukuState.ServiceConnected -> "Connected to RustTouchUserService (API v${state.version}) under ADB shell (UID 2000)."
                ShizukuManager.ShizukuState.PermissionGranted -> "Permission granted. Ready to bind RustTouchUserService."
                ShizukuManager.ShizukuState.PermissionDenied -> "Shizuku permission denied by user. Click to request permission."
                ShizukuManager.ShizukuState.NotInstalledOrRunning -> "Shizuku service is not running or not installed. Please launch Shizuku app."
                ShizukuManager.ShizukuState.ServiceConnecting -> "Binding UserService under Shizuku binder..."
                ShizukuManager.ShizukuState.ServiceDisconnected -> "UserService disconnected."
                is ShizukuManager.ShizukuState.Error -> "Error: ${state.message}"
            }

            Text(
                text = statusDescription,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onCheckStatus) {
                    Icon(imageVector = Icons.Default.Refresh, contentDescription = "Check", modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Refresh")
                }

                if (state is ShizukuManager.ShizukuState.PermissionDenied) {
                    Button(onClick = onRequestPermission) {
                        Text("Grant Permission")
                    }
                }

                if (state is ShizukuManager.ShizukuState.PermissionGranted) {
                    Button(onClick = onBindService) {
                        Text("Bind Service")
                    }
                }
            }
        }
    }
}

@Composable
fun StatusChip(state: ShizukuManager.ShizukuState) {
    val (bgColor, textColor, text) = when (state) {
        is ShizukuManager.ShizukuState.ServiceConnected -> Triple(Color(0xFF2E7D32), Color.White, "Connected")
        ShizukuManager.ShizukuState.PermissionGranted -> Triple(Color(0xFF0288D1), Color.White, "Granted")
        ShizukuManager.ShizukuState.PermissionDenied -> Triple(Color(0xFFD32F2F), Color.White, "Denied")
        ShizukuManager.ShizukuState.NotInstalledOrRunning -> Triple(Color(0xFFED6C02), Color.White, "Inactive")
        ShizukuManager.ShizukuState.ServiceConnecting -> Triple(Color(0xFF0288D1), Color.White, "Connecting")
        else -> Triple(Color.Gray, Color.White, "Unknown")
    }

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(text = text, color = textColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun EngineTestCard(
    isPinging: Boolean,
    pingResultText: String?,
    isEngineRunning: Boolean,
    onPing: () -> Unit,
    onLoadProfile: () -> Unit,
    onStartEngine: () -> Unit,
    onStopEngine: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Engine",
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Rust Touch IPC Engine",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onPing,
                    enabled = !isPinging
                ) {
                    if (isPinging) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pinging...")
                    } else {
                        Text("Ping Engine (2s timeout)")
                    }
                }

                OutlinedButton(onClick = onLoadProfile) {
                    Text("Load Profile")
                }
            }

            AnimatedVisibility(visible = pingResultText != null) {
                pingResultText?.let { text ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        color = if (text.startsWith("Pong")) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = text,
                            modifier = Modifier.padding(8.dp),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onStartEngine,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32))
                ) {
                    Icon(imageVector = Icons.Default.PlayArrow, contentDescription = "Start", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Start Engine")
                }

                Button(
                    onClick = onStopEngine,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC62828))
                ) {
                    Icon(imageVector = Icons.Default.Stop, contentDescription = "Stop", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Stop Engine")
                }
            }
        }
    }
}

@Composable
fun OverlayControlCard(
    overlayPermissionGranted: Boolean,
    isOverlayServiceRunning: Boolean,
    onRequestOverlayPermission: () -> Unit,
    onToggleOverlayService: (Boolean) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Layers,
                        contentDescription = "Overlay",
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Floating Overlay Window",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                Switch(
                    checked = isOverlayServiceRunning,
                    onCheckedChange = onToggleOverlayService,
                    enabled = overlayPermissionGranted
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (!overlayPermissionGranted) {
                Text(
                    text = "Overlay permission (SYSTEM_ALERT_WINDOW) is required to draw floating mapping target buttons over games.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(modifier = Modifier.height(8.dp))
                Button(onClick = onRequestOverlayPermission) {
                    Text("Grant Overlay Permission")
                }
            } else {
                Text(
                    text = if (isOverlayServiceRunning) "Foreground Service & Floating Overlay view active." else "Toggle switch to launch floating overlay window.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun ActiveProfileCard(profile: MappingProfile) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Active Profile: ${profile.name}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Target Package: ${profile.packageName} (${profile.mappings.size} mappings configured)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(8.dp))

            profile.mappings.forEach { mapping ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Key: ${mapping.keyName} (code ${mapping.keyCode})", style = MaterialTheme.typography.bodySmall)
                    Text("-> (${mapping.targetX.toInt()}, ${mapping.targetY.toInt()}) [${mapping.type}]", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun DiagnosticsCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = "Diagnostics",
                    tint = MaterialTheme.colorScheme.secondary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "SELinux & OEM Troubleshooting",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "• SELinux Context: Shizuku elevates execution to ADB shell context (u:r:shell:s0) with access to /dev/uinput and /dev/input/event* nodes.\n" +
                        "• Xiaomi/MIUI/HyperOS: Go to Developer Options -> Enable 'USB debugging (Security settings)' to permit touch injection.\n" +
                        "• Samsung OneUI: Knox & Secure Folder may restrict background IPC. Keep RustTouchMapper active in normal profile.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
fun MainScreenPreview() {
    RusttouchmapperstudioTheme {
        Surface {
            // Preview static mockup
        }
    }
}
