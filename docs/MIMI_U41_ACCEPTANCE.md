# Mimi U41 – Proactive Agent acceptance

Baseline U40 6cf3a9c. Qwen reported build/JVM and installed K40; include the SelectionContainer import correction that was not pushed to the branch. Single consolidated commit. Existing WorkManager, no new dependency.

## Build / tests
- ./gradlew lintDebug testDebugUnitTest assembleDebug assembleDebugAndroidTest
- ProactivePolicyTest, all previous tests. Do not reset the production database or credentials.
- Real device acceptance is separate from build. MIUI instrumentation failures are BLOCKED, not PASS.

## Device acceptance
1. In Tác vụ > Mimi chủ động, create a one-time AI report with synthetic text. Save encrypted configuration first. Confirm model, schedule, count, explicit approval. Close app (not force-stop). Wait for actual WorkManager execution; inspect report, usage and notification. Compare logged time with requested due time.
2. Create a WEB_REPORT with a public research prompt, enabled web and supported model. Require verified web event, source labels, and no prior conversation or memory in outbound payload. If no verified event, pause as uncertain.
3. Create PAGE_CHANGE and KEYWORD against a controlled public HTTPS page. First change check sets baseline without alert; update text; only changed text alerts. Keyword alerts on initial match or reappearance, not repeated unchanged match. Test invalid URL, query string, redirects, private IP, disabled web, and missing network.
4. Create a recurring schedule at 15 minutes with 3 runs; verify at most 3 attempts, next due after completion, no backlog catch-up after offline period. Run now consumes one attempt. Android scheduling is approximate; force-stop may block until reopening, reboot/Doze may delay execution.
5. Pause/delete during an in-flight call. No further authorized runs; late response must not overwrite paused/deleted rule. A server call already sent may still run or incur fees. Kill process after durable claim; stale running state becomes UNCERTAIN after 20 minutes, never silently replays. Resume requires confirmation and consumes next attempt. One-time exhausted task requires a new approved schedule.
6. Forget/save replacement API key. Previous AI schedules cannot use the changed saved config. Key itself is never stored in rule DB. Check notifications don't disclose prompts/results on lock screen; disabled notification permission retains results in task workspace.
7. Open a report, copy it or explicitly approve analysis in Agent Graph. Verify isolated data-only graph; no unrelated history or external tools. Delete rule/all schedules; verify reports removed. Scheduler DB is separate from chat history.
8. Verify U38/U39/U40 unchanged and app startup, history, theme, keyboard, background chat on K40.

## Scope
- WorkManager periodic dispatcher at Android minimum 15 minutes, immediate check on request; no exact alarm permission, boot bypass, automatic restart after force-stop or cloud service.
- Scheduled standalone AI or public-web report, public HTTPS text change/keyword monitoring. No automatic MCP, app control, email, purchases, credential use outside saved DashScope endpoint, or private memory retrieval.
- User-defined 1–365 attempts per rule, one high-level AI request per run, up to 100 rules, 10 recent reports per rule. Tool/provider costs may differ; reported tokens are not billing. A failed or uncertain attempt consumes budget and pauses.
- No raw page snapshots stored, only normalized text hash, keyword match and report. Report text and approved task description live in private SQLite, not encrypted beyond Android app storage protection; clear separately from chat history.
