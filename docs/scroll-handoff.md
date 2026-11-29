# alpha08：旧边界接管后的原生滚动重算

## 真机证据

alpha07 已在同一进程抓到两轮解锁 → 锁屏 → 点亮后的上移：

- 单条普通系统卡片时，默认 SHOW_LIST 先按 H4 起点1859和目标1542落地，得到
  scroll=317；随后旧顶部719接管，实际通知/时钟位置变为719−317=402。
- 带热点焦点卡片时，原起点1602、目标1247得到scroll=355；旧顶部接管后位置为364。
- 异常截图与第二轮诊断同时取得，Panel/Container/Helper/Animation 的 hasNotification
  均为true；第一次新QQ通知到达后走 LIST_STATE_NOTIF_CHANGE，将scroll归零，位置回719。

这些数值来自当时宿主测量，不是修复常量。原始 setter 调用栈没有采集，具体调用者
由 SHOW_LIST 日志、原生落地链与连续差值共同定位。它证明本轮不是单纯“无通知大
时钟”，不代表早期所有截图和 AOD 壁纸问题都有相同原因。

## 修复

Hyper3BoundsBinding 的选择回调在 combine transform 内执行，此时返回边界尚未写入
stateIn。H4 已经可能完成了默认列表定位；旧来源发布后原滚动量不会自动重新适配。

本版在非旧来源 → 旧 LIST 来源时建立一次待处理请求，通过主线程 Handler.post 在
当前调用栈结束后检查同一 binding 的已发布值、当前配置 LIST 和 keyguard showing。
确认原生默认列表事件已有订阅者，且没有拖动/滚动动画/屏幕平移动画，再发送现有
`switchDefault.tryEmit(Unit)`。

后续仍由宿主完成 showDefaultStatus → switchStackStatus →
updateStackNotificationScrollY；读取的是当前统计与已经发布的旧边界，不手写目标位置、
不直接 setOwnScrollY、不补317/355、不清 overscroll，也不改 hasNotification。

正在忙、来源尚未发布或暂时没有订阅者时保留请求；只在现有采样 getter 调用或完整
熄亮屏回调结束时再次检查，不做定时/轮询/自发重试。使用 generation 使退出作用域、
切换配置或更换 binding 的旧任务失效。已成功发出的激活周期不会因后续拖动、布局、
通知变化继续重置，原生同步 emit 重入也不会形成循环。

这属于 H4 来源切换适配，并非 H3 新增滚动算法。容量、隐私过滤、原生模板、App
界面、alpha06状态来源和alpha05恢复的完整生命周期不变。增加两个 after 拦截，共
十九个排列拦截，另保留八个 alpha07 诊断入口。

## 验证与边界

JVM 覆盖发布等待、每周期一次、取消与重入、忙碌后事件重试、无订阅者保留、异常不
反复调用宿主。完整 Hook 源码做本地编译检查，APK 仍由 Actions 构建。

`MiquidAssDiag` 中的 `hyper3.rebind ... accepted=true` 表示事件被接受，不能独立
证明视觉落地；应同时检查宿主 show default status/位置事件和诊断 scroll、clockY。
如果长动画结束后宿主没有新的采样或屏幕事件，待处理请求可能继续等待，需真机验证
完整 AOD 和联动路径。它不承诺修复所有初始化、统计或主题时序问题。

安装后重点反复测试解锁 → 锁屏 → 点亮不解锁，覆盖单条普通卡片、热点/媒体与普通
卡片组合。不依赖新消息到达才恢复；再验证拖动、短/长熄亮屏、AOD和配置 STACK/NUMBER。
壁纸关联仅保留为猜测，本版没有新增 wallpaper target 设置或同步。
