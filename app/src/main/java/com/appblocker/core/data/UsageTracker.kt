package com.appblocker.core.data

import android.app.usage.UsageStatsManager
import android.content.Context
import java.time.LocalDate
import java.time.ZoneId

/**
 * Computes today's total foreground time for the restricted apps,
 * using UsageStatsManager (requires PACKAGE_USAGE_STATS special access).
 */
object UsageTracker {

    /** Returns total foreground milliseconds today for the given packages. */
    fun todayUsageMillis(context: Context, packages: Set<String>): Long {
        if (packages.isEmpty()) return 0L

        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val zone = ZoneId.systemDefault()
        val startOfDay = LocalDate.now().atStartOfDay(zone).toInstant().toEpochMilli()
        val now = System.currentTimeMillis()

        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, startOfDay, now)
        return stats
            ?.filter { it.packageName in packages }
            ?.sumOf { it.totalTimeInForeground }
            ?: 0L
    }

    /** "1h 23m", "23m", "45s", "0s" */
    fun formatDuration(millis: Long): String {
        val totalSeconds = millis / 1000
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return when {
            h > 0 -> "${h}h ${m}m"
            m > 0 -> "${m}m"
            else -> "${s}s"
        }
    }
}
