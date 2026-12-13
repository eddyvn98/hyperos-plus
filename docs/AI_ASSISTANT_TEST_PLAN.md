# AI Assistant alpha01 — local validation

Baseline Quick Tools 9d1b8d19d689f1b5c9714895cd09fcc00f8c2df8; separate application ID com.hyperosplus.ai.
Install alongside previous apps; do not uninstall or change security settings. Build lintDebug testDebugUnitTest assembleDebug. Expected JVM 7 (4 prior favorites + 3 AI policy tests), actual count required.

A01 launch and setup, no key in source/manifest/logs/prefs/backup; restart requires key again. Legacy and workspace-specific official Singapore HTTPS only, no redirects. Use user's key locally; never include it in report.
A02 text chat in Vietnamese, four-turn memory, clear, cancel, invalid key, 429, offline, timeout, malformed response, model unavailable. Verify real endpoint/model with user's workspace.
A03 share screenshot from gallery/system screenshot UI, image picker, no upload before explicit send; verify vision output, image resize, malformed/huge image, invalid content URI.
A04 text share, Android text selection Process Text, manual clipboard paste, local UTF-8 file, translation/summary/rewrite/spellcheck. Reject oversized or invalid files. No background clipboard.
A05 microphone permission deny/allow, foreground recording <=30s, cancel, background interruption, explicit ASR upload, Vietnamese transcript editable, no audio file retained. Voice-to-Agent needs explicit send and action confirmation.
A06 offline Vietnamese TTS if installed; no network voice fallback. 
A07 local app and selected document search without API key or network, app removal, duplicate app names, exact selection before launch.
A08 Agent JSON parse, unknown action, extra fields, invalid reminder, malicious prompt/response, multiple app matches. No action before confirmation, cancel does nothing. Test Wi-Fi settings and app launch. Never auto-send, execute shell, change settings or click other apps.
A09 one approximate reminder after explicit confirmation; notification permission denied/allowed; replace and cancel; may be deferred by Doze/MIUI and does not survive reboot. Test actual delivered notification without private text.
A10 QS tile user consent/manual add, locked screen unlock/cancel, OEM unavailable.
A11 privacy audit merged manifest INTERNET, RECORD_AUDIO and POST_NOTIFICATIONS only (plus library-generated protected permissions); no overlay, boot, foreground service, accessibility or all-packages permission. No HTTP cleartext, token logging, unattended uploads. Inspect source with synthetic inputs only.
A12 rotate/background/cancel, repeat requests, memory and crash checks. No claim of full automation or system assistant replacement.

Public docs: https://www.alibabacloud.com/help/en/model-studio/compatibility-of-openai-with-dashscope ; https://help.aliyun.com/en/model-studio/qwen-vl-compatible-with-openai ; https://www.alibabacloud.com/help/en/model-studio/qwen-asr-api-reference
Remaining: automatic screen capture via explicit MediaProjection consent, system default assistant role if supported, richer SAF document indexing, recurring/condition automations, broader safe intents, streaming, encrypted optional key persistence. No PC Connect/Desktop Mode. Do not bypass Android/HyperOS restrictions.
Return build logs, APK hash, exact commit, actual tests, redacted screenshots, and live API test status without credentials.
