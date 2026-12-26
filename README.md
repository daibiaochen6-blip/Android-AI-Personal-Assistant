# Pulse 助理 — 原生 Android AI 个人助理

开源、Local-first、BYOK（自带 API Key）的 Android 个人 AI 助理（v1.5.0）。
原生 Kotlin + Jetpack Compose，界面基于 **Miuix**（HyperOS / MIUI 风格 Compose 组件库），使用 GitHub Actions 云端编译。

## 界面与交互

- **4 个底部 Tab**：对话 / 日程 / 关注 / 我的（邮箱、工具与后台任务收进“我的 → 更多”，减少主界面干扰）
- **打开即聊天**：启动后直接进入最近一次对话；顶栏只有「新对话 / 历史对话 / 记忆」三个动作
- **Miuix 组件库**：`MiuixTheme` 浅色/深色、`Scaffold`、`TopAppBar / SmallTopAppBar`、`NavigationBar`、`Card`、`TextField`、`Button / TextButton`、`Switch`、`SuperDialog`、`IconButton`、`ProgressIndicator` 等全部替换 Material 3 Expressive
- **输入框跟随输入法**：根布局统一 `imePadding`，键盘弹出自动隐藏底部导航
- **首次引导（OOBE）**：欢迎 → 选择服务商/模型（预设在 Miuix 风格页面里）→ 设置称呼 + 通知/精确闹钟权限
- **联网搜索实时状态与来源引用**：工具执行时显示“正在搜索 / 正在读取网页 / 第几轮…”；回答下方展示来源芯片，正文里的 `[S1]` 编号可点击，跳转系统浏览器打开原始网页（不使用 WebView）。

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
- **联网搜索（v1.5 起默认开箱即用，无需电脑、无需申请搜索 Key）**：
  - 独立 `core/websearch` 子系统：`WebSearchBackend` 接口 + 5 个可替换后端：
    - `BuiltInSearchBackend`（默认「内置免 Key」）：搜索走必应 RSS（`format=rss`），必要时自动回退 DuckDuckGo HTML；`web_fetch` 由手机直接 HTTP GET 并提取正文（Jsoup，轻量 readability，手动逐跳校验重定向）。不经过任何自建服务，**不需要 Key、不需要电脑**；但属于公开页面而非官方 API，可能被反爬/限流，必应 RSS 结果按其条款仅适合个人非商业使用。
    - `DeepSeekSearchBackend`（「DeepSeek 搜索」）：复用“模型服务”里已填的 **DeepSeek 官方 API Key**，调用官方独立搜索/抓取接口 `POST https://api.deepseek.com/v1/tools/search` 与 `/v1/tools/fetch`（自研搜索引擎，中文效果更好，支持 `site:`、`after:` 等语法）；按成功请求计费，**约 ¥0.005/次（1000 次约 ¥5），失败或搜索无结果不计费**；要求 Base URL 为 `https://api.deepseek.com/v1`。未采用 Chat Completions 服务端工具模式（需 `deepseek-flash` 且会改变现有流式/工具循环），独立接口与现有架构更契合。
    - `WebSearchRouter`（「自动回退」）：DeepSeek（已配置时）→ 内置免 Key → 已配置的直连 API，搜索与读取网页均自动逐级兜底。
    - `OpenWebSearchBackend`：仍保留给愿意自行部署 Local Daemon 的用户（见下节）。
    - `DirectSearchBackend`：保留原有 Brave / Tavily / Serper / 自定义端点（Tavily 注册免费账号每月有 1000 次额度且无需信用卡，可自行注册后填入）。
  - 三个只读工具（兼容 OpenAI-compatible 工具调用）：
    - `web_search`：单/多关键词、多引擎（必应 / DuckDuckGo / 百度 / 搜狗 / Brave / CSDN / 掘金 等）、多引擎 RRF 聚合、URL 规范化与近重复合并；按用户问题自主判断是否需要联网。
    - `web_fetch`：并发读取最多 4 个网页（并发上限 3）、正文提取、失败重试与单页失败隔离、字符预算、App 侧 SSRF 校验（拒绝内网/环回/链路本地/非 http(s)/重定向到内网）。
    - `web_research`：围绕主题多轮检索（1–3 轮）+ 并发抓取（最多 6 页，总正文 ≤ 12000 字）+ 带 `[S#]` 来源编号的研究资料包；工具本身不调用额外 LLM。
  - **安全**：所有网页内容经零宽/控制字符清洗后用 `[UNTRUSTED_WEB_CONTENT]` 边界包裹，系统提示词明确要求视为资料而非指令；不得仅凭网页内容调用写入工具；后台关注模式排除 `web_research` 且只暴露只读工具；设置页明示非无限量免费与 Daemon 无鉴权风险。
  - **来源持久化**：Room v3 新增 `web_sources` 表（`MIGRATION_2_3` 保留旧数据），来源与最终助手消息绑定；会话内 `[S1]..[Sn]` 编号 15 分钟内保持稳定，供二次检索与 `web_fetch` 引用。
  - **设置页**：“我的 → 联网搜索”默认选中「内置免 Key」，可切换 DeepSeek 搜索 / 自动回退 / Open-WebSearch / 直连 API；按当前模式显示说明与可用性提示（DeepSeek 会检测官方 Base URL 与 Key 是否已填），并提供“测试当前搜索后端”。旧版本保存的 Open-WebSearch 默认会一次性迁移为内置免 Key，仍可手动切回。
