package com.example.ui.screens

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ChatMessage
import com.example.data.MeshPeer
import com.example.data.MeshCrypto
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.foundation.BorderStroke
import com.example.ui.MeshViewModel
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType

// Immersive UI Theme Colors (Deep Amethyst & Glowing Lavender)
val TacticalDark = Color(0xFF141218)
val TacticalHeaderBg = Color(0xFF1D1B20)
val TacticalCardBg = Color(0xFF2B2930)
val TacticalGreen = Color(0xFFD0BCFF)
val TacticalGreenDim = Color(0xFF381E72)
val TacticalAmber = Color(0xFFFFB74D) // Maintain warm high-contrast gold for standby / eco modes
val TacticalAmberDim = Color(0xFF4F378B)
val TacticalBlue = Color(0xFFEADDFF)
val TacticalBorder = Color(0xFF49454F)
val TacticalTextMuted = Color(0xFFCAC4D0)

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun MeshTalkApp(viewModel: MeshViewModel) {
    val coroutineScope = rememberCoroutineScope()
    
    // Check required permissions for Walkie Talkie & BLE Mesh operations
    val permissionsToRequest = mutableListOf(
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION
    )
    
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        permissionsToRequest.add(Manifest.permission.BLUETOOTH_SCAN)
        permissionsToRequest.add(Manifest.permission.BLUETOOTH_ADVERTISE)
        permissionsToRequest.add(Manifest.permission.BLUETOOTH_CONNECT)
    }

    val permissionsState = rememberMultiplePermissionsState(permissions = permissionsToRequest)

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = TacticalDark
    ) {
        if (!permissionsState.allPermissionsGranted) {
            // High-contrast Rugged Tactical Splash screen explaining why permission is mandatory
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, TacticalAmber, RoundedCornerShape(12.dp))
                        .background(TacticalCardBg)
                        .padding(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = "Warning",
                        tint = TacticalAmber,
                        modifier = Modifier.size(54.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "PERMISSIONS REQUIRED",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = TacticalAmber,
                        fontSize = 18.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "To establish an offline peer-to-peer walkie-talkie mesh network, this app requires access to Bluetooth for scanning and advertising, and your microphone to capture audio messages.",
                        color = Color.White,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    Button(
                        onClick = { permissionsState.launchMultiplePermissionRequest() },
                        colors = ButtonDefaults.buttonColors(containerColor = TacticalAmber, contentColor = Color.Black),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "GRANT PERMISSIONS",
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        } else {
            // Permissions granted. Bluetooth still has to be on: without it
            // the mesh silently never starts, so ask for it here instead of
            // failing quietly.
            val context = LocalContext.current
            val isBluetoothEnabled by viewModel.isBluetoothEnabled.collectAsStateWithLifecycle()
            val enableBluetoothLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult()
            ) {
                // Re-check the real state when the user comes back — the
                // flow is only refreshed on a start attempt otherwise.
                viewModel.refreshBluetoothState()
            }
            if (!isBluetoothEnabled) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, TacticalAmber, RoundedCornerShape(12.dp))
                            .background(TacticalCardBg)
                            .padding(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.BluetoothDisabled,
                            contentDescription = "Bluetooth off",
                            tint = TacticalAmber,
                            modifier = Modifier.size(54.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "BLUETOOTH IS OFF",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = TacticalAmber,
                            fontSize = 18.sp
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "The walkie-talkie mesh needs Bluetooth on to find nearby phones. Nothing can connect while it is off.",
                            color = Color.White,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 20.sp
                        )
                        Spacer(modifier = Modifier.height(24.dp))
                        Button(
                            onClick = {
                                enableBluetoothLauncher.launch(
                                    Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = TacticalAmber, contentColor = Color.Black),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "TURN ON BLUETOOTH",
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            } else {
                LaunchedEffect(Unit) {
                    val serviceIntent = Intent(context, com.example.MeshService::class.java)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(serviceIntent)
                    } else {
                        context.startService(serviceIntent)
                    }
                    viewModel.togglePhysicalMesh(true)
                }

                val localProfile by viewModel.localProfile.collectAsStateWithLifecycle()
                if (localProfile.username == "UNKNOWN") {
                    OnboardingScreen(viewModel)
                } else {
                    MainTacticalInterface(viewModel)
                }
            }
        }
    }
}

