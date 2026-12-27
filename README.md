# 轻跳 LiteSkip

受「李跳跳」启发的开源开屏广告跳过工具。基于 Android 无障碍服务，自动点击屏幕上的「跳过 / 同意 / 关闭」按钮。

**[下载 v0.5.0 正式版 APK](https://github.com/stone1524/LiteSkip/releases/download/v0.5.0/LiteSkip-v0.5.0.apk)** · [更新日志与文件校验](https://github.com/stone1524/LiteSkip/releases/tag/v0.5.0) · Android 8.0 及以上

> [!IMPORTANT]
> **v0.4.0 用户请先导出规则。** v0.5.0 更换了正式签名，包名保持不变，无法直接覆盖安装。请先阅读[迁移步骤](CHANGELOG.md)，确认自定义规则已备份后再卸载旧版。卸载会清除本地设置、点击日志和统计。

> **免责声明**：本项目仅供学习交流，请遵守所在地区法律法规，勿用于商业用途。使用本软件产生的任何问题由使用者自行承担。

## 特性

- **跳过开屏广告**：进入应用后的前 5 秒，识别「跳过」「跳过广告」「Skip Ad」等完整按钮和常见倒计时，排除「跳过此步」和「Skip intro」等文案
- **智能识别**：按应用开启。仅在普通规则没有命中时，结合按钮位置、大小和连续倒计时辅助识别。默认关闭
- **开屏诊断**：选择一个应用，检查服务、适用规则、窗口读取与点击结果。只对选中的应用观察 10 秒
- **误点纠错**：从点击日志暂停该应用的全部规则，编辑命中的自定义规则，或创建该应用的精确替代规则
- **二次确认自动处理**：点掉开屏广告后 3.5 秒内自动补点「坚持跳过 / 放弃奖励」类确认框
- **自动同意隐私弹窗**：按 App 配置，首次启动不再手点「同意」
- **自动关闭应用内弹窗**：按 App 配置「关闭 / 稍后」类按钮
- **屏幕取词**：从任意目标界面直接抓取可点击控件的文字，勾选即生成规则，不用瞎猜按钮文案
- **自定义规则**：可编辑关键词、控件 ID、Activity 限定和匹配模式，支持包含、完全相等、带倒计时的完整匹配
- **点击日志与统计**：首页展示最近 3 次，点「查看全部」可查最近 50 次。可从开屏或确认记录直接停用该应用的全局跳过
- **快速设置磁贴**：一键暂停或恢复，和首页同步显示运行、暂停、等待无障碍连接三种状态
- **规则导入导出**：JSON 文件一键备份、分享（重复导入自动按内容去重）
- **深色主题**：Android 12+ 动态取色，低版本品牌绿配色；中英双语，支持系统"按应用语言"单独设置
- **本地处理**　无需联网，规则、日志和统计默认保存在本机

## 安装使用

1. 从 [Releases](https://github.com/stone1524/LiteSkip/releases) 下载正式签名的 APK。旧版用户请先按[迁移步骤](CHANGELOG.md)备份。
2. 首次使用可按引导开启「轻跳 · 自动跳过服务」。迁移旧规则时，请先点引导页「跳过」，导入规则并恢复排除名单后再开启服务。若同时安装了体验版，一次只开启一个版本的服务。
3. 确认首页显示「运行中」，内置规则里有开屏跳过和二次确认两条。打开有开屏广告的应用，返回轻跳查看自动点击日志。

如果应用按钮和内置文案不同，优先用「屏幕取词」为这个应用创建规则。取词默认锁定来源应用并完全匹配按钮文字。遇到变化的倒计时，可以选择倒计时匹配，或填写稳定的控件 ID 并清空关键词。保留两项时，文字和 ID 都要匹配。手动输入多个关键词用逗号分隔。

小米 / Redmi（澎湃OS）保活设置见 [docs/keepalive-xiaomi.md](docs/keepalive-xiaomi.md)。

## 漏跳和误点怎么处理

**有广告没跳过**　点首页「开屏诊断 → 选择应用诊断」。若服务和规则可用，轻跳会打开所选应用。返回轻跳可查看结果和处理建议。诊断不强制结束应用，热启动时可能没有广告。诊断只留包名和结果在内存，结束后约 5 分钟清除，可提前手动清除。正常的成功点击日志仍按原设置保留。

**按钮上只有数字，或者没有文字**　可在「智能识别 → 管理」里勾选应用。仅在开屏前 5 秒、活动窗口获得焦点、普通规则没有命中时，才考虑上方角落的小按钮。两次观测必须相隔 300–1,600 毫秒且同一位置的秒数恰好减一。无文字按钮还要具备明确的跳过广告控件 ID 和唯一相邻倒计时。只尝试点击按钮自身，不用坐标手势推测位置。纯图片、没有无障碍节点的界面仍可能无法识别。

**发生误点**　点「自动点击日志 → 查看全部 → 暂停本应用全部规则」。原规则会保留，修正后可从日志或「按应用暂停」恢复。若日志关联了自定义规则，点「编辑规则」调整文字、匹配方式、控件 ID 或 Activity。编辑全局规则会影响其他应用，可先限定应用。内置、智能或无法关联的旧记录可点「纠错并创建精确规则」，输入真正要点击的按钮文字或控件 ID。原误点文字不会自动填入。

| 控制项 | 影响范围 |
| --- | --- |
| 按应用暂停 | 暂停该应用的全部自动点击，保留既有设置 |
| 开屏跳过排除名单 | 跳过全局开屏、全局二次确认和智能识别，专属规则仍有效 |
| 精确纠错规则 | 只覆盖该应用同类型的全局规则。开屏纠错也会关闭该应用的智能匹配，二次确认纠错保留原有开屏行为。删除同类最后一条纠错规则后恢复原有设置 |
| 智能识别 | 须单独勾选并开启内置开屏规则。暂停、排除或开屏纠错优先 |

## 自行编译

要求：JDK 17、Android SDK（API 35）。

```bash
./gradlew :app:testDebugUnitTest          # 单元测试
./gradlew :app:assembleDebug              # Debug APK
./gradlew :app:assemblePreview            # 本机调试签名，使用 Release 的代码和资源收缩
./gradlew :app:assembleRelease            # Release APK (未配置签名时为未签名包)
```

Gradle 仓库已配置阿里云镜像、Gradle 发行版走腾讯镜像，国内网络可直接构建。Debug 包使用独立应用 ID（`com.litejump.app.debug`），可与正式版并存。体验版（`com.litejump.app.preview`）也使用独立包名，数据与正式版分开。对照测试时一次只开启一个版本的无障碍服务。验证方法见[体验与性能调研](docs/experience-performance.md)。

### Release 签名（可选）

签名信息从根目录 `keystore.properties` 读取（已 gitignore，不要提交）：

```properties
storeFile=keystore/litejump-release.jks
storePassword=你的密码
keyAlias=litejump
keyPassword=你的密码
```

生成 keystore：

```bash
keytool -genkeypair -v -keystore keystore/litejump-release.jks \
  -alias litejump -keyalg RSA -keysize 2048 -validity 10950 \
  -dname "CN=LiteSkip"
```

## 规则格式

[内置规则](app/src/main/assets/rules.json) 只包含两条全局规则，`apps` 默认为空。下方的 `example_consent` 仅演示按应用配置的写法。轻跳默认不会自动同意隐私弹窗。

```json
{
  "version": 1,
  "global": [
    {
      "id": "builtin_splash_global",
      "type": "splash",
      "label": "开屏广告·跳过按钮（全局）",
      "keywords": ["跳过", "跳過", "跳过广告", "跳過廣告", "Skip", "Skip ad", "Skip ads"],
      "matchMode": "countdown"
    },
    {
      "id": "builtin_confirm_global",
      "type": "confirm",
      "label": "跳过后·二次确认（全局）",
      "keywords": ["坚持跳过", "放弃奖励", "仍然跳过", "确认放弃", "放弃金币", "放弃红包"],
      "matchMode": "equals"
    }
  ],
  "apps": [
    {
      "id": "example_consent",
      "type": "consent",
      "packageName": "com.example.app",
      "label": "示例应用·隐私弹窗",
      "keywords": ["同意", "同意并继续"],
      "matchMode": "equals",
      "viewId": "com.example.app:id/btn_agree",
      "activityName": "com.example.app.PrivacyActivity"
    }
  ]
}
```

- `type`：`splash`（开屏跳过，可全局，仅切换到该应用后 5 秒内生效）/ `consent`（同意隐私弹窗，须指定包名）/ `popup`（关闭应用内弹窗，须指定包名）/ `confirm`（跳过后二次确认，全局时跟随排除名单，仅追猎期内生效）
- `matchMode`：`contains`（包含）/ `equals`（完全相等）/ `countdown`（完整关键词，可在一端附带一至两位秒数，如「跳过（3秒）」）
- `viewId`（可选）：控件 ID 约束，支持全称或短名
- `activityName`（可选）：Activity 全名约束
- `overridesGlobal`（可选，默认 `false`）用于指定应用的开屏或确认纠错。规则备份包括此字段，按应用暂停、排除名单和智能识别开关独立保存在本机
- `keywords` 与 `viewId` 至少一个；同时给出时须全部满足才触发

导入功能兼容两种格式：本应用导出的规则数组，或上面的完整结构。`type` 和 `matchMode` 同时支持示例中的小写和旧版导出的大写。导入只追加新规则，排除名单只影响全局开屏及二次确认规则，指定包名的规则仍然生效。

## 安全与隐私设计

- **网络与导出**　轻跳未申请 `INTERNET` 权限，不主动上传数据。手动导出的规则文件由你选择的存储位置或文档服务管理。
- **本地存储**　规则、日志和统计默认保存在应用私有目录（DataStore）。应用关闭系统备份，并在 Android 12 及以上显式将 DataStore 目录排除在系统云备份和设备迁移之外。
- **屏幕取词**　无障碍节点树在内存中匹配。取词跳过可编辑控件和密码框，未使用的取词结果在 10 分钟后过期。
- **点击日志**　最多保留最近 50 条，随时可清空。每条包含时间、应用包名、动作类型、匹配文字或控件 ID（最多 120 个字符），以及可选的规则 ID（最多 256 个字符）。
- **导入输入加固**：在后台最多读取 1,000,001 字节，超过 1 MB 就拒绝解析。单次导入处理前 500 条有效规则，每条最多 20 个关键词，单个关键词最多 40 个字符，viewId 最多 200 个字符
- **导出组件最小化**：启动器 Activity 对外可见，无障碍和磁贴服务分别要求对应的系统绑定权限
- **Release 开启 R8**：代码收缩混淆，减小攻击面

## 生效时机（防误点设计）

| 规则类型 | 何时响应 |
|---|---|
| splash | 切到该应用后 5 秒内，首次成功后停止。同包弹窗不会重置时间 |
| confirm | 点中 splash 后 3.5 秒内，仅对同一应用生效，成功一次后停止 |
| consent / popup | 随时（按包名白名单启用） |

同一前台会话内，同一规则在同一按钮中心位置有 4 秒冷却。目标必须符合规则、可见、已启用、有实际大小，且自身或两层以内的父节点可点击。

## 架构速览

```
app/src/main/java/com/litejump/app/
├── App.kt                  # 初始化规则仓库/日志/统计
├── MainActivity.kt         # 入口(引导页切换 + 主题)
├── engine/
│   ├── SkipService.kt      # 无障碍服务: 窗口期/追猎期控制, 多窗口扫描, 取词抓取
│   ├── ScanPolicy.kt       # 前台会话、时间窗、冷却与合并调度
│   ├── SmartSkip.kt        # 纯 Kotlin 倒计时与几何位置判断
│   ├── SmartFrame.kt       # 单轮候选收集和点击前复核
│   ├── Diagnosis.kt        # 所选应用的短时诊断与结果优先级
│   ├── Matcher.kt          # 节点树遍历 + 匹配 + 点击(事件/手势兜底) + 取词收集
│   ├── CaptureScheduler.kt # 取词倒计时
│   ├── CaptureHub.kt       # 取词结果交接(服务→UI)
│   ├── ClickLog.kt         # 自动点击日志(最近50条, 持久化)
│   └── Stats.kt            # 累计/今日/估算省时
├── rules/
│   ├── Models.kt           # 规则数据模型(kotlinx.serialization)
│   ├── EffectiveRules.kt   # 生效规则快照(引擎只消费它, 有单测)
│   ├── TextMatcher.kt      # 纯文本匹配(有单测)
│   ├── RuleMerger.kt       # 导入加固+合并纯逻辑(有单测)
│   └── RuleRepository.kt   # 内置+自定义规则合并, DataStore 持久化, 导入导出
├── data/DataStore.kt       # 共享 DataStore
└── ui/
    ├── AppUi.kt            # 主屏(状态组装)
    ├── Common.kt           # AppInfo/预填/共享工具
    ├── Cards.kt            # 服务/统计/日志卡片
    ├── DiagnosisCard.kt    # 诊断入口、应用选择和处理建议
    ├── RuleDialogs.kt      # 添加规则/选应用/取词结果弹窗
    ├── Onboarding.kt       # 分页新手引导(实时服务检测+保活指南)
    └── Theme.kt            # 深色主题 + dynamicColor
```

事件到达后，先用规则快照按开关、包名、Activity 和时间窗筛选。窗口变化延迟 80 毫秒，内容变化延迟 150 毫秒，连续事件保留最早截止时间。同一时刻最多一轮扫描和一次待补扫。

后台先查活动窗口，必要时再查同包的独立焦点窗口。每轮找到一个可用目标就返回主线程复核，优先调用 `ACTION_CLICK`。只有仍在活动窗口且复核通过的控件才尝试坐标手势，收到手势完成回调后才记录日志和统计。日志记载的是操作结果，目标应用是否实际关闭了广告还需观察。

## CI

向 `main` 推送或提交拉取请求时，[Android CI](https://github.com/stone1524/LiteSkip/actions/workflows/android.yml) 自动运行 Debug 单元测试并构建 Debug 和未签名的 Release APK。构建成功后可在对应运行记录的 Artifacts 区域下载 `apks`。

## 致谢

- [李跳跳](https://zh.wikipedia.org/wiki/%E6%9D%8E%E8%B7%B3%E8%B7%B3)（理念来源，已停更）
- [zfdang/Android-Touch-Helper](https://github.com/zfdang/Android-Touch-Helper)（同类实现参考，MIT）
- [gkd-kit/gkd](https://github.com/gkd-kit/gkd)（订阅规则体系思路，本项目未使用其代码）

## License

[MIT](LICENSE)
