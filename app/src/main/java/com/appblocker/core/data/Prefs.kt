package com.appblocker.core.data

import android.content.Context
import android.content.SharedPreferences
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Single source of truth for all local state.
 * - Restricted apps:  set of package names to intercept
 * - Timed allowance:  per-package expiry timestamp ("continue" grants)
 * - Daily metrics:    blockedCount / openedCount, auto-reset each calendar day
 */
object Prefs {

    private const val FILE = "app_blocker_prefs"

    // Keys
    private const val KEY_RESTRICTED_APPS = "restricted_apps"
    private const val KEY_PROMPT = "prompt_text"
    private const val KEY_METRICS_DATE = "metrics_date"
    private const val KEY_BLOCKED = "blocked_count"
    private const val KEY_OPENED = "opened_count"
    private const val KEY_ALLOWANCE_PREFIX = "allowance_until_"

    const val DEFAULT_PROMPT = "Is this intentional?"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    // ---------- Restricted apps ----------

    fun getRestrictedApps(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_RESTRICTED_APPS, emptySet())?.toSet() ?: emptySet()

    fun setRestrictedApps(context: Context, apps: Set<String>) {
        prefs(context).edit().putStringSet(KEY_RESTRICTED_APPS, apps).apply()
    }

    fun isRestricted(context: Context, packageName: String): Boolean =
        getRestrictedApps(context).contains(packageName)

    // ---------- Prompt ----------

    fun getPrompt(context: Context): String =
        prefs(context).getString(KEY_PROMPT, DEFAULT_PROMPT) ?: DEFAULT_PROMPT

    fun setPrompt(context: Context, text: String) {
        prefs(context).edit().putString(KEY_PROMPT, text).apply()
    }

    // ---------- Timed allowance ----------

    fun getAllowanceUntil(context: Context, packageName: String): Long =
        prefs(context).getLong(KEY_ALLOWANCE_PREFIX + packageName, 0L)

    fun setAllowance(context: Context, packageName: String, durationMinutes: Long) {
        val until = System.currentTimeMillis() + durationMinutes * 60_000
        prefs(context).edit().putLong(KEY_ALLOWANCE_PREFIX + packageName, until).apply()
    }

    // ---------- Daily metrics (blocked / opened) ----------

    private fun resetIfNewDay(context: Context) {
        val p = prefs(context)
        val today = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
        if (p.getString(KEY_METRICS_DATE, null) != today) {
            p.edit()
                .putString(KEY_METRICS_DATE, today)
                .putInt(KEY_BLOCKED, 0)
                .putInt(KEY_OPENED, 0)
                .apply()
        }
    }

    fun getBlockedCount(context: Context): Int {
        resetIfNewDay(context)
        return prefs(context).getInt(KEY_BLOCKED, 0)
    }

    fun incrementBlocked(context: Context) {
        resetIfNewDay(context)
        val p = prefs(context)
        p.edit().putInt(KEY_BLOCKED, p.getInt(KEY_BLOCKED, 0) + 1).apply()
    }

    fun getOpenedCount(context: Context): Int {
        resetIfNewDay(context)
        return prefs(context).getInt(KEY_OPENED, 0)
    }

    fun incrementOpened(context: Context) {
        resetIfNewDay(context)
        val p = prefs(context)
        p.edit().putInt(KEY_OPENED, p.getInt(KEY_OPENED, 0) + 1).apply()
    }
}
