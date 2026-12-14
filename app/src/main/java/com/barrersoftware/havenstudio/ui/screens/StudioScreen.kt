package com.barrersoftware.havenstudio.ui.screens

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barrersoftware.havenstudio.HavenStudioUiState
import com.barrersoftware.havenstudio.HavenViewModel
import com.barrersoftware.havenstudio.ui.theme.*
import kotlin.math.roundToInt

@Composable
fun StudioScreen(
    ui: HavenStudioUiState,
    vm: HavenViewModel
) {
    var prompt by remember { mutableStateOf("") }
    var negativePrompt by remember { mutableStateOf("blurry, lowres, watermark, deformed") }
    var width by remember { mutableIntStateOf(512) }
    var height by remember { mutableIntStateOf(512) }
    var steps by remember { mutableFloatStateOf(8f) }
    var loraWeight by remember { mutableFloatStateOf(0.85f) }
    var modelDropdownOpen by remember { mutableStateOf(false) }
    var loraDropdownOpen by remember { mutableStateOf(false) }
    var selectedGalleryPreview by remember { mutableStateOf<Pair<String, ByteArray>?>(null) }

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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Haven Diffusion Studio",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = HavenTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(8.dp))
                    StatusDot(online = ui.stackStatus.diffusionOnline)
                }
                Text(
                    if (ui.stackStatus.diffusionOnline)
                        "${ui.diffusionModels.size} checkpoints · ${ui.diffusionLoras.size} LoRAs · 100% local ISO C++20"
                    else "haven-diffusion offline — check Stack tab",
                    fontSize = 12.sp,
                    color = HavenTextMuted
                )
            }
            Spacer(Modifier.width(8.dp))
            IconButton(onClick = { vm.refreshDiffusionLists() }) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = HavenCyanBright)
            }
        }

        // Preview Card (Last Generated or Selected Gallery Image)
        val previewBase64 = selectedGalleryPreview?.let {
            remember(it.first) { Base64.encodeToString(it.second, Base64.NO_WRAP) }
        } ?: ui.lastGeneratedImage?.base64Png

        if (previewBase64 != null) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, HavenEmber.copy(alpha = 0.5f), RoundedCornerShape(16.dp)),
                colors = CardDefaults.cardColors(containerColor = HavenSurface),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Base64BitmapImage(
                        base64 = previewBase64,
                        contentDescription = "Generated artwork",
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 200.dp, max = 380.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = selectedGalleryPreview?.first ?: ui.lastGeneratedImage?.prompt.orEmpty(),
                            fontSize = 12.sp,
                            color = HavenTextMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { vm.saveBase64PngToGallery(previewBase64) },
                            colors = ButtonDefaults.buttonColors(containerColor = HavenCyan),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp), tint = HavenBg)
                            Spacer(Modifier.width(4.dp))
                            Text("Save PNG", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = HavenBg, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        // Generation Form Card
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, HavenBorder, RoundedCornerShape(16.dp)),
            colors = CardDefaults.cardColors(containerColor = HavenSurface),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Visual Prompt") },
                    placeholder = { Text("A cinematic obsidian laboratory with glowing violet crystals…") },
                    minLines = 3,
                    maxLines = 5,
                    shape = RoundedCornerShape(12.dp)
                )

                OutlinedTextField(
                    value = negativePrompt,
                    onValueChange = { negativePrompt = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Negative Prompt") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )

                // Checkpoint & LoRA Pickers
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        OutlinedButton(
                            onClick = { modelDropdownOpen = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = ui.selectedDiffModel.ifBlank { "Default Model" },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 12.sp
                            )
                        }
                        DropdownMenu(
                            expanded = modelDropdownOpen,
                            onDismissRequest = { modelDropdownOpen = false },
                            containerColor = HavenSurfaceElevated
                        ) {
                            DropdownMenuItem(
                                text = { Text("Server Default", color = HavenTextPrimary) },
                                onClick = { vm.selectDiffModel(""); modelDropdownOpen = false }
                            )
                            ui.diffusionModels.forEach { m ->
                                DropdownMenuItem(
                                    text = { Text(m, color = HavenTextPrimary, fontSize = 13.sp) },
                                    onClick = { vm.selectDiffModel(m); modelDropdownOpen = false }
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        OutlinedButton(
                            onClick = { loraDropdownOpen = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = ui.selectedDiffLora.ifBlank { "No LoRA" },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 12.sp
                            )
                        }
                        DropdownMenu(
                            expanded = loraDropdownOpen,
                            onDismissRequest = { loraDropdownOpen = false },
                            containerColor = HavenSurfaceElevated
                        ) {
                            DropdownMenuItem(
                                text = { Text("No LoRA", color = HavenTextMuted) },
                                onClick = { vm.selectDiffLora(""); loraDropdownOpen = false }
                            )
                            ui.diffusionLoras.forEach { l ->
                                DropdownMenuItem(
                                    text = { Text(l, color = HavenTextPrimary, fontSize = 13.sp) },
                                    onClick = { vm.selectDiffLora(l); loraDropdownOpen = false }
                                )
                            }
                        }
                    }
                }

                // Resolution Chips
                Text("Resolution", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = HavenTextMuted)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val sizes = listOf(512 to 512, 768 to 512, 512 to 768, 1024 to 1024)
                    sizes.forEach { (w, h) ->
                        FilterChip(
                            selected = width == w && height == h,
                            onClick = { width = w; height = h },
                            label = { Text("${w}×${h}", fontSize = 12.sp) }
                        )
                    }
                }

                // Steps Slider
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Sampling Steps", fontSize = 12.sp, color = HavenTextMuted)
                        Text("${steps.roundToInt()} steps", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = HavenCyanBright)
                    }
                    Slider(
                        value = steps,
                        onValueChange = { steps = it },
                        valueRange = 4f..30f,
                        steps = 25
                    )
                }

                // LoRA Weight Slider (when LoRA active)
                if (ui.selectedDiffLora.isNotBlank()) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("LoRA Strength", fontSize = 12.sp, color = HavenTextMuted)
                            Text(String.format("%.2f", loraWeight), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = HavenVioletBright)
                        }
                        Slider(
                            value = loraWeight,
                            onValueChange = { loraWeight = it },
                            valueRange = 0.1f..1.5f
                        )
                    }
                }

                Button(
                    onClick = {
                        selectedGalleryPreview = null
                        vm.generateStudioImage(
                            prompt = prompt,
                            neg = negativePrompt,
                            width = width,
                            height = height,
                            steps = steps.roundToInt(),
                            loraWeight = loraWeight
                        )
                    },
                    enabled = !ui.isGeneratingImage && prompt.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = HavenEmber),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (ui.isGeneratingImage) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                        Spacer(Modifier.width(10.dp))
                        Text("Rendering on Haven Diffusion…", color = Color.White, fontWeight = FontWeight.Bold)
                    } else {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color.White)
                        Spacer(Modifier.width(8.dp))
                        Text("Generate Locally", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Recent Gallery Strip
        if (ui.diffusionGallery.isNotEmpty()) {
            Text(
                "Recent Local Renders (${ui.diffusionGallery.size})",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = HavenTextPrimary
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ui.diffusionGallery.take(12).forEach { filename ->
                    GalleryThumbnailCard(
                        filename = filename,
                        vm = vm,
                        ui = ui,
                        onSelect = { bytes -> selectedGalleryPreview = filename to bytes }
                    )
                }
            }
        }
    }
}

@Composable
private fun GalleryThumbnailCard(
    filename: String,
    vm: HavenViewModel,
    ui: HavenStudioUiState,
    onSelect: (ByteArray) -> Unit
) {
    var bytes by remember(filename) { mutableStateOf<ByteArray?>(null) }

    LaunchedEffect(filename, ui.session.serverUrl, ui.session.token) {
        vm.api.fetchGalleryImageBytes(ui.session, filename).onSuccess { bytes = it }
    }

    val bitmap = remember(bytes) {
        bytes?.let { b ->
            runCatching { BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() }.getOrNull()
        }
    }

    Box(
        modifier = Modifier
            .size(104.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(HavenSurface)
            .border(1.dp, HavenBorder, RoundedCornerShape(12.dp))
            .clickable(enabled = bytes != null) { bytes?.let(onSelect) },
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = filename,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = HavenVioletBright)
        }
    }
}
