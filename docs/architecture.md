# Boundaries and configuration

One APK contains four build modules. This does not create isolated runtime classpaths:
hook entry code must never initialize the settings Application, Activity or Compose UI.
`tools/check_architecture.py` enforces direct import and build-direction boundaries.

The App is the sole configuration writer. Device-protected local preferences preserve the
requested configuration; the libxposed service publishes both feature keys and schema version
in one commit. The hook reads that remote snapshot once, on target startup. It never writes
preferences or reads App private files. Unknown schema or remote-service errors mean default-off.
The settings UI separately reports local save, service connectivity, scope and sync state.
None of these is labeled as successful live hook application.

Two features may not read each other's switch. Placement depends on measured geometry, not on
which template generated it. Template construction must not select or override placement state.
The legacy renderer is explicitly unavailable until resource IDs, host widget contracts, binding,
async apply/reapply and cache behavior have a coherent implementation.

## Hook engine

`hook/engine/BaseHook.kt` is independently written with reference to the responsibilities of
Forget's Medovik BaseHook/HookBridge, not a vendored BaseHook class. The integration reference is
`D:/cemiuiler/HyperCeiler-audit/library/libhook/src/main/java/com/forgetwolf/medovik/libhook/base/`.
It uses the official API 102 directly, stable semantic hook IDs, rollback of partially installed
handles, and once-per-site diagnostics. It deliberately does not import Medovik's settings,
logging app, DexKit session manager, hook processor or UI dependencies.

The original method executes exactly once outside the callback-recovery block. A post-hook
adapter error returns its original result, never retries the original call. Installation rollback
does not imply that arbitrary host View mutations can be rolled back; this adapter only replaces
numeric results and does not mutate host resources, View parameters or stored settings.

The initial release requires SystemUI restart for settings changes. Hot-reload callbacks and
live configuration changes are not claimed until host-state restoration is implemented.

## Build choices

Gradle Kotlin DSL / Wrapper replaces the earlier manual aapt2 build proposal because this app
now has Compose and four modules. Versions are explicit in the catalog; the wrapper distribution
is SHA256 pinned. Gradle uses JDK 25; JVM target is 17. Android modules use AGP's built-in Kotlin.
Compile SDK 37 is required by official libxposed 102 AAR metadata. No native code, root service, broad reflection scanner or
generic plugin framework is introduced.
