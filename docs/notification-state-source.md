# alpha06：通知内部状态来源适配

## 证据与范围

alpha05 在 AOD 关闭、软重启后首次密码解锁前，出现卡片覆盖时钟；手动拉动可让
完整的无通知时钟露出，通知还可停在中间。首次解锁再锁屏后恢复紧凑时钟，之后新
QQ 通知也正常。采集期间 SystemUI PID 相同，旧边界 top=719 未变，时钟日志中的
mHasNotification 从 false 变为 true。这不单独证明 NUMBER 是首次启动异常的根因。

H3 的 KeyguardOnAfterRenderListListener 根据宿主可见通知数量通知时钟。H4 的
hasVisibleNotifsOnKeyguard 另有 NUMBER 排除条件：焦点计数非零，或普通计数大于零
且不在 NUMBER 状态。alpha04 的透明度适配允许卡片显示，却未改变这个内部状态，
因此存在显示与通知状态不一致的路径。

## 本次改动

在 NotificationContainerViewModel 的 currentsStackState 计算流 classId=0 中包装
下游 FlowCollector。原计算完整执行，结果进入宿主 onEach/distinctUntilChanged/
stateIn 之前，若旧边界绑定当前已启用，仅把 NUMBER 转为 LIST。所有其他状态保持
原值，特别是 full AOD 内部 STACK；用户配置 STACK/NUMBER 或离开锁屏也走原路径。
作用域沿用 Hyper3BoundsBinding 的已发布选择，不在应用进程读取或修改系统设置。

这是独立编写的 H4 接口适配，不是 H3 原源码移植。沿用宿主同步 Flow、作用域、
通知统计、初始配置值、去重与回调；不伪造通知数量，不强制时钟 hasNotification，
不修改隐私、容量、模板、壁纸目标、强认证或用户解锁状态。既有透明度兼容层保留。

包装器在每次 emit 时判断作用域，保留同一个 continuation 和宿主返回的暂停标记。
下游异常展开后原样抛出，不吞异常、不重试 emit。只增加一个拦截点，共十七个。
宿主接口/枚举/类分支字段缺失时仍由事务回滚安装。

## 验证与限制

新增 JVM 测试验证作用域切换、保留 STACK、continuation/暂停标记传递和异常仅执行
一次。APK 结构检查增加 collect、classId、LIST、NUMBER 四项契约。

必须真机验证 AOD 关闭时软重启后的首次密码解锁前、有/无通知、媒体与焦点卡片、
拖动后重新锁屏、解锁后新消息以及配置 STACK/NUMBER 的原行为。可用模块日志
`hyper3.state: NUMBER -> LIST before native publication` 确认是否实际发生了转换。
若异常时根本没有 NUMBER，或通知统计仍为零，这次转换不会修复它，不能直接
强制 true。尤其旧边界尚未发布时保留宿主状态，初始化顺序问题仍需继续定位。

本版没有补发启动/用户解锁同步事件，不宣称修复 SystemUI 重启后 AOD 壁纸缺失。
