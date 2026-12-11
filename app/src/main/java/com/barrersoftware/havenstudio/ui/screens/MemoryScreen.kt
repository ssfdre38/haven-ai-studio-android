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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barrersoftware.havenstudio.HavenStudioUiState
import com.barrersoftware.havenstudio.HavenViewModel
import com.barrersoftware.havenstudio.ui.theme.*

@Composable
fun MemoryScreen(
    ui: HavenStudioUiState,
    vm: HavenViewModel
) {
    var searchText by remember { mutableStateOf(ui.hmbQuery) }
    var showAddDialog by remember { mutableStateOf(false) }

    if (showAddDialog) {
        AddMemoryDialog(
            onDismiss = { showAddDialog = false },
            onSave = { concept, content, category ->
                vm.saveMemory(concept, content, category)
                showAddDialog = false
            }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(HavenBg)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "64-Bit HMB Memory Vault",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = HavenTextPrimary
                        )
                        Spacer(Modifier.width(8.dp))
                        StatusDot(online = ui.stackStatus.hmbOnline)
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BadgePill("${ui.stackStatus.hmbTotalMemories} Anchors", HavenVioletBright)
                        BadgePill(formatBytes(ui.stackStatus.hmbBinaryBytes), HavenCyanBright)
                        BadgePill("Shared .hmb", HavenGreen)
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = searchText,
                        onValueChange = { searchText = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = { Text("Search persistent HMB anchors…", fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = HavenCyanBright) },
                        shape = RoundedCornerShape(14.dp)
                    )
                    Button(
                        onClick = { vm.searchMemories(searchText) },
                        colors = ButtonDefaults.buttonColors(containerColor = HavenViolet),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(54.dp)
                    ) {
                        Text("Search", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (ui.hmbBusy) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = HavenVioletBright)
                    }
                }
            } else if (ui.hmbResults.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, HavenBorder, RoundedCornerShape(16.dp)),
                        colors = CardDefaults.cardColors(containerColor = HavenSurface),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                "No matching memory anchors",
                                fontWeight = FontWeight.Bold,
                                color = HavenTextPrimary
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Tap + below to commit a permanent memory into your local 64-bit HMB vault.",
                                fontSize = 12.sp,
                                color = HavenTextMuted
                            )
                        }
                    }
                }
            } else {
                items(ui.hmbResults) { mem ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, HavenBorder, RoundedCornerShape(16.dp)),
                        colors = CardDefaults.cardColors(containerColor = HavenSurface),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CategoryBadge(mem.category)
                                Text(
                                    text = "Salience ${String.format("%.2f", mem.salience)}",
                                    fontSize = 11.sp,
                                    color = HavenTextMuted
                                )
                            }
                            Text(
                                text = mem.concept,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = HavenTextPrimary
                            )
                            Text(
                                text = mem.content,
                                fontSize = 13.sp,
                                color = HavenTextMuted,
                                lineHeight = 19.sp
                            )
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showAddDialog = true },
            containerColor = HavenViolet,
            contentColor = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = "Add Memory Anchor")
        }
    }
}

@Composable
private fun AddMemoryDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var concept by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("EPISODIC") }
    val categories = listOf("CORE_IDENTITY", "EPISODIC", "SEMANTIC", "EMOTIONAL")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = HavenSurfaceElevated,
        title = {
            Text("Commit 64-Bit HMB Anchor", color = HavenTextPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.replace("_", " "), fontSize = 11.sp) }
                        )
                    }
                }
                OutlinedTextField(
                    value = concept,
                    onValueChange = { concept = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Concept Title") },
                    placeholder = { Text("e.g. Home Lab Architecture") }
                )
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 5,
                    label = { Text("Memory Content") },
                    placeholder = { Text("Fact, preference, or milestone to preserve forever…") }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(concept, content, category) },
                enabled = content.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = HavenViolet)
            ) {
                Text("Commit Anchor", color = Color.White, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = HavenTextMuted)
            }
        }
    )
}
