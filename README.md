# Pulse 助理 — 原生 Android AI 个人助理

开源、Local-first、BYOK（自带 API Key）的 Android 个人 AI 助理。
原生 Kotlin + Jetpack Compose（Material 3 Expressive），使用 GitHub Actions 云端编译。

## 主要功能

- **首次引导（OOBE）**：首次打开依次进入欢迎页 → 大模型配置（服务商预设 / 获取模型列表 / 测试连接）→ 询问用户称呼并写入记忆，同时引导开启通知与精确闹钟权限。
- **长期记忆（Markdown）**：对话积累后自动调用模型把聊天总结成一份 Markdown 长期记忆保存在本机，之后每次对话都会注入系统提示词；也可在「记忆」页手动添加 / 编辑 / 删除，或一键“从最近对话整理”。用户称呼同样记在记忆里。
- **主动关注（无需人工唤醒）**：对助理说“帮我关注一下周六的 XX 活动，到点提醒我并介绍内容”，确认后应用会创建关注任务：用 AlarmManager 在活动时间精确唤醒（WorkManager 定时任务 + 延迟备份双重保险），即使没打开应用也会推送带活动介绍的提醒；可选定时联网巡检更新动态。相关任务会以「实况提醒」常驻通知展示（只用于关注项，不会把所有通知都放进去）。
- **更可靠的通知**：声明 `USE_EXACT_ALARM` 自动获得精确闹钟能力，每次提醒同时安排 WorkManager 延迟备份任务防止漏提醒；触发去重，重复/补发不会重复通知。
- **Pulse 人格**：内置更完整的人格设定与简洁口语化输出约束，界面渲染时自动清理模型偶尔输出的 `#`、`*`、代码块等 Markdown 标记；工具确认用自然的一句话，不再机械复述“待办已创建”。
- **打开即聊天**：启动后直接进入最近一次对话（没有则自动创建），顶栏可新建对话、查看历史对话、进入记忆与设置；输入框随输入法上浮，键盘弹出时自动隐藏底部导航。
- **BYOK 聊天**：OpenAI 兼容 `/chat/completions`，自定义 Base URL 与模型，流式输出、停止生成、多会话本地存储（Room）。API Key 使用 Android Keystore AES-GCM 加密，不写入日志。
- **多服务商预设与模型识别**：内置 OpenAI、DeepSeek、通义千问/百炼、智谱 GLM、Kimi/Moonshot、硅基流动、火山方舟/豆包、MiniMax、OpenRouter、Ollama 本地等预设；支持一键调用 `/models` 获取服务端真实可用模型并点选。模型名必须与服务商完全一致，否则会收到 HTTP 400。
- **工具调用与人工确认**：统一 `ToolRegistry` 管理只读/写入工具。写工具只能生成待确认卡片，用户在聊天中点击“确认执行”后才执行，“取消”只回传拒绝结果，模型无法绕过。
- **主动引擎（Proactive Engine）**：Android 负责调度，不让模型常驻后台。
  - `AlarmManager` 精确闹钟（无权限自动降级为非精确），支持单次/每天/每周/每月提醒，重启、时间或时区变化后自动恢复；
  - `WorkManager` 周期任务：提醒补漏（15 分钟）、日历临期检查（30 分钟）、邮箱检查骨架（60 分钟、需联网），失败重试并写入 Room 运行日志；
  - 原生通知渠道（提醒、日历、主动助理、后台状态），通知带“完成 / 延后 10 分钟”操作，点击进入来源会话或日历页；
  - 事件监听：内部提醒表监听保持闹钟同步、日历 ContentObserver、预留 `EmailPushWatcher`。
- **日历**：通过 Android CalendarContract 读取今日/本周/指定日期，检测时间冲突，写入/修改/删除前展示确认。
- **联网搜索**：Brave、Tavily、Serper 或自定义端点，使用你自己的 Key，结果保留来源链接。
- **邮箱（第一阶段）**：提供 `EmailProvider` 接口与如实返回“未配置”的实现，AI 工具不会伪造结果；Gmail API / IMAP 后续接入；本版本不允许发送邮件。
- **界面**：Material 3 Expressive，全中文界面，动态色彩，ShortNavigationBar，表达性圆角与排版，确认卡片、工具状态动画、底部弹窗。

## 工程结构

```
app/src/main/java/com/personal/aiassistant/
├── core/            network（OpenAI 兼容客户端、搜索客户端）、security（Keystore）、database（Room）、common（依赖容器）
├── agent/
│   ├── loop/        AgentEngine 工具调用循环
│   ├── tools/       ToolRegistry 与提醒/日历/搜索/邮箱/时间工具
│   ├── approval/    ApprovalManager 人工确认关卡
│   └── proactive/   scheduler/, triggers/, workers/, notification/
├── data/            各 Repository、SettingsRepository、EmailProvider
├── domain/          数据模型、状态常量、服务商预设 ProviderPresets
└── feature/         chat/（默认首页即聊天）、calendar/、inbox/、tools/、settings/
```

## 构建与下载

- 推送到 `main` 后由 `.github/workflows/android.yml` 自动执行 `testDebugUnitTest assembleDebug`，APK 作为 artifact 上传；
- GitHub Releases 中提供可直接安装的 debug APK。

本地构建（可选）：

```bash
./gradlew assembleDebug
```

## 首次使用

1. 打开“设置”，在“AI 服务商”里选择预设（如 DeepSeek / 通义千问 / OpenAI），或选择“自定义”手动填写 Base URL；
2. 点击“获取模型列表（/models）”自动拉取该服务商真实可用的模型名，点击选用（也可手动填写，必须与服务商名称完全一致）；
3. 填入 API Key，点击“保存”，可用“测试连接”验证；
4. 回到“对话”直接开聊；试试：“明天早上 9 点提醒我规划一天”“今天有什么日程？”

如果在对话中看到 HTTP 400 且提示不支持的模型名，请到“设置”重新获取并选择正确的模型，或直接点击错误卡片上的“打开设置检查服务商与模型名”。

## 范围与已知限制

- 邮箱仅为接口实现，工具会返回明确的“未配置”错误；
- 精确提醒依赖 `SCHEDULE_EXACT_ALARM` 权限，未授权时会降级为非精确闹钟，可能被 Doze 延迟；
- 周期后台任务的执行频率受 Android / 厂商省电策略限制；
- 不依赖开发者服务器，所有请求直连你配置的服务商地址；
- 当前已验证云端编译与单元测试通过，尚未在真机上做完整的通知/日历运行时测试。
