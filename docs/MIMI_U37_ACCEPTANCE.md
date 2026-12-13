# Mimi U37 consolidated acceptance

Baseline: d7f142e (Qwen-reported build/JVM pass on K40, Android 13).
One upgrade batch: live/final execution trace, per-graph provider usage, reviewer-directed replan, local expanded recall, approved app-read graph bridge, final answer checkpoint, optional Koog planner.

## Default build and tests

- Run ./gradlew lintDebug testDebugUnitTest assembleDebug assembleDebugAndroidTest.
- Run AgentGraphTest (legacy graph tests, parallel, migration, reviewer-directed additional step, approved-device scope, recall expansion, meter restoration, final result checkpoint, nested failure).
- Keep the previously blocked MIUI Compose internals tests disabled. Do not wipe app data, databases, or credentials.
- If MIUI instrumentation is blocked, record BLOCKED separately; do not infer app failure or pass.

## Device smoke and integration (synthetic/public inputs)

- Install with existing signing/config and preserve history.
- Use "agent: phân tích và đề xuất kế hoạch mua 3 sản phẩm giá 12000 đồng mỗi cái". Verify tool timeline, final usage, actual calculation if calculator is selected.
- Enable web and use an explicit public HTTPS URL in a composite request. Verify actual source labels and parallel/serial decisions. Verify web OFF blocks network tools, but local graph still works.
- Reopen an old synthetic conversation and request retrieval with synonyms plus an original topic term. No memory content should be included in public search queries.
- Approve a synthetic app-read snapshot and request a multi-step analysis ("agent: ..."). Confirm no search or page tool in that graph and no new UI operation after consent.
- Test backgrounding, screen off, app reopen, cancel, and process death during a tool, nested browser/skill, reviewer, and final response. Resume explicitly. Committed observations should not run again; an in-flight API request may still incur fees or need replay. Completed final text is cached when it fits.
- Check history and task cards after completion; no production data deletion.
- Trace reports API attempts and provider-reported total tokens; not billing or exact currency cost. Missing usage and lost in-flight checkpoints are not treated as zero cost.

## Optional Koog debug lane

- Default build intentionally does not depend on Koog beta.
- Separately build: ./gradlew -PmimiKoog=true assembleDebug testDebugUnitTest.
- Install that debug APK, use a supported Qwen model and a public synthetic request prefixed "agent koog: ".
- Verify the Koog planner/reviewer (including Browser link choices) returns the strict JSON action protocol; the native graph still owns tool execution, journal, policy and final streaming.
- Do not use a real private payload for the first test. Check for dependency resolution, APK size, startup, endpoint protection, token accounting and cancellation. If this lane fails, record FAIL/BLOCKED with logs; do not silently retry a paid request through the native planner.
- This is an experimental Koog LLM adapter, not migration to the full Koog AIAgent runtime.
