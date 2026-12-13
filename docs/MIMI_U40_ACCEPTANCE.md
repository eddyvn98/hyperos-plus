# Mimi U40 consolidated acceptance

Baseline 57e9c9b, same feature branch. No new SDK dependency.

## Build and unit tests

- ./gradlew lintDebug testDebugUnitTest assembleDebug assembleDebugAndroidTest
- McpPolicyTest, DynamicSkillsTest, AgentGraphTest, all previous tests.
- Keep blocked MIUI Compose internals instrumentation opt-in. Do not wipe production DB or credentials.

## MCP real integration

- Open sidebar MCP và kỹ năng > MCP. Use a controlled HTTPS public IPv4 MCP endpoint, initially a synthetic echo/read-only server. Test explicit 2026-07-28 and legacy 2025-11-25 separately, JSON and bounded SSE.
- Ask Mimi to propose one tool for a synthetic goal; verify only the goal/catalog are sent to the model, no MCP call before separate confirmation. Check discovery, pagination, exact tool/argument confirmation, invalid schemas, errors, protocol IDs, denied private IP/HTTP/redirects, and cancellation. Verify token is never persisted or forwarded to another origin. No automatic call replay. If server-side outcome is uncertain, report it.
- Approve a synthetic result for Agent Graph. Confirm data-only scope (no web or unrelated memory), no automatic MCP invocation. Confirm old tools still work.
- OAuth, stdio/local-network servers, sampling, elicitation, resources/prompts, tasks extension and complex JSON Schema are not implemented. Bearer token is RAM-only. External tool annotations are claims, not proof of safety.

## Skills/team

- Create skill, choose topic and 1–3 roles, save disabled version, enable, run a matching graph. Test version increment, rollback as a new disabled version, disable and delete.
- Opt in to learning. Complete three synthetic successful tool observations in the same topic. Check a disabled generic skill suggestion and operational counters; raw user content must not be in skill storage.
- Run explicit graph with specialists: "agent: phân tích và so sánh hai phương án, dùng nhóm chuyên gia". Inspect actual timeline and partial failure. Specialist calls are parallel model prompts, not independently privileged agents. Matching is topic/keyword-based, not embedding similarity.
- Confirm graph budget, existing checkpoint compatibility, revoked skill cannot resume a pending dynamic call unless its exact version is enabled again. Completed observations are retained. In-flight team batch may need replay after explicit resume.
- Turn learning off and clear learned data. Confirm no automatic skill enabling. Verify history deletion clears learned aggregate on full clear.
- Run U39/U38 smoke checks and report separately PASS/FAIL/BLOCKED, including real MCP server and Graph integration. Build alone is not acceptance.
