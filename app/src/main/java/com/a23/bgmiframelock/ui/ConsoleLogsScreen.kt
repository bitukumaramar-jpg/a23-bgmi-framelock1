package com.a23.bgmiframelock.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.a23.bgmiframelock.engine.BgmiTweakEngine

@Composable
fun ConsoleLogsScreen() {
    val logs by BgmiTweakEngine.logs.collectAsState()
    val clipboard = LocalClipboardManager.current

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Execution Console", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    clipboard.setText(AnnotatedString(logs.joinToString("\n\n") { "[${it.timestamp}] $ ${it.command}\nexit=${it.exitCode}\n${it.output}" }))
                }) { Text("Copy") }
                OutlinedButton(onClick = { BgmiTweakEngine.clearLogs() }) { Text("Clear") }
            }
        }
        if (logs.isEmpty()) {
            Text("No commands executed yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(logs.reversed()) { entry ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("[${entry.timestamp}]", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall)
                                Text("exit=${entry.exitCode}", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = if (entry.exitCode == 0) Color(0xFF00E676) else Color(0xFFFF5252))
                            }
                            Text("$ ${entry.command}", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                            Text(entry.output, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
