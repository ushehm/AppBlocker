package com.appblocker.core.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.appblocker.core.data.Prefs
import com.appblocker.core.data.UsageTracker

/**
 * Minimalist dashboard: exactly 3 daily metrics + prompt editor.
 * Metrics refresh every time the screen resumes.
 */
@Composable
fun DashboardScreen(
    onOpenAppSelection: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner: LifecycleOwner = LocalLifecycleOwner.current

    var blocked by remember { mutableIntStateOf(0) }
    var opened by remember { mutableIntStateOf(0) }
    var timeSpent by remember { mutableLongStateOf(0L) }
    var prompt by remember { mutableStateOf(Prefs.getPrompt(context)) }
    var promptDraft by remember { mutableStateOf("") }

    // Recompute metrics on every ON_RESUME (day rollover, service activity, etc.)
    DisposableEffect(lifecycleOwner) {
        val refresh = {
            blocked = Prefs.getBlockedCount(context)
            opened = Prefs.getOpenedCount(context)
            timeSpent = UsageTracker.todayUsageMillis(context, Prefs.getRestrictedApps(context))
        }
        refresh()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            Text(
                text = "Today",
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold
            )

            MetricRow("Blocked", blocked.toString())
            MetricRow("Opened", opened.toString())
            MetricRow("Time spent", UsageTracker.formatDuration(timeSpent))

            HorizontalDivider()

            // Custom interception prompt
            Text("Interception prompt", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                value = promptDraft.ifEmpty { prompt },
                onValueChange = { promptDraft = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            TextButton(
                onClick = {
                    Prefs.setPrompt(context, promptDraft.ifBlank { Prefs.DEFAULT_PROMPT })
                    prompt = Prefs.getPrompt(context)
                    promptDraft = ""
                }
            ) { Text("Save prompt") }

            Spacer(Modifier.weight(1f))

            Button(
                onClick = onOpenAppSelection,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
            ) { Text("Choose apps to block") }
        }
    }
}

@Composable
private fun MetricRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
    }
}