@Composable
fun OnboardingScreen(viewModel: MeshViewModel) {
    var username by remember { mutableStateOf("") }
    var selectedEmoji by remember { mutableStateOf("👤") }
    
    val emojiOptions = listOf("👤", "😎", "🦊", "🦅", "🐺", "👽", "🤖", "👻", "👾", "🐻")

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = TacticalCardBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.Settings,
                contentDescription = "Setup",
                tint = TacticalGreen,
                modifier = Modifier.size(64.dp)
            )
            Spacer(modifier = Modifier.height(24.dp))
            
            Text(
                text = "INITIALIZE PROFILE",
                color = TacticalGreen,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(32.dp))

            Text(
                text = "CALL SIGN",
                color = TacticalTextMuted,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                modifier = Modifier.align(Alignment.Start)
            )
            Spacer(modifier = Modifier.height(4.dp))
            TextField(
                value = username,
                onValueChange = { username = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Enter Call Sign (e.g., ECHO-1)") },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = TacticalDark,
                    unfocusedContainerColor = TacticalDark,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedIndicatorColor = TacticalGreen,
                    unfocusedIndicatorColor = TacticalBorder
                ),
                singleLine = true
            )

            Spacer(modifier = Modifier.height(24.dp))
            
            Text(
                text = "AVATAR DESIGNATOR",
                color = TacticalTextMuted,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                modifier = Modifier.align(Alignment.Start)
            )
            Spacer(modifier = Modifier.height(8.dp))
            
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(emojiOptions) { emoji ->
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(if (selectedEmoji == emoji) TacticalGreen.copy(alpha = 0.3f) else TacticalDark)
                            .border(
                                2.dp,
                                if (selectedEmoji == emoji) TacticalGreen else Color.Transparent,
                                CircleShape
                            )
                            .clickable { selectedEmoji = emoji },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = emoji, fontSize = 24.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(48.dp))

            Button(
                onClick = { 
                    if (username.isNotBlank()) {
                        viewModel.updateLocalProfile(username, selectedEmoji, false)
                    }
                },
                enabled = username.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = TacticalGreen,
                    disabledContainerColor = TacticalBorder
                )
            ) {
                Text(
                    text = "INITIALIZE",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black,
                    fontSize = 16.sp
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainTacticalInterface(viewModel: MeshViewModel) {
    var selectedTab by remember { mutableStateOf(0) }
    val lowPowerActive by viewModel.lowPowerMode.collectAsStateWithLifecycle()
    val callSign by viewModel.callSign.collectAsStateWithLifecycle()
    val isPhysicalMeshRunning by viewModel.isPhysicalMeshRunning.collectAsStateWithLifecycle()
    val bleError by viewModel.bleError.collectAsStateWithLifecycle()
    
    val pulseTransition = rememberInfiniteTransition(label = "pulse")
    val batteryPulse by pulseTransition.animateFloat(
        initialValue = 0.5f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500),
            repeatMode = RepeatMode.Reverse
        ), label = "battery"
    )

    Scaffold(
        topBar = {
            Column(
                modifier = Modifier
                    .background(TacticalHeaderBg)
                    .drawBehind {
                        drawLine(
                            color = if (lowPowerActive) TacticalAmber else TacticalGreen,
                            start = Offset(0f, size.height),
                            end = Offset(size.width, size.height),
                            strokeWidth = 2f
                        )
                    }
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "WALKIE-TALKIE NETWORK",
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.Bold,
                            color = if (lowPowerActive) TacticalAmber else TacticalGreen,
                            fontSize = 10.sp,
                            letterSpacing = 2.sp
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = callSign.ifBlank { "North Ridge" },
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.Light,
                            color = Color.White,
                            fontSize = 24.sp,
                            letterSpacing = (-0.5).sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (isPhysicalMeshRunning) TacticalGreen else TacticalTextMuted)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isPhysicalMeshRunning) "PHYSICAL ACTIVE" else "OFFLINE",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = (if (isPhysicalMeshRunning) TacticalGreen else TacticalTextMuted).copy(alpha = 0.8f),
                                fontSize = 9.sp
                            )
                        }
                        bleError?.let { error ->
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = error,
                                fontFamily = FontFamily.Monospace,
                                color = Color.Red,
                                fontSize = 9.sp
                            )
                        }
                    }

                    // Tactical HUD Badges
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Battery badge
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = if (lowPowerActive) TacticalAmberDim else TacticalGreenDim,
                            border = BorderStroke(1.dp, if (lowPowerActive) TacticalAmber else TacticalGreen),
                            modifier = Modifier.padding(end = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (lowPowerActive) Icons.Default.BatterySaver else Icons.Default.BatteryChargingFull,
                                    contentDescription = "Battery",
                                    tint = if (lowPowerActive) TacticalAmber else TacticalGreen,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (lowPowerActive) "ECO" else "NOM",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = if (lowPowerActive) TacticalAmber else TacticalGreen,
                                    fontSize = 10.sp
                                )
                            }
                        }

                        // Encryption status badge
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = Color(0x3338BDF8),
                            border = BorderStroke(1.dp, TacticalBlue),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = "Encrypted",
                                    tint = TacticalBlue,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "AES",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = TacticalBlue,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            // Rugged Monospace Bottom Navigation Tabs
            NavigationBar(
                containerColor = TacticalHeaderBg,
                tonalElevation = 8.dp,
                windowInsets = WindowInsets.navigationBars,
                modifier = Modifier.border(BorderStroke(1.dp, TacticalBorder))
            ) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = {
                        Icon(
                            imageVector = if (selectedTab == 0) Icons.Default.Chat else Icons.Default.ChatBubble,
                            contentDescription = "Chats"
                        )
                    },
                    label = {
                        Text(
                            text = "CHAT",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Color.Black,
                        selectedTextColor = if (lowPowerActive) TacticalAmber else TacticalGreen,
                        indicatorColor = if (lowPowerActive) TacticalAmber else TacticalGreen,
                        unselectedIconColor = TacticalTextMuted,
                        unselectedTextColor = TacticalTextMuted
                    )
                )

                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Group,
                            contentDescription = "Contacts"
                        )
                    },
                    label = {
                        Text(
                            text = "CONTACTS",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Color.Black,
                        selectedTextColor = if (lowPowerActive) TacticalAmber else TacticalGreen,
                        indicatorColor = if (lowPowerActive) TacticalAmber else TacticalGreen,
                        unselectedIconColor = TacticalTextMuted,
                        unselectedTextColor = TacticalTextMuted
                    )
                )

                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Hub,
                            contentDescription = "Topology"
                        )
                    },
                    label = {
                        Text(
                            text = "MESH MAP",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Color.Black,
                        selectedTextColor = if (lowPowerActive) TacticalAmber else TacticalGreen,
                        indicatorColor = if (lowPowerActive) TacticalAmber else TacticalGreen,
                        unselectedIconColor = TacticalTextMuted,
                        unselectedTextColor = TacticalTextMuted
                    )
                )

                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "Settings"
                        )
                    },
                    label = {
                        Text(
                            text = "SETTINGS",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Color.Black,
                        selectedTextColor = if (lowPowerActive) TacticalAmber else TacticalGreen,
                        indicatorColor = if (lowPowerActive) TacticalAmber else TacticalGreen,
                        unselectedIconColor = TacticalTextMuted,
                        unselectedTextColor = TacticalTextMuted
                    )
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                0 -> RadioChatScreen(viewModel)
                1 -> ContactsScreen(viewModel)
                2 -> MeshMapScreen(viewModel)
                3 -> TacticalSetupScreen(viewModel)
            }
        }
    }
}

// --- TAB 1: CHAT INTERFACE & HOLD-TO-TALK ---

