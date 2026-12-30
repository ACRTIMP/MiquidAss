# code77 原生坐标隔离实验

2026-12-30。versionCode77 / 1.0.17-native-motion-experiment。实现与本地验证完成，随本次测试分支提交发布；未安装或操作手机，完整APK/Compose/R8构建交由CI验证。

## 路线和开关

其他 → 实验 → 原生坐标实验，默认关闭，需要开启锁屏通知锚点回归，关闭禁止锁屏通知滑动，重启SystemUI生效。关实验并重启恢复旧H4Anchor路线。开实验时只安装NativeMotionExperimentHook，不同时安装H4AnchorHook，也不安装其NUMBER负own、screen/click/reset和NormalWake补偿。默认NUMBER/STACK及不符合资格的场景直接保留宿主；不在失去资格后半途切回旧H坐标。

原生bounds/padding/origin/own运动范围、分类器、触摸阻尼、fling均不改。仅在原生目标明确属于LIST时，允许将低于H的静止目标抬到H；原生更高的浏览目标保留。宿主仍执行自己的位置/动画正文，本模块不额外启动动画、强写own或发reset。

## 实验资格

默认LIST、普通亮屏锁屏、无非GONE媒体根、有普通通知、原生P实际应用且currentFlow对象身份吻合、实际padding与P一致、D=P-H非负、nativeRange>=D。首阶段Shared margin必须为0，避免DIRECT的root原点和updateTop的local padding混用。短列表不是按条数猜，而由实际范围资格决定；2/3/5/8条均可观察，但不满足范围不抬目标。

动画中或几何不稳定时保留宿主结果。慢松手允许宿主HANDS_UP同步作用域中已有的拖动/顶部OS，但不改NUMBER分支；点击可由NUMBER意图请求LIST，仍须验证原生返回终点真的为LIST。相机、AOD、shade、bouncer等不授权本轮目标覆盖，不等于宣称这些转场已经修好。

## 接线与防漏

- Shared transform只登记弱identity候选；实际同步collector完整返回后才标记应用，sample每次核currentFlow、P/H/范围和实际padding。
- 有界注册表保护仍被StateFlow保留的已应用对象；大量同值候选不会把它FIFO驱逐。无法保留更多候选时拒绝新候选，不牺牲已认证对象。
- ListStateStrategy两重载覆盖default/内容变化；VM.switchStackStatus的HANDS_UP与CLICK_SHOW_LIST另接，不能假设走同一策略类。
- LIST策略本身有NUMBER fallback；原生及拟改终点都按真实threshold/stackHeight计量验证，拒绝NUMBER/STACK终点。仅用于授权目标，不替换宿主分类结果。
- 内容变化时重新读并比对当前计量、来源、范围；旧info不匹配则保留宿主。没有旧空间相机快照tracker或新Flow强制发射。
- 失去资格时停止本模块未来目标覆盖。P始终原生，合法own无需归零；已经提交的动画是宿主正常动画，不因本模块观察关闭而被回滚或全局abort。

## 诊断与验收

MiquidAssMotion / rev=native1，domain=NATIVE_MOTION，有界日志256条、跳过原因去重。不采通知正文/联系人。记录实际应用、P/H/own/D/range、普通/焦点数量、own-D、原生策略target及其predictedNativeOwn、是否改目标。

applied样本不是原生静止证明。restConfirmed要求真实idle观察、scroller和Folme均结束、无拖动与顶部OS；nativeRestConfirmed还要求关联到未改写的原生LIST目标且实际own与其一致。已改写场景的原生目标只是预测值，不伪称已实际停到那里。若需要原生实际静止对照，另保留同场景原生样本。

首次验收先无媒体、普通通知足够：确认P仍为宿主原点；记录静止own-D；直接下拉进入NUMBER，观察普通滚动与弹性阶段；慢松手、点击退出NUMBER；快甩保留原生目标，按相同几何下的宿主分类/落点验收，不能硬编码0=N​​UMBER或N/S=STACK。内容增删后查看是否重新认证范围。

上述通过后再单独相机往返，关联occluded、VM当前showing、Shared实际应用、switchDefault来源、class0目标/origin和最终own/Y。不要在false→true盲目再补定位：独立审计确认宿主已有有条件默认重算链，不能预设相机必触发或必按正确顺序提交。

## 验证范围

core/legacy/hook生产Kotlin及core、anchor/port/engine/fix/cards定向JUnit完成，312项测试通过。架构检查、XML资源解析和git diff --check通过。Android真实Hook安装、Compose完整编译、APK/R8和真机仍待验证，本地JVM测试不替代这些检查。

本机仅有不完整的仓库要求Gradle9.7.1下载；未用旧Gradle或改依赖版本冒充当前配置构建。

独立相机语义结论见code77-camera-native-semantics-independent-codex.md；暂停前待办已由本实现处理，code77-native-motion-work-in-progress-20261230-codex.md作为历史记录保留。
