package com.appblocker.core.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import com.appblocker.core.data.Prefs

/**
 * The engine. Listens for TYPE_WINDOW_STATE_CHANGED, and whenever a restricted
 * app comes to the foreground (outside of a granted allowance), raises the
 * full-screen interception overlay.
 *
 * Hardened: every lifecycle callback and event handler is fully wrapped in
 * try-catch — an uncaught exception here would kill the service process and
 * make the system show "service is malfunctioning" / disconnect the service.
 */
class BlockerAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "AppBlockerSvc"

        // Our own UI + packages that must never be intercepted.
        private const val SELF_PACKAGE = "com.appblocker.core"
        private val IGNORED_PACKAGES = setOf(
            "com.android.systemui",
            "com.google.android.packageinstaller",
            "com.android.packageinstaller"
        )

        // Shared state so OverlayController can schedule allowance-expiry checks.
        @JvmStatic
        @Volatile
        var currentForeground: String? = null
            private set

        @Volatile
        private var instance: BlockerAccessibilityService? = null

        @JvmStatic
        fun isRunning(): Boolean = instance != null

        @JvmStatic
        fun triggerInterception(packageName: String) {
            try {
                instance?.intercept(packageName)
            } catch (t: Throwable) {
                Log.e(TAG, "triggerInterception failed", t)
            }
        }
    }

    override fun onServiceConnected() {
        try {
            super.onServiceConnected()
            instance = this
            Log.i(TAG, "Service connected")
        } catch (t: Throwable) {
            Log.e(TAG, "onServiceConnected failed", t)
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        try {
            OverlayController.hide()
        } catch (t: Throwable) {
            Log.e(TAG, "onUnbind: overlay hide failed", t)
        }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        try {
            OverlayController.hide()
        } catch (t: Throwable) {
            Log.e(TAG, "onDestroy: overlay hide failed", t)
        }
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // NEVER let anything escape this method — a crash here kills the
        // service process and Android disables the service.
        try {
            handleEvent(event)
        } catch (t: Throwable) {
            Log.e(TAG, "onAccessibilityEvent swallowed", t)
        }
    }

    private fun handleEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val pkg = event.packageName?.toString()?.takeIf { it.isNotBlank() } ?: return
        currentForeground = pkg

        if (pkg == SELF_PACKAGE || pkg in IGNORED_PACKAGES) return

        val restricted = try {
            Prefs.isRestricted(this, pkg)
        } catch (t: Throwable) {
            Log.e(TAG, "Prefs.isRestricted failed", t)
            false
        }
        if (!restricted) {
            // User left the restricted app — dismiss any lingering overlay.
            OverlayController.hide()
            return
        }

        val allowanceUntil = try {
            Prefs.getAllowanceUntil(this, pkg)
        } catch (t: Throwable) {
            Log.e(TAG, "Prefs.getAllowanceUntil failed", t)
            0L
        }
        val inAllowance = System.currentTimeMillis() < allowanceUntil

        if (!inAllowance && !OverlayController.isShowing) {
            intercept(pkg)
        }
    }

    /** Raises the overlay. Counts as one "opened" event. */
    private fun intercept(pkg: String) {
        try {
            Prefs.incrementOpened(this)
        } catch (t: Throwable) {
            Log.e(TAG, "incrementOpened failed", t)
        }
        OverlayController.show(this, pkg, ::onOverlayAction)
    }

    private fun onOverlayAction(action: OverlayController.Action, durationMinutes: Long) {
        try {
            when (action) {
                OverlayController.Action.EXIT -> {
                    try {
                        Prefs.incrementBlocked(this)
                    } catch (t: Throwable) {
                        Log.e(TAG, "incrementBlocked failed", t)
                    }
                    OverlayController.hide()
                    performGlobalAction(GLOBAL_ACTION_HOME)
                }

                OverlayController.Action.CONTINUE -> {
                    val pkg = currentForeground ?: return
                    Prefs.setAllowance(this, pkg, durationMinutes)
                    OverlayController.hide()
                    // Schedule the re-interception at the exact expiry moment.
                    OverlayController.scheduleReShow(this, pkg, durationMinutes)
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "onOverlayAction failed", t)
        }
    }

    override fun onInterrupt() {
        // no-op
    }
}
