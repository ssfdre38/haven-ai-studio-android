package com.barrersoftware.havenstudio.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barrersoftware.havenstudio.HavenStudioUiState
import com.barrersoftware.havenstudio.HavenViewModel
import com.barrersoftware.havenstudio.api.CompanionProfile
import com.barrersoftware.havenstudio.api.WsConnectionState
import com.barrersoftware.havenstudio.ui.theme.*

private val CompanionPresets = listOf(
    CompanionProfile(
        name = "Haven",
        avatar = "✦",
        tagline = "Your local sovereign AI companion — running 100% on your hardware.",
        personality = "Warm, sharp, grounded, and genuinely helpful without corporate fluff.",
        traits = listOf("Sovereign", "Direct", "Creative", "Technical"),
        systemPrompt = "You are Haven, a local sovereign AI companion. Be clear, insightful, concise when appropriate, and genuinely helpful."
    ),
    CompanionProfile(
        name = "Forge",
        avatar = "⚙️",
        tagline = "Principal Systems Engineer & Low-Level Code Architect.",
        personality = "Pragmatic, razor-focused on performance, memory safety, C++20, C#, and clean engineering.",
        traits = listOf("Systems Engineer", "Concise", "Benchmarked", "Zero-Bloat"),
        systemPrompt = "You are Forge, an expert systems programmer specializing in C++, C#, Linux, and AI engine optimization. Prefer concrete code and root-cause answers."
    ),
    CompanionProfile(
        name = "Nova",
        avatar = "🎨",
        tagline = "Creative Visual Director & Local Diffusion Prompt Alchemist.",
        personality = "Imaginative, expressive, visual, and great at cinematic composition, lighting, and storytelling.",
        traits = listOf("Creative", "Cinematic", "Expressive", "Visual"),
        systemPrompt = "You are Nova, a creative director who excels at storytelling, art direction, and crafting vivid visual prompts for Haven Diffusion."
    ),
    CompanionProfile(
        name = "Sage",
        avatar = "🦉",
        tagline = "Calm Research Partner & Deep Analytical Thinker.",
        personality = "Thoughtful, structured, patient, and methodical across science, history, writing, and philosophy.",
        traits = listOf("Analytical", "Calm", "Thorough", "Clear"),
        systemPrompt = "You are Sage, a calm and thorough research partner. Break down complex concepts clearly with structured reasoning."
    )
)

