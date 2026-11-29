# MiquidAss

> FOR TESTING ONLY — NOT FOR DAILY USE.
> 仅供开发测试，不建议日常使用。

本项目原创内容目前保留所有权利，尚未授予公共使用许可。
第三方内容遵循各自许可证，详见 [THIRD_PARTY.md](THIRD_PARTY.md)。

Kotlin / Compose / Material 3 settings app and libxposed API 102 module.
Application ID: `com.forgetwolf.miquidass`. Scope: `com.android.systemui` only.

## Current development build

This is **alpha08**, not a completed HyperOS 3 restoration.

* Top-down placement: experimental Android 17 **LIST** adapter reconnecting retained HyperOS 3
  clock/placeholder bounds and notification sizing. CLASSIC and NATIVE share the adapter.
  The same bounds source is used through keyguard/AOD; configured STACK/NUMBER and shade keep the host path.
  See [port provenance and adapter boundaries](docs/hyper3-port.md). No fixed display position.
  Alpha04 translates the old capacity/compact-height rules and isolates new per-row stacking;
  see [capacity-port details](docs/hyper3-capacity.md). It retains finite capacity and privacy filtering.
  Alpha05 restores the host clock calculation and screen-on/off lifecycle callbacks;
  see [lifecycle correction](docs/clock-lifecycle.md).
  Alpha06 normalizes internal NUMBER to LIST while the legacy LIST binding is active,
  before the host publishes state to clock/scroll/visibility consumers;
  see [state-source adapter and limits](docs/notification-state-source.md).
  Alpha07 adds bounded, read-only notification/clock lifecycle diagnostics;
  see [capture scope and device steps](docs/clock-diagnostics.md). Alpha06 behavior is retained.
  Alpha08 requests the host's existing list recalculation after the legacy bounds source takes
  over, preventing the previous origin's scroll from remaining applied;
  see [handoff fix and device-verification limits](docs/scroll-handoff.md).
* HyperOS 3 native card rendering: not available yet. Its switch is disabled and the module
  does not modify cards, icons, themes, framework files or notification-style settings.
* Preferences are latched by SystemUI on process startup. App-side framework connection/sync
  is not proof that hooks installed or the resulting geometry is correct.

The inspected target is Xiaomi dada, Android 17, OS4.0.4.0.XOCCNXM. Structural method probes
reject missing contracts. Other builds with matching contracts are **not** thereby verified.
The placement interception and media/clock interaction require device verification.

## Build

GitHub Actions verification passed for code commit `a53b354`:
[tests, lint, debug APK assembly and module packaging checks](https://github.com/ACRTIMP/MiquidAss/actions/runs/46151695447).
That result covers alpha01. Alpha08 adds the source-handoff correction and retains diagnostics;
its workflow result must be checked separately.
Device behavior remains unverified.

GitHub Actions runs architecture checks, JVM tests, Android lint, and debug APK assembly.
It uploads the APK and reports; no signing secrets or installation commands are required.
CI debug signing is for testing; keys can change between runners, so those APKs are not a
stable signed upgrade channel. A persistent release key is needed before regular releases.

Local prerequisites: JDK 25 for Gradle, JDK 17 for the core toolchain, Android SDK package `platforms;android-37.0` and build-tools 37.0.0.
Set `sdk.dir` in ignored `local.properties` or `ANDROID_HOME`, then run:

```powershell
.\build.ps1
```

Or `bash ./gradlew :core:test :app:lintDebug :app:assembleDebug` on Linux.
The compile SDK is 37, as required by the official API/service 102 artifacts;
private SystemUI internals are still resolved reflectively at runtime.
The official libxposed API is **compileOnly** and must not be bundled.

## Layout

* `app`: user interface, local settings and framework-service configuration writer.
* `core`: configuration contract and pure placement policy; no Android or hook imports.
* `hook`: module entry, narrow hook engine, inspected host adapter and diagnostics.
* `legacy`: future old-template implementation; independent of hook installation/UI.
* `docs`: contracts, compatibility evidence and device verification checklist.

See [architecture](docs/architecture.md), [compatibility](docs/compatibility.md),
and [device verification](docs/device-verification.md).