@Composable
fun RadioChatScreen(viewModel: MeshViewModel) {
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val groupKey by viewModel.groupKey.collectAsStateWithLifecycle()
    val isRecording by viewModel.isRecording.collectAsStateWithLifecycle()
    val recordingSeconds by viewModel.recordingSeconds.collectAsStateWithLifecycle()
    val playingMessageId by viewModel.playingMessageId.collectAsStateWithLifecycle()
    val lowPowerActive by viewModel.lowPowerMode.collectAsStateWithLifecycle()
    val searchQuery by viewModel.messageSearchQuery.collectAsStateWithLifecycle()
    val peers by viewModel.peers.collectAsStateWithLifecycle()
    val myId by viewModel.myId.collectAsStateWithLifecycle()
    
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var textInput by remember { mutableStateOf("") }

    val infiniteTransition = rememberInfiniteTransition(label = "ptt_halo")
    val pttGlowScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.4f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glowing"
    )

    val filteredMessages = remember(messages, searchQuery, groupKey) {
        if (searchQuery.isBlank()) {
            messages
        } else {
            messages.filter {
                val decrypted = MeshCrypto.decrypt(it.payloadEncrypted, groupKey)
                decrypted.contains(searchQuery, ignoreCase = true) ||
                it.senderName.contains(searchQuery, ignoreCase = true)
            }
        }
    }

    // Auto-scroll to newest transmissions
    LaunchedEffect(filteredMessages.size) {
        if (filteredMessages.isNotEmpty()) {
            listState.animateScrollToItem(filteredMessages.size - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TacticalDark)
    ) {
        // Channel status subheader
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = Color(0xFF1C1B1F)
        ) {
            Row(
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "CH: $groupKey",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = if (lowPowerActive) TacticalAmber else TacticalGreen
                )
                // Peers advertise a short tag of the group key (first 8
                // chars), not the full key, so match on the tag.
                val activePeersOnFreq = peers.count { it.status == "ACTIVE" && it.currentFrequency == groupKey.take(8) }
                Text(
                    text = "STATUS: $activePeersOnFreq ON FREQUENCY",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = TacticalTextMuted
                )
            }
        }

        // Search bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .background(TacticalDark),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = "Search Messages",
                tint = if (searchQuery.isNotEmpty()) (if (lowPowerActive) TacticalAmber else TacticalGreen) else TacticalTextMuted,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            TextField(
                value = searchQuery,
                onValueChange = { viewModel.updateMessageSearchQuery(it) },
                placeholder = {
                    Text(
                        text = "Search messages...",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = TacticalTextMuted.copy(alpha = 0.6f)
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedIndicatorColor = if (lowPowerActive) TacticalAmber else TacticalGreen,
                    unfocusedIndicatorColor = TacticalBorder
                ),
                singleLine = true,
                textStyle = LocalTextStyle.current.copy(fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            )
            if (searchQuery.isNotEmpty()) {
                IconButton(
                    onClick = { viewModel.updateMessageSearchQuery("") },
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear search",
                        tint = Color.Red,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // Message Feed
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (filteredMessages.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 80.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.ChatBubbleOutline,
                            contentDescription = "No messages",
                            tint = TacticalBorder,
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = if (searchQuery.isNotEmpty()) "NO MATCHING MESSAGES" else "NO MESSAGES RECEIVED",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = TacticalTextMuted,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (searchQuery.isNotEmpty()) "Try refining your keyword search or searching for another sender." else "Send a text or hold the mic button to send a voice message to peers.",
                            color = TacticalTextMuted.copy(alpha = 0.7f),
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 32.dp)
                        )
                    }
                }
            } else {
                items(filteredMessages, key = { it.id }) { message ->
                    ChatMessageCard(
                        message = message,
                        isPlaying = playingMessageId == message.id,
                        onPlayClick = { viewModel.playAudio(message) },
                        onStopClick = { viewModel.stopPlayback() },
                        groupKey = groupKey,
                        lowPowerActive = lowPowerActive,
                        myId = myId
                    )
                }
            }
        }

        // Active holding-to-talk recording overlay banner
        AnimatedVisibility(
            visible = isRecording,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = Color(0xFF1D0F0F),
                border = BorderStroke(1.dp, Color.Red)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(Color.Red)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "RECORDING VOICE: ${recordingSeconds}s",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = Color.Red,
                            fontSize = 12.sp
                        )
                    }
                    Text(
                        text = "RELEASE TO SEND",
                        fontFamily = FontFamily.Monospace,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Input and PTT Controls
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = TacticalHeaderBg,
            border = BorderStroke(1.dp, TacticalBorder)
        ) {
            Column(
                modifier = Modifier
                    .padding(12.dp)
                    .imePadding()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Chat input field
                    TextField(
                        value = textInput,
                        onValueChange = { textInput = it },
                        placeholder = {
                            Text(
                                "Type a message...",
                                color = TacticalTextMuted.copy(alpha = 0.6f),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .border(1.dp, TacticalBorder, RoundedCornerShape(8.dp)),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = TacticalDark,
                            unfocusedContainerColor = TacticalDark,
                            disabledContainerColor = TacticalDark,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        ),
                        shape = RoundedCornerShape(8.dp),
                        singleLine = true
                    )

                    Spacer(modifier = Modifier.width(8.dp))

                    // Text transmit button
                    IconButton(
                        onClick = {
                            if (textInput.isNotBlank()) {
                                viewModel.sendText(textInput)
                                textInput = ""
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (lowPowerActive) TacticalAmber else TacticalGreen)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send Text",
                            tint = Color.Black
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Tactical Push-To-Talk Mic Panel
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        // Ambient Pulsing Halos
                        Box(
                            modifier = Modifier.size(108.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val activeColor = if (isRecording) Color.Red else (if (lowPowerActive) TacticalAmber else TacticalGreen)
                            
                            // Faint outer circle
                            Box(
                                modifier = Modifier
                                    .size(72.dp * pttGlowScale)
                                    .clip(CircleShape)
                                    .background(activeColor.copy(alpha = 0.08f))
                                    .border(BorderStroke(1.dp, activeColor.copy(alpha = 0.15f)), CircleShape)
                            )
                            
                            // Mid-size circle
                            Box(
                                modifier = Modifier
                                    .size(72.dp * (1f + (pttGlowScale - 1f) * 0.5f))
                                    .clip(CircleShape)
                                    .background(activeColor.copy(alpha = 0.15f))
                                    .border(BorderStroke(1.5.dp, activeColor.copy(alpha = 0.3f)), CircleShape)
                            )

                            // Main PTT Button
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape)
                                    .background(activeColor)
                                    .pointerInput(Unit) {
                                        detectTapGestures(
                                            onPress = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                viewModel.startRecordingAudio()
                                                tryAwaitRelease()
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                viewModel.stopRecordingAudioAndSend()
                                            }
                                        )
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isRecording) Icons.Default.SettingsVoice else Icons.Default.Mic,
                                    contentDescription = "Push to Talk Button",
                                    tint = if (isRecording) Color.White else Color.Black,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                        }
                        
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "HOLD TO SEND VOICE MESSAGE",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            color = if (isRecording) Color.Red else TacticalTextMuted
                        )
                    }
                }
            }
        }
    }
}

