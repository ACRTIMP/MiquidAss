# alpha04：澎湃 3 容量算法移植

Alpha05 保留本页容量实现，撤销 alpha03/04 的两处整段时钟/熄亮屏回调替换。
当前安装数为十六，详见 [生命周期修正](clock-lifecycle.md)；下文十八项指 alpha04。

参考：用户提供的 Android 16 / OS3.0.310.0.WNBCNXM.C11 SystemUI。
依据是反编译实现，不是小米公开源码。本次将可移植的判断与计算翻译为 Kotlin；
接口、反射取值及新旧分支切换是本项目适配代码。没有复制 HyperLight 的实现。

## 代码来源与对应关系

| 旧版方法 | 本次实现 |
| --- | --- |
| `SharedNotificationContainerViewModel$getLockscreenDisplayConfig$$inlined$combineTransform$1` 内的计数流程 | `Hyper3Capacity.available` 与 `Hyper3CapacityAdapter` 读取的原始几何 |
| `NotificationStackSizeCalculator.getSpaceNeeded` | 普通项使用锁屏最小高度；sticky/non-demoted 或 promoted 行在常规一轮保留完整高度，省空间一轮使用最小高度 |
| `computeHeightPerNotificationLimit` | 逐项累加高度和分区间距；不是最后一项时，计入下一项间距与 shelf |
| `SharedNotificationContainerBinder.calculateMaxNotifications` | `Hyper3Capacity.count` 的正常/省空间两轮、媒体阈值、资源上限与行标志更新 |
| `NotificationSectionsManager.beginsSection`、旧 `getGapForLocation` | 适配媒体/普通项及 bucket 边界，读取当前 section-gap 资源；同时用于测量与实际排布 |

## 保留的旧规则

使用通知容器的实际高度和 bottom 坐标，不用屏幕物理高度替代容器坐标。指纹区域、
杂志内容、底部 indication 区域取最大的保留高度。保留指纹负偏移和低位置机型的
底部按钮分支；bypass 分支仍从 intrinsic padding / view top 计算起点。

媒体、特殊通知和普通消息分类并不相同，但都作为可显示子项参与容量计数。有媒体且
非分栏时，旧阈值是至少两个子项，并非两条普通消息。常规一轮已达到阈值时，不再为了
多显示几条而强行压缩。资源上限为负数时表示不设条数上限；空间上限仍然存在。
无空间可计算时，和旧版一样保留既有 compact 标志。所有高度、间距和保留区域来自
当前宿主测量/资源，没有模块选定的像素偏移、固定卡片高度或固定最大条数。

## 有意保留的澎湃 4 接口与扩展

- 用当前 `NotificationEntry` 替代旧 `getEntryLegacy`，读取现有 sticky/promoted 信息。
- 保留宿主 `isShowable`，包括当前用户的锁屏可见性/隐私过滤。不会照搬旧过滤函数而
  绕过新系统的隐私设置，也不改变敏感内容隐藏、排序或消息分组。
- H4 删除了旧分区接口。本次还原旧普通分区判断，使用三参数 `getGapForLocation`
  的普通分区分支，而非新增 bundle-gap 计算。这是明确的接口适配。
- 活跃媒体查询对接 H4 的 `hasActiveMedia`；未额外移植旧媒体推荐服务。
- 容量结果仍通过当前 Flow/binder 进入容器，保留当前行类型和实际测量更新。

## 隔离冲突的新处理

只有 LIST 配置、有效旧边界且本次容量算法已成功执行时，才把新
`NotificationStackingInteractor` 的行/子项/父项/header 堆叠结果接到宿主已有的
`NotificationRowStackingInfo.EMPTY`，并保持预测顶部为未堆叠坐标。
这是移除 H4 新堆叠对旧线性布局的再次位移、缩放和裁切，属于适配代码。

同范围内，NUMBER 模式的普通消息 alpha 请求被隔离，额外数量覆盖层不显示。
`Hyper3Visibility` 保存宿主原始请求，首次启用时处理已有状态，离开旧布局时恢复最新
请求，避免切到 STACK/NUMBER 或通知栏后仍沿用旧布局的 alpha。没有强制显示被隐私
过滤的通知。容量不足时的 shelf/行数量限制仍由移植的容量结果决定。

alpha03 的时钟边界与过渡适配继续保留；本次不修改壁纸流程、模板、图标或 App 界面。
安装总计十八个拦截点；新增接口缺失时安装回滚。运行时测量失败会记录日志并保留宿主
计数路径。仍然需要真机验证，不能把 JVM 测试或 DEX 签名检查当成渲染效果验证。

## 诊断与验证

`hyper3.capacity` 日志记录实际可用高度、通过宿主可见性过滤后的子项数、显示数、
compact 标志及最小高度总和，不记录通知文本。对照时保留同一组通知，分别检查媒体、
焦点卡片、普通消息和分组子项。三项仍可能是符合旧算法的空间结果。

本地复用已有 Kotlin/JUnit 工具执行容量、边界绑定、配置与可见性恢复测试；APK 构建、
完整 Android 编译和 lint 仍交给 GitHub Actions。旧卡片模板尚未恢复，当前卡片尺寸
和现代分组实现不同，因此移植算法不等于保证与旧机显示相同条数。
