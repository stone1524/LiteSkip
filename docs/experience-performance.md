# 轻跳体验与性能调研

2026-12-27 · 基线为 [main 的 2789195](https://github.com/stone1524/LiteSkip/tree/2789195ca01a5d2688b92cebcb70716afc86ae4b)。调研时 [v0.4.0](https://github.com/stone1524/LiteSkip/releases/tag/v0.4.0) 的 APK 累计下载 146 次，未查到公开 Issue。下载次数不能代表活跃用户，以下结论来自代码、测试与本地构建。

## 第二版体验包

- 智能识别默认关闭，按应用选择。普通匹配没有命中且窗口完整时，才判断上方角落的小按钮。只接受 1–10 秒的倒计时，同窗口、同位置、同控件标识的两次观测须在 300–1,600 毫秒内恰好减一。无文字按钮还需有能识别为跳过广告的控件 ID 和唯一相邻倒计时。每个前台会话最多主动补扫 3 次，间隔 500 毫秒。点击前复核控件和时间，仅允许该控件的标准点击。
- 开屏诊断只观察用户选择的一个应用。首先核对连接、暂停和生效规则。通过后打开应用，在 10 秒内收集诊断结果。成功点击、操作失败等更具体的证据优先于无匹配。诊断只在内存暂存包名、运行状态和原因，结束约 5 分钟后清除。
- 日志支持暂停或恢复该应用全部规则。自定义规则按 ID 原位编辑。内置或智能误点可用同应用同类型的精确规则替代，删除最后一条替代规则即恢复原设置。旧日志仍可读取，无法关联原规则时不自动填入误点文字。
- 边界测试见 [SmartSkipTest](../app/src/test/java/com/litejump/app/engine/SmartSkipTest.kt)、[DiagnosisTest](../app/src/test/java/com/litejump/app/engine/DiagnosisTest.kt) 和 [AppRulesTest](../app/src/test/java/com/litejump/app/rules/AppRulesTest.kt)。无障碍树里没有控件的纯图片、倒计时缺失或多目标歧义均不会推测点击。

## 优先解决的问题

| 用户遇到的现象 | 证据与处理 | 验证方法 |
| --- | --- | --- |
| 打开服务后没有任何默认动作 | 原版 [规则文件](https://github.com/stone1524/LiteSkip/blob/2789195ca01a5d2688b92cebcb70716afc86ae4b/app/src/main/assets/rules.json) 用小写枚举。原版解码器在第一条 `splash` 抛出异常，仓库层回退成空列表。现在接受大小写两套写法并在加载为空时显示错误。 | 原版已有 24 个测试通过，加入真实文件测试后仅该项失败。修改后能解析两条内置规则并读回旧备份。 |
| 可能误点「跳过此步」或把二次确认当作开屏 | 内置开屏只认完整文案和有限倒计时。进入同一应用后，普通弹窗不重置 5 秒计时。开屏成功后只允许一次确认。 | 覆盖中文简繁、英文、倒计时和反例。自定义的包含匹配继续保留，仍需谨慎配置。 |
| 首页显示开启，服务实际未连接 | 首页、引导和磁贴订阅服务连接与总开关。磁贴在同一笔存储事务里取反，界面等持久化值更新。 | 待真机核对断开、重连、快速连点和进程重启。 |
| 密集刷新时扫描延迟，离开后仍可能点击 | 合并事件时保留最早截止时间。换包取消遍历，点击前检查规则、时间窗、窗口、节点和位置。单次返回一个目标。手势取消不计数。 | 时间窗、连续事件与冷却用 JVM 测试覆盖。系统回调与 ROM 差异需真机验证。 |
| 配置多时滚动、导入卡住，误点后很难找到来源 | 首页按需组成规则行，导入导出转后台，超限立即停止读文件。显示完整的最近 50 条日志，可从记录排除应用。 | 测试文件上限、格式错误、重复导入、ID 冲突和日志统计。界面滚动需真机测量。 |

## 性能结果和范围

桌面 JVM 上只测 [EffectiveRules.rulesFor](../app/src/main/java/com/litejump/app/rules/EffectiveRules.kt)。给新旧代码构造相同的两条全局规则和 500 条各自限定包名的弹窗规则，避免原版加载失败造成不公平比较。每轮 10,000 次查询，一半命中有专属规则的应用，另一半只命中全局规则。每轮返回总数均为 25,000。

| 指标 | 原版 | 本次修改 |
| --- | ---: | ---: |
| 三次独立进程的耗时中位数，毫秒 | 26.218、19.571、19.538 | 0.957、0.699、0.772 |
| 上述三次的中位数，毫秒 / 万次查询 | 19.571 | 0.772 |
| 每次查询的线程分配字节数 | 4,336 | 52 |

测试环境为 Windows、Temurin 17.0.20.1，堆固定 256 MiB，每个进程预热 6 轮、采样 11 轮。线程分配量来自 JDK ThreadMXBean。结果只代表快照构造之后的包名查询，未包含节点访问、跨进程调用、系统调度和 UI 渲染。真实手机上的功耗、跳过成功率和启动耗时仍需独立测量。

通过 [ScanPolicyTest](../app/src/test/java/com/litejump/app/engine/ScanPolicyTest.kt) 另行模拟了开屏期已结束、没有适用的包级规则、每 200 毫秒一次的 10,000 次内容变化。其中 0 次通过扫描前置条件。对照[原调度代码](https://github.com/stone1524/LiteSkip/blob/2789195ca01a5d2688b92cebcb70716afc86ae4b/app/src/main/java/com/litejump/app/engine/SkipService.kt#L62-L149)，原版先调度并取得窗口，再过滤规则。

### 如何复测

1. 在基线和当前版本各执行 `./gradlew :app:compileDebugKotlin`。两个版本用同一个 [RuleLookupBench.java](../benchmarks/RuleLookupBench.java)。
2. 用 JDK 17 运行下方命令。将 `CP` 指向相应版本的 `app/build/tmp/kotlin-classes/debug`、Kotlin 标准库 2.0.21 和 kotlinx-serialization 的 core-jvm、json-jvm 1.7.3 三个 JAR，Windows 用分号分隔，其他系统用冒号。
3. 每次启动独立的 JVM，交替测试基线和改进版。检查每轮返回数及中位耗时。

```sh
javac -encoding UTF-8 -cp "$CP" benchmarks/RuleLookupBench.java -d build
java -Xms256m -Xmx256m -cp "build:$CP" RuleLookupBench
```

Windows 下将第二条命令的类路径写为 `"build;$CP"`，PowerShell 变量 `$CP` 应包含以分号分隔的上述四个路径。

## 本次构建检查

- Debug、Preview、Release 均构建成功。三个变体分别通过同一套 61 个 JVM 测试。
- 在一台 Android 17、澎湃 OS 4.0 设备上安装体验版并开启无障碍服务。首页显示「运行中」和「无障碍服务已连接」，两条内置规则均已开启，智能识别默认关闭。返回桌面约 20 秒后，系统仍显示服务已绑定。尚未测量真实广告跳过率、长期后台稳定性或耗电量。
- Debug 与 Preview 的 Android Lint 均为 0 个错误、2 个警告，分别涉及目标 API 35 和仅 Android 13 及以上生效的应用语言配置。此次保留原有目标版本，升级需单独验证平台兼容性。
- 体验版使用本机调试签名，保留 R8 和资源收缩。第二版构建产物为 1,491,878 字节，包名 `com.litejump.app.preview`，通过 APK v2 签名和 zipalign 校验。核实打包后含两条内置规则且未声明联网权限。体验版与第一版使用相同签名，正式版构建产物未签名。

## 设计依据

- [Android 窗口事件](https://developer.android.com/reference/android/view/accessibility/AccessibilityEvent#TYPE_WINDOW_STATE_CHANGED)还可由界面局部变化触发。参考 [GKD 的匹配时间与次数配置](https://gkd.li/api/interfaces/rawcommonprops)，轻跳以包名变化和首次成功操作限制开屏行为。
- [节点刷新](https://developer.android.com/reference/android/view/accessibility/AccessibilityNodeInfo#refresh())能识别已从视图树移除的目标。[手势回调](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService.GestureResultCallback)区分完成和取消。操作完成不能证明广告已消失。
- [快捷设置磁贴生命周期](https://developer.android.com/develop/ui/views/quicksettings-tiles)决定了订阅开始和停止的时机。[系统备份配置](https://developer.android.com/identity/data/autobackup)用于将本地 DataStore 从云备份与设备迁移中排除。

## 发布前的真机验收

以下场景仍待验证。请使用独立包名的体验版，一次只启用一个版本的无障碍服务。

| 场景 | 操作和预期 |
| --- | --- |
| 暂停与重连 | 暂停后重启应用，保持暂停。连续点磁贴两次应回到初始状态。重启手机后检查服务连接与总开关状态。 |
| 开屏与二次确认 | 分别测试「跳过 3s」「Skip Ad」「坚持跳过」。每次进入应用最多执行一次开屏和一次确认。不能把「跳过此步」或「不放弃奖励」当作内置按钮。 |
| 快速换应用 | 定时按钮出现时切到另一个应用，同坐标的新按钮不能被点击。检查同包弹窗和分屏，验证不向非活动窗口发送坐标手势。 |
| 纠正误点 | 从日志停用某应用的全局跳过，再次打开应不响应全局规则。确认包级自定义规则仍按配置生效。 |
| 大列表和备份 | 测试 500 条规则的列表滚动、导入重复文件、错误文件与超过 1 MB 的文件。核对提示和新增条数。取词时编辑框与密码框应被跳过。 |
| 智能识别 | 仅对测试应用启用，测试角落按钮「5s → 4s」和无文字按钮配相邻倒计时。两个角落同时有候选、页面变化、没有可点击节点时应保持不动。 |
| 开屏诊断 | 先暂停目标应用，确认未启动应用就能解释暂停。恢复后重新诊断，查看有广告和无广告时的区别。打开无关应用不能改变本次诊断。 |
| 纠错恢复 | 从误点记录暂停应用，编辑自定义规则或创建专属规则。恢复应用后只用该类型的专属规则，删除纠错规则后全局规则应重新生效。 |
| 后台开销 | 同机同亮度同应用，用相同操作序列比较开屏、滚动和空闲各阶段。用 Perfetto 记录服务 CPU 时间、窗口调用、帧耗时和首次点击延迟，各跑至少三轮。 |
