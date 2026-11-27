package com.a23.bgmiframelock.ui

import android.content.pm.ApplicationInfo
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.a23.bgmiframelock.data.SettingsRepository
import com.a23.bgmiframelock.data.UserSettings
import com.a23.bgmiframelock.engine.BgmiTweakEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class InstalledAppItem(val label: String, val packageName: String)

@Composable
fun RamFreezeScreen(settings: UserSettings, repository: SettingsRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var apps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            @Suppress("DEPRECATION")
            pm.getInstalledApplications(0).asSequence()
                .filter { app ->
                    val sys = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                    val upd = (app.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                    (!sys || upd) && BgmiTweakEngine.isValidPackageName(app.packageName) && !BgmiTweakEngine.isProtectedPackage(app.packageName)
                }
                .map { InstalledAppItem(pm.getApplicationLabel(it).toString(), it.packageName) }
                .sortedBy { it.label.lowercase() }
                .toList()
        }
    }

    val filtered = remember(apps, query) {
        if (query.isBlank()) apps
        else apps.filter { it.label.contains(query, true) || it.packageName.contains(query, true) }
    }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Session Freeze List (RAM Relief)", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Selected apps are force-stopped and set to 'rare' standby bucket before BGMI launches. System, Samsung, GMS, Shizuku, and BGMI are permanently protected.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(value = query, onValueChange = { query = it }, label = { Text("Search apps") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Text("Selected: ${settings.frozenPackages.size} apps", style = MaterialTheme.typography.labelLarge)
        LazyColumn(Modifier.weight(1f)) {
            items(filtered, key = { it.packageName }) { app ->
                val checked = app.packageName in settings.frozenPackages
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { scope.launch { repository.toggleFrozenPackage(app.packageName) } }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = checked, onCheckedChange = { scope.launch { repository.toggleFrozenPackage(app.packageName) } })
                    Column(Modifier.padding(start = 8.dp)) {
                        Text(app.label, fontWeight = FontWeight.Medium)
                        Text(app.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                HorizontalDivider()
            }
        }
    }
}
