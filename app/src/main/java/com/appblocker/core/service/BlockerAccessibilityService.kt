package com.appblocker.core.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import com.appblocker.core.data.Prefs

/**
 * The engine. Listens for TYPE_WINDOW_STATE_CHANGED, and whenever a restricted
 * app comes to the foreground (outside of a granted allowance), raises the
 * full-screen interception overlay.
 */
class BlockerAccessibilityService : AccessibilityService() {

    companion object {
        // Our own UI + packages that must never be intercepted.
        private const val SELF_PACKAGE = "com.appblocker.core"
        private val IGNORED_PACKAGES = setOf(
            "com.android.systemui",
            "com.google.android.packageinstaller",
            "com.android.packageinstaller"
        )

        // Shared state so OverlayController can schedule allowance-expiry checks.
        @JvmStatic
        var currentForeground: String? = null
            private set

        private var instance: BlockerAccessibilityService? = null

        @JvmStatic
        fun isRunning(): Boolean = instance != null

        @JvmStatic
        fun triggerInterception(packageName: String) {
            instance?.intercept(packageName)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onDestroy() {
        instance = null
        OverlayController.hide()
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        currentForeground = pkg

        if (pkg == SELF_PACKAGE || pkg in IGNORED_PACKAGES) return

        if (Prefs.isRestricted(this, pkg)) {
            val allowanceUntil = Prefs.getAllowanceUntil(this, pkg)
            val inAllowance = System.currentTimeMillis() < allowanceUntil

            if (!inAllowance && !OverlayController.isShowing) {
                intercept(pkg)
            }
        } else {
            // User left the restricted app — dismiss any lingering overlay.
            OverlayController.hide()
        }
    }

    /** Raises the overlay. Counts as one "opened" event. */
    private fun intercept(pkg: String) {
        Prefs.incrementOpened(this)
        OverlayController.show(this, pkg, ::onOverlayAction)
    }

    private fun onOverlayAction(action: OverlayController.Action, durationMinutes: Long) {
        when (action) {
            OverlayController.Action.EXIT -> {
                Prefs.incrementBlocked(this)
                OverlayController.hide()
                performGlobalAction(GLOBAL_ACTION_HOME)
            }

            OverlayController.Action.CONTINUE -> {
                Prefs.setAllowance(this, currentForeground ?: return, durationMinutes)
                OverlayController.hide()
                // Schedule the re-interception at the exact expiry moment.
                OverlayController.scheduleReShow(
                    this,
                    currentForeground ?: return,
                    durationMinutes
                )
            }
        }
    }

    override fun onInterrupt() { /* no-op */ }
}
