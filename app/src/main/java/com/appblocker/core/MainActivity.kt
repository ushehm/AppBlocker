package com.appblocker.core

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.appblocker.core.service.BlockerAccessibilityService
import com.appblocker.core.ui.AppSelectionScreen
import com.appblocker.core.ui.DashboardScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                AppRoot()
            }
        }
    }
}

@Composable
private fun AppRoot() {
    val navController = rememberNavController()
    val context = androidx.compose.ui.platform.LocalContext.current
    var usageAccessGranted by remember { mutableStateOf(hasUsageAccess(context)) }

    NavHost(navController = navController, startDestination = "dashboard") {
        composable("dashboard") {
            DashboardScreen(
                onOpenAppSelection = { navController.navigate("apps") }
            )
        }
        composable("apps") {
            AppSelectionScreen(onBack = { navController.popBackStack() })
        }
    }

    // Permission setup banner — shown until both special accesses are granted.
    if (!BlockerAccessibilityService.isRunning() || !usageAccessGranted) {
        PermissionBanner(
            accessibilityEnabled = BlockerAccessibilityService.isRunning(),
            usageAccessEnabled = usageAccessGranted,
            onGrantAccessibility = {
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            },
            onGrantUsageAccess = {
                context.startActivity(
                    Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                        data = Uri.parse("package:${context.packageName}")
                    }
                )
            },
            onRecheck = { usageAccessGranted = hasUsageAccess(context) }
        )
    }
}

@Composable
private fun PermissionBanner(
    accessibilityEnabled: Boolean,
    usageAccessEnabled: Boolean,
    onGrantAccessibility: () -> Unit,
    onGrantUsageAccess: () -> Unit,
    onRecheck: () -> Unit
) {
    // Re-check periodically while the banner is visible
    val ticker by remember {
        flow {
            while (true) {
                emit(Unit)
                delay(2000)
            }
        }
    }.collectAsStateWithLifecycle(initialValue = Unit)
    LaunchedEffect(ticker) { onRecheck() }
    AlertDialog(
        onDismissRequest = { },
        title = { Text("Setup required") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SetupRow(
                    done = accessibilityEnabled,
                    label = "Accessibility service (app detection)",
                    action = "Enable",
                    onAction = onGrantAccessibility
                )
                SetupRow(
                    done = usageAccessEnabled,
                    label = "Usage access (time tracking)",
                    action = "Grant",
                    onAction = onGrantUsageAccess
                )
            }
        },
        confirmButton = { }
    )
}

@Composable
private fun SetupRow(done: Boolean, label: String, action: String, onAction: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        Text("$label ${if (done) "✓" else ""}", modifier = Modifier.weight(1f))
        if (!done) {
            TextButton(onClick = onAction) { Text(action) }
        }
    }
}

private fun hasUsageAccess(context: android.content.Context): Boolean =
    try {
        val appOps = context.getSystemService(android.app.AppOpsManager::class.java)
        val mode = if (android.os.Build.VERSION.SDK_INT >= 29) {
            appOps.unsafeCheckOpNoThrow(
                android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(),
                context.packageName
            )
        }
        mode == android.app.AppOpsManager.MODE_ALLOWED
    } catch (_: Exception) {
        false
    }
