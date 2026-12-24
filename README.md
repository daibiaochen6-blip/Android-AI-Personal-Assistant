# Pulse 助理 — 原生 Android AI 个人助理

开源、Local-first、BYOK（自带 API Key）的 Android 个人 AI 助理。
原生 Kotlin + Jetpack Compose，界面基于 **Miuix**（HyperOS / MIUI 风格 Compose 组件库），使用 GitHub Actions 云端编译。

## 界面与交互

- **4 个底部 Tab**：对话 / 日程 / 关注 / 我的（邮箱、工具与后台任务收进“我的 → 更多”，减少主界面干扰）
- **打开即聊天**：启动后直接进入最近一次对话；顶栏只有「新对话 / 历史对话 / 记忆」三个动作
- **Miuix 组件库**：`MiuixTheme` 浅色/深色、`Scaffold`、`TopAppBar / SmallTopAppBar`、`NavigationBar`、`Card`、`TextField`、`Button / TextButton`、`Switch`、`SuperDialog`、`IconButton`、`ProgressIndicator` 等全部替换 Material 3 Expressive
- **输入框跟随输入法**：根布局统一 `imePadding`，键盘弹出自动隐藏底部导航
- **首次引导（OOBE）**：欢迎 → 选择服务商/模型（预设在 Miuix 风格页面里）→ 设置称呼 + 通知/精确闹钟权限

## 核心功能

- **BYOK 聊天**：OpenAI 兼容 `/chat/completions`，自定义 Base URL 与模型，流式输出、停止生成、多会话本地存储。API Key 使用 Android Keystore AES-GCM 加密，不写入日志。
- **多服务商预设与模型识别**：OpenAI、DeepSeek、通义千问/百炼、智谱 GLM、Kimi/Moonshot、硅基流动、火山方舟/豆包、MiniMax、OpenRouter、Ollama 本地等；支持调用 `/models` 获取真实模型列表并点选。
- **工具调用与人工确认**：统一 `ToolRegistry`；写工具只能生成确认卡片，用户点“确认执行”才执行，“取消”只回传拒绝结果，模型无法绕过。后台关注模式只提供只读工具。
- **长期记忆（Markdown）**：每积累约 4 条新消息自动用模型把对话总结为 Markdown 长期记忆，每次聊天注入系统提示词；用户称呼记入记忆；「记忆」页支持手动添加/编辑/删除、一键从最近对话整理。
- **主动关注（无需人工唤醒）**：对助理说“帮我关注周六下午 2 点的 XX 活动，到点提醒我并介绍内容”。确认后创建关注任务：
  - AlarmManager `setAlarmClock` 在活动时间精确唤醒（Doze 豁免、显示闹钟图标）；
  - WorkManager 延迟备份任务 + 15 分钟巡检 Worker 双重保险，漏掉也能补发；
  - 到点先用本地保存的时间/地点/详情立即发通知（离线有效），再在后台用模型 + 只读工具生成更自然的介绍并更新通知；
  - 可选定时联网巡检；相关关注项会显示「实况 · 正在关注」常驻通知（只用于关注项），到点替换为高优先级提醒。
- **划掉后台也能收到提醒**：
  - `USE_EXACT_ALARM` + `setAlarmClock`；
  - 可选「后台守护」前台服务（默认开启，低优先级常驻通知，可在“我的”关闭）：划掉最近任务后保持进程存活、重新布置闹钟和 Worker，并通过 `onTaskRemoved` 安排重启；
  - “我的 → 提醒可靠性”自检面板：通知权限、精确闹钟、电池优化、后台守护状态，一键跳转设置；提供“发送测试通知”与“自启动 / 应用详情”入口，并提示国产 ROM（小米/OPPO/vivo/华为）把省电策略设为无限制、允许自启动、在最近任务中锁定。
- **Pulse 人格与简洁输出**：内置更完整的系统提示词与说话风格约束；界面渲染时自动清理模型输出的 `#`、`*`、代码块等 Markdown 符号；工具结果改为自然短句。
- **日历**：CalendarContract 读取今日/本周/指定日期，冲突检测，写入/修改/删除前确认。
- **联网搜索**：Brave、Tavily、Serper 或自定义端点，使用自己的 Key，保留来源链接。
- **邮箱（第一阶段）**：`EmailProvider` 接口 + 如实返回“未配置”的实现；Gmail API / IMAP 后续接入；不允许发送邮件。

## 工程结构

```
app/src/main/java/com/personal/aiassistant/
├── core/            network（OpenAI 兼容客户端、搜索客户端）、security（Keystore）、database（Room v2）、common
├── agent/
│   ├── loop/        AgentEngine 工具调用循环
│   ├── tools/       ToolRegistry 与提醒/关注/日历/搜索/邮箱/时间工具
│   ├── approval/    ApprovalManager 人工确认关卡
│   ├── memory/      MemoryManager 对话总结为 Markdown 记忆
│   └── proactive/   scheduler/, triggers/, workers/, notification/, watch/, guard/
├── data/            Repository、SettingsRepository、EmailProvider
├── domain/          模型、状态常量、ProviderPresets
└── feature/         chat/（默认首页）、calendar/、watches/、settings/、memory/、tools/、inbox/、onboarding/
```

## 构建与下载

推送到 `main` 后由 `.github/workflows/android.yml` 运行 `testDebugUnitTest assembleDebug` 并上传 APK artifact；GitHub Releases 提供可直接安装的 APK。

## 已知限制

- 邮箱仅为接口实现；
- 实况通知是标准应用能实现的最佳形式（常驻通知 + ongoing）；真正的 Android 16 Live Updates / 厂商灵动岛胶囊需要系统或厂商私有 API；
- 极端省电策略下，若用户拒绝通知/精确闹钟/后台守护/自启动，提醒仍可能延迟；
- 当前已验证云端编译与单元测试，尚未在真机完整实测运行时 UI 与通知行为。
