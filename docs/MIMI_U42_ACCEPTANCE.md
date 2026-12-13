# Mimi U42 – unified integration and optimization

Baseline 763046c. Qwen reported build/JVM pass and K40 installed. One consolidated batch. No SDK/dependency/DB schema changes.

## Build
- ./gradlew lintDebug testDebugUnitTest assembleDebug assembleDebugAndroidTest
- UnifiedRoutingTest, RuntimeDiagnosticsTest, existing TaskJournal, SessionContext, AgentGraph and Proactive tests.
- Preserve credentials and user history. Do not run blocked Compose internals harness by default.

## Device
1. Send simple greeting, standalone translation, normal chat, compound task, "So sánh chi tiết hai phương án", "Đọc https://example.com/" with web ON/OFF. Check route in active Tasks and metrics. Explicit browser/skill/research/graph syntax remains supported. Attachments and creative/native approvals remain unchanged.
2. With auto fast model OFF, actual configured model is unchanged. Enable it in general settings: only narrow greeting/translation at low/medium uses Qwen Flash Low; max/high and complex requests retain selected model. No retry or hidden model switch. Recovery requires selecting the actual recorded model.
3. Start graph, kill process, resume explicitly; persisted route must match original task kind, even if classification evolves. Existing chat/graph checkpoints remain valid. Check browser natural request recovery too.
4. Type "Mỗi ngày tìm tin công nghệ" or "Theo dõi sản phẩm này và báo tôi". Verify schedule editor proposal prefilled, no worker until user explicitly saves. Informational question "Mỗi ngày uống bao nhiêu nước?" should remain chat. User selects actual interval, kind and count.
5. Check background chat first-text and total timing, API call/usage metrics, model/route, stopped/error, metrics switch and clear. Graph resumed usage subtracts prior checkpoint counts; interrupted requests may incur unreported usage. Metrics measure runtime processing after queue, not billing, all app calls or device profiler measurements. No prompt/answer/credential fields.
6. Compare same long streaming prompts and history before/after using Android Studio profiler/adb; inspect allocation churn, frame timing, PSS, time-to-first-text, battery and usage. Verify final stream text intact and partial cancellation recovery. No measured speedup is claimed until benchmark.
7. Verify 400k compaction only after successful completion, full raw history retained, older recall still works. Planner receives a short recent context; web requests never receive it. Verify local memory lookup works; trivial standalone greetings/translations skip embedding/extraction, explicit recall retains full path.
8. Review unified Tasks panel, proactive polling (3s active/15s idle), previously scheduled work while app closed, Computer Use, MCP, U39 controls, and artifact export. WorkManager timing remains approximate. U38 real device interaction and U40 server integration still require separate evidence.
9. Record PASS/FAIL/BLOCKED for real device integration. Build is not integration acceptance.

## Scope
Unified deterministic routing for background runtime and journal, natural public-page/complex/schedule detection, opt-in fast model, compact planner context, fewer stream string snapshots and redundant context scans, local metrics. No new model classifier call, no full runtime replacement, no automatic permission escalation or scheduling. CPU/RAM/battery savings need actual measurements.