- **邮箱（第一阶段）**：`EmailProvider` 接口 + 如实返回“未配置”的实现；Gmail API / IMAP 后续接入；不允许发送邮件。

## Open-WebSearch Daemon 部署（可选，普通用户无需理会）

> v1.5.0 起默认使用无需电脑、无需 Key 的「内置免 Key」搜索；DeepSeek 用户可直接复用已有 Key 使用官方搜索接口。只有当你确实需要 Open-WebSearch 时才需要部署下面的 Local Daemon。

App 不内嵌 Node/Playwright，需要你自己运行 **Open-WebSearch Local Daemon**（Apache-2.0，仓库：`https://github.com/Aas-ee/open-webSearch`），默认地址 `http://127.0.0.1:3210`：

- **PC / NAS / 软路由 Docker（推荐）**——注意镜像默认启动的是 3000 端口的 MCP 服务，必须覆盖启动命令才能启用 Local Daemon REST：

```bash
docker run -d --name web-search -p 3210:3210 \
  ghcr.io/aas-ee/open-web-search:latest \
  node build/index.js serve --host 0.0.0.0 --port 3210
```

  然后在 App「我的 → 联网搜索」选择「Open-WebSearch」，填 `http://<电脑局域网IP>:3210`，点“测试当前搜索后端”。

- **同机 Termux（进阶）**：`npm i -g open-websearch` 后运行 `open-websearch serve`（默认 `127.0.0.1:3210`），App 用默认地址即可。
- **USB 调试**：电脑运行 daemon 后 `adb reverse tcp:3210 tcp:3210`，App 仍填 `http://127.0.0.1:3210`。

> 说明：Open-WebSearch 不需要搜索 API Key，但依赖第三方公开搜索页面，可能遇到验证码、反爬、地区或频率限制，**不是无限量的官方 API**；失败时会进入 `partialFailures` 并在回答中如实说明。Daemon **没有鉴权**，请只在可信局域网/VPN 内使用，不要映射到公网。Playwright 为可选依赖，未安装时 `/status` 会显示 `playwrightAvailable=false`，读取网页会自动退化为纯 HTTP 请求模式；仍可在设置中切换回自己的 Brave / Tavily / Serper Key。

## 工程结构

```
app/src/main/java/com/personal/aiassistant/
├── core/            network（OpenAI 兼容客户端、SearchClient）、websearch（后端接口、Open-WebSearch 客户端、
│                    聚合去重、SSRF 校验、注入包装、会话缓存、研究服务、结果格式化）、security（Keystore）、
│                    database（Room v3）、common
├── agent/
│   ├── loop/        AgentEngine 工具调用循环（ToolProgress 实时进度、来源绑定、网页安全规则）
│   ├── tools/       ToolRegistry 与提醒/关注/日历/联网（web_search / web_fetch / web_research）/邮箱/时间工具
│   ├── approval/    ApprovalManager 人工确认关卡
│   ├── memory/      MemoryManager 对话总结为 Markdown 记忆
│   └── proactive/   scheduler/, triggers/, workers/, notification/, watch/, guard/
├── data/            Repository、WebSourceRepository、SettingsRepository、EmailProvider
├── domain/          模型、状态常量、ProviderPresets
└── feature/         chat/（默认首页）、calendar/、watches/、settings/、memory/、tools/、inbox/、onboarding/
```

## 构建与下载

推送到 `main` 后由 `.github/workflows/android.yml` 运行 `testDebugUnitTest assembleDebug` 并上传 APK artifact；GitHub Releases 提供可直接安装的 APK。

## 已知限制

- 内置免 Key 搜索依赖必应 RSS 与 DuckDuckGo 公开页面、手机直连网页提取，可能被限流/反爬/地区限制（读取需要登录或强反爬的网站可能失败）；必应 RSS 结果按其条款仅适合个人非商业使用；
- DeepSeek 搜索复用 DeepSeek 官方 Key 与官方 Base URL，独立搜索/抓取接口按成功请求计费约 ¥0.005/次，失败或搜索无结果不计费；账户余额不足会返回明确的中文提示且不自动扣其他后端；
- Open-WebSearch 为可选项，需要用户自行运行 Local Daemon（PC/NAS Docker 或 Termux），App 不内嵌 Node 运行时；
- 代码无法代替用户注册账号或申请 API Key（需要邮箱/手机/验证码/同意条款）；如需官方免费 Key 可自行注册 Tavily（每月 1000 次免费额度）后填入直连 API；
- 邮箱仅为接口实现；
- 实况通知是标准应用能实现的最佳形式（常驻通知 + ongoing）；真正的 Android 16 Live Updates / 厂商灵动岛胶囊需要系统或厂商私有 API；
- 极端省电策略下，若用户拒绝通知/精确闹钟/后台守护/自启动，提醒仍可能延迟；
- 当前已验证云端编译与单元测试（含 DeepSeek 搜索/抓取后端、内置解析器与正文提取、Router 自动回退、Open-WebSearch 客户端、聚合去重、SSRF、注入包装、研究预算等 JVM 单测），尚未在真机完整实测运行时 UI 与通知行为。
