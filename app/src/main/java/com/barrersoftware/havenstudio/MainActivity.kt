package com.barrersoftware.havenstudio

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barrersoftware.havenstudio.ui.screens.*
import com.barrersoftware.havenstudio.ui.theme.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        setContent {
            HavenStudioTheme {
                HavenStudioApp()
            }
        }
    }
}

@Composable
private fun HavenStudioApp(vm: HavenViewModel = viewModel()) {
    val ui by vm.ui.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(ui.statusBanner) {
        val msg = ui.statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message = msg, duration = SnackbarDuration.Short)
            vm.clearBanner()
        }
    }

    if (!ui.isConnected) {
        ConnectScreen(ui = ui, vm = vm)
        return
    }

    Scaffold(
        containerColor = HavenBg,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            NavigationBar(
                containerColor = HavenSurface,
                contentColor = HavenTextPrimary
            ) {
                val tabs = listOf(
                    Triple(StudioTab.CHAT, "Chat", Icons.Default.ChatBubble),
                    Triple(StudioTab.STUDIO, "Studio", Icons.Default.AutoAwesome),
                    Triple(StudioTab.MODELS, "Models", Icons.Default.CloudDownload),
                    Triple(StudioTab.MEMORY, "Memory", Icons.Default.Psychology),
                    Triple(StudioTab.STACK, "Stack", Icons.Default.Hub)
                )
                tabs.forEach { (tab, label, icon) ->
                    NavigationBarItem(
                        selected = ui.activeTab == tab,
                        onClick = { vm.selectTab(tab) },
                        icon = { Icon(icon, contentDescription = label) },
                        label = { Text(label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = HavenCyanBright,
                            selectedTextColor = HavenCyanBright,
                            unselectedIconColor = HavenTextMuted,
                            unselectedTextColor = HavenTextMuted,
                            indicatorColor = HavenViolet.copy(alpha = 0.24f)
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        val bottomBarPadding = PaddingValues(bottom = innerPadding.calculateBottomPadding())
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottomBarPadding)
                .consumeWindowInsets(bottomBarPadding)
        ) {
            when (ui.activeTab) {
                StudioTab.CHAT -> ChatScreen(ui = ui, vm = vm)
                StudioTab.STUDIO -> StudioScreen(ui = ui, vm = vm)
                StudioTab.MODELS -> ModelHubScreen(ui = ui, vm = vm)
                StudioTab.MEMORY -> MemoryScreen(ui = ui, vm = vm)
                StudioTab.STACK -> StackScreen(ui = ui, vm = vm)
            }
        }
    }
}