// Chat bubble card rendering
@Composable
fun ChatMessageCard(
    message: ChatMessage,
    isPlaying: Boolean,
    onPlayClick: () -> Unit,
    onStopClick: () -> Unit,
    groupKey: String,
    lowPowerActive: Boolean,
    myId: String
) {
    val isMe = message.senderId == myId
    
    // Attempt key check - decrypted dynamically and remembered
    val displayPayload = remember(message.payloadEncrypted, groupKey) {
        MeshCrypto.decrypt(message.payloadEncrypted, groupKey)
    }
    val isKeyMatch = remember(displayPayload) {
        !displayPayload.startsWith("[Decryption failed")
    }

    val bubbleColor = if (isMe) {
        if (lowPowerActive) TacticalAmberDim.copy(alpha = 0.5f) else TacticalGreenDim.copy(alpha = 0.5f)
    } else {
        TacticalCardBg
    }

    val borderColor = if (isMe) {
        if (lowPowerActive) TacticalAmber else TacticalGreen
    } else {
        TacticalBorder
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMe) Arrangement.End else Arrangement.Start
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 290.dp)
                .border(BorderStroke(1.dp, borderColor), RoundedCornerShape(12.dp))
                .background(bubbleColor, RoundedCornerShape(12.dp))
                .padding(10.dp)
        ) {
            // Header: Sender, key name & security indicator
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isMe) "YOU" else message.senderName,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Black,
                    fontSize = 11.sp,
                    color = if (isMe) (if (lowPowerActive) TacticalAmber else TacticalGreen) else TacticalAmber
                )
                
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (isKeyMatch) Icons.Default.Lock else Icons.Default.LockOpen,
                        contentDescription = "Lock",
                        tint = if (isKeyMatch) TacticalBlue else Color.Red,
                        modifier = Modifier.size(10.dp)
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Text(
                        text = if (isKeyMatch) "ENCRYPTED" else "WRONG PASSWORD",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 8.sp,
                        color = if (isKeyMatch) TacticalBlue else Color.Red
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Body: text message or audio playback panel
            if (message.isVoice) {
                // Voice Message Playback layout
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { if (isPlaying) onStopClick() else onPlayClick() },
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(if (isPlaying) Color.Red else (if (lowPowerActive) TacticalAmber else TacticalGreen))
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
                            contentDescription = "Play/Stop",
                            tint = Color.Black,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isKeyMatch) "Voice Memo [${message.durationSec}s]" else "Encrypted Voice Message",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        
                        Spacer(modifier = Modifier.height(2.dp))
                        
                        // Render animated dynamic equalizer bar if playing
                        if (isPlaying) {
                            Text(
                                text = "PLAYING VOICE MESSAGE...",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 8.sp,
                                color = if (lowPowerActive) TacticalAmber else TacticalGreen,
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            Text(
                                text = "Tap play to listen",
                                fontSize = 10.sp,
                                color = TacticalTextMuted
                            )
                        }
                    }
                }
            } else {
                // Standard Text message
                Text(
                    text = displayPayload,
                    color = Color.White,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Footer: timestamp and RAW encrypted hexadecimal bytes to showcase E2EE!
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = "CIPHERTEXT: ${message.payloadEncrypted.take(12)}...",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 8.sp,
                    color = TacticalTextMuted.copy(alpha = 0.6f)
                )
                
                val sdf = remember { java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US) }
                val timeString = remember(message.timestamp) { sdf.format(java.util.Date(message.timestamp)) }
                Text(
                    text = timeString,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 8.sp,
                    color = TacticalTextMuted
                )
            }
        }
    }
}

// --- TAB 2: MESH TOPOLOGY VISUALIZER & DYNAMIC CANVAS ---

