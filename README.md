# Pulse Assistant — Android AI Personal Assistant

Open-source, local-first, BYOK (Bring Your Own Key) personal AI assistant for Android.
Native Kotlin + Jetpack Compose (Material 3 Expressive), built in the cloud with GitHub Actions.

## Highlights

- **BYOK chat** — OpenAI-compatible `/chat/completions`, custom Base URL and model, streaming
  responses, stop generation, multi-conversation history stored in Room. The API key is encrypted
  with an Android Keystore AES-GCM key and never logged.
- **Tool calling with human approval** — one `ToolRegistry` for read-only and write tools. Write
  tools never run from the model loop; they become pending actions rendered as confirmation cards
  in chat. Decline sends a rejection to the model instead of executing.
- **Proactive engine** — Android schedules everything; no LLM runs in the background.
  - `AlarmManager` exact alarms (with `SCHEDULE_EXACT_ALARM` check and inexact fallback) for
    one-time and repeating (`DAILY`/`WEEKLY`/`MONTHLY`) reminders, restored after reboot.
  - `WorkManager` periodic workers: reminder safety net (15 min), calendar look-ahead (30 min),
    email check skeleton with network constraint (60 min). Every run is logged to Room with retry.
  - Native notification channels (reminders, calendar, proactive, background) with Complete and
    Snooze actions; tapping opens the originating conversation or Calendar tab.
  - Event watchers: internal reminder table watcher keeps alarms in sync; `ContentObserver` on the
    calendar provider; `EmailPushWatcher` interface reserved for Gmail push / IMAP IDLE.
- **Calendar** — reads today/week/date through Android `CalendarContract`, detects conflicts,
  creates/updates/deletes events after confirmation, uses the device timezone.
- **Web search** — Brave, Tavily, Serper, or a custom JSON endpoint with your own key; results keep
  source URLs.
- **Email (phase 1)** — `EmailProvider` contract + honest "not connected" provider and tools.
  Gmail API / IMAP can be added later. Sending email is intentionally unsupported.
- **UI** — Material 3 Expressive: short navigation bar, dynamic color, expressive shapes and
  typography, animated status pills and tool activity, gradient hero, bottom sheets.

## Project layout

```
app/src/main/java/com/personal/aiassistant/
├── core/            network, security, database, common (manual DI container)
├── agent/
│   ├── loop/        AgentEngine tool-calling loop
│   ├── tools/       ToolRegistry + reminder/calendar/search/email/time tools
│   ├── approval/    ApprovalManager human-in-the-loop gate
│   └── proactive/   scheduler/, triggers/, workers/, notification/
├── data/            repositories, SettingsRepository, EmailProvider
├── domain/          models and status constants
└── feature/         chat/, calendar/, inbox/, tools/, settings/
```

## Build

The repository builds in the cloud via `.github/workflows/android.yml` on every push to `main`.
The debug APK is attached to the workflow run as the `pulse-assistant-debug-apk` artifact.

Local build (optional):

```bash
./gradlew assembleDebug
```

## First run

1. Open **Settings**, enter your API Base URL (default `https://api.openai.com/v1`), model and API key.
   Optionally configure a search provider and system prompt. Use **Test connection** to verify.
2. In **Calendar**, grant calendar permission (and notification / exact alarm permissions).
3. In **Assistant**, tap **New chat** and try:
   - "Remind me tomorrow at 09:00 to plan my day" → confirm the card → alarm is scheduled.
   - "What's on my calendar today?"
   - "Book lunch tomorrow at 12:30" → review the confirmation card.
4. Close the app; the reminder still fires as a system notification with Complete / Snooze actions.

## Scope and known limits

- Email is interface-only in this build; tools return a clear not-configured error.
- Exact reminder timing depends on `SCHEDULE_EXACT_ALARM` permission; without it alarms fall back
  to inexact delivery and Doze may delay them (a periodic WorkManager safety net still runs).
- Periodic background work frequency is subject to Android / OEM battery restrictions.
- No developer-hosted backend; the app talks directly to the endpoints you configure.
