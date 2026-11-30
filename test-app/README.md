# test-app：AOD 壁纸诊断模块（仅日志）

这是一个**独立的临时 LSPosed 诊断模块**，不修改任何系统行为，只 hook 并打印日志。

- 包名：`com.forgetwolf.miquidass.diag`
- 入口：`com.forgetwolf.miquidass.diag.DiagEntry`
- 作用域：`com.android.systemui`
- 日志 tag：`MiquidAssDiag`
- 兼容：libxposed API 102（与主模块一致的 LSPosed 框架）
- 依赖 `io.github.libxposed:service:102.0.0`：APK 必须带 `io.github.libxposed.service.XposedProvider`，否则 HraELL 会显示/记录模块，但不会真正加载。主模块也带这个 provider。

## 它 hook 什么

只观察，不替换参数/返回值：

- `KeyguardViewMediator.setShowingLocked(boolean, boolean, String)`
- `KeyguardViewMediatorInjector$updateActivityLockScreenState$1.run()`
- `MiuiKeyguardWallPaperManager.needDelaySetWallPaper()`
- `MiuiBiometricUnlockController.setWallpaperAsTarget(boolean)` + 调用栈
- `KeyguardViewMediator.doKeyguardLocked(Bundle, boolean)`
- `KeyguardViewMediator.handleHide()`

目标：确认首次 AOD 为什么漏掉 `setWallpaperAsTarget(true)`，以及恢复时是谁调用它。

## 目录结构

```text
test-app/
  settings.gradle.kts
  build.gradle.kts
  gradle.properties
  gradlew / gradlew.bat
  gradle/wrapper/
  app/
    build.gradle.kts
    src/main/AndroidManifest.xml
    src/main/java/com/forgetwolf/miquidass/diag/DiagEntry.java
    src/main/resources/META-INF/xposed/
      java_init.list
      module.prop
      scope.list
```

## 用 GitHub Actions 编译

仓库根目录已经放了：

```text
.github/workflows/build-test-app.yml
```

推上去后：

1. 打开 GitHub Actions
2. 选择 `Build test-app (diagnostic)`
3. `Run workflow`
4. 等 `MiquidAss-Diag` artifact
5. 下载并解压，得到 `app-debug.apk`

也可以本地编：

```bash
cd test-app
./gradlew assembleDebug
# 输出：test-app/app/build/outputs/apk/debug/app-debug.apk
```

## 给 GPT 的推送说明

```text
请把下面的内容推送到当前仓库：
1. 整个 test-app/ 目录
2. .github/workflows/build-test-app.yml

然后触发 Actions workflow "Build test-app (diagnostic)"，
编译完成后把 artifact "MiquidAss-Diag" 里的 APK 给我。
不要修改 test-app 里的包名、scope 或 hook 内容。
```

## 安装与启用

```text
adb install -r app-debug.apk
```

然后在 hraell/LSPosed 里：

1. 启用 `MiquidAss Diag`
2. 作用域勾选 `系统界面 / com.android.systemui`
3. 重启 SystemUI（或重启手机）

主模块 `com.forgetwolf.miquidass` 不需要关闭；两个包名不同，可以共存。

## 复现步骤

1. 解锁，进模块 App `com.forgetwolf.medovik`
2. 重启 SystemUI
3. 等它自动锁屏，**先不要按电源键**
4. 抓 logcat：

```powershell
adb logcat -c
adb logcat -s MiquidAssDiag:I
```

5. 按一次电源键进 AOD
6. 如果黑了，保存日志
7. 解锁一次，再回锁屏进 AOD，再保存恢复日志

## 重点看什么

```text
hook.ok ...
setShowingLocked.before/after
updateActivityLockScreenState.before/after
needDelaySetWallPaper.result=...
setWallpaperAsTarget.before arg=true/false + stack
doKeyguardLocked.before/after
handleHide.before/after
```

期望回答：

- 首次 AOD 时 `mKeyguardShowing` 是否已经是 true
- `needDelaySetWallPaper.result` 是否为 true
- `updateActivityLockScreenState` 是否没有进入 `!mKeyguardShowing && showing`
- 恢复时 `setWallpaperAsTarget(true)` 的调用栈是谁

## 清理

诊断完成：

```text
在 hraell/LSPosed 禁用或卸载 com.forgetwolf.miquidass.diag
重启 SystemUI
```

不会影响 alpha10 主模块。

## 注意

- 这是诊断包，不要发布、不要当正式修复。
- APK 只读日志，不修改 wallpaper target、不跳过生命周期、不改设置。
- 如果 GitHub Actions 编译失败，把 `MiquidAss-Diag-logs` artifact 里的 `build-test-app.log` 发回来。
