package com.a23.bgmiframelock.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.a23.bgmiframelock.data.BgmiPreset
import com.a23.bgmiframelock.data.SettingsRepository
import com.a23.bgmiframelock.data.UserSettings
import com.a23.bgmiframelock.engine.BgmiTweakEngine
import com.a23.bgmiframelock.shizuku.ShizukuBridge
import com.a23.bgmiframelock.shizuku.ShizukuStatus
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun BgmiConfigScreen(settings: UserSettings, repository: SettingsRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shizukuStatus by ShizukuBridge.status.collectAsState()
    val isBusy by BgmiTweakEngine.isBusy.collectAsState()
    val aotStatus by BgmiTweakEngine.aotStatus.collectAsState()
    val bgmiInstalled = BgmiTweakEngine.isBgmiInstalled(context)

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Adreno 610 Backbuffer & ART AOT", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Official Android Game Mode downscaling cuts pixel load on 2408x1080 without touching BGMI files.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        BgmiPreset.entries.forEach { preset ->
            val selected = abs(settings.downscaleRatio - preset.ratio) < 0.01f
            Card(
                modifier = Modifier.fillMaxWidth().clickable { scope.launch { repository.setDownscaleRatio(preset.ratio) } },
                border = if (selected) BorderStroke(2.dp, Color(0xFF00E676)) else null,
                colors = CardDefaults.cardColors(containerColor = if (selected) Color(0xFF13261C) else MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(preset.title, fontWeight = FontWeight.Bold)
                        Text("${String.format(Locale.US, "%.2f", preset.ratio)}x (${preset.pixelReductionLabel})", color = Color(0xFF00E676), fontWeight = FontWeight.SemiBold)
                    }
                    Text("Effective: ${preset.effectiveResolutionLabel()}", style = MaterialTheme.typography.bodySmall)
                    Text(preset.useCase, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Custom Downscale Slider: ${String.format(Locale.US, "%.2f", settings.downscaleRatio)}x", fontWeight = FontWeight.Bold)
                Text(BgmiPreset.effectiveResolutionFor(settings.downscaleRatio), style = MaterialTheme.typography.bodySmall, color = Color(0xFF00E676))
                Slider(
                    value = settings.downscaleRatio,
                    onValueChange = { raw ->
                        val snapped = ((raw / 0.05f).roundToInt() * 0.05f).coerceIn(0.50f, 0.90f)
                        scope.launch { repository.setDownscaleRatio(snapped) }
                    },
                    valueRange = 0.50f..0.90f,
                    steps = 7
                )
                OutlinedButton(
                    onClick = { scope.launch { BgmiTweakEngine.resetBgmiIntervention() } },
                    enabled = shizukuStatus == ShizukuStatus.READY && !isBusy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Reset BGMI Game Intervention to Stock") }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("ART Ahead-of-Time (AOT) Compiler", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Text("Pre-compiles BGMI bytecode to reduce eMMC 5.1 parachute & scope-in JIT stutters.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (isBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                aotStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Color(0xFF00E676)) }
                Button(
                    onClick = { scope.launch { BgmiTweakEngine.runArtCompilation(false) } },
                    enabled = shizukuStatus == ShizukuStatus.READY && bgmiInstalled && !isBusy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Quick AOT (speed-profile • ~15-30s)") }
                OutlinedButton(
                    onClick = { scope.launch { BgmiTweakEngine.runArtCompilation(true) } },
                    enabled = shizukuStatus == ShizukuStatus.READY && bgmiInstalled && !isBusy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Deep Full AOT (speed • After BGMI Updates ~45-90s)") }
            }
        }
    }
}
