package com.appblocker.core.service

import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.WindowManager
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.*
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.appblocker.core.data.Prefs
import kotlinx.coroutines.delay

/**
 * Renders the interception UI in a full-screen TYPE_ACCESSIBILITY_OVERLAY window.
 * Compose requires a Lifecycle/SavedState/ViewModelStore owner tree to draw —
 * [OverlayLifecycleOwner] provides a minimal one.
 */
object OverlayController {

    /** Action reported back to the service. `durationMinutes` is 0 for EXIT. */
    enum class Action { EXIT, CONTINUE }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var rootView: ComposeView? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var reShowRunnable: Runnable? = null
    private var showPending = false

    val isShowing: Boolean get() = rootView != null

    fun show(context: Context, packageName: String, onAction: (Action, Long) -> Unit) {
        // Overlay window operations must run on the main thread.
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { show(context, packageName, onAction) }
            return
        }
        // Guard against double-add (two window events arriving back-to-back).
        if (rootView != null || showPending) return
        showPending = true

        val appContext = context.applicationContext
        var owner: OverlayLifecycleOwner? = null

        try {
            val newOwner = OverlayLifecycleOwner().also {
                it.onCreate()
                it.onResume()
            }
            owner = newOwner

            val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val view = ComposeView(appContext).also {
                it.setViewTreeLifecycleOwner(newOwner)
                it.setViewTreeViewModelStoreOwner(newOwner)
                it.setViewTreeSavedStateRegistryOwner(newOwner)
                it.setContent { BlockerOverlayContent(appContext, packageName, onAction) }
            }

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, // no SYSTEM_ALERT_WINDOW needed
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER
            }

            wm.addView(view, params)
            rootView = view
            lifecycleOwner = newOwner
        } catch (t: Throwable) {
            android.util.Log.e("AppBlockerOverlay", "show() failed", t)
            try {
                owner?.onDestroy()
            } catch (_: Throwable) { }
        } finally {
            showPending = false
        }
    }

    fun hide() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { hide() }
            return
        }
        cancelReShow()
        val view = rootView ?: return
        rootView = null
        try {
            (view.parent as? WindowManager)?.removeView(view)
        } catch (_: Throwable) { }
        try {
            lifecycleOwner?.onDestroy()
        } catch (_: Throwable) { }
        lifecycleOwner = null
    }

    // ---------- Allowance expiry re-trigger ----------
    // When the user taps Continue, we schedule a check at the exact expiry
    // moment so the overlay re-appears even without a new window event.

    fun scheduleReShow(context: Context, packageName: String, durationMinutes: Long) {
        cancelReShow()
        val runnable = Runnable {
            reShowRunnable = null
            if (BlockerAccessibilityService.currentForeground == packageName) {
                BlockerAccessibilityService.triggerInterception(packageName)
            }
        }
        reShowRunnable = runnable
        mainHandler.postDelayed(runnable, durationMinutes * 60_000)
    }

    private fun cancelReShow() {
        reShowRunnable?.let { mainHandler.removeCallbacks(it) }
        reShowRunnable = null
    }

    // ---------- UI ----------

    @Composable
    private fun BlockerOverlayContent(
        context: Context,
        packageName: String,
        onAction: (Action, Long) -> Unit
    ) {
        val prompt = remember { Prefs.getPrompt(context) }
        var countdown by remember { mutableIntStateOf(5) }

        // Mandatory 5-second delay before any action button appears.
        LaunchedEffect(Unit) {
            while (countdown > 0) {
                delay(1000)
                countdown--
            }
        }

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color.Black.copy(alpha = 0.97f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = prompt,
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(48.dp))

                if (countdown > 0) {
                    // Mandatory wait — no actions possible yet.
                    Text(
                        text = "$countdown",
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = 64.sp,
                        fontWeight = FontWeight.Light
                    )
                } else {
                    var showDurations by remember { mutableStateOf(false) }

                    if (!showDurations) {
                        Button(
                            onClick = { showDurations = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                        ) {
                            Text("Continue")
                        }
                        Spacer(Modifier.height(16.dp))
                        OutlinedButton(
                            onClick = { onAction(Action.EXIT, 0) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                        ) {
                            Text("Exit", color = Color.White)
                        }
                    } else {
                        Text(
                            text = "For how long?",
                            color = Color.White.copy(alpha = 0.7f),
                            fontSize = 16.sp
                        )
                        Spacer(Modifier.height(16.dp))
                        listOf(3L, 5L, 15L).forEach { minutes ->
                            Button(
                                onClick = { onAction(Action.CONTINUE, minutes) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(56.dp),
                                enabled = true
                            ) {
                                Text("$minutes minutes")
                            }
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                }
            }
        }
    }
}

/** Minimal LifecycleOwner + SavedStateRegistryOwner + ViewModelStoreOwner for ComposeView in an overlay. */
class OverlayLifecycleOwner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val viewModelStoreInstance = ViewModelStore()

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = viewModelStoreInstance

    fun onCreate() {
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    fun onResume() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun onDestroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
    }
}
