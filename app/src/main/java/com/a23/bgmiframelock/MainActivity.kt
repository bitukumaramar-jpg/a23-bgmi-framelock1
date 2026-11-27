package com.a23.bgmiframelock

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.a23.bgmiframelock.data.SettingsRepository
import com.a23.bgmiframelock.data.UserSettings
import com.a23.bgmiframelock.shizuku.ShizukuBridge
import com.a23.bgmiframelock.ui.*

private enum class AppTab(val label: String, val icon: ImageVector) {
    DASHBOARD("Home", Icons.Default.Dashboard),
    CONFIG("BGMI", Icons.Default.Build),
    FREEZE("Freeze", Icons.Default.Memory),
    GUIDE("Guide", Icons.Default.Checklist),
    LOGS("Logs", Icons.Default.Terminal)
}

private val FrameLockDarkColors = darkColorScheme(
    primary = Color(0xFF00E676),
    onPrimary = Color(0xFF00210E),
    background = Color(0xFF0B0F14),
    surface = Color(0xFF121820),
    surfaceVariant = Color(0xFF1A222D)
)

class MainActivity : ComponentActivity() {
    private lateinit var repository: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = SettingsRepository.getInstance(this)
        ShizukuBridge.initialize()
        setContent {
            MaterialTheme(colorScheme = FrameLockDarkColors) {
                val settings by repository.settingsFlow.collectAsState(initial = UserSettings())
                var selectedTab by rememberSaveable { mutableStateOf(AppTab.DASHBOARD) }
                Scaffold(
                    bottomBar = {
                        NavigationBar {
                            AppTab.entries.forEach { tab ->
                                NavigationBarItem(
                                    selected = selectedTab == tab,
                                    onClick = { selectedTab = tab },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label) }
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(Modifier.padding(innerPadding)) {
                        when (selectedTab) {
                            AppTab.DASHBOARD -> DashboardScreen(settings)
                            AppTab.CONFIG -> BgmiConfigScreen(settings, repository)
                            AppTab.FREEZE -> RamFreezeScreen(settings, repository)
                            AppTab.GUIDE -> SetupGuideScreen(settings, repository)
                            AppTab.LOGS -> ConsoleLogsScreen()
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        ShizukuBridge.refreshStatus()
    }
}