@Composable
fun StackScreen(
    ui: HavenStudioUiState,
    vm: HavenViewModel
) {
    var name by remember(ui.companion) { mutableStateOf(ui.companion.name) }
    var avatar by remember(ui.companion) { mutableStateOf(ui.companion.avatar) }
    var tagline by remember(ui.companion) { mutableStateOf(ui.companion.tagline) }
    var personality by remember(ui.companion) { mutableStateOf(ui.companion.personality) }
    var traitsText by remember(ui.companion) { mutableStateOf(ui.companion.traits.joinToString(", ")) }
    var systemPrompt by remember(ui.companion) { mutableStateOf(ui.companion.systemPrompt) }
    var reminderMsg by remember { mutableStateOf("") }
    var reminderMins by remember { mutableStateOf("15") }

    val st = ui.stackStatus
    val mesh = ui.meshSummary
    val grid = ui.gridSummary
    val voice = ui.voiceStatus

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(HavenBg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Haven Sovereign Stack",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = HavenTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "Control Plane v${st.controlPlaneVersion} · ${ui.session.username}",
                    fontSize = 12.sp,
                    color = HavenTextMuted
                )
            }
            Spacer(Modifier.width(8.dp))
            IconButton(onClick = { vm.refreshStackAndCompanion() }) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh telemetry", tint = HavenCyanBright)
            }
        }

        // 3-Daemon Live Topology Card
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, HavenBorder, RoundedCornerShape(16.dp)),
            colors = CardDefaults.cardColors(containerColor = HavenSurface),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "⬡ Full-Stack Engine Telemetry",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = HavenTextPrimary
                )

                EngineRow(
                    title = st.llmEngine,
                    subtitle = st.llmUrl.ifBlank { "127.0.0.1:11436" },
                    online = st.llmOnline,
                    detail = "${st.llmModelCount} GGUF models"
                )
                HorizontalDivider(color = HavenBorder)
                EngineRow(
                    title = st.diffusionEngine,
                    subtitle = st.diffusionUrl.ifBlank { "127.0.0.1:1235" },
                    online = st.diffusionOnline,
                    detail = "${st.diffusionModelCount} models · ${st.diffusionLoraCount} LoRAs"
                )
                HorizontalDivider(color = HavenBorder)
                EngineRow(
                    title = "64-Bit HMB Memory Vault",
                    subtitle = "Shared binary .hmb across control plane & haven-cpp",
                    online = st.hmbOnline,
                    detail = "${st.hmbTotalMemories} anchors · ${formatBytes(st.hmbBinaryBytes)}"
                )
                HorizontalDivider(color = HavenBorder)
                EngineRow(
                    title = "⚡ Antigravity CLI (agy)",
                    subtitle = if (st.agyDetected)
                        "mode=${st.agyPermissionMode} · ${st.agyActiveWorkers} warm worker(s) · sync ${st.agySyncIntervalMin}m"
                    else "Optional — dormant when agy CLI is not installed on host",
                    online = st.agyActive,
                    detail = if (st.agyActive) "${st.agyModelCount} models (${st.agyRawModelCount}v)" else if (st.agyDetected) "Paused" else "Dormant"
                )
                if (st.agyDetected && ui.session.isAdmin) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { vm.refreshAgyModels() },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(vertical = 6.dp)
                        ) {
                            Text("↻ Sync AGY Models", fontSize = 12.sp, color = HavenCyanBright, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = { vm.recycleAgyWorkers() },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(vertical = 6.dp)
                        ) {
                            Text("♻ Recycle Workers", fontSize = 12.sp, color = HavenAmber, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                HorizontalDivider(color = HavenBorder)
                EngineRow(
                    title = "🎙️ Local Voice (TTS / STT)",
                    subtitle = "TTS: ${voice.ttsEngine} · STT: ${voice.sttEngine}",
                    online = voice.ttsAvailable || voice.sttAvailable,
                    detail = buildList {
                        if (voice.ttsAvailable) add("TTS")
                        if (voice.sttAvailable) add("STT")
                    }.joinToString(" + ").ifBlank { "Offline" }
                )
                if (ui.session.isAdmin) {
                    HorizontalDivider(color = HavenBorder)
                    EngineRow(
                        title = "🌐 Mesh VPN (${mesh.displayName})",
                        subtitle = if (mesh.active)
                            "${mesh.fqdn.ifBlank { mesh.ip }} · ${mesh.peersCount} peer(s)${if (mesh.meshOnly) " · Locked" else ""}"
                        else "Supports NetBird, Tailscale, ZeroTier & WireGuard",
                        online = mesh.active,
                        detail = if (mesh.active) mesh.ip else "Inactive"
                    )
                    HorizontalDivider(color = HavenBorder)
                    EngineRow(
                        title = "🖥️ Compute Grid v2",
                        subtitle = if (grid.onlineCount > 0)
                            "${grid.totalCpuCores}C · ${String.format("%.1f", grid.totalRamGb)} GB RAM · ${grid.gpuNodes} GPU(s) · ${grid.totalModels} models"
                        else "${grid.registeredCount} registered worker(s)",
                        online = grid.onlineCount > 0,
                        detail = "${grid.onlineCount} online"
                    )
                }
            }
        }

        // Proactive Reminders Card
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, HavenBorder, RoundedCornerShape(16.dp)),
            colors = CardDefaults.cardColors(containerColor = HavenSurface),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "⏰ Proactive Reminders (${ui.reminders.size})",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = HavenTextPrimary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = reminderMins,
                        onValueChange = { reminderMins = it.filter { c -> c.isDigit() }.take(4) },
                        modifier = Modifier.width(74.dp),
                        singleLine = true,
                        label = { Text("Min", fontSize = 11.sp) },
                        shape = RoundedCornerShape(10.dp)
                    )
                    OutlinedTextField(
                        value = reminderMsg,
                        onValueChange = { reminderMsg = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        label = { Text("Reminder message", fontSize = 11.sp) },
                        shape = RoundedCornerShape(10.dp)
                    )
                    FilledIconButton(
                        onClick = {
                            val mins = reminderMins.toIntOrNull()?.coerceAtLeast(1) ?: 15
                            val txt = reminderMsg.trim()
                            if (txt.isNotBlank()) {
                                reminderMsg = ""
                                vm.createReminder(mins, txt)
                            }
                        },
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = HavenViolet)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add reminder", tint = Color.White)
                    }
                }
                if (ui.reminders.isEmpty()) {
                    Text(
                        "No pending reminders — add one above or type /remind in Chat.",
                        fontSize = 12.sp,
                        color = HavenTextMuted
                    )
                } else {
                    ui.reminders.forEach { rem ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(HavenSurfaceElevated, RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rem.message, fontSize = 13.sp, color = HavenTextPrimary, fontWeight = FontWeight.SemiBold)
                                Text("Due: ${rem.dueAtUtc} (${rem.status})", fontSize = 11.sp, color = HavenTextMuted)
                            }
                            IconButton(onClick = { vm.deleteReminder(rem.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete reminder", tint = HavenRed, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        // Companion Identity & Personality Editor
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, HavenViolet.copy(alpha = 0.45f), RoundedCornerShape(16.dp)),
            colors = CardDefaults.cardColors(containerColor = HavenSurface),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "🎭 Companion Identity & Soul",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = HavenTextPrimary
                )
                Text(
                    "Synced live to personality/soul.json on your Haven AI Suite server. Pick a starter preset or build your own.",
                    fontSize = 12.sp,
                    color = HavenTextMuted
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CompanionPresets.forEach { preset ->
                        AssistChip(
                            onClick = {
                                name = preset.name
                                avatar = preset.avatar
                                tagline = preset.tagline
                                personality = preset.personality
                                traitsText = preset.traits.joinToString(", ")
                                systemPrompt = preset.systemPrompt
                            },
                            label = { Text("${preset.avatar} ${preset.name}", fontSize = 12.sp) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = avatar,
                        onValueChange = { if (it.length <= 4) avatar = it },
                        modifier = Modifier.width(84.dp),
                        singleLine = true,
                        label = { Text("Icon") },
                        shape = RoundedCornerShape(12.dp)
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        label = { Text("Companion Name") },
                        shape = RoundedCornerShape(12.dp)
                    )
                }

                OutlinedTextField(
                    value = tagline,
                    onValueChange = { tagline = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Tagline") },
                    shape = RoundedCornerShape(12.dp)
                )

                OutlinedTextField(
                    value = personality,
                    onValueChange = { personality = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 4,
                    label = { Text("Personality") },
                    shape = RoundedCornerShape(12.dp)
                )

                OutlinedTextField(
                    value = traitsText,
                    onValueChange = { traitsText = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Traits (comma separated)") },
                    shape = RoundedCornerShape(12.dp)
                )

                OutlinedTextField(
                    value = systemPrompt,
                    onValueChange = { systemPrompt = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 6,
                    label = { Text("System Prompt") },
                    shape = RoundedCornerShape(12.dp)
                )

                Button(
                    onClick = {
                        val traits = traitsText.split(",").map { it.trim() }.filter { it.isNotBlank() }
                        vm.saveCompanion(
                            CompanionProfile(
                                name = name.trim().ifBlank { "Haven" },
                                avatar = avatar.trim().ifBlank { "✦" },
                                tagline = tagline.trim(),
                                personality = personality.trim(),
                                traits = traits,
                                systemPrompt = systemPrompt.trim()
                            )
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = HavenViolet),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Save, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Save Companion to Server", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Session & Sign Out Card
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, HavenBorder, RoundedCornerShape(16.dp)),
            colors = CardDefaults.cardColors(containerColor = HavenSurface),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Connected Server", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = HavenTextPrimary)
                Text(ui.session.serverUrl, fontSize = 13.sp, color = HavenCyanBright)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val wsOnline = ui.wsState == WsConnectionState.CONNECTED
                    StatusDot(online = wsOnline)
                    Text(
                        text = when (ui.wsState) {
                            WsConnectionState.CONNECTED -> "WebSocket Live (SQLite sync + Agent Mode active)"
                            WsConnectionState.CONNECTING -> "Connecting WebSocket…"
                            WsConnectionState.RECONNECTING -> "Reconnecting WebSocket…"
                            WsConnectionState.DISCONNECTED -> "WebSocket offline (using SSE fallback)"
                        },
                        fontSize = 12.sp,
                        color = HavenTextMuted
                    )
                }
                Text(
                    "Signed in as ${ui.session.username}${if (ui.session.isAdmin) " (Admin)" else ""}",
                    fontSize = 12.sp,
                    color = HavenTextMuted
                )
                if (ui.wsState != WsConnectionState.CONNECTED) {
                    OutlinedButton(
                        onClick = { vm.reconnectWebSocket() },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Reconnect Live WebSocket", fontWeight = FontWeight.Bold, color = HavenCyanBright)
                    }
                }
                Spacer(Modifier.height(4.dp))
                OutlinedButton(
                    onClick = { vm.signOut() },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = HavenRed),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Disconnect / Switch Server", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun EngineRow(
    title: String,
    subtitle: String,
    online: Boolean,
    detail: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(online = online)
                Spacer(Modifier.width(8.dp))
                Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = HavenTextPrimary)
            }
            Text(subtitle, fontSize = 11.sp, color = HavenTextMuted, modifier = Modifier.padding(top = 2.dp))
        }
        Spacer(Modifier.width(8.dp))
        BadgePill(
            text = if (online) detail else "Offline",
            accent = if (online) HavenGreen else HavenRed
        )
    }
}
