# alpha05：恢复宿主时钟与熄亮屏生命周期

## 已确认的实现缺陷

Alpha03/04 在旧布局启用时，整段替换了以下两个宿主方法：

- `KeyguardClockNotifInteractor.calculateClockSqueezeInternal()` 返回 null。
- `NotificationContainerViewBinder$$ExternalSyntheticLambda9.invoke()` 的 classId=2
  熄亮屏分支返回 Unit，不执行原方法。

源码核对表明，第一个方法还执行 calculationSteps，更新编辑区域、适配宽高、参数
有效性、dirtyFlags 和结果缓存。返回 null 后，`AllInOneClockAnimation` 不更新
lockScreenStyle 的宽高/位移，而完整 AOD 又复制这份样式。因此不能把整段跳过等同于
只取消通知挤压。

第二个方法还中止旧滚动、清理 protectFullAodScreenOffScroll、更新透明度、处理
动画结束标志、刷新状态并发送 SCREEN_ON/SCREEN_OFF 事件。上述工作不应随排列适配
一同被跳过。这些是已确认的代码缺陷；是否为某次截图异常的唯一原因仍需对照验证。

## 本次改动

删除这两个替换与对应的反射依赖。完整执行澎湃 4 原时钟计算、缓存维护、动画与
过渡回调。没有重写时钟动画、伪造 ClockResult、直接写 dirtyFlags/动画状态、修改
裁切矩形、强行清缓存或添加延时重试。

原 screen-on/off 回调的目标位置来自 `switchStackStatus`，后者调用对应策略。
当前 LIST 及配置 LIST 时内部切到 STACK 的入口继续读取同一份已发布旧边界；
`positionWithoutMinScrollRange` 同样使用这个来源。模块在这些现有几何入口适配，
原回调自行计算差值并负责生命周期，不再整体代替该回调。

时钟现在可以执行原有自适应；本版不宣称禁用了所有通知驱动的时钟变化。如果仍有
不符合目标的挤压或位移，应根据实测输入/输出定位具体分支，不恢复整段返回 null。
空通知、NUMBER 内部转换、分组、不同主题及软重启场景仍需验证。

容量算法、显示资源上限、指纹/底部保留区、隐私过滤、模板、App 界面均未修改。
也没有设置或强制恢复 wallpaper target。安装数从十八减为十六。

## 真机验证

1. 为清除先前版本可能留下的跨进程状态，初测从一次正常整机重启开始；由用户操作，
   构建脚本和模块不自动执行重启。
2. 分别测试 AOD 开启和关闭时的锁屏 → AOD → 唤醒，不解锁，以及解锁 → 再锁屏。
3. 将“只重启 SystemUI”和“软重启 Android 框架”分开记录，保持通知/主题等前置条件
   相同。重点复现原先时钟上半部分裁切的步骤，再观察 AOD 开关切换。
4. 正常开机后关闭模块的对照与仅关闭 LSPD 复选框的对照须区分。不能据后者直接
   推断先前 Hook、宿主缓存或窗口管理器状态已全部恢复。
5. 保留模块加载日志、实际版本、时间与前后 SystemUI/window dumps。确认容量日志
   和旧排列仍生效，不把 JVM/结构检查通过当成动画或壁纸已经修复的证明。
