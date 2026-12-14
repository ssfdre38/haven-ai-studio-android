package com.barrersoftware.havenstudio.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barrersoftware.havenstudio.BuildConfig
import com.barrersoftware.havenstudio.HavenStudioUiState
import com.barrersoftware.havenstudio.HavenViewModel
import com.barrersoftware.havenstudio.api.AuthConfig
import com.barrersoftware.havenstudio.ui.theme.*

@Composable
fun ConnectScreen(
    ui: HavenStudioUiState,
    vm: HavenViewModel
) {
    var serverUrl by remember(ui.session.serverUrl) {
        mutableStateOf(ui.session.serverUrl.ifBlank { "http://192.168.1.100:18799" })
    }
    var authTab by remember { mutableIntStateOf(0) } // 0 = Pairing Code, 1 = Credentials
    var pairCode by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var isRegisterMode by remember { mutableStateOf(false) }
    var probedConfig by remember { mutableStateOf<AuthConfig?>(null) }
    var probeStatus by remember { mutableStateOf<String?>(null) }
    var showQrScanner by remember { mutableStateOf(false) }

    if (showQrScanner) {
        QrScannerOverlay(
            onQrScanned = { rawQr ->
                showQrScanner = false
                vm.connectWithQrPayload(rawQr)
            },
            onDismiss = { showQrScanner = false }
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF130E26), HavenBg, HavenBg)
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(8.dp))

        // Hexagonal Emblem
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Brush.linearGradient(listOf(HavenViolet, HavenCyan))),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "⬡",
                fontSize = 34.sp,
                color = HavenBg,
                fontWeight = FontWeight.Black
            )
        }

        Spacer(Modifier.height(12.dp))

        Text(
            text = "Haven AI Studio",
            fontSize = 26.sp,
            fontWeight = FontWeight.ExtraBold,
            color = HavenTextPrimary
        )
        Text(
            text = "Sovereign Mobile Control Plane · Live WS · Voice · Mesh · Diffusion · HMB",
            fontSize = 12.sp,
            color = HavenTextMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp)
        )

        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BadgePill("haven-server-cs", HavenVioletBright)
            BadgePill("100% Local", HavenCyanBright)
            BadgePill("v${BuildConfig.VERSION_NAME}", HavenGreen)
        }

        Spacer(Modifier.height(18.dp))

        // 1-Tap QR Instant Pair Card
        Button(
            onClick = { showQrScanner = true },
            enabled = !ui.authBusy,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            colors = ButtonDefaults.buttonColors(containerColor = HavenCyan),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = HavenBg, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                "Scan Web UI QR Code (Auto LAN + Mesh VPN)",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 14.sp,
                color = HavenBg
            )
        }

        Spacer(Modifier.height(16.dp))

        // Server URL Card
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, HavenBorder, RoundedCornerShape(18.dp)),
            colors = CardDefaults.cardColors(containerColor = HavenSurface),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Manual Server Address",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = HavenTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            probeStatus = "Checking server…"
                            vm.probeServerConfig(serverUrl) { cfg ->
                                probedConfig = cfg
                                if (cfg == null) {
                                    probeStatus = "Unreachable — check IP, Wi-Fi & port 18799"
                                } else if (!cfg.requireAuth) {
                                    probeStatus = "Online · Open local mode (no auth required)"
                                } else if (!cfg.hasUsers) {
                                    isRegisterMode = true
                                    authTab = 1
                                    probeStatus = "Fresh server · Create first Admin account"
                                } else {
                                    val verTag = if (cfg.version.isNotBlank()) " v${cfg.version}" else ""
                                    probeStatus = "Online · Haven AI Suite$verTag ready"
                                }
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("Check Connection", fontSize = 12.sp, color = HavenCyanBright, maxLines = 1, softWrap = false)
                    }
                }

                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Link, contentDescription = null, tint = HavenVioletBright) },
                    placeholder = { Text("http://192.168.1.100:18799") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    shape = RoundedCornerShape(12.dp)
                )

                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AssistChip(
                        onClick = { serverUrl = "http://10.0.2.2:18799" },
                        label = { Text("Emulator (10.0.2.2)", fontSize = 11.sp) }
                    )
                    AssistChip(
                        onClick = { serverUrl = "http://127.0.0.1:18799" },
                        label = { Text("Localhost", fontSize = 11.sp) }
                    )
                    AssistChip(
                        onClick = { serverUrl = "http://100.64.0.1:18799" },
                        label = { Text("Mesh VPN (100.x)", fontSize = 11.sp) }
                    )
                }

                if (probeStatus != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = probeStatus!!,
                        fontSize = 12.sp,
                        color = if (probedConfig != null) HavenGreen else HavenAmber
                    )
                }

                if (probedConfig != null && !probedConfig!!.requireAuth) {
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { vm.connectWithoutAuth(serverUrl) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = HavenGreen),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Connect Directly (Auth Disabled)", fontWeight = FontWeight.Bold, color = HavenBg)
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Auth Card (Pairing Code vs Sign In / Register)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, HavenBorder, RoundedCornerShape(18.dp)),
            colors = CardDefaults.cardColors(containerColor = HavenSurface),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(HavenSurfaceElevated)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val modes = listOf("6-Char Pairing" to 0, "Sign In / Admin" to 1)
                    modes.forEach { (title, idx) ->
                        val active = authTab == idx
                        Button(
                            onClick = { authTab = idx },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (active) HavenViolet else Color.Transparent,
                                contentColor = if (active) Color.White else HavenTextMuted
                            ),
                            shape = RoundedCornerShape(9.dp),
                            contentPadding = PaddingValues(vertical = 8.dp),
                            elevation = null
                        ) {
                            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                if (authTab == 0) {
                    Text(
                        "Enter the 6-character code from Haven Web UI → Connect Mobile App (or paste the QR JSON payload directly).",
                        fontSize = 12.sp,
                        color = HavenTextMuted
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = pairCode,
                        onValueChange = { pairCode = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Pairing Code or QR JSON") },
                        placeholder = { Text("e.g. A7K9M2") },
                        leadingIcon = { Icon(Icons.Default.QrCode2, contentDescription = null, tint = HavenCyanBright) },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = {
                            val trimmed = pairCode.trim()
                            if (trimmed.startsWith("{")) {
                                vm.connectWithQrPayload(trimmed)
                            } else {
                                vm.connectWithPairingCode(serverUrl, trimmed.uppercase())
                            }
                        },
                        enabled = !ui.authBusy && pairCode.trim().length >= 4 && (pairCode.trim().startsWith("{") || serverUrl.isNotBlank()),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = HavenViolet),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (ui.authBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                            Spacer(Modifier.width(10.dp))
                        }
                        Text("Pair with Haven AI Suite", fontWeight = FontWeight.Bold, color = Color.White)
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (isRegisterMode) "Create Admin / User Account" else "Sign In to Haven Server",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = HavenTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { isRegisterMode = !isRegisterMode }) {
                            Text(
                                if (isRegisterMode) "Have an account?" else "First run? Register",
                                fontSize = 12.sp,
                                color = HavenCyanBright,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Username") },
                        leadingIcon = { Icon(Icons.Default.Person, contentDescription = null, tint = HavenVioletBright) },
                        shape = RoundedCornerShape(12.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Password") },
                        leadingIcon = { Icon(Icons.Default.Key, contentDescription = null, tint = HavenVioletBright) },
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = "Toggle password"
                                )
                            }
                        },
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = { vm.connectWithCredentials(serverUrl, username, password, isRegisterMode) },
                        enabled = !ui.authBusy && serverUrl.isNotBlank() && username.isNotBlank() && password.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = HavenViolet),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (ui.authBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                            Spacer(Modifier.width(10.dp))
                        }
                        Text(
                            if (isRegisterMode) "Create Account & Connect" else "Sign In to Haven",
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }

                if (!ui.authError.isNullOrBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(HavenRed.copy(alpha = 0.14f))
                            .border(1.dp, HavenRed.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                            .padding(10.dp)
                    ) {
                        Text(ui.authError, color = HavenRed, fontSize = 12.sp)
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        Text(
            "Barrer Software · Official Android Companion for Haven AI Suite v2.0.4+",
            fontSize = 11.sp,
            color = HavenTextMuted,
            textAlign = TextAlign.Center
        )
    }
}
