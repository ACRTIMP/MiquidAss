# alpha08 placement contract

Alpha08 adds a deferred, scoped native default-list recalculation on legacy source activation.
Nineteen placement interceptors and eight diagnostic observers are installed separately.
See [evidence, native event path and verification limits](scroll-handoff.md). No hardcoded
position compensation, direct scroll reset or wallpaper synchronization is added.

## Alpha07 baseline

Alpha07 preserves the seventeen alpha06 placement interceptors and adds eight read-only
observers in a separate diagnostic transaction. See [capture contract](clock-diagnostics.md).
Diagnostic failures cannot roll back placement installation. No wallpaper synchronization or
additional layout/state correction is introduced in this build.

## Alpha06 baseline

Alpha06 adds one current-state producer adapter (seventeen interceptors). While the published
legacy LIST binding is active, NUMBER is normalized to LIST before native state publication.
See [scope, evidence and verification limits](notification-state-source.md). Configured STACK /
NUMBER and the host's internal AOD STACK are preserved. Clock visibility still uses real counts.

## Alpha05 baseline

Alpha05 removes the two whole-method replacements for clock calculation and the screen-on/off
binder. Sixteen interceptors remain. See [lifecycle correction and validation](clock-lifecycle.md).
The translated capacity algorithm, resource maximum, privacy filtering and interface UI are
unchanged. The host initializes clock geometry/cache and executes its own transition cleanup.

## Alpha04 baseline

Alpha04 adds the translated [HyperOS 3 capacity pipeline](hyper3-capacity.md), matching section
gaps and scoped removal of H4 row stacking / NUMBER-mode alpha. Eighteen interception points
are installed as one transaction. Source wiring below describes the alpha03 baseline.

Current card rendering, privacy filtering and ranking are retained. Finite capacity and old
fingerprint/bottom-area reservation remain; more visible cards are not guaranteed.
Unit tests cover the portable algorithm and state restoration, not real SystemUI rendering.

Alpha03 removes the alpha01/02 independent placement policy. It reconnects the retained HyperOS 3
clock-bounds and sizing pipeline using nine H4 interception points. See the current
[source provenance, exact adapters and limits](hyper3-port.md).

The original H4 bounds Flow remains available as fallback. The legacy path takes the existing
KeyguardInteractor bounds object unchanged, without an awake/AOD origin switch. It also restores
the retained space calculator's output count and isolates new screen scrolling / clock extrusion.
App UI and templates are unchanged. Missing contracts roll back installation.

Alpha02 was observed updating awake bounds correctly, but clock jumps and media-space issues
were reported. Intermittent AOD wallpaper disappearance was reported; causation is unconfirmed.
Alpha03 needs fresh device checks for all of these. Structural compatibility is not verification.

## Archived alpha02 investigation (not the current implementation)

Inspected current build: `Xiaomi/dada/dada:17/CP2A.260605.016/OS4.0.4.0.XOCCNXM:user/release-keys`.

* MiuiSystemUI.apk SHA256: `2405ce3044dd5539ad423b418ce2468e1f699022a2d1efb1efd1bcde4304627c`
* framework-res.apk SHA256: `f8c14ce659fb2f6a3c8db71c50e831e130ba09cdaea5bd4f6047174a94234433`
* framework.jar SHA256: `e89f03f3dc3c8a2e59df816e45548ad6a853a261ddbb610796e3f1559245cb97`

Alpha01 reproduced stale bounds after AOD -> wake: strategy target=700px, container top=1602px.
Alpha02 addresses that update path; device verification of the fix is still required.

The host adapter installs four interceptors as one transaction:

1. The inspected bounds factory wraps its original StateFlow using host-native combine/stateIn.
   Wake, AOD, keyguard visibility, selected mode and clock bounds are observable inputs.
2. `NotificationContainerViewModel.positionWithoutMinScrollRange(float)` adapts strategy geometry.
3. LIST strategy `calculateTargetYPosition(info)` replaces the initial target.
4. LIST strategy `calculateTargetYPosition(oldInfo,newInfo)` replaces the update target.

The replacement uses the current `KeyguardInteractor.notificationContainerBounds` flow's top,
subtracting the current scrim padding to match the host coordinate system. It is enabled only
when keyguard is showing, the host wake signal is true, full-AOD mode is false,
configured notification state is LIST, and the measured bounds are valid.

The original bottom-derived producer remains unchanged as the AOD/shade fallback. The wrapper
refreshes on scene changes even when the original StateFlow retains an equal cached value.
No timer, forced View translation or in-place StateFlow mutation is used. Coroutine objects
stay in the host class loader. The generated factory name is an explicit inspected-build
contract, not a general name-matching heuristic. Missing members disable installation.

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
