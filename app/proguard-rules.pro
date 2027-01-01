# R8 / ProGuard rules for AppBlocker.
# NOTE: the CI builds a debug APK (minify off). These rules protect Release builds.

# --- Accessibility services are bound by the system purely by class name. ---
-keep class * extends android.accessibilityservice.AccessibilityService { *; }
-keepnames class com.appblocker.core.service.BlockerAccessibilityService

# Overlay plumbing: referenced reflectively by Compose/SavedState view-tree owners.
-keep class com.appblocker.core.service.OverlayController$OverlayLifecycleOwner { *; }

# Data objects accessed from the service process
-keep class com.appblocker.core.data.Prefs { *; }
-keep class com.appblocker.core.data.UsageTracker { *; }

# Compose / Kotlin metadata
-dontwarn org.jetbrains.annotations.**
-keepclassmembers class kotlinx.coroutines.** { volatile <fields>; }
