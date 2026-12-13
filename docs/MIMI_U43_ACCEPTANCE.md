# Mimi U43 – persistent autonomous goals

Baseline 402a3ce (Qwen reported build/JVM pass, K40 OK). One consolidated batch. No new dependency or conversation database migration.

## Build and unit tests
- ./gradlew lintDebug testDebugUnitTest assembleDebug assembleDebugAndroidTest
- GoalPolicyTest, UnifiedRoutingTest (Unicode command and case-sensitive URL regression), existing Graph/Skill/WorkManager tests.
- GoalStoreTest using isolated Android storage. If instrumentation is blocked by MIUI, report BLOCKED. Preserve production data and credentials.

## K40 acceptance
1. Open Tasks > Mục tiêu dài hạn or type "mục tiêu dài hạn: Phân tích và so sánh hai phương án". Verify only editor opens. Generate plan with encrypted saved AI config; verify exact steps, dependencies, model and attempt allowance before approval. No worker execution before approval. Planning itself is a model request.
2. Approve a goal using ANALYZE, SKILL, GRAPH and final REVIEW. Close app normally, inspect actual outputs, dependency order, notification and resume across different chats. Graph has web off and its recall adapter reads only this goal's dependency data; no other chat or private memory. Each step may make several API requests. Review is model assessment, not proof of success.
3. For PAGE, approve an explicitly provided public URL; verify path/query case preserved, same-host public-browser rules, web switch disabled behavior and no model-generated URL. Browser fetch does not send prior results to public sites.
4. Use MCP handoff: goal pauses at WAITING, open tool, discover/select/approve an actual call in existing MCP workspace, then explicitly approve result import into the selected goal. No auto-call. Verify correct goal and step and downstream continuation. Use Computer Use similarly; existing app and consent policy still applies. After process death, reopen waiting step and reselect handoff or paste reviewed data; handoff selection in UI is RAM-only.
5. Kill process during Graph/Skill checkpoint, reopen after stale detection (20 min), check blocked state and no automatic replay. Explicit resume uses saved nested checkpoint; pending API may still need replay. Failed non-review step may be resolved by separately approved replacement evidence. Check pause/delete while worker runs, late results cannot overwrite paused/deleted steps.
6. Disable web or replace/forget saved API key. Subsequent steps check bound config and web access; prior requests may have already reached provider. Verify max step attempts; retry consumes another attempt. Completion does not claim external outcome independently verified.
7. Verify notifications, no private text in notifications, old U36–U42 features, history, K40 performance, and no accidental scheduling on ordinary chat. Run real background test (not just install). WorkManager is approximate and MIUI force-stop can block execution.

## Scope and limits
- Persistent goal records in private SQLite separate from chat. 2–8 DAG steps, up to 8 additional explicitly approved retry attempts, 30 goals; one active goal step at a time, two claims per wake. Existing Agent Graph and Skill budgets still apply; attempt count is not exact token or monetary limit.
- Worker automatically continues approved ready steps, approximate 15-minute dispatcher plus immediate kick. No exact scheduling/force-stop bypass. No unattended MCP or phone actions. No new arbitrary permissions or scripts.
- Approved dependencies are bounded and may be truncated, with provenance labels. Results/checkpoints are local app-private data, not separately encrypted. Delete goal separately from chat. Model planning/review does not constitute external verification. No automatic global memory access for goals; cross-session persistence is the goal database and explicit import to chat.
