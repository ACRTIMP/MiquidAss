# Manual device verification

Alpha08 retains the [same-process state capture procedure](clock-diagnostics.md) for the
[source-handoff correction](scroll-handoff.md).
Expect nineteen placement interceptors plus eight independent diagnostic interceptors, and
`MiquidAssDiag` installation status in logcat. Framework verbose logging is not required.

Installation and SystemUI restart are user-controlled; build/CI scripts never perform them.
Keep the ability to disable MiquidAss in hraell. Do not enable other notification-placement
modules for the first comparison, since two modules replacing the same return values can hide
each other's behavior.

1. Install the debug APK, enable it in hraell, select SystemUI, open the App and confirm scope and
   configuration sync. Both modifications are off by default.
2. Baseline: restart SystemUI with the switch off. Check that shade, awake keyguard, AOD and
   classic/native style retain the previous behavior.
3. Choose LIST in system settings. Enable top-down placement, confirm sync, restart SystemUI.
   Collect `MiquidAss` framework logs: nineteen placement interceptors should install. Confirm the
   "hyper3: clock bounds and translated capacity connected" line. Repeat AOD -> wake at least
   three times without changing notifications: source wiring must stay active and clock scaling
   must remain continuous. Compare wallpaper visibility against the switch-off baseline.
4. Test normal notifications arriving/deleting, group expand/collapse, long text, active media,
   theme clock changes, scroll, shade expansion and transitions between keyguard/AOD/unlock.
   With media active, exceed available space: inspect max displayed count, saveSpaceOnLockscreen,
   clipping and fingerprint region. Check taps/swipes and clock overlap. Newest-first ranking is not
   changed by this build; distinguish system priority from physical growth direction.
5. Switch to STACK and NUMBER: this alpha should preserve system behavior. Test both classic
   and native styles. The legacy-card switch must remain disabled in alpha05.
   Switching out of LIST must restore the host's most recent ordinary/number alpha requests.
6. Disable top-down, sync and restart; confirm baseline returns. If the App is inaccessible,
   disable the module in hraell and restart SystemUI through your normal recovery procedure.

Please retain: system build, APK version, framework version, active theme, notification mode,
style, screen/AOD state, framework error logs and before/after dumps. UI connection alone is not
evidence of successful placement. Do not submit screenshots with private notification content.

For alpha04 also retain the `hyper3.capacity` line: actual available height, eligible child
count, selected display count, compact flag and summed minimum heights (no message content).
Check rows with grouped messages, sticky/promoted rows, media, expanded notifications and
no notifications. Preserve the same notifications across before/after comparisons. A count
of three can be a valid space result; distinguish it from later stacking/alpha hiding.

Alpha05 additionally requires the [clock/AOD lifecycle comparison](clock-lifecycle.md).
Keep soft framework restart distinct from SystemUI process restart. A framework checkbox change
alone does not demonstrate that hooks and previously changed states were removed.
