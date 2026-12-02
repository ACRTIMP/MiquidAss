# Dependency and implementation provenance

This records the current development tree, not a completed APK dependency audit. The first
GitHub Actions build must pass packaging checks before any claim about the final APK contents.
The project's licensable original software is licensed under Apache-2.0; see `LICENSE`.
Maintainer-authored analysis reports and handoff documents use CC-BY-SA-4.0 within the
scope in `ANALYSIS_LICENSE.md`. These grants do not relicense the third-party or
vendor-derived material identified below; its existing rights and terms remain in force.

## Declared dependencies

| Project | License | Copyleft classification | Boundary |
| --- | --- | --- | --- |
| [Kotlin 2.4.10](https://github.com/JetBrains/kotlin/blob/v2.4.10/license/LICENSE.txt) | Apache-2.0 (main project; compiler bundles have additional notices) | Permissive; no whole-App copyleft requirement from this license | Runtime + build |
| [AndroidX Compose / Material 3](https://android.googlesource.com/platform/frameworks/support/+/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Button.kt) | Apache-2.0 | Permissive | App |
| AndroidX Activity / Lifecycle | Apache-2.0 | Permissive | App |
| [libxposed API 102](https://github.com/libxposed/api/blob/master/LICENSE) | Apache-2.0 | Permissive | Compile-only; supplied by framework |
| [libxposed service 102](https://github.com/libxposed/service/blob/master/LICENSE) | Apache-2.0 | Permissive | App |
| [Gradle 9.7.1](https://github.com/gradle/gradle/blob/v9.7.1/LICENSE) / Android Gradle Plugin | Apache-2.0 main license; bundled components retain their licenses | Permissive main license; inspect bundled notices separately | Build only; wrapper in repository |
| [JUnit 4.13.2](https://github.com/junit-team/junit4/blob/r4.13.2/LICENSE-junit.txt) | EPL-1.0 | Limited/weak copyleft for covered code; it is only a test dependency here and not an App runtime dependency | Tests only |
| kotlinx-coroutines-core 1.10.2 | Apache-2.0 | Permissive | Additional hook JVM regression-test dependency; host-flow adapter has no coroutine runtime dependency |

Exact direct versions are in `gradle/libs.versions.toml`. Transitive dependencies are resolved
by Gradle and must be included when producing release notices. The checked-in Gradle wrapper
comes from Gradle v9.7.1; its JAR contains `META-INF/LICENSE` and the distribution checksum is pinned.
GitHub Actions also uses actions/checkout, actions/setup-java, actions/upload-artifact,
and gradle/actions/setup-gradle as CI tooling. Android SDK is provided by the hosted runner.

Their configured versions (checkout/setup-java/upload-artifact **v4**, setup-gradle **v4**)
use MIT for their principal code, with third-party components retaining
their notices. They are CI tools, not packaged App libraries. In particular, setup-gradle's
**v4** license was checked; do not infer it from a newer `main` branch or upgrade without review.

License links: [checkout v4](https://github.com/actions/checkout/blob/v4/LICENSE),
[setup-java v4](https://github.com/actions/setup-java/blob/v4/LICENSE),
[upload-artifact v4](https://github.com/actions/upload-artifact/blob/v4/LICENSE),
[setup-gradle v4](https://github.com/gradle/actions/blob/v4/LICENSE).

"Permissive" does not mean no conditions: preserve applicable license/copyright/NOTICE texts
and identify modifications where required. "Copyleft" here describes the upstream license,
not a claim that all code in the same repository automatically adopts it. Usage, modifications,
combination and distribution boundaries matter. License compatibility is not proven by placing
code in a different Gradle module.

The direct-dependency table is not the complete transitive license inventory. CI exports the
App runtime, hook compile and JVM test dependency graphs; review those selected artifacts and
their notices before a release. No successful CI build or complete release license audit is
claimed yet. Merely using a GPL-licensed build tool is distinct from incorporating GPL code.

Official sources:

* https://github.com/JetBrains/kotlin
* https://android.googlesource.com/platform/frameworks/support/
* https://github.com/libxposed/api
* https://github.com/libxposed/service
* https://github.com/gradle/gradle
* https://github.com/junit-team/junit4

## Code and architecture references

* **Forget's Medovik** (`com.forgetwolf.medovik`): BaseHook/HookBridge and PrefsBridge were read.
  MiquidAss independently implements a small API102 adapter with named hooks, diagnostics and
  installation rollback, and a local/remote preference writer. It does not vendor the Medovik
  runtime, EzHookTool, DexKit, generated hook registry or the complete BaseHook class.
* **HyperNotificationFix**: read as a working API102 and class-loader integration example.
  Its icon-processing code, resources, local hand-written API stubs and build script are not
  copied into MiquidAss. The project uses the official API artifact instead.
* **topjohnwu/Magisk and LSPosed/LSPosed**: architecture/build-boundary references only.
  Their hook engines, daemon implementations, UI code and branding are not vendored.
* **HyperOS 3 / HyperOS 4 SystemUI and framework**: supplied binaries were inspected to identify
  host method/field contracts and dynamic layout behavior. APKs/JARs, full decompiled trees,
  reference screenshot and diagnostics are ignored by Git and are not packaged. Alpha03 reconnects
  retained host layout/sizing implementations using new interface adapters; the old method
  references and branch replacements are listed in `docs/hyper3-port.md`. No complete decompiled
  vendor class is bundled. The complete legacy template port is not implemented; future imported
  code/resources need per-file provenance. Alpha09 restores the inspected native header icon
  substitution branch through retained host utility methods and the H3 framework header's
  24dp/4dp geometry. It also restores group-view cleanup omitted by the stacking adapters.
  The icon dimensions come from H3 framework-res notification_template_header and the
  notification_icon_circle_size / notification_icon_circle_padding resources. Dynamic padding
  follows the inspected H3 NotificationRowIconView app-icon/small-icon distinction. Group
  cleanup uses retained host methods and neutral transforms. Full RemoteViews, conversation
  templates and all provider selection rules have not been restored. These vendor-derived
  rules are not claimed as newly licensed MIT/Apache code or as a full template restoration.
  Alpha04 additionally contains translated HyperOS 3 capacity/space/height rules in
  `core/.../legacy/Hyper3Capacity.kt` and their host adapter. The source methods and adaptations
  are recorded in `docs/hyper3-capacity.md`. These are now implementation ports, not merely
  architectural references; do not classify vendor-derived rules wholesale as MIT/Apache-2.0
  or claim a separately verified permissive license for them. No HyperLight implementation
  was copied, and no additional library dependency was introduced for this port.

### Reference-project license distinctions

| Reference | Observed license | Copyleft / restrictions | Current code incorporation |
| --- | --- | --- | --- |
| HyperCeiler upstream / local review tree | AGPL-3.0 | Strong copyleft, including relevant network-use terms | No vendored runtime/source files |
| Forget's Medovik private tree | ForgetPL for designated owner-original portions; upstream/third-party licenses remain in force | Custom restrictive terms, not an open-source license; cannot apply it to others' code by changing the root label | Responsibilities referenced; full BaseHook/HookBridge not copied |
| HyperNotificationFix | GPL-3.0-or-later in inspected source headers | Strong copyleft if covered code is incorporated/distributed as a derivative | No copied implementation or stubs |
| topjohnwu/Magisk | GPL-3.0 | Strong copyleft for covered code | Architecture reference only |
| LSPosed/LSPosed | GPL-3.0 | Strong copyleft for covered code | Architecture reference only; actual API dependency is separate Apache-2.0 libxposed |
| [EzHookTool](https://github.com/lingqiqi5211/EzHookTool/blob/main/LICENSE) | MIT | Permissive; retain applicable copyright/license notice if incorporated | Inspected through Medovik references, but not declared, imported or vendored in MiquidAss |
| HyperLight | No public source license identified | Proprietary reference; not an open-source dependency, not a permissive license | No copied implementation/assets |

HyperOS binaries and decompiled Xiaomi code are not classified wholesale as Apache-2.0 just
because parts of Android originate in AOSP. A future template/source import requires identifying
the actual file's provenance and applicable license first.

## H3 notification constraints and button state adaptation

The module-owned `legacy/src/main/res/values/h3_notification_dimens.xml` records numeric
constraints checked against the local HyperOS 3 framework resource table. The `cards`
adapters map those constraints and inspected single/two-line and button-number rules onto
existing HyperOS 4 views; they do not package a vendor layout, drawable, APK, JAR or DEX.
Arrows are resolved from resources already present in the host framework. The small H3 Builder progress/text/second-line decision subset is translated in core; its inputs are observed from the host Builder when available, with an explicitly identified bound-content fallback. No complete Builder or notification pipeline is imported. Conversation
avatar/message structure, H4 content binding and functional-control cards remain host-owned.
This identifies the implementation source; it does not assign an open-source license to
Xiaomi's binaries or claim a complete import of the old templates.

## HyperLight

HyperLight is an implementation reference, **not an open-source dependency**. Public feature
descriptions, DPSK's hook-point notes and locally available decompiled hook-registration sites
were inspected. The corresponding target classes/methods are separately checked against the
original HyperOS SystemUI. No HyperLight source fragment, obfuscated class, hook callback body,
resource, native library, APK/DEX or branded asset has been copied into the project.

This is independent implementation informed by inspection, not a claim of clean-room development.
Platform API names and host method signatures are distinguished from HyperLight's own implementation.
