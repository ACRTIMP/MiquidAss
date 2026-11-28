# HyperOS 3 layout provenance and HyperOS 4 adapters

Alpha05 removes entries 6/7 below (screen-scroll and clock-extrusion suppression). They skipped
initialization and lifecycle work as well as layout calculations. The host methods now execute
normally. See [clock lifecycle correction](clock-lifecycle.md). Other alpha04 rules are unchanged.

Alpha04 supersedes the alpha03 sizing reuse below with a translated capacity pipeline.
See [exact methods, height/space rules and H4 isolation](hyper3-capacity.md).
The sections below describe the alpha03 baseline retained by this adapter; claims that the
host sizing chain was unchanged are not sufficient for alpha04's compatibility assessment.

Reference: user-provided HyperOS 3 SystemUI (Android 16, OS3.0.310.0.WNBCNXM.C11).
Decompiled Java is an analysis representation, not Xiaomi-provided source. Decompiled trees
and binaries stay outside Git. Alpha01/02 were independently written placement approximations;
alpha03 removes their policy and reconnects original implementation retained in the host.

## Original implementation reused directly

| HyperOS 3 code | HyperOS 4 finding and alpha03 treatment |
| --- | --- |
| `KeyguardRootViewModel.onNotificationContainerBoundsChanged` | Clock bottom, magazine/theme, tablet-landscape branch, supplied bottom and animation flag remain; reconnect this entire bounds object |
| `KeyguardClockInjector.getClockBottom` -> `KeyguardClockContainer.getClockBottom` -> `IClockView.getNotificationClockBottom` | Retained; use the active clock rather than copying clock/theme classes |
| `NotificationPanelViewController.getKeyguardNotificationStaticPadding` | Old ordinary path reads KeyguardInteractor bounds top; new path reads new container bounds. Reconnect the source; retain host bypass/split-shade method |
| `SharedNotificationContainerViewModel$bounds$2$2` | Keyguard top minus paddingTopDimen and shade branch retained; reuse as-is, no additional scrim subtraction |
| `SharedNotificationContainerBinder.calculateMaxNotifications` | Per-child/media heights, normal/compact fit tests, save-space flags, row updates and count resource retained; reuse this result rather than the new count override |
| `NotificationStackSizeCalculator.canStackFitInSpace` / `getSpaceNeeded` | Fit comparisons retained, with H4 row-specific extensions; use the compatible host implementation and resources |
| `KeyguardPanelViewController` / clock animation helpers | Panel/full-AOD scaling paths retained alongside new notification scrolling/extrusion; retain panel paths and isolate the new conflicts |

Media cards participate as children in sizing; no module-selected media height is subtracted
from the clock origin. Source bottom and device resources stay in control. Whether a specific
theme should cover or avoid the fingerprint icon is not established; verify on the device.

## New interface adapters, not original HyperOS 3 code

`Hyper3PlacementHook` and `Hyper3BoundsBinding` implement nine interception points:

1. The H4 generated bounds factory's output is a host-native combined StateFlow selecting the
   existing KeyguardInteractor bounds on keyguard in configured LIST mode, and the original H4
   flow elsewhere. It returns the whole object without new top/bottom arithmetic. No awake/AOD
   Boolean changes the origin. Invalid measurements preserve the original path.
2. H4-only `positionWithoutMinScrollRange` reads that static top, matching the old ordinary
   padding source. The new bottom/focus-height formula is skipped.
3. The first LIST strategy entry point uses the same old static origin.
4. The changed LIST strategy entry point does likewise, skipping new bottom-growth/extrusion.
   Empty states keep the host path. H3 did not have these strategy classes; these are adapters.
5. `resolvedMaxNotifications.invoke` returns its first input (the retained sizing result),
   restoring H3's direct sizing-result-to-view connection instead of the H4 override count.
6. Only `NotificationContainerViewBinder$$ExternalSyntheticLambda9` classId=2's new screen
   scroll branch is skipped while legacy bounds are active; click/reset branches still run.
7. H4-only `KeyguardClockNotifInteractor.calculateClockSqueezeInternal` returns its supported
   null result while legacy bounds are active, preventing a second notification-extrusion
   engine fighting the old clock origin. Outside this scope the method executes normally.
8. The STACK strategy's initial entry adapts to the same origin when configured LIST. H4 may
   internally switch LIST to STACK during full AOD. Configured STACK remains untouched.
9. The STACK strategy's changed entry uses that same scoped adaptation. This avoids introducing
   a global false `isShowingFullAodNotif` flag or disabling AOD state detection.

All adapters gate against the published selected bounds value. They decide whether to skip a
conflicting implementation before executing it. Failed callbacks proceed once; replacing with
null is distinct from proceeding. No View timer, pixel offset, system-file replacement,
settings write or wallpaper mutation is used.

## Scope and limits

This reconnects preserved original code; it does not bundle whole old vendor classes or restore
old native-card templates. H4 adapter code is new, and this is not a complete old SystemUI port.
Fit/shelf, media, fingerprint safety, scrolling, grouping, H4 VM state transitions, clipping and
old AOD panel paths must be verified together. The screen branch ID and generated class names
are explicit inspected-build contracts. Signature checks alone do not prove runtime behavior.
Any further imported old implementation needs its method, interface mapping and provenance
recorded here. Do not label an independently invented formula as a port.
