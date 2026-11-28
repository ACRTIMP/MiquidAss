# AOD 壁纸缺失排查记录

记录日期：2026-11-28（Asia/Taipei）。当前暂缓处理，优先排查锁屏普通通知隐藏。

## 环境与对照

- 设备：Xiaomi dada，Android 17，OS4.0.4.0.XOCCNXM。
- 排查时安装版本：MiquidAss 0.1.0-alpha03。
- 用户在关闭 MiquidAss 并重启 SystemUI 后，仍复现壁纸缺失。
- 正常重启整台手机后，未首次解锁进入 AOD 正常，首次解锁后的 AOD 也正常。
- 单独重启 SystemUI 后，AOD 壁纸可能缺失；单纯唤醒、不解锁、再次熄屏不能恢复。
- 手动解锁一次，再锁屏进入 AOD，可以恢复壁纸。
- ADB 重启那一轮未复现，用户手动重启那一轮复现。因此对照必须保留重启方式和前置状态，不能把所有 SystemUI 重启视为相同条件。

## 已取得的证据

1. 壁纸缺失时，电源状态为 `Dozing`，`mIsFullAod=true`，但窗口管理器中
   `mWallpaperTarget=null`。
2. 此时锁屏壁纸组件仍为 `MiuiKeyguardPictorialWallpaper`，服务与引擎仍有连接。
   不能把它直接解释为壁纸资源丢失或服务崩溃。
3. 已对比同一次 SystemUI 重启的缺失与恢复状态：进程 PID 均为 18892。
   解锁、重新锁屏后，23:17:43 的日志出现 `setWallpaperAsTarget asTarget=true`，
   AOD 中的壁纸目标恢复为锁屏壁纸窗口。
4. 整机重启后的另一次现场：23:23:49 SystemUI 从 PID 6017 重建为 16993。
   23:26 采集时仍为完整 AOD，壁纸目标为 null，锁屏壁纸服务与引擎连接存在。

## 相关系统实现与推断

当前系统的 `KeyguardViewMediatorInjector$updateActivityLockScreenState$1.run()` 在
更新锁屏状态时，仅在 `needDelaySetWallPaper()`、默认锁屏主题以及
`!mKeyguardShowing && showing` 同时满足时，调用 `setWallpaperAsTarget(true)`。
随后保存 `mKeyguardShowing=showing`。

其中 `needDelaySetWallPaper()` 又依赖当前完整 AOD、壁纸内容状态及前台是否为桌面。
复现轮的日志顺序是：先更新锁屏已显示，之后才收到锁屏壁纸信息；后续亮灭屏仍是
“锁屏已显示”，没有再次设置壁纸目标。

这支持“单独重建 SystemUI 时，初始化条件或状态边沿漏触发；解锁再锁屏补触发”的
解释。**具体哪个条件在首次调用时未满足，尚未通过运行时取值逐项确认。**
关闭模块也可复现，结合正常整机开机的对照，目前更指向系统自身的重建恢复问题；
不能据此声称已经定位到唯一根因，或穷尽模块的所有潜在间接影响。

## 当前处理决定

- 不为此增加 Hook，不修改壁纸目标、主题、系统设置或动画。
- 测试中遇到缺失，可手动解锁一次，再锁屏恢复。
- 不把它与通知隐藏、图标模板问题合并修复。
- 如继续排查，应对比同样前置状态与手动重启方式，并记录上述条件的实际取值。

原始日志、截图和 dumps 保存在本机被 Git 忽略的 `.tools/` 中；不随仓库发布。
关键文件前缀为 `alpha03-manual-first-aod`、`alpha03-manual-recovered`、
`alpha03-first-lock-live-log` 和 `reboot-then-sysui-aod`。

## 2026-11-29 后续对照与处理范围

用户补充：仅在 LSPD 关闭模块后重启 SystemUI 仍异常，而同时关闭模块功能并关闭
框架模块、软重启后正常。两组操作的重启范围不同，不能再把前一组当成排除模块影响
的充分证据；优先按模块生命周期缺陷处理，同时保留系统启动条件尚未逐项取值的限制。

另出现锁屏和 AOD 时钟被裁切、随后自行恢复。Alpha05 撤销模块对时钟基础计算和
熄亮屏回调的整段跳过，让宿主初始化、缓存更新和结束处理正常执行。它不直接设置
壁纸目标，也不承诺已经修复壁纸缺失；需使用相同前置状态和重启方式重新对照。
