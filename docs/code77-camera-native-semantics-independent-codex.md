# 相机遮挡原生语义：独立核对

2026-12-30。应用户对评审真实性的质疑，独立读本地H4反编译及现有现场报告。未连接手机、未改生产。SRC为 `C:/Users/Forget/AppData/Local/Temp/opencode/dump/sysui_jadx/sources`。

## 裁决

Antigravity引用的Shared collector正文真实，但把条件分支直接称为“进入相机行为”，以及把局部没有保存快照扩大成全系统结论，证据不足。另已找到真实的showing=true触发默认目标重算链，故“宿主可能重算”并非凭空猜想；它是有条件机制，不是每次相机退出必执行且成功的保证。

## occluded并非!showing

VM构造中 `isShowingKeyguardNotification$delegate` 来自 `NotificationContainerViewModel$$ExternalSyntheticLambda1` case20，经MiuiKeyguardNotificationInteractor转发MiuiKeyguardRepositoryImpl同名Flow，再Bridge为同步Flow。

Repository的 `$$ExternalSyntheticLambda3` case2 明确combine顺序为：isOnLockscreen、shadeExpansion、qsExpansion、isKeyguardOccluded、useControlCenter。`MiuiKeyguardRepositoryImpl$isShowingKeyguardNotification$2$1.invokeSuspend` 的实际公式是：

```
showing = (useControlCenter || !occluded || qsExpansion <= 0)
          && isOnLockscreen && shadeExpansion <= 0
```

case1和 `$isOnLockscreen$2$1` 又将LOCKSCREEN、OCCLUDED、AOD、DOZING、PRIMARY_BOUNCER五个transition value作任意>0。OCCLUDED本身仍可满足isOnLockscreen。因而常规useControlCenter=true或QS=0时，仅occluded翻转不必导致showing=false。shade/transition的实际中间值可能另使showing变化，需采到才能归因。

这直接否定“occluded=true就必走wasOnLockscreen&&!showing清零”这一全称简化，不能用KeyguardStateController.mOccluded替代VM showing。

## collector确实做什么

`SharedNotificationContainerBinder.java:653-675`（真实二进制bind$2$2$2$1.emit）先更新bottom，读取当下VM showing；仅当记录的wasOnLockscreen=true且当前showing=false才abortAnimation、setOwnScrollY(0)，再改padding。showing=true只清suppressAnimate，不在此分支写own。

但setOwnScrollY(int)转四参setter；NSSL:4729起首先检查mAmbientState.mIsClosing，true会直接return。所以该调用存在也不等于own实际归零成功。应读回；后续另一个合法位置写入也可能覆盖0。

Shared VM `$$ExternalSyntheticLambda0` case0以showing、原bounds、margin和额外几何输入combine→stateIn；bounds值等于旧值会被StateFlow抑制。collector并非每个occluded事件的回调。现有相机日志中captured Z$0是某次combine的捕获输入，不能直接充当所有当前showing采样。

## 退出时真实默认重算链

`NotificationContainerViewBinder$bind$listener$1.java:185-192` 在View attach的main.immediate scope内收VM showing：onEach→`$flipStateChange$$inlined$filter$1` class1（仅Boolean true通过）→`$$ExternalSyntheticLambda13` default分支→`switchDefault.tryEmit(Unit)`。

`NotificationContainerViewModel$$ExternalSyntheticLambda1` case6将switchDefault映射到showDefaultStatus；`$special$$inlined$map$1` case14使用当前stackInfo和settingsRepository.defaultState产生新的KeyguardNotifStackStatusInfo，随后策略计算目标；`NotificationContainerViewBinder$$ExternalSyntheticLambda9` class0把Float目标和当时positionWithoutMinScrollRange交给Refactor.updateStackNotificationScrollY。该Refactor正文计算origin-target、abort、setter。

因此若VM showing真的false→true且订阅活跃，宿主有明确的默认状态目标重算请求机制，不是从相机前own快照还原。初始订阅true也会触发。反之，showing一直true的occluded往返不会仅因该listener再次重算；其他clock/content/reset事件可能另外触发。不能把“重新发出请求”当成“已成功完成定位”。也没有证据证明该路径必然晚于Shared布局完成，二者先后仍需观察。

## 对原评审逐项限定

| 断言 | 独立结论 |
|---|---|
| collector有abort→own0→padding分支 | 支持，源码明确；需写明wasTrue&&!currentShowing条件及setter可能拒写 |
| 每次进入相机都会清零 | 不支持；occluded不等于!showing，collector发射也有条件 |
| 此collector退出不恢复旧own | 支持，局部正文明确 |
| 相机退出由目标链重新决定 | 存在showing=true→switchDefault链；不能称每次相机必重算或必成功 |
| 原生全系统不保存快照 | 本次检查的collector、default链、Refactor未找到相机专用own快照恢复；不能用有限搜索证明全系统绝不存在 |
| P实验可暂不做旧空间快照tracker | 同意作为范围取舍；不是“原生P必自然修好相机”的证明 |
| 只需在showing false→true补静止目标 | 尚不能批准；宿主已在该事件发switchDefault，盲目再补可能重复/抢序，先采该请求及实际提交时序 |

## 与已有现场及后续最小观察

已有相机证据显示class0 Float1228、origin1602实际写own374，之后H-padding769恢复而clock=-374；这证明宿主目标确实发生过，但不证明触发源一定是showing listener，也不证明无模块原生同样异常。旧getter报错处不能补造值。

P实验后只需一次定向相机往返，关联：occluded、VM当前showing及isOnLockscreen/shade/QS/useCC，Shared collector前was/当前showing及own0调用读回/closing，switchDefault来源、class0 target/origin、实际padding/own和模式。先确认有无showing翻转，再判断是否缺定位事件或只是事件顺序问题。不必预先添加快照tracker，也不应预先在false→true再强补第二次定位。
