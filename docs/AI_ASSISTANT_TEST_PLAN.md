# AI Assistant alpha01 — local validation

Baseline Quick Tools 9d1b8d19d689f1b5c9714895cd09fcc00f8c2df8; separate application ID com.hyperosplus.ai. Quick Tools source and tests are removed from this branch; old branches remain intact.
Install alongside previous apps; do not uninstall or change security settings. Build lintDebug testDebugUnitTest assembleDebug. Expected JVM 7 (3 AI policy tests + 4 parser tests), actual count required.

A01 launch and setup, no key in source/manifest/logs/prefs/backup; restart requires key again unless explicitly saved encrypted. Test save/reload/forget; inspect prefs for ciphertext, not plaintext. Legacy and workspace-specific official Singapore HTTPS only, no redirects. Use user's key locally; never include it in report.
A02 text chat in Vietnamese, four-turn memory, clear, cancel, invalid key, 429, offline, timeout, malformed response, model unavailable. Verify real endpoint/model with user's workspace.
A03 share screenshot from gallery/system screenshot UI, image picker, no upload before explicit send; verify vision output, image resize, malformed/huge image, invalid content URI.
A04 text share, Android text selection Process Text, manual clipboard paste, local UTF-8 file, translation/summary/rewrite/spellcheck. Reject oversized or invalid files. No background clipboard.
A05 microphone permission deny/allow, foreground recording <=30s, cancel, background interruption, explicit ASR upload, Vietnamese transcript editable, no audio file retained. Voice-to-Agent needs explicit send and action confirmation.
A06 offline Vietnamese TTS if installed; no network voice fallback. 
A07 local app and selected document search without API key or network, app removal, duplicate app names, exact selection before launch.
A08 Agent JSON parse, unknown action, extra fields, invalid reminder, malicious prompt/response, multiple app matches. No action before confirmation, cancel does nothing. Test Wi-Fi settings and app launch. Never auto-send, execute shell, change settings or click other apps.
A09 up to 8 approximate reminders after explicit confirmation; notification permission denied/allowed; individual cancellation; 24-hour recurrence and one-time battery threshold checked at due time; late duplicate delivery must not act; may be deferred by Doze/MIUI and does not survive reboot. Labels are stored locally while scheduled. Test actual delivered notification without private text.
A10 QS tile user consent/manual add, locked screen unlock/cancel, OEM unavailable.
A11 privacy audit merged manifest INTERNET, RECORD_AUDIO, POST_NOTIFICATIONS, FOREGROUND_SERVICE and FOREGROUND_SERVICE_MEDIA_PROJECTION only (plus library-generated protected permissions); no overlay, boot, accessibility or all-packages permission. Projection FGS non-exported, only during one-shot capture. No HTTP cleartext, token logging, unattended uploads. Inspect source with synthetic inputs only.
A12 rotate/background/cancel, repeat requests, memory and crash checks. No claim of full automation or system assistant replacement.

Public docs: https://www.alibabacloud.com/help/en/model-studio/compatibility-of-openai-with-dashscope ; https://help.aliyun.com/en/model-studio/qwen-vl-compatible-with-openai ; https://www.alibabacloud.com/help/en/model-studio/qwen-asr-api-reference
A13 MediaProjection: allow/deny, switch to synthetic screen within countdown, verify one local preview, no upload until Send; cancel via notification, lock/screen-off, timeout, system stop and secure window blacking. Check service/display/image cleanup and no persisted image. Test portrait and landscape; capture orientation remains fixed for session.
A14 Assistant role: role availability, consent, gesture activation if supported, cancel, replace/revoke via Android settings. Ignore all system assist extras. No claim of always-on hotword or privileged access.
A15 test dialer, SMS and calendar drafts and browser search using synthetic values. No automatic call/send/save. Reject USSD and arbitrary intents; confirm cancel and missing handlers.
A16 verify share result and Process Text replacement only on editable caller after explicit tap. Test read-only caller and cancel.
A17 multi-document picker (up to 8 UTF-8 files), search locally, no document upload unless individually selected, reject oversized combined input, clear in-memory collection.
Remaining: PDF/Office extraction, persistent document indexing, streaming, broader automation triggers and safe intents. FLAG_SECURE is intentional on assistant UI to protect API keys/prompts; use UI hierarchy/test output rather than bypassing screenshot protection. No PC Connect/Desktop Mode. Do not bypass Android/HyperOS restrictions.
Return build logs, APK hash, exact commit, actual tests, redacted screenshots, and live API test status without credentials.

## Alpha02 additions
A18 streaming text/vision, usage, cancellation, malformed/oversized SSE, truncated streams; no automatic retry. Non-streaming toggle fallback. A19 switch/new chat, bounded RAM histories, clear; no disk persistence. A20 DOCX paragraphs/tables, XLSX shared/inline strings and cached values; no formula evaluation, macros or external links; bounded ZIP/XML, reject corrupt/oversized files. A21 PDF page picker, render selected page, no upload before Send; invalid/password/oversized PDF, page range, cache cleanup. Not full PDF text extraction. Expected JVM 10 with three new SSE tests. Android-only parsers require actual device tests.

A22 five-step plan parsing, reject entire invalid/nested/oversized plan, confirm each step, stop on failure or cancel, return from external app before next explicit tap. No execution of later steps automatically. Expected JVM 11 (7 previous + 3 SSE + 1 plan). Check PDF cache cleanup on restart and stale request status after cancellation. Streaming API reference: https://www.alibabacloud.com/help/en/model-studio/stream

## Alpha03
A23 enable/disable Accessibility manually, idle service never reads root or sends requests, notification permission/channel gating. A24 explicit YouTube search with synthetic query, known search-control IDs, exact query typed, IME submit and results marker; unsupported UI BLOCKED, never guess coordinates. A25 cancel notification, screen-off, switch to another app, service revoke, stale snapshot, malformed AI response, timeout and step cap; verify no subsequent UI action. A26 no password/transaction screen observation upload, no arbitrary node text, screenshot, credential or query in agent request; no global actions or gestures. Expected JVM 15 including 4 new policy tests. Actual build/device/API results required.

A27 chat-first UI: fresh start no API-key form in main chat; open Settings/Tools/History/back; keyboard and bottom composer; light/dark and large font; streaming auto-scroll, chat history and text/image/PDF/voice/search/plan regression; no hidden actions. A28 Mobile Agent UI: permission setup, query validation, explicit confirmation/cancel, status and Stop, navigate back, existing features accessible. Preserve FLAG_SECURE; use UI hierarchy and manual observations rather than bypassing screenshot protection.

A29 verify query-matching results gate and active-window watchdog: switch away while a model call is pending, return to assistant, lock, revoke notification access or tap Stop. No action after task cancellation. Watchdog checks every 350ms after launch grace; not an instantaneous guarantee. Result marker and query must both be observed; if YouTube version does not expose them, report BLOCKED. No claim that result content was read.
