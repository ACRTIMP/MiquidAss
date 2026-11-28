# alpha01 placement contract

Inspected current build: `Xiaomi/dada/dada:17/CP2A.260605.016/OS4.0.4.0.XOCCNXM:user/release-keys`.

* MiuiSystemUI.apk SHA256: `2405ce3044dd5539ad423b418ce2468e1f699022a2d1efb1efd1bcde4304627c`
* framework-res.apk SHA256: `f8c14ce659fb2f6a3c8db71c50e831e130ba09cdaea5bd4f6047174a94234433`
* framework.jar SHA256: `e89f03f3dc3c8a2e59df816e45548ad6a853a261ddbb610796e3f1559245cb97`

These identify analysis inputs, not an assertion that the alpha has run on the phone.

The host adapter installs four interceptors as one transaction:

1. `NotificationContainerBoundsViewModel` constructor captures its keyguard and MIUI lazy inputs.
2. `computeNotifTopWithoutMinScrollRange(float,float,float)` replaces the bottom-derived top.
3. LIST strategy `calculateTargetYPosition(info)` replaces the initial target.
4. LIST strategy `calculateTargetYPosition(oldInfo,newInfo)` replaces the update target.

The replacement uses the current `KeyguardInteractor._notificationPlaceholderBounds.top`,
subtracting the current scrim padding to match the host coordinate system. It is enabled only
when keyguard is showing, PowerManager is interactive, full-AOD notification mode is false,
configured notification state is LIST, and the measured bounds are valid.

Configured state is read instead of computed current state: computing the latter can depend on
the very bounds being intercepted and create a recursive lazy/Flow initialization cycle.

The current system still applies stacking-distance/scale corrections and scroll conversion
(`scrollY = topPadding - targetTop`). Those interactions, over-scrolling and clock/media follow
are specifically **unverified**. No complete restoration, newest-first ranking change or support
for all themes/devices is claimed. A structural signature match is necessary but not sufficient.

The old source reference is Xiaomi 14 Pro / Android 16 / OS3.0.310.0.WNBCNXM.C11. Old resources
specify 24dp icon, 52dp content start and 56dp header; these are reference defaults, not fixed
replacement values in this adapter. Old full templates and redesigned templates coexist there;
the current framework only has redesigned full templates and no old selection branch.