@Composable
fun MeshMapScreen(viewModel: MeshViewModel) {
    val peers by viewModel.peers.collectAsStateWithLifecycle()
    val lowPowerActive by viewModel.lowPowerMode.collectAsStateWithLifecycle()
    val isBluetoothEnabled by viewModel.isBluetoothEnabled.collectAsStateWithLifecycle()
    val isPhysicalMeshRunning by viewModel.isPhysicalMeshRunning.collectAsStateWithLifecycle()
    val myId by viewModel.myId.collectAsStateWithLifecycle()
    
    val pulseTransition = rememberInfiniteTransition(label = "pulse")
    val radarSweep by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(4000),
            repeatMode = RepeatMode.Restart
        ), label = "radar"
    )

    val scalePulse by pulseTransition.animateFloat(
        initialValue = 0.8f,
        targetValue = 1.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500),
            repeatMode = RepeatMode.Reverse
        ), label = "link"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TacticalDark)
    ) {
        // Radar Map Title
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = Color(0xFF1C1B1F)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "PEER RADAR",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = if (lowPowerActive) TacticalAmber else TacticalGreen
                )
                Text(
                    text = "Radar sweep showing approximate signal strength of nearby peers.",
                    fontSize = 10.sp,
                    color = TacticalTextMuted
                )
            }
        }

        // Dynamic Vector Radar Canvas Graph
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .background(TacticalDark)
                .border(BorderStroke(1.dp, TacticalBorder)),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val canvasWidth = size.width
                val canvasHeight = size.height
                val center = Offset(canvasWidth / 2f, canvasHeight / 2f)
                val radarColor = if (lowPowerActive) TacticalAmber else TacticalGreen

                // Draw radar grids
                drawCircle(
                    color = radarColor.copy(alpha = 0.2f),
                    radius = 240f,
                    center = center,
                    style = Stroke(width = 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f))
                )
                drawCircle(
                    color = radarColor.copy(alpha = 0.3f),
                    radius = 160f,
                    center = center,
                    style = Stroke(width = 1f)
                )
                drawCircle(
                    color = radarColor.copy(alpha = 0.4f),
                    radius = 80f,
                    center = center,
                    style = Stroke(width = 1.5f)
                )

                // Draw center coordinate axes
                drawLine(
                    color = radarColor.copy(alpha = 0.25f),
                    start = Offset(0f, center.y),
                    end = Offset(canvasWidth, center.y),
                    strokeWidth = 1f
                )
                drawLine(
                    color = radarColor.copy(alpha = 0.25f),
                    start = Offset(center.x, 0f),
                    end = Offset(center.x, canvasHeight),
                    strokeWidth = 1f
                )

                // Draw radar sweep line
                val sweepAngleRad = Math.toRadians(radarSweep.toDouble())
                val sweepEnd = Offset(
                    center.x + (250f * Math.cos(sweepAngleRad)).toFloat(),
                    center.y + (250f * Math.sin(sweepAngleRad)).toFloat()
                )
                drawLine(
                    color = radarColor.copy(alpha = 0.4f),
                    start = center,
                    end = sweepEnd,
                    strokeWidth = 2f
                )

                // Draw 'ME' (center node)
                drawCircle(
                    color = TacticalBlue,
                    radius = 10f * scalePulse,
                    center = center
                )

                // Draw dynamic peer locations mapping hops
                drawIntoCanvas { canvas ->
                    val paint = android.graphics.Paint().apply {
                        color = android.graphics.Color.WHITE
                        textSize = 24f
                        typeface = android.graphics.Typeface.MONOSPACE
                        isAntiAlias = true
                    }

                    peers.forEach { peer ->
                        // Determine angle deterministically based on peerId hash code
                        val angleDeg = (peer.peerId.hashCode() % 360).let { if (it < 0) it + 360 else it }.toDouble()
                        val angleRad = Math.toRadians(angleDeg)

                        // Base distance on hop count
                        val baseDist = when (peer.hopCount) {
                            1 -> 80f
                            2 -> 150f
                            else -> 220f
                        }
                        // Adjust slightly based on signal strength (RSSI from -100 to -30)
                        val rssiOffset = ((peer.signalStrength + 100).coerceIn(0, 70) / 70f) * -30f + 15f
                        val dist = (baseDist + rssiOffset).coerceIn(40f, 240f)

                        val nodePos = Offset(
                            center.x + (dist * Math.cos(angleRad)).toFloat(),
                            center.y + (dist * Math.sin(angleRad)).toFloat()
                        )

                        // Connection line color & path effect
                        val lineColor = if (peer.status == "ACTIVE") {
                            if (peer.hopCount == 1) radarColor.copy(alpha = 0.8f) else TacticalAmber.copy(alpha = 0.6f)
                        } else if (peer.status == "ECO") {
                            TacticalAmber.copy(alpha = 0.4f)
                        } else {
                            TacticalTextMuted.copy(alpha = 0.2f)
                        }

                        if (peer.hopCount == 1) {
                            drawLine(
                                color = lineColor,
                                start = center,
                                end = nodePos,
                                strokeWidth = 2f
                            )
                        } else {
                            drawLine(
                                color = lineColor,
                                start = center,
                                end = nodePos,
                                strokeWidth = 1.5f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                            )
                        }

                        // Peer node circle color
                        val dotColor = if (peer.status == "ACTIVE") {
                            if (peer.hopCount == 1) radarColor else TacticalAmber
                        } else if (peer.status == "ECO") {
                            TacticalAmber
                        } else {
                            TacticalTextMuted
                        }

                        drawCircle(
                            color = dotColor,
                            radius = 8f,
                            center = nodePos
                        )

                        // Draw peer call sign text next to node
                        canvas.nativeCanvas.drawText(
                            peer.callSign,
                            nodePos.x + 12f,
                            nodePos.y + 6f,
                            paint
                        )
                    }
                }
            }

            // Radar overlays
            val statusText = if (!isBluetoothEnabled) {
                "BLUETOOTH: DISABLED"
            } else if (!isPhysicalMeshRunning) {
                "BLUETOOTH: READY (STANDBY)"
            } else {
                "BLUETOOTH: ACTIVE"
            }
            Text(
                text = statusText,
                fontFamily = FontFamily.Monospace,
                fontSize = 9.sp,
                color = if (!isBluetoothEnabled) Color.Red else (if (lowPowerActive) TacticalAmber else TacticalGreen),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
            )

            Text(
                text = "RANGE INDICATOR",
                fontFamily = FontFamily.Monospace,
                fontSize = 9.sp,
                color = TacticalTextMuted,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
            )

            Text(
                text = "CENTER: $myId",
                fontFamily = FontFamily.Monospace,
                fontSize = 9.sp,
                color = TacticalBlue,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
            )
        }

        // Active peer List
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            contentPadding = PaddingValues(top = 10.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Text(
                    text = "DISCOVERED PEERS (${peers.size})",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = TacticalTextMuted,
                    modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                )
            }

            if (peers.isEmpty()) {
                item {
                    Text(
                        text = "NO PEERS DETECTED IN RANGE. Turn on Bluetooth or activate Simulator.",
                        color = TacticalTextMuted.copy(alpha = 0.5f),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(16.dp),
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                items(peers, key = { it.peerId }) { peer ->
                    PeerCard(peer = peer, lowPowerActive = lowPowerActive)
                }
            }
        }
    }
}

@Composable
fun PeerCard(peer: MeshPeer, lowPowerActive: Boolean) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = TacticalCardBg,
        border = BorderStroke(1.dp, TacticalBorder)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Signal Strength antenna icon with dynamic color based on RSSI
            val signalColor = if (peer.signalStrength > -75) {
                TacticalGreen
            } else if (peer.signalStrength > -90) {
                TacticalAmber
            } else {
                Color.Red
            }

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(signalColor.copy(alpha = 0.15f))
                    .border(BorderStroke(1.dp, signalColor), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.SignalCellularAlt,
                    contentDescription = "Signal RSSI",
                    tint = signalColor,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = peer.callSign,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = Color.White
                    )
                    
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = if (peer.status == "ECO") TacticalAmberDim else TacticalGreenDim,
                        modifier = Modifier.padding(start = 4.dp)
                    ) {
                        Text(
                            text = peer.status,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 8.sp,
                            color = if (peer.status == "ECO") TacticalAmber else TacticalGreen,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "CONNECTION: ${if (peer.hopCount == 1) "Direct" else "Relayed (${peer.hopCount} hops)"}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = TacticalTextMuted
                    )

                    Text(
                        text = "RSSI: ${peer.signalStrength} dBm",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = signalColor
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "ID: ${peer.peerId}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                        color = TacticalTextMuted.copy(alpha = 0.6f)
                    )

                    Text(
                        text = "BATTERY: ${peer.batteryPercent}%",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                        color = if (peer.batteryPercent > 50) TacticalGreen else TacticalAmber
                    )
                }
            }
        }
    }
}

// --- TAB 2: CONTACTS & DISCOVERY ---

