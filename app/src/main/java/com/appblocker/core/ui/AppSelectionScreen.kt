package com.appblocker.core.ui

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.appblocker.core.data.Prefs

private data class AppEntry(
    val packageName: String,
    val label: String
)

/**
 * Checklist of all launchable user apps. Tapping toggles restriction
 * instantly (persisted via SharedPreferences).
 */
@Composable
fun AppSelectionScreen(onBack: () -> Unit) {
    val context = LocalContext.current

    val apps = remember {
        loadLaunchableApps(context)
            .filterNot { it.packageName == context.packageName } // never block ourselves
    }
    var selected by remember { mutableStateOf(Prefs.getRestrictedApps(context)) }

    Scaffold(
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onBack) { Text("Back") }
                Spacer(Modifier.width(8.dp))
                Text("Block apps", fontSize = 20.sp)
                Spacer(Modifier.weight(1f))
                Text("${selected.size} selected", fontSize = 14.sp)
                Spacer(Modifier.width(16.dp))
            }
        }
    ) { inner ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
        ) {
            items(apps, key = { it.packageName }) { app ->
                val isSelected = app.packageName in selected
                ListItem(
                    headlineContent = { Text(app.label, fontSize = 16.sp) },
                    supportingContent = { Text(app.packageName, fontSize = 12.sp) },
                    leadingContent = {
                        Checkbox(
                            checked = isSelected,
                            onCheckedChange = { checked ->
                                selected = if (checked) selected + app.packageName
                                           else selected - app.packageName
                                Prefs.setRestrictedApps(context, selected)
                            }
                        )
                    },
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
                HorizontalDivider()
            }
        }
    }
}

/** All user-installed apps with a launcher entry (i.e., things the user can actually open). */
private fun loadLaunchableApps(context: Context): List<AppEntry> {
    val pm = context.packageManager
    val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(launcherIntent, 0)
        .mapNotNull { resolve ->
            val info = resolve.activityInfo ?: return@mapNotNull null
            if ((info.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM != 0) {
                return@mapNotNull null // skip system apps
            }
            AppEntry(
                packageName = info.packageName,
                label = resolve.loadLabel(pm).toString().ifBlank { info.packageName }
            )
        }
        .distinctBy { it.packageName }
        .sortedBy { it.label.lowercase() }
}
