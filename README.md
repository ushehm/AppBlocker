# App Blocker & Intention Check (Android)

Minimalist interception app in the spirit of "one sec" / ScreenZen.
No gamification, no animations — pure utility.

## Stack

- Kotlin + Jetpack Compose (Material 3)
- `AccessibilityService` — foreground app detection (`TYPE_WINDOW_STATE_CHANGED`)
- `TYPE_ACCESSIBILITY_OVERLAY` — full-screen interception window (no `SYSTEM_ALERT_WINDOW` permission needed)
- `UsageStatsManager` — daily total foreground time
- `SharedPreferences` — restricted apps, allowances, daily metrics

## Folder structure

```
app/src/main/java/com/appblocker/core/
├── MainActivity.kt                  # Navigation + permission setup banner
├── data/
│   ├── Prefs.kt                     # Restricted apps, prompt, allowances, daily metrics
│   └── UsageTracker.kt              # UsageStatsManager: today's foreground time
├── service/
│   ├── BlockerAccessibilityService.kt   # Engine: detect + intercept + global home
│   └── OverlayController.kt         # Full-screen Compose overlay + countdown UI
└── ui/
    ├── DashboardScreen.kt           # 3 daily metrics + prompt editor
    └── AppSelectionScreen.kt        # Checklist of launchable apps
```

## Setup

1. Open the `AppBlocker/` folder as an Android Studio project (AGP 8.5, Kotlin 2.0).
2. Build & install the `app` module (minSdk 26, targetSdk 34).
3. On first launch, grant from the setup banner:
   - **Accessibility service** — Settings → Accessibility → "App Blocker Service".
     This is the app-detection engine; the app never reads screen content (`canRetrieveWindowContent=false`).
   - **Usage access** — special permission for `PACKAGE_USAGE_STATS`, needed only for the
     "Time spent" metric.

## How the flows work

**Interception**
`BlockerAccessibilityService` listens for window-state changes. When the foreground package
is restricted and no allowance is active → `Prefs.incrementOpened()` and the overlay appears
instantly: custom prompt → mandatory 5s countdown → Exit / Continue buttons.

**Exit** → `Prefs.incrementBlocked()`, overlay dismissed, `GLOBAL_ACTION_HOME` returns to launcher.

**Continue** → user picks 3 / 5 / 15 minutes. `Prefs.setAllowance()` stores an expiry
timestamp; overlay hides; `scheduleReShow()` posts a check at the exact expiry moment —
if the user is still inside the restricted app, the overlay re-appears. Any later
window-state change re-checks the allowance too.

**Metrics** (reset automatically at each calendar day):
| Metric | Source |
|---|---|
| Blocked | incremented on Exit tap |
| Opened | incremented per interception |
| Time spent | `UsageStatsManager` foreground sum for restricted apps, computed on dashboard resume |

## Notes / limitations

- `TYPE_WINDOW_STATE_CHANGED` is the pragmatic MVP detection method. It can miss
  edge cases (multi-window, instant apps). For a Play-hardened version, consider
  also `UsageEvents` polling via a foreground service.
- Google Play review: AccessibilityService apps must declare a core accessibility
  purpose — app blocking is an accepted use case (category: "App blocking / focus"),
  but submit a demo video and the permission declaration form.
- The overlay UI is minimal by design; adjust colors/typography in
  `OverlayController.BlockerOverlayContent`.
