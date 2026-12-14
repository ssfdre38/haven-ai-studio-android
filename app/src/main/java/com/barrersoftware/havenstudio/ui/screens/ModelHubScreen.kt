package com.barrersoftware.havenstudio.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barrersoftware.havenstudio.HavenStudioUiState
import com.barrersoftware.havenstudio.HavenViewModel
import com.barrersoftware.havenstudio.api.HubDownloadJob
import com.barrersoftware.havenstudio.api.HubModelItem
import com.barrersoftware.havenstudio.ui.theme.*

@Composable
fun ModelHubScreen(
    ui: HavenStudioUiState,
    vm: HavenViewModel
) {
    var customUrl by remember { mutableStateOf("") }
    var customCategory by remember { mutableStateOf("llm") }
    var pendingDeleteModel by remember { mutableStateOf<HubModelItem?>(null) }

    val hub = ui.hubOverview
    val activeJobs = remember(hub.downloads) {
        hub.downloads.filter { it.status in listOf("queued", "downloading", "loading", "failed") }
    }
    val filteredModels = remember(hub.models, ui.hubCategoryFilter) {
        if (ui.hubCategoryFilter == "all") hub.models
        else hub.models.filter { it.category.equals(ui.hubCategoryFilter, ignoreCase = true) }
    }

    if (pendingDeleteModel != null) {
        val target = pendingDeleteModel!!
        AlertDialog(
            onDismissRequest = { pendingDeleteModel = null },
            containerColor = HavenSurfaceElevated,
            title = { Text("Delete Local Model?", color = HavenTextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Remove \"${target.name}\" (${target.filename}) from your Haven server disk?",
                    color = HavenTextMuted
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.deleteModel(target.id)
                        pendingDeleteModel = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = HavenRed)
                ) {
                    Text("Delete", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteModel = null }) {
                    Text("Cancel", color = HavenTextMuted)
                }
            }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(HavenBg)
            .statusBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Sovereign Model Hub",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = HavenTextPrimary
                    )
                    Text(
                        "${hub.installedCount} installed · ${hub.models.size} verified Barrer Software models",
                        fontSize = 12.sp,
                        color = HavenTextMuted
                    )
                }
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = { vm.refreshModelHub() }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh Hub", tint = HavenCyanBright)
                }
            }
        }

        // Hardware + Starter Pack Card
        item {
            val hw = hub.hardware
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, HavenViolet.copy(alpha = 0.5f), RoundedCornerShape(16.dp)),
                colors = CardDefaults.cardColors(containerColor = HavenSurface),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Memory, contentDescription = null, tint = HavenVioletBright)
                        Text(
                            "Host Hardware Telemetry",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = HavenTextPrimary
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BadgePill(String.format("%.0f GB RAM", hw.ramGb), HavenCyanBright)
                        BadgePill("${hw.cpuCores} CPU Cores", HavenVioletBright)
                        BadgePill(if (hw.hasCuda) "CUDA Ready" else "CPU / Vulkan", if (hw.hasCuda) HavenGreen else HavenAmber)
                        if (hw.freeSpaceGb != null) {
                            BadgePill(String.format("%.1f GB Free", hw.freeSpaceGb), HavenGreen)
                        }
                    }

                    Button(
                        onClick = { vm.startStarterPack() },
                        enabled = !ui.hubBusy,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = HavenViolet),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.RocketLaunch, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("1-Click Starter Pack (LLM + Diffusion)", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Active Downloads
        if (activeJobs.isNotEmpty()) {
            item {
                Text(
                    "Active Downloads (${activeJobs.size})",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = HavenCyanBright
                )
            }
            items(activeJobs, key = { it.id }) { job ->
                DownloadJobCard(job = job, onCancel = { vm.cancelDownload(job.id) })
            }
        }

        // Category Filter Row
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val filters = listOf(
                    "all" to "All (${hub.models.size})",
                    "llm" to "LLMs & Vision",
                    "diffusion" to "Diffusion",
                    "lora" to "LoRAs"
                )
                filters.forEach { (key, label) ->
                    FilterChip(
                        selected = ui.hubCategoryFilter == key,
                        onClick = { vm.setHubFilter(key) },
                        label = { Text(label, fontSize = 12.sp) }
                    )
                }
            }
        }

        // Model Cards
        items(filteredModels, key = { it.id }) { model ->
            HubModelCard(
                model = model,
                onDownload = { vm.downloadCatalogModel(model.id) },
                onActivate = { vm.activateModel(model.id) },
                onDelete = { pendingDeleteModel = model }
            )
        }

        // Custom Hugging Face URL Pull Card
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, HavenBorder, RoundedCornerShape(16.dp)),
                colors = CardDefaults.cardColors(containerColor = HavenSurface),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Custom Hugging Face Pull",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = HavenTextPrimary
                    )
                    Text(
                        "Paste any direct .gguf or .safetensors URL from huggingface.co to pull directly onto your Haven server.",
                        fontSize = 12.sp,
                        color = HavenTextMuted
                    )
                    OutlinedTextField(
                        value = customUrl,
                        onValueChange = { customUrl = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("https://huggingface.co/.../resolve/main/model.gguf", fontSize = 12.sp) },
                        shape = RoundedCornerShape(12.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("llm" to "LLM", "diffusion" to "Diffusion", "lora" to "LoRA").forEach { (k, label) ->
                            FilterChip(
                                selected = customCategory == k,
                                onClick = { customCategory = k },
                                label = { Text(label, fontSize = 12.sp) }
                            )
                        }
                    }
                    Button(
                        onClick = {
                            vm.downloadCustomModel(customUrl, customCategory)
                            customUrl = ""
                        },
                        enabled = customUrl.trim().startsWith("https://", ignoreCase = true),
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = HavenCyan),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.CloudDownload, contentDescription = null, tint = HavenBg, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Pull to Haven Server", color = HavenBg, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadJobCard(job: HubDownloadJob, onCancel: () -> Unit) {
    val isFailed = job.status == "failed"
    val progress = (job.percent / 100.0).toFloat().coerceIn(0f, 1f)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, if (isFailed) HavenRed else HavenCyan.copy(alpha = 0.5f), RoundedCornerShape(14.dp)),
        colors = CardDefaults.cardColors(containerColor = HavenSurfaceElevated),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    job.name.ifBlank { job.filename },
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = HavenTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (!isFailed) {
                    IconButton(onClick = onCancel, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Cancel, contentDescription = "Cancel", tint = HavenRed, modifier = Modifier.size(18.dp))
                    }
                }
            }
            if (isFailed) {
                Text(job.error ?: "Download failed", color = HavenRed, fontSize = 12.sp)
            } else {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = HavenCyanBright,
                    trackColor = HavenSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "${String.format("%.1f", job.percent)}% · ${formatBytes(job.bytesDownloaded)} / ${formatBytes(job.totalBytes)}",
                        fontSize = 11.sp,
                        color = HavenTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${String.format("%.1f", job.speedMbps)} MB/s · ETA ${formatEta(job.etaSeconds)}",
                        fontSize = 11.sp,
                        color = HavenCyanBright,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun HubModelCard(
    model: HubModelItem,
    onDownload: () -> Unit,
    onActivate: () -> Unit,
    onDelete: () -> Unit
) {
    val isDownloading = model.activeStatus in listOf("queued", "downloading", "loading")
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (model.installed) HavenGreen.copy(alpha = 0.45f) else HavenBorder,
                RoundedCornerShape(16.dp)
            ),
        colors = CardDefaults.cardColors(containerColor = HavenSurface),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    model.name,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = HavenTextPrimary,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(8.dp))
                BadgePill(
                    text = model.sizeLabel.ifBlank { "${model.minRamGb} GB+" },
                    accent = HavenCyanBright
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BadgePill(model.category.uppercase(), HavenVioletBright)
                if (model.badge.isNotBlank()) BadgePill(model.badge, HavenAmber)
                if (model.hasVision) BadgePill("Vision", HavenCyanBright)
                if (model.installed) BadgePill("Installed", HavenGreen)
                BadgePill(
                    if (model.fitsHardware) "Fits Hardware" else "High RAM (${model.minRamGb}GB+)",
                    if (model.fitsHardware) HavenGreen else HavenEmber
                )
            }

            if (model.description.isNotBlank()) {
                Text(
                    model.description,
                    fontSize = 12.sp,
                    color = HavenTextMuted,
                    lineHeight = 17.sp
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!model.installed) {
                    Button(
                        onClick = onDownload,
                        enabled = !isDownloading,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = HavenViolet),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (isDownloading) "Pulling ${model.activePercent.toInt()}%…" else "Download",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                } else {
                    if (model.category.equals("llm", ignoreCase = true)) {
                        Button(
                            onClick = onActivate,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = HavenGreen),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(16.dp), tint = HavenBg)
                            Spacer(Modifier.width(4.dp))
                            Text("Load in haven-cpp", color = HavenBg, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    } else {
                        Box(modifier = Modifier.weight(1f)) {
                            Text("Ready in Diffusion Studio", fontSize = 12.sp, color = HavenGreen, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (model.canDelete) {
                        OutlinedIconButton(
                            onClick = onDelete,
                            colors = IconButtonDefaults.outlinedIconButtonColors(contentColor = HavenRed)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete model", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}