@Composable
fun ContactsScreen(viewModel: MeshViewModel) {
    val peers by viewModel.peers.collectAsStateWithLifecycle()
    val contacts by viewModel.contacts.collectAsStateWithLifecycle()
    val localProfile by viewModel.localProfile.collectAsStateWithLifecycle()
    val lowPowerActive by viewModel.lowPowerMode.collectAsStateWithLifecycle()

    val pendingRequests = remember(contacts) {
        contacts.filter { it.status == "REQUEST_RECEIVED" || it.status == "REQUEST_SENT" }
    }
    val activeContacts = remember(contacts) {
        contacts.filter { it.status == "ACCEPTED" }
    }
    val nonContactPeers = remember(peers, contacts) {
        peers.filter { peer -> contacts.none { it.contactId == peer.peerId } }
    }

    var showAddContactDialog by remember { mutableStateOf(false) }
    var newContactPeerId by remember { mutableStateOf("") }
    var newContactName by remember { mutableStateOf("") }
    var newContactAvatar by remember { mutableStateOf("📡") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TacticalDark)
    ) {
        // Section Header
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = Color(0xFF1C1B1F)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "CONTACT LIST",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    color = if (lowPowerActive) TacticalAmber else TacticalGreen,
                    letterSpacing = 2.sp
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "SAVED PEERS & DISCOVERY",
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Light,
                    color = Color.White,
                    fontSize = 20.sp,
                    letterSpacing = (-0.5).sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "PROFILE VISIBILITY: ${if (localProfile.isPrivate) "PRIVATE" else "PUBLIC"}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    color = if (localProfile.isPrivate) TacticalAmber else TacticalGreen,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            contentPadding = PaddingValues(top = 10.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Manual Contact Entry
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = TacticalCardBg),
                    border = BorderStroke(1.dp, TacticalBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "MANUAL CONTACT ENTRY",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = Color.White
                            )
                            Text(
                                text = "Add peer ID directly to contact roster",
                                fontSize = 10.sp,
                                color = TacticalTextMuted
                            )
                        }
                        Button(
                            onClick = { showAddContactDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = TacticalHeaderBg),
                            border = BorderStroke(1.dp, if (lowPowerActive) TacticalAmber else TacticalGreen),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "ADD CONTACT",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }
            }

            if (pendingRequests.isNotEmpty()) {
                item {
                    Text(
                        text = "PENDING CONTACT REQUESTS (${pendingRequests.size})",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = TacticalAmber,
                        modifier = Modifier.padding(start = 4.dp, top = 8.dp)
                    )
                }

                items(pendingRequests, key = { it.contactId }) { request ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = TacticalCardBg,
                        border = BorderStroke(1.dp, TacticalBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(TacticalAmber.copy(alpha = 0.15f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(text = request.avatarEmoji, fontSize = 20.sp)
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = request.username,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = Color.White
                                )
                                Text(
                                    text = if (request.status == "REQUEST_SENT") "SENT REQUEST (AWAITING RESPONSE)" else "INCOMING CONTACT REQUEST",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.sp,
                                    color = TacticalAmber
                                )
                            }

                            if (request.status == "REQUEST_RECEIVED") {
                                IconButton(
                                    onClick = { viewModel.addContact(request.contactId, request.username, request.avatarEmoji, "ACCEPTED") }
                                ) {
                                    Icon(imageVector = Icons.Default.Check, contentDescription = "Accept", tint = TacticalGreen)
                                }
                                IconButton(
                                    onClick = { viewModel.removeContact(request.contactId) }
                                ) {
                                    Icon(imageVector = Icons.Default.Close, contentDescription = "Decline", tint = Color.Red)
                                }
                            } else {
                                IconButton(
                                    onClick = { viewModel.removeContact(request.contactId) }
                                ) {
                                    Icon(imageVector = Icons.Default.Delete, contentDescription = "Cancel", tint = TacticalTextMuted)
                                }
                            }
                        }
                    }
                }
            }

            // Section 2: Active Contact List
            item {
                Text(
                    text = "MY CONTACTS (${activeContacts.size})",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = if (lowPowerActive) TacticalAmber else TacticalGreen,
                    modifier = Modifier.padding(start = 4.dp, top = 8.dp)
                )
            }

            if (activeContacts.isEmpty()) {
                item {
                    Text(
                        text = "NO CONTACTS SAVED",
                        color = TacticalTextMuted.copy(alpha = 0.5f),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(16.dp),
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                items(activeContacts, key = { it.contactId }) { contact ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = TacticalCardBg,
                        border = BorderStroke(1.dp, TacticalBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(TacticalGreen.copy(alpha = 0.15f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(text = contact.avatarEmoji, fontSize = 20.sp)
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = contact.username,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = Color.White
                                )
                                Text(
                                    text = "ID: ${contact.contactId}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.sp,
                                    color = TacticalTextMuted
                                )
                            }

                            IconButton(
                                onClick = { viewModel.removeContact(contact.contactId) }
                            ) {
                                Icon(imageVector = Icons.Default.PersonRemove, contentDescription = "Delete Contact", tint = Color.Red)
                            }
                        }
                    }
                }
            }

            // Section 3: Discovered BLE Mesh Nodes (Not added yet)
            item {
                Text(
                    text = "PEERS IN RANGE (${peers.size})",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = TacticalBlue,
                    modifier = Modifier.padding(start = 4.dp, top = 8.dp)
                )
            }

            if (peers.isEmpty()) {
                item {
                    Text(
                        text = "NO ACTIVE PEERS DETECTED IN RANGE",
                        color = TacticalTextMuted.copy(alpha = 0.5f),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(16.dp),
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                if (nonContactPeers.isEmpty()) {
                    item {
                        Text(
                            text = "ALL DISCOVERED PEERS ADDED TO CONTACTS",
                            color = TacticalGreen.copy(alpha = 0.6f),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(16.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    items(nonContactPeers, key = { it.peerId }) { peer ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            color = TacticalCardBg,
                            border = BorderStroke(1.dp, TacticalBorder)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(TacticalBlue.copy(alpha = 0.15f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(text = "📡", fontSize = 18.sp)
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = peer.callSign,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = Color.White
                                    )
                                    Text(
                                        text = "RSSI: ${peer.signalStrength} dBm • ${peer.hopCount} HOP",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        color = TacticalTextMuted
                                    )
                                }

                                Button(
                                    onClick = {
                                        viewModel.addContact(
                                            peerId = peer.peerId,
                                            username = peer.callSign,
                                            avatar = "📡",
                                            status = "REQUEST_SENT"
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = TacticalHeaderBg),
                                    border = BorderStroke(1.dp, TacticalBlue),
                                    shape = RoundedCornerShape(4.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "CONNECT",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        color = TacticalBlue,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddContactDialog) {
        AlertDialog(
            onDismissRequest = { showAddContactDialog = false },
            title = {
                Text(
                    text = "ADD MANUAL CONTACT",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    fontSize = 16.sp
                )
            },
            containerColor = TacticalCardBg,
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextField(
                        value = newContactPeerId,
                        onValueChange = { newContactPeerId = it },
                        label = { Text("PEER ID (e.g., NOD-82A)") },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = TacticalDark,
                            unfocusedContainerColor = TacticalDark,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        singleLine = true
                    )

                    TextField(
                        value = newContactName,
                        onValueChange = { newContactName = it },
                        label = { Text("USERNAME / NAME") },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = TacticalDark,
                            unfocusedContainerColor = TacticalDark,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        singleLine = true
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = "AVATAR EMOJI:", color = Color.White, fontSize = 12.sp)
                        val avatars = listOf("📡", "🐺", "🦅", "⛺", "🏔️", "❄️")
                        avatars.forEach { av ->
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(if (newContactAvatar == av) (if (lowPowerActive) TacticalAmber else TacticalGreen).copy(alpha = 0.3f) else Color.Transparent)
                                    .border(BorderStroke(1.dp, if (newContactAvatar == av) (if (lowPowerActive) TacticalAmber else TacticalGreen) else Color.Transparent), CircleShape)
                                    .clickable { newContactAvatar = av },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(text = av, fontSize = 16.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newContactPeerId.isNotBlank() && newContactName.isNotBlank()) {
                            viewModel.addContact(newContactPeerId, newContactName, newContactAvatar, "ACCEPTED")
                            newContactPeerId = ""
                            newContactName = ""
                            showAddContactDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = if (lowPowerActive) TacticalAmber else TacticalGreen)
                ) {
                    Text(text = "ADD CONTACT", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                Button(
                    onClick = { showAddContactDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = TacticalHeaderBg)
                ) {
                    Text(text = "CANCEL", color = Color.White)
                }
            }
        )
    }
}

// --- TAB 3: TACTICAL SETTINGS & LOW-POWER CONFIGS ---

@Composable
fun TacticalSetupScreen(viewModel: MeshViewModel) {
    val lowPowerActive by viewModel.lowPowerMode.collectAsStateWithLifecycle()
    val groupKey by viewModel.groupKey.collectAsStateWithLifecycle()
    val callSign by viewModel.callSign.collectAsStateWithLifecycle()
    val myId by viewModel.myId.collectAsStateWithLifecycle()
    val isPhysicalMeshRunning by viewModel.isPhysicalMeshRunning.collectAsStateWithLifecycle()
    val isBluetoothEnabled by viewModel.isBluetoothEnabled.collectAsStateWithLifecycle()
    val isBluetoothSupported by viewModel.isBluetoothSupported.collectAsStateWithLifecycle()
    val batteryProjection by viewModel.batteryProjectionHours.collectAsStateWithLifecycle()
    val localProfile by viewModel.localProfile.collectAsStateWithLifecycle()

    var signInput by remember(localProfile.username) { mutableStateOf(localProfile.username) }
    var selectedAvatar by remember(localProfile.avatarEmoji) { mutableStateOf(localProfile.avatarEmoji) }
    var isPrivateProfile by remember(localProfile.isPrivate) { mutableStateOf(localProfile.isPrivate) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TacticalDark)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // BATTERY ECONOMY SYSTEM
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = TacticalCardBg),
                border = BorderStroke(1.dp, if (lowPowerActive) TacticalAmber else TacticalBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.BatterySaver,
                                contentDescription = "Battery Saver",
                                tint = if (lowPowerActive) TacticalAmber else TacticalTextMuted,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "LOW-POWER ECO MODE",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    fontSize = 14.sp
                                )
                                Text(
                                    text = "Saves energy on remote expeditions.",
                                    fontSize = 11.sp,
                                    color = TacticalTextMuted
                                )
                            }
                        }

                        Switch(
                            checked = lowPowerActive,
                            onCheckedChange = { viewModel.toggleLowPowerMode(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.Black,
                                checkedTrackColor = TacticalAmber,
                                uncheckedThumbColor = TacticalTextMuted,
                                uncheckedTrackColor = TacticalBorder
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    HorizontalDivider(color = TacticalBorder)

                    Spacer(modifier = Modifier.height(12.dp))

                    // Projection stats
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "BATTERY PERFORMANCE",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = TacticalTextMuted
                            )
                            Text(
                                text = if (lowPowerActive) "OPTIMIZED EXTENDED" else "BALANCED HIGH-SCAN",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = if (lowPowerActive) TacticalAmber else TacticalGreen
                            )
                        }

                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "EST. RUNTIME",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = TacticalTextMuted
                            )
                            Text(
                                text = "${batteryProjection} HOURS",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Black,
                                fontSize = 14.sp,
                                color = if (lowPowerActive) TacticalAmber else TacticalGreen
                            )
                        }
                    }

                    if (lowPowerActive) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            color = TacticalAmberDim.copy(alpha = 0.3f),
                            border = BorderStroke(1.dp, TacticalAmber.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "ECO THREADS: BLE scan cycle restricted to 5 seconds per minute. Microphone sampling rate reduced to conserve power.",
                                fontSize = 10.sp,
                                color = TacticalAmber,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }
                }
            }
        }

        // CHANNEL TUNING WHEEL
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = TacticalCardBg),
                border = BorderStroke(1.dp, TacticalBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.SettingsInputAntenna,
                            contentDescription = "Antenna",
                            tint = TacticalBlue,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "FREQUENCY TUNER",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "Scroll to tune. Encryption matches frequency.",
                                fontSize = 11.sp,
                                color = TacticalTextMuted
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    val frequency by viewModel.tuningFrequency.collectAsStateWithLifecycle()
                    TuningWheel(
                        currentFrequency = frequency,
                        onFrequencyChange = { newFreq ->
                            val formatString = String.format(java.util.Locale.US, "%.2f", newFreq)
                            viewModel.updateGroupKey(formatString)
                        }
                    )
                }
            }
        }

        // TACTICAL PROFILE CALL-SIGN
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = TacticalCardBg),
                border = BorderStroke(1.dp, TacticalBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Badge,
                            contentDescription = "Profile",
                            tint = TacticalGreen,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "USER PROFILE",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "Manage your username and display emoji.",
                                fontSize = 11.sp,
                                color = TacticalTextMuted
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = "USERNAME",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = TacticalGreen
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    TextField(
                        value = signInput,
                        onValueChange = { signInput = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, TacticalBorder, RoundedCornerShape(8.dp)),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = TacticalDark,
                            unfocusedContainerColor = TacticalDark,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        ),
                        shape = RoundedCornerShape(8.dp),
                        singleLine = true
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = "AVATAR EMOJI",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = TacticalGreen
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val avatars = listOf("🛡️", "📡", "🐺", "🦅", "⚡", "🌲")
                        avatars.forEach { av ->
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(if (selectedAvatar == av) TacticalGreen.copy(alpha = 0.2f) else TacticalDark)
                                    .border(BorderStroke(1.dp, if (selectedAvatar == av) TacticalGreen else TacticalBorder), CircleShape)
                                    .clickable { selectedAvatar = av },
                                contentAlignment = Alignment.Center
                            ) {
                                  Text(text = av, fontSize = 20.sp)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "PRIVATE PROFILE",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = "Hide your profile from active peer searches.",
                                fontSize = 10.sp,
                                color = TacticalTextMuted
                            )
                        }

                        Switch(
                            checked = isPrivateProfile,
                            onCheckedChange = { isPrivateProfile = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.Black,
                                checkedTrackColor = TacticalGreen,
                                uncheckedThumbColor = TacticalTextMuted,
                                uncheckedTrackColor = TacticalBorder
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Button(
                        onClick = {
                            if (signInput.isNotBlank()) {
                                viewModel.updateLocalProfile(signInput, selectedAvatar, isPrivateProfile)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = TacticalHeaderBg),
                        border = BorderStroke(1.dp, TacticalGreen),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "SAVE PROFILE",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = TacticalGreen,
                            fontSize = 12.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "DEVICE ID: $myId",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = TacticalBlue
                    )
                }
            }
        }

        // HARDWARE RADAR CONFIGS
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = TacticalCardBg),
                border = BorderStroke(1.dp, TacticalBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "BLUETOOTH MESH STATUS",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontSize = 14.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "BLUETOOTH BROADCAST",
                                fontSize = 12.sp,
                                color = Color.White
                            )
                            Text(
                                text = if (isPhysicalMeshRunning) "ONLINE (BROADCASTING & LISTENING)" else "OFFLINE / INACTIVE",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = if (isPhysicalMeshRunning) TacticalGreen else TacticalTextMuted
                            )
                        }

                        Switch(
                            checked = isPhysicalMeshRunning,
                            onCheckedChange = { viewModel.togglePhysicalMesh(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.Black,
                                checkedTrackColor = TacticalGreen,
                                uncheckedThumbColor = TacticalTextMuted,
                                uncheckedTrackColor = TacticalBorder
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = TacticalBorder)
                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "FREQUENCY: ${viewModel.tuningFrequency.collectAsStateWithLifecycle().value}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = TacticalTextMuted
                    )
                    Text(
                        text = "BLUETOOTH STATUS: ${if (isBluetoothSupported) "HARDWARE OK" else "NOT SUPPORTED"} (${if (isBluetoothEnabled) "ENABLED" else "DISABLED"})",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = if (isBluetoothEnabled) TacticalGreen else TacticalAmber
                    )
                }
            }
        }

        // BATTERY EXEMPTION / PROCESS PROTECTION
        item {
            val context = LocalContext.current
            val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
            var isIgnoringBatteryOptimizations by remember {
                mutableStateOf(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        val pm = context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
                        pm?.isIgnoringBatteryOptimizations(context.packageName) == true
                    } else {
                        true
                    }
                )
            }

            DisposableEffect(lifecycleOwner) {
                val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                    if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                        isIgnoringBatteryOptimizations = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            val pm = context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
                            pm?.isIgnoringBatteryOptimizations(context.packageName) == true
                        } else {
                            true
                        }
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = TacticalCardBg),
                border = BorderStroke(1.dp, if (isIgnoringBatteryOptimizations) TacticalGreen else TacticalAmber),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.BatteryAlert,
                            contentDescription = "Battery Alert",
                            tint = if (isIgnoringBatteryOptimizations) TacticalGreen else TacticalAmber,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "PROCESS PROTECTION",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "Exempt the app from power management to keep connections alive and ensure reliable message delivery.",
                                fontSize = 11.sp,
                                color = TacticalTextMuted
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "POWER SETTING",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = TacticalTextMuted
                            )
                            Text(
                                text = if (isIgnoringBatteryOptimizations) "UNRESTRICTED / EXEMPTED" else "OPTIMIZED (MAY BE KILLED)",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = if (isIgnoringBatteryOptimizations) TacticalGreen else TacticalAmber
                            )
                        }

                        if (!isIgnoringBatteryOptimizations && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            Button(
                                onClick = {
                                    try {
                                        val intent = Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                            data = android.net.Uri.parse("package:${context.packageName}")
                                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                        }
                                        context.startActivity(intent)
                                    } catch (e: Exception) {
                                        try {
                                            val intent = Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                                                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                            }
                                            context.startActivity(intent)
                                        } catch (ex: Exception) {
                                            // Handle fallback gracefully
                                        }
                                    }
                                    // Optimistic state change helper check
                                    isIgnoringBatteryOptimizations = true
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = TacticalHeaderBg),
                                border = BorderStroke(1.dp, TacticalAmber),
                                shape = RoundedCornerShape(6.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "EXEMPT",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = TacticalAmber,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    if (!isIgnoringBatteryOptimizations) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "To ensure notifications are received instantly, tap 'EXEMPT' and select 'Allow' in the system prompt.",
                            fontSize = 10.sp,
                            color = TacticalAmber
                        )
                    }
                }
            }
        }

        // WIPE SYSTEM DATA
        item {
            Button(
                onClick = { viewModel.clearAllData() },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF450A0A)),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, Color.Red)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.DeleteForever,
                        contentDescription = "Clear",
                        tint = Color.Red,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "CLEAR ALL DATA",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}
