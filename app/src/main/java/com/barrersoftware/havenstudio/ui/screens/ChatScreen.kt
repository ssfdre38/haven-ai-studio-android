package com.barrersoftware.havenstudio.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barrersoftware.havenstudio.HavenStudioUiState
import com.barrersoftware.havenstudio.HavenViewModel
import com.barrersoftware.havenstudio.StudioTab
import com.barrersoftware.havenstudio.api.ChatUiMessage
import com.barrersoftware.havenstudio.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(HavenBg)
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
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(HavenViolet.copy(alpha = 0.2f))
                        .border(1.dp, HavenVioletBright.copy(alpha = 0.5f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(ui.companion.avatar.ifBlank { "✦" }, fontSize = 18.sp)
                }

                Spacer(Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = ui.companion.name.ifBlank { "Haven" },
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = HavenTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(6.dp))
                        StatusDot(online = ui.stackStatus.llmOnline)
                    }

                    Box {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { modelMenuOpen = true }
                                .padding(vertical = 1.dp)
                        ) {
                            Text(
                                text = ui.selectedModelId.ifBlank { "No model loaded — tap Models" },
                                fontSize = 12.sp,
                                color = HavenCyanBright,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 210.dp)
                            )
                            Icon(
                                Icons.Default.ArrowDropDown,
                                contentDescription = "Select model",
                                tint = HavenCyanBright,
                                modifier = Modifier.size(16.dp)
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
                                                if (m.backendName.isNotBlank()) {
                                                    Text(m.backendName, color = HavenTextMuted, fontSize = 11.sp)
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
                }

                if (ui.messages.isNotEmpty()) {
                    IconButton(onClick = { vm.clearChat() }) {
                        Icon(
                            Icons.Default.DeleteSweep,
                            contentDescription = "Clear chat",
                            tint = HavenTextMuted
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = HavenBorder, thickness = 1.dp)

        // Message Feed or Welcome State
        if (ui.messages.isEmpty()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(ui.companion.avatar.ifBlank { "✦" }, fontSize = 44.sp)
                Spacer(Modifier.height(10.dp))
                Text(
                    text = ui.companion.name.ifBlank { "Haven" },
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = HavenTextPrimary
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = ui.companion.tagline,
                    fontSize = 13.sp,
                    color = HavenTextMuted,
                    lineHeight = 19.sp
                )
                Spacer(Modifier.height(18.dp))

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
                        title = "🎭 Customize Companion Identity & Soul",
                        subtitle = "Choose preset or craft your own persona",
                        onClick = { vm.selectTab(StudioTab.STACK) }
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
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    photoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                enabled = !ui.isStreaming
            ) {
                Icon(
                    Icons.Default.AddPhotoAlternate,
                    contentDescription = "Attach vision photo",
                    tint = HavenCyanBright
                )
            }

            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Message ${ui.companion.name} or /imagine…", fontSize = 14.sp) },
                maxLines = 4,
                shape = RoundedCornerShape(22.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = HavenVioletBright,
                    unfocusedBorderColor = HavenBorder,
                    focusedContainerColor = HavenSurfaceElevated,
                    unfocusedContainerColor = HavenSurfaceElevated
                )
            )

            Spacer(Modifier.width(8.dp))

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
                .widthIn(max = 320.dp)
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
