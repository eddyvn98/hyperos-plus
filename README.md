# HyperOS AI — Android phone assistant

Source prototype v0.2.0-ai-alpha01. Separate app ID com.hyperosplus.ai; previous Island and Quick Tools branches remain untouched. Neither feature's source is compiled in this variant. Android 13/API33, JDK17, SDK36.

- DashScope Singapore OpenAI-compatible chat (default qwen-plus), vision (qwen3-vl-plus), speech recognition (qwen3-asr-flash).
- Android share/process-text targets, selected screenshots and UTF-8 text documents, manual clipboard paste, local app and up to eight explicitly selected UTF-8 document search (RAM-only, document-level opt-in for cloud upload).
- Foreground microphone capture, max 30 seconds, explicit transcription upload and editable transcript.
- Local Vietnamese offline TTS if installed.
- Phone Agent proposes allowlisted actions: open launcher app or fixed Settings page, approximate local reminders (up to eight, optional 24-hour recurrence or battery threshold checked at due time), dialer, SMS draft, calendar draft, browser search. Each action requires separate visible confirmation. No UI injection, root, Accessibility, auto send or remote command execution.
- Optional user-added QS tile and Android Assistant role (OEM dependent; ignores system assist context).
- One-shot screen capture with fresh MediaProjection system consent, visible cancelable foreground service, 5-second countdown, 10-second deadline, preview before upload. No secure-content bypass.
- No Island overlay, PC Connect or Desktop Mode.

Configure own Singapore API key and endpoint in app; key is RAM-only by default, with explicit encrypted local persistence using Android Keystore; never checked in. Content goes to Alibaba Cloud on explicit send; charges and provider data handling apply. No cloud upload on import or local search. No app list sent to AI.

Build: `./gradlew lintDebug testDebugUnitTest assembleDebug`.
See docs/AI_ASSISTANT_TEST_PLAN.md. No live API or device tests have been performed by the source author.

## Alpha02
Streaming chat/vision (SSE with opt-out), in-memory conversations (up to five archived), bounded local DOCX/XLSX text/cached value extraction, selected PDF page via Android PdfRenderer (not full-document OCR). PDF temporary cache is deleted after render. Files are never uploaded automatically. See the extended test plan.

Agent supports up to five independent allowlisted steps. Review each step and confirm separately, stop on error or cancellation. No automatic next step or verification of external-app actions.

## Alpha03 Mobile Agent
Opt-in Accessibility Service for a bounded YouTube search task. The model sees only classified search controls, never arbitrary screen text. The supplied query is typed locally. Explicit start, ongoing stop notification, max 10 steps and 90-second coroutine deadline (blocking HTTP cancellation can take longer; no late action after stop). No arbitrary cross-app clicking, screenshot upload, scrolling, or global actions yet. YouTube resource IDs and IME submission must be validated on device; unsupported UI fails closed. Separate private prototype, not a Google Play compliance claim.

Alpha03 UI: chat-first layout with bottom composer, separate settings/history/tool pages, neutral warm light/dark theme. Mobile Agent mode exposes the explicit search query and confirmation, with task state/stop in UI and notification. No production screenshot or device verification yet.

Completion requires a submitted search, known result marker and exact local query match. A bounded active-window watchdog stops the session when leaving YouTube after launch grace. No arbitrary page-content upload or vision grounding in this prototype.

## Alpha04 — proactive inbox (first slice)
Optional per-source Gmail/Outlook/Teams/Zalo notification reading, local priority heuristic, separate remembered automatic DashScope consent, in-memory summaries and editable draft/reply via a fresh original RemoteInput action. Not full mailbox access; no background screenshot monitoring, in-place translation overlay, OAuth mail/calendar, or unrestricted cross-app agent yet. Explicit send confirmation; dispatch is not delivery. Bank/crypto and all other packages excluded from this inbox. Work data requires organizational authorization. No notification body persisted by this module. Source not built/tested yet.

Alpha04 calendar addition: local writable Android calendars only, user chooses account and confirms event. Google/Outlook cloud sync depends on installed sync adapter. No OAuth connector, guest invites, or cloud confirmation yet.

## Alpha05 context assistant
Separate opt-in Accessibility Service displays a small contextual button in individually selected Gmail, Outlook, Teams and Zalo. Explicit action reads bounded visible non-editable text locally, previews it, then sends only after the user taps Send. Translation/summary appears in place. No autonomous clicking. Optional READ_MEDIA_IMAGES observes fresh screenshot metadata only while a permitted app is active; notification launches user image picker, never auto-reads or uploads an image. OEM behavior unverified; Google Play distribution not claimed.

Alpha05 account connectors: foreground Google Identity OAuth and Microsoft browser OAuth/PKCE (AppAuth), direct Gmail/Outlook read/reply, Teams work chat read/send and primary/default cloud calendar insert, user confirmation and account display. Requires external provider registration/consent; no client secrets, access tokens RAM-only, no background OAuth polling, no channel messages or Zalo personal account API. See docs/CLOUD_OAUTH_SETUP.md. Not built or tested.

Alpha05 research workflow: DashScope Responses web_search with structured source URLs, research report PDF via Android document picker, Google Maps search link, launch user-selected installed video apps (Morphe/TikTok included if installed), and handoff of reviewed event fields to cloud calendar. No automated video watching, Maps route data, source-to-claim citation verification, booking, or autonomous multi-app travel execution yet. The former YouTube experiment is optional and not used by this workflow.

Research calendar proposals: AI extracts up to 12 explicitly dated, timezone-qualified events from report/mail/chat. User selects/removes events and confirms the selected account and batch. Sequential API calls stop on first failure, report acknowledged count and do not retry automatically. YouTube prototype hidden from normal tools. Video apps are discovered by installed label/component, not hard-coded original YouTube.
