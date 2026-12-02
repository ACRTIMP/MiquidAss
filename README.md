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

我还在写。

## 许可证

本项目可授权的原创代码、构建脚本与测试采用 [Apache License 2.0](LICENSE)。

原创分析报告、审查表格及代理交接文档采用 [CC BY-SA 4.0 International](LICENSES/CC-BY-SA-4.0.txt)，适用范围与署名方式见 [ANALYSIS_LICENSE.md](ANALYSIS_LICENSE.md)。分析资料仍可仅保留在本地；添加许可证不代表会将其上传。

第三方代码、固件、反编译片段与素材保留各自权利和许可证，详见 [THIRD_PARTY.md](THIRD_PARTY.md)。

## 为什么做这个？

本人不喜欢厂商剥夺用户选择权，强行喂食苹果的大粪，虽然有闭源的HyperLight实现，本人拒绝使用闭源软件，于是乎，就有了这个项目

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
