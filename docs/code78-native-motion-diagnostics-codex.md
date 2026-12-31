# code78 原生坐标实验诊断补齐

2026-12-31。versionCode78 / 1.0.18-native-motion-diagnostics。

本轮补观测，不修目标/范围/时钟/震动，不恢复旧锚点路线。开关条件与code77相同，原生坐标实验默认关闭。仅实验路线使用新诊断，不引入Frida。

## 要回答的问题

1. P、H、实际padding、原生range和own分别多少？所需own=P-H，rangeGap=max(0,P-H-range)，ownToH=P-H-own。
2. 实际默认模式、当前模式、isInNumState、clockVisibleFlow及NUMBER输入是否一致？不能只按大钟外观推断当前已在NUMBER。
3. Shared候选是否登记、collector是否命中并应用、publication是否仍为currentFlow对象？
4. LIST策略/HANDS_UP/CLICK_SHOW_LIST是否经过，原目标/改写目标多少，在哪项检查返回宿主？
5. noMedia、焦点/普通通知计量、numberThreshold、stackHeight、drag/OS/动画状态是否阻止资格成立？

H以publication的margin转为local坐标；没有publication时H与缺口记null而非假定margin。rootH单列。ownToH是距目标的当前位置差，rangeGap才是保持当前几何时的可达性缺口；rangeGap不能自动当成正确修复量，因为扩大范围可能改变分类/滚动行为。

## 采样与保存

- 在原Shared候选/collector、LIST策略、松手endDrag、VM.switchStackStatus前后观察。不新hook高频getter，不扫描堆，不轮询界面，不改宿主结果。
- 额外switch观察独立安装，失败不撤回实验hook；观测错误记录snapshot-error并隔离，不接管宿主调用。
- MiquidAssMotion / rev=native2，滚动每秒上限12条，观测每来源至少间隔150ms；不再进程终身256条后停报。限流会丢帧，下一条携带suppressed计数，不能声称每个事件必达。
- 最近128条环形记录保存在SystemUI Context.cacheDir/miquidass-native-motion.log，文件头带PID，首次bind记录实际路径。后台单线程AtomicFile写入，延迟约1秒且合并待写，不在UI线程等待或写盘。每条截断6000字符，文件大小有界；新进程重新生成，不是跨进程历史库。
- 仅记录状态/尺寸/对象身份与枚举，无通知正文、key、联系人。缓存路径依设备/用户而异，从file事件或root查询，不能固定写死user_de路径。

## 验收与边界

安装、开启实验并重启SystemUI后，先保持无媒体的静止锁屏，再直接下拉进入NUMBER并松手，再点击数量退出，最后上推尝试回顶。无需Frida。每步等至少1秒，冻结缓存与logcat。必要时改通知数量比较range，单独查震动调用，先不扩大range或强制改钟。

本地core/legacy/hook Kotlin编译及定向JUnit需通过；新增测试覆盖窗口限流后恢复、抑制数和环形淘汰，避免再次变成永久停报。本机未完整Gradle/APK/R8构建，缓存路径/Android hook与异步保存仍需真机验收。当前仅本地修改，未推送。
