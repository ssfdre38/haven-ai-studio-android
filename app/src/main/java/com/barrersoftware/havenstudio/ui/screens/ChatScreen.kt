package com.barrersoftware.havenstudio.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.core.content.ContextCompat
import java.io.File
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barrersoftware.havenstudio.HavenStudioUiState
import com.barrersoftware.havenstudio.HavenViewModel
import com.barrersoftware.havenstudio.StudioTab
import com.barrersoftware.havenstudio.api.AgentToolTrace
import com.barrersoftware.havenstudio.api.ChatUiMessage
import com.barrersoftware.havenstudio.api.WsConnectionState
import com.barrersoftware.havenstudio.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    ui: HavenStudioUiState,
    vm: HavenViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var draft by remember { mutableStateOf("") }
    var modelMenuOpen by remember { mutableStateOf(false) }
    var effortMenuOpen by remember { mutableStateOf(false) }
    var showConversationsSheet by remember { mutableStateOf(false) }
    var isRecording by remember { mutableStateOf(false) }
    var activeRecorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var activeRecordFile by remember { mutableStateOf<File?>(null) }

    fun startVoiceRecording() {
        runCatching {
            val outFile = File(context.cacheDir, "haven_voice_input.m4a")
            if (outFile.exists()) outFile.delete()
            val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            rec.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(16000)
                setAudioEncodingBitRate(64000)
                setOutputFile(outFile.absolutePath)
                prepare()
                start()
            }
            activeRecorder = rec
            activeRecordFile = outFile
            isRecording = true
        }.onFailure {
            isRecording = false
            activeRecorder = null
        }
    }

    fun stopAndTranscribeVoice() {
        val rec = activeRecorder
        val file = activeRecordFile
        activeRecorder = null
        isRecording = false
        runCatching {
            rec?.stop()
            rec?.release()
        }
        if (file != null && file.exists() && file.length() > 0) {
            val bytes = file.readBytes()
            file.delete()
            vm.transcribeVoiceBytes(bytes, "audio/mp4") { text ->
                draft = if (draft.isBlank()) text else "$draft $text"
            }
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startVoiceRecording()
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                activeRecorder?.stop()
                activeRecorder?.release()
            }
            activeRecorder = null
        }
    }
    val selectedModelMeta = remember(ui.models, ui.selectedModelId) {
        ui.models.firstOrNull { it.id == ui.selectedModelId }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val b64 = encodeUriToJpegBase64(context, uri)
                if (b64 != null) {
                    vm.setPendingImage(b64)
                }
            }
        }
    }

    LaunchedEffect(ui.messages.size, ui.messages.lastOrNull()?.content?.length) {
        if (ui.messages.isNotEmpty()) {
            listState.animateScrollToItem(ui.messages.lastIndex)
        }
    }

    if (showConversationsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showConversationsSheet = false },
            containerColor = HavenSurface,
            contentColor = HavenTextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Synced Conversations",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = HavenTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "Shared live with your Haven Web UI SQLite database",
                            fontSize = 11.sp,
                            color = HavenTextMuted
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Button(
                        onClick = {
                            vm.startNewConversation()
                            showConversationsSheet = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = HavenViolet),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "New Chat",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                HorizontalDivider(color = HavenBorder)

                if (ui.conversations.isEmpty()) {
                    Text(
                        "No saved conversations yet — send a message to create your first synced thread.",
                        color = HavenTextMuted,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(ui.conversations, key = { it.id }) { conv ->
                            val isActive = conv.id == ui.activeConversationId
                            Surface(
                                onClick = {
                                    vm.selectConversation(conv.id)
                                    showConversationsSheet = false
                                },
                                color = if (isActive) HavenViolet.copy(alpha = 0.22f) else HavenSurfaceElevated,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        1.dp,
                                        if (isActive) HavenVioletBright else HavenBorder,
                                        RoundedCornerShape(12.dp)
                                    )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.Forum,
                                        contentDescription = null,
                                        tint = if (isActive) HavenCyanBright else HavenTextMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            conv.title,
                                            color = HavenTextPrimary,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (conv.updatedAt.isNotBlank()) {
                                            Text(
                                                conv.updatedAt.take(19).replace('T', ' '),
                                                color = HavenTextMuted,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { vm.deleteConversation(conv.id) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "Delete conversation",
                                            tint = HavenRed.copy(alpha = 0.8f),
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(HavenBg)
            .imePadding()
    ) {
        // Top Header Bar
        Surface(
            color = HavenSurface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    vm.refreshConversations()
                    showConversationsSheet = true
                }) {
                    Icon(Icons.Default.Menu, contentDescription = "Conversations", tint = HavenTextPrimary)
                }

                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(HavenViolet.copy(alpha = 0.2f))
                        .border(1.dp, HavenVioletBright.copy(alpha = 0.5f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(ui.companion.avatar.ifBlank { "✦" }, fontSize = 16.sp)
                }

                Spacer(Modifier.width(8.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = ui.companion.name.ifBlank { "Haven" },
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = HavenTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        val (wsLabel, wsColor) = when (ui.wsState) {
                            WsConnectionState.CONNECTED -> "WS Live" to HavenGreen
                            WsConnectionState.CONNECTING, WsConnectionState.RECONNECTING -> "Syncing…" to HavenAmber
                            WsConnectionState.DISCONNECTED -> "REST" to HavenCyanBright
                        }
                        BadgePill(
                            text = wsLabel,
                            accent = wsColor,
                            modifier = Modifier.clickable {
                                if (ui.wsState != WsConnectionState.CONNECTED) vm.reconnectWebSocket()
                            }
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(modifier = Modifier.weight(1f, fill = false)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { modelMenuOpen = true }
                                    .padding(vertical = 1.dp)
                            ) {
                                Text(
                                    text = selectedModelMeta?.name ?: ui.selectedModelId.ifBlank { "No model loaded — tap Models" },
                                    fontSize = 11.sp,
                                    color = HavenCyanBright,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Icon(
                                    Icons.Default.ArrowDropDown,
                                    contentDescription = "Select model",
                                    tint = HavenCyanBright,
                                    modifier = Modifier.size(15.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = modelMenuOpen,
                                onDismissRequest = { modelMenuOpen = false },
                                containerColor = HavenSurfaceElevated
                            ) {
                                if (ui.models.isEmpty()) {
                                    DropdownMenuItem(
                                        text = { Text("Open Sovereign Model Hub…", color = HavenCyanBright) },
                                        onClick = {
                                            modelMenuOpen = false
                                            vm.selectTab(StudioTab.MODELS)
                                        }
                                    )
                                } else {
                                    ui.models.forEach { m ->
                                        DropdownMenuItem(
                                            text = {
                                                Column {
                                                    Text(m.name, color = HavenTextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                                    val sub = buildList {
                                                        if (m.backendName.isNotBlank()) add(m.backendName)
                                                        if (m.efforts.isNotEmpty()) add("Thinking: ${m.efforts.joinToString("/")}")
                                                    }.joinToString(" · ")
                                                    if (sub.isNotBlank()) {
                                                        Text(sub, color = HavenTextMuted, fontSize = 11.sp)
                                                    }
                                                }
                                            },
                                            onClick = {
                                                vm.selectModel(m.id)
                                                modelMenuOpen = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        if (selectedModelMeta != null && selectedModelMeta.efforts.isNotEmpty()) {
                            Box {
                                val effShort = when (ui.selectedEffort.lowercase()) {
                                    "medium" -> "Med"
                                    "xhigh" -> "XHigh"
                                    else -> ui.selectedEffort.replaceFirstChar { it.uppercase() }
                                }
                                BadgePill(
                                    text = "🧠 $effShort",
                                    accent = HavenVioletBright,
                                    modifier = Modifier.clickable { effortMenuOpen = true }
                                )
                                DropdownMenu(
                                    expanded = effortMenuOpen,
                                    onDismissRequest = { effortMenuOpen = false },
                                    containerColor = HavenSurfaceElevated
                                ) {
                                    selectedModelMeta.efforts.forEach { eff ->
                                        val lbl = when (eff.lowercase()) {
                                            "xhigh" -> "XHigh"
                                            else -> eff.replaceFirstChar { it.uppercase() }
                                        }
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    "🧠 Thinking: $lbl",
                                                    color = if (eff == ui.selectedEffort) HavenCyanBright else HavenTextPrimary,
                                                    fontWeight = if (eff == ui.selectedEffort) FontWeight.Bold else FontWeight.Normal,
                                                    fontSize = 13.sp
                                                )
                                            },
                                            onClick = {
                                                vm.selectEffort(eff)
                                                effortMenuOpen = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Agent Mode Toggle Chip (HMB + MCP + Plugins + Diffusion Tools)
                FilterChip(
                    selected = ui.agentModeEnabled,
                    onClick = { vm.toggleAgentMode() },
                    label = { Text("Agent", fontSize = 11.sp) },
                    leadingIcon = {
                        Icon(
                            Icons.Default.SmartToy,
                            contentDescription = "Agent Mode",
                            modifier = Modifier.size(15.dp)
                        )
                    },
                    modifier = Modifier.padding(end = 4.dp)
                )
            }
        }
        HorizontalDivider(color = HavenBorder, thickness = 1.dp)

        // Message Feed or Welcome State
        if (ui.messages.isEmpty()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(ui.companion.avatar.ifBlank { "✦" }, fontSize = 36.sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = ui.companion.name.ifBlank { "Haven" },
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = HavenTextPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = ui.companion.tagline,
                    fontSize = 13.sp,
                    color = HavenTextMuted,
                    lineHeight = 18.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(14.dp))

                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    QuickPromptCard(
                        title = "🎨 /imagine neon cybernetic workstation in dark obsidian",
                        subtitle = "Generate locally via Haven Diffusion inline",
                        onClick = { vm.sendMessage("/imagine neon cybernetic workstation in dark obsidian") }
                    )
                    QuickPromptCard(
                        title = "📦 Open 1-Click Sovereign Model Hub",
                        subtitle = "Pull Gemma 4.5 Turbo, Ava 4.5 Vision, DreamShaper & LoRAs",
                        onClick = { vm.selectTab(StudioTab.MODELS) }
                    )
                    QuickPromptCard(
                        title = "💬 Browse Synced Web UI Conversations (${ui.conversations.size})",
                        subtitle = "Continue any desktop conversation right from your phone",
                        onClick = {
                            vm.refreshConversations()
                            showConversationsSheet = true
                        }
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(ui.messages, key = { it.id }) { msg ->
                    ChatMessageBubble(
                        msg = msg,
                        companionName = ui.companion.name,
                        isSpeaking = ui.speakingMessageId == msg.id,
                        onSpeak = { vm.speakMessage(msg.id, msg.content) },
                        onSaveImage = { b64 -> vm.saveBase64PngToGallery(b64) }
                    )
                }
            }
        }

        // Pending Vision Photo Preview
        if (ui.pendingImageBase64 != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(HavenSurface)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Base64BitmapImage(
                    base64 = ui.pendingImageBase64,
                    contentDescription = "Attached photo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, HavenCyanBright, RoundedCornerShape(10.dp))
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Vision photo attached", color = HavenCyanBright, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text("Sent to haven-cpp multimodal SigLIP encoder", color = HavenTextMuted, fontSize = 11.sp)
                }
                IconButton(onClick = { vm.setPendingImage(null) }) {
                    Icon(Icons.Default.Close, contentDescription = "Remove photo", tint = HavenTextMuted)
                }
            }
        }

        // Composer Bar
        HorizontalDivider(color = HavenBorder, thickness = 1.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(HavenSurface)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    photoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                enabled = !ui.isStreaming && !isRecording,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    Icons.Default.AddPhotoAlternate,
                    contentDescription = "Attach vision photo",
                    tint = HavenCyanBright
                )
            }

            IconButton(
                onClick = {
                    if (isRecording) {
                        stopAndTranscribeVoice()
                    } else {
                        val hasPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                        if (hasPerm) startVoiceRecording()
                        else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                enabled = !ui.isStreaming && !ui.isTranscribingVoice,
                modifier = Modifier.size(40.dp)
            ) {
                if (ui.isTranscribingVoice) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = HavenCyanBright)
                } else {
                    Icon(
                        imageVector = if (isRecording) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = if (isRecording) "Stop recording" else "Voice input",
                        tint = if (isRecording) HavenRed else HavenVioletBright
                    )
                }
            }

            Spacer(Modifier.width(4.dp))

            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(
                        if (ui.agentModeEnabled) "Ask ${ui.companion.name} (Agent)…"
                        else "Message ${ui.companion.name}…",
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                maxLines = 4,
                shape = RoundedCornerShape(22.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = HavenVioletBright,
                    unfocusedBorderColor = HavenBorder,
                    focusedContainerColor = HavenSurfaceElevated,
                    unfocusedContainerColor = HavenSurfaceElevated
                )
            )

            Spacer(Modifier.width(6.dp))

            FilledIconButton(
                onClick = {
                    val toSend = draft
                    draft = ""
                    vm.sendMessage(toSend)
                },
                enabled = !ui.isStreaming && (draft.isNotBlank() || ui.pendingImageBase64 != null),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = HavenViolet,
                    contentColor = Color.White
                )
            ) {
                if (ui.isStreaming) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                } else {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
                }
            }
        }
    }
}

@Composable
private fun QuickPromptCard(title: String, subtitle: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = HavenSurface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, HavenBorder, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(title, color = HavenTextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Text(subtitle, color = HavenTextMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
private fun ChatMessageBubble(
    msg: ChatUiMessage,
    companionName: String,
    isSpeaking: Boolean,
    onSpeak: () -> Unit,
    onSaveImage: (String) -> Unit
) {
    val isUser = msg.role == "user"
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Text(
            text = if (isUser) "You" else companionName,
            fontSize = 11.sp,
            color = HavenTextMuted,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
        Surface(
            color = if (isUser) Color(0xFF2B1C54) else HavenSurface,
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isUser) 16.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 16.dp
            ),
            modifier = Modifier
                .widthIn(max = 328.dp)
                .border(
                    1.dp,
                    if (isUser) HavenViolet.copy(alpha = 0.5f) else HavenBorder,
                    RoundedCornerShape(
                        topStart = 16.dp,
                        topEnd = 16.dp,
                        bottomStart = if (isUser) 16.dp else 4.dp,
                        bottomEnd = if (isUser) 4.dp else 16.dp
                    )
                )
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                if (msg.toolTraces.isNotEmpty()) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(bottom = 8.dp)
                    ) {
                        msg.toolTraces.forEach { trace ->
                            AgentToolTracePill(trace)
                        }
                    }
                }
                if (!msg.imageBase64.isNullOrBlank()) {
                    Base64BitmapImage(
                        base64 = msg.imageBase64,
                        contentDescription = "Message image",
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                    if (!isUser) {
                        Spacer(Modifier.height(6.dp))
                        TextButton(
                            onClick = { onSaveImage(msg.imageBase64) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp), tint = HavenCyanBright)
                            Spacer(Modifier.width(4.dp))
                            Text("Save PNG to Photos", fontSize = 12.sp, color = HavenCyanBright)
                        }
                    } else {
                        Spacer(Modifier.height(6.dp))
                    }
                }
                if (msg.content.isNotBlank()) {
                    Text(
                        text = msg.content,
                        color = HavenTextPrimary,
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                    if (!isUser && !msg.isStreaming) {
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = onSpeak,
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                modifier = Modifier.height(28.dp)
                            ) {
                                Icon(
                                    imageVector = if (isSpeaking) Icons.Default.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = if (isSpeaking) "Stop audio" else "Read aloud",
                                    tint = if (isSpeaking) HavenRed else HavenCyanBright,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (isSpeaking) "Stop" else "Speak",
                                    fontSize = 11.sp,
                                    color = if (isSpeaking) HavenRed else HavenCyanBright
                                )
                            }
                        }
                    }
                }
                if (msg.isStreaming) {
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = HavenCyanBright,
                        trackColor = HavenSurfaceElevated
                    )
                }
            }
        }
    }
}

@Composable
private fun AgentToolTracePill(trace: AgentToolTrace) {
    var expanded by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(HavenSurfaceElevated)
            .border(1.dp, HavenCyan.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
            .clickable { expanded = !expanded }
            .padding(horizontal = 10.dp, vertical = 7.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Build, contentDescription = null, tint = HavenCyanBright, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = trace.tool,
                color = HavenCyanBright,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (trace.result != null) "done" else "running…",
                color = if (trace.result != null) HavenGreen else HavenAmber,
                fontSize = 10.sp
            )
        }
        if (expanded) {
            if (trace.args.isNotBlank()) {
                Text(
                    text = "Args: ${trace.args.take(200)}",
                    color = HavenTextMuted,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (!trace.result.isNullOrBlank()) {
                Text(
                    text = trace.result.take(360),
                    color = HavenTextPrimary,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

private suspend fun encodeUriToJpegBase64(context: android.content.Context, uri: Uri): String? =
    withContext(Dispatchers.IO) {
        runCatching {
            val rawBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return@runCatching null

            val maxDim = 1024
            val scaled = if (rawBitmap.width > maxDim || rawBitmap.height > maxDim) {
                val ratio = minOf(maxDim.toFloat() / rawBitmap.width, maxDim.toFloat() / rawBitmap.height)
                Bitmap.createScaledBitmap(
                    rawBitmap,
                    (rawBitmap.width * ratio).toInt().coerceAtLeast(1),
                    (rawBitmap.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                rawBitmap
            }

            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 86, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
    }
