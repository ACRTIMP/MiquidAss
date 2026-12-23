# MiquidAss

> 本模块使用 AI 辅助开发。

## 这是什么

金凡在澎湃 OS 4 干爆了打开设置内「原生通知」开关后的通知，通知除了增加右侧展开按钮以外大部分使用澎湃 OS 4 样式，本模块通过hook系统UI实现接通澎湃 OS 3 原生通知逻辑及补全被删除部分，以恢复澎湃 OS 3 时期打开「原生通知」后的通知效果。
> 后续可能会继续把系统里面诸如悬浮底栏等特性改回/删除，但长远来看依然咕咕咕

## 快速上手

### 环境要求

- **系统**：HyperOS 4 （Android 15+）
- **框架**：LSPosed（API ≥ 102，目前做完后会继续向下做兼容。）

### 安装步骤

1. 下载并安装最新 Release APK。
2. 在 LSPosed 管理器中启用模块，勾选作用域：**系统UI（`systemui`）** 。
3. 打开模块，打开需要的开关。
4. 在 LSPosed 管理器中手动勾选并重启系统UI，若未生效请使用软重启功能或直接重启设备。
5. 检查锁定荧幕与下拉通知，确认模块是否正常运作。

## 核心功能

1. 通知锚点上移恢复澎湃 OS 3 样式通知
2. 支持关闭锁屏通知滚动，并在第一点基础上支持澎湃 OS 4 通知堆叠特性
3. 恢复原生通知胶囊造型（即将完成）

## 许可证

本项目可授权的原创代码采用 [Apache License 2.0](LICENSE)。

文档部分采用 [CC BY-SA 4.0 International](LICENSES/CC-BY-SA-4.0.txt)，适用范围与署名方式见 [ANALYSIS_LICENSE.md](ANALYSIS_LICENSE.md)。

第三方代码、固件、反编译片段与素材保留各自权利和许可证，详见 [THIRD_PARTY.md](THIRD_PARTY.md)。

## 为什么做这个？

本人不喜欢厂商剥夺用户选择权，强行喂食苹果的大粪，虽然有闭源的HyperLight实现，本人拒绝使用闭源软件，于是乎，就有了这个项目

## Build

GitHub Actions verification passed for code commit `6e80b6d`:
[default stage0 build](https://github.com/ACRTIMP/MiquidAss/actions/runs/47121693867) and
[P0 stage3 experiment](https://github.com/ACRTIMP/MiquidAss/actions/runs/47121693744).
The experiment artifact is `MiquidAss-p0-stage3.apk`, version
`0.1.0-alpha16-p0-stage3-diag8` (versionCode 16). The default build uses stage0;
it does not enable the experimental A/F/W scroll implementation.

Stage3 lockscreen LIST scrolling and safe-bottom stacking were tested on
24129PN74C / dada (SDK 37). This is device-specific coverage, not a general
compatibility guarantee. Media/focus dynamic height changes and all group
expansion paths remain incompletely covered.

The separate alpha14 wallpaper fix passed 3/3 tests for the first AOD after
restarting SystemUI while unlocked, with the fix enabled. Normal unlock/relock
used the host path correctly. Three cold boots also displayed wallpaper, but
used the host's direct `true` path; the alpha14 fallback was not exercised there.

Module configuration changes require a SystemUI restart. The top-down binding
applies to LIST; STACK and NUMBER retain the host placement. The host reads
`Settings.System.default_keyguard_notif_state` (`1=LIST`, `2=STACK`, `3=NUMBER`),
not the same-named Secure setting.

GitHub Actions runs architecture checks, JVM tests, Android lint, and compact APK assembly.
It uploads the APK and reports; no signing secrets or installation commands are required.
CI debug signing is for testing; keys can change between runners, so those APKs are not a
stable signed upgrade channel. A persistent release key is needed before regular releases.

Local prerequisites: JDK 25 for Gradle, JDK 17 for the core toolchain, Android SDK package `platforms;android-37.0` and build-tools 37.0.0.
Set `sdk.dir` in ignored `local.properties` or `ANDROID_HOME`, then run:

```powershell
.\build.ps1
```

Or `bash ./gradlew :core:test :hook:testDebugUnitTest :app:lintCompact :app:assembleCompact` on Linux.

Version 1.0 uses the device-accepted compact build as the default artifact. `app-compact.apk`
uses R8 and resource shrinking, omits debug-only Compose tooling, and retains the same feature
configuration. H3 dimensions resolved by name have an explicit resource keep rule and are checked
in the APK. The compact artifact uses the existing CI debug signing key; it is not a
production-signed release. Keys can differ between CI runs, so an APK from another run may not
install over an existing installation. The verification artifact includes the compact R8 mapping
and removal reports. Debug remains available with `.\build.ps1 -DebugApk` or
`bash ./gradlew :app:assembleDebug`. To repeat the size comparison, build both variants and run
`python tools/compare_apk_sizes.py app/build/outputs/apk/debug/app-debug.apk app/build/outputs/apk/compact/app-compact.apk --output dependency-reports/apk-size.md`.
The compile SDK is 37, as required by the official API/service 102 artifacts;
private SystemUI internals are still resolved reflectively at runtime.
The official libxposed API is **compileOnly** and must not be bundled.

## Signed APK builds

Add repository Actions secrets `KEYSTORE_BASE64` (the keystore file encoded as Base64),
`KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD`. Do not commit the keystore or passwords.
In Actions → **Build and verify** → **Run workflow**, select the desired branch and enable
**Build with the permanent release key (APK artifact only)**. Download `MiquidAss-signed`
after tests, lint, packaging and signature verification pass. The decoded keystore is temporary
and deleted when the signing step exits. This does not create a GitHub Release.

Normal pushes and unsigned manual runs still produce `MiquidAss-test` using the CI debug key,
without requiring secrets. Switching from a test key to the permanent key may require uninstalling
the test APK first. Keep the same permanent key for future in-place updates.

## Layout

* `app`: user interface, local settings and framework-service configuration writer.
* `core`: configuration contract and pure placement policy; no Android or hook imports.
* `hook`: module entry, narrow hook engine, inspected host adapter and diagnostics.
* `legacy`: future old-template implementation; independent of hook installation/UI.
* `docs`: contracts, compatibility evidence and device verification checklist.

See [architecture](docs/architecture.md), [compatibility](docs/compatibility.md),
and [device verification](docs/device-verification.md).
