# Manual device verification

Installation and SystemUI restart are user-controlled; build/CI scripts never perform them.
Keep the ability to disable MiquidAss in hraell. Do not enable other notification-placement
modules for the first comparison, since two modules replacing the same return values can hide
each other's behavior.

1. Install the debug APK, enable it in hraell, select SystemUI, open the App and confirm scope and
   configuration sync. Both modifications are off by default.
2. Baseline: restart SystemUI with the switch off. Check that shade, awake keyguard, AOD and
   classic/native style retain the previous behavior.
3. Choose LIST in system settings. Enable top-down placement, confirm sync, restart SystemUI.
   Collect `MiquidAss` framework logs: four interceptors should install, then the first position,
   initial and changed applications report original and dynamic target values without message text.
   Confirm the "observing wake/AOD/keyguard" line. Repeat AOD -> wake at least three times without
   changing notifications: container bounds must refresh even when the original bounds stay equal.
4. Test normal notifications arriving/deleting, group expand/collapse, long text, active media,
   theme clock changes, scroll, shade expansion and transitions between keyguard/AOD/unlock.
   Check taps/swipes, clipping and whether the clock overlaps content. Newest-first ranking is not
   changed by this build; distinguish system priority from physical growth direction.
5. Switch to STACK and NUMBER: this alpha should preserve system behavior. Test both classic
   and native styles. The legacy-card switch must remain disabled in alpha02.
6. Disable top-down, sync and restart; confirm baseline returns. If the App is inaccessible,
   disable the module in hraell and restart SystemUI through your normal recovery procedure.

Please retain: system build, APK version, framework version, active theme, notification mode,
style, screen/AOD state, framework error logs and before/after dumps. UI connection alone is not
evidence of successful placement. Do not submit screenshots with private notification content.
