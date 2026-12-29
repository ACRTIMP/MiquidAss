# code76 HUN 诊断版

版本：1.0.16-hun-diagnostics / versionCode 76。

本版补普通 headsUp、compactHUN、compactMessagingHUN 的模板观测，处理 compact wrapper 继承 onContentUpdated 的情况。新增 MiquidAssHun / rev=hun1 有界日志：Builder 普通/compact 创建、单行选择和创建、HUN apply/reapply、完成/错误/取消，以及绑定后 child 身份、visibleType 返回值和高度状态。使用对象身份与 RemoteViews layoutId 关联，不采通知正文、key 或联系人信息。相同 visible 快照去重，总量上限 320。

各诊断子能力独立安装；签名不符时保留宿主行为并记录安装失败。现有通知几何、HUN 高度和锁屏锚点策略未改。记录创建结果不等于完整捕获每个创建时的 fullscreen 原始样本，仍须结合分支与绑定事件判断；未覆盖 Focus 专卡创建结果。

附带提交纯 JVM 的空间恢复模型及测试，模型不由运行时调用。它验证 candidate/publication/application 区分及 top/bottom 来源证明，不表示跨空间恢复已经接入。

验证：架构检查通过；本地 core/legacy/hook Kotlin 编译及定向 JUnit 277 项通过（包含空间恢复模型 31 项）。本机未完成 Gradle lint/R8/APK 构建，完整构建由测试分支 CI 执行。

验收：安装并重启 SystemUI 后，用微信产生 HUN；若出现小卡，立即保留现场并抓取 MiquidAssHun、MiquidAssCard 日志。此版用于辨别模板/slot/高度分支，不宣称已修复尺寸异常。
