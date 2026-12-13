# Mimi U39 – Adaptive UI and artifacts acceptance

Baseline: 989c8b9 (Qwen reported default APK build/JVM and startup pass on K40).
Same branch, one batch. No new external SDK dependency, min/target Android unchanged.

## Build

Run ./gradlew lintDebug testDebugUnitTest assembleDebug assembleDebugAndroidTest.
Run AdaptiveUiTest, RichResponseTest, LocalCalculatorTest and existing JVM tests.
Run AgentWebHistoryStoreTest on isolated storage, including v6→v7 migration and UI state cascade. If MIUI instrumentation kills the process, record BLOCKED, not PASS. Existing experimental Compose internals tests stay opt-in.

## Device

1. Install preserving production DB, key and existing history. Confirm existing Markdown, tables, chart/calculator, image/video and Graph features.
2. Ask Mimi to create an interactive trip budget form with checkbox, select, text, numeric and slider fields. Inspect generated ong-ui adaptive JSON if rendering fails. The form should render after its closing fence, inputs become interactive after generation completes. Invalid/incomplete blocks must not execute.
3. Change fields, click Lưu lựa chọn, reopen chat/process. Verify the saved values are restored on that exact turn, not other chat/identical form. Reset and save. Delete a synthetic conversation and verify cascade via isolated test. Unsaved edits are not promised to persist.
4. Click Đưa vào ô chat. Verify draft includes values and no API request starts until explicit Send. Historical follow-ups also prefill draft; they do not auto-send. Export/copy plain response uses original/default content, not implicit submission of edits.
5. Request numeric-X scatter, line and grouped bars using supplied synthetic data, multiple series. Check labels, positive/negative, selection by chart tap and point buttons, stored selection. Existing pie chart remains supported.
6. Ask for metrics/layout and source links. Check narrow phone falls back to one column, links require explicit open and show actual URL, no automatic remote image fetch.
7. Open sidebar Tệp Mimi. Filter actual locally generated images, videos, PDFs, Word and Excel. Play video explicitly, navigate PDF pages, inspect Word/Excel text. Edit a Word copy and export; verify original unchanged. Gallery references only UUID local artifacts, missing file displays unavailable. No arbitrary file paths.
8. Test malformed JSON, unknown action/component/version, nested layout, invalid slider, invalid URL, fake UUID, oversized payload, rotation/theme and streaming. No code execution or auto-tool invocation.
9. Restart and check old U37/U38 features, Browser, computer use and background. Do not wipe production data.

## Scope

Native declarative A2UI-inspired subset, not full Google A2UI protocol or remote HTML renderer. Forms are explicitly saved to SQLite and prefill drafts only. Plots use supplied numeric data, local media uses existing verified file paths; remote media is represented by user-opened links. Word copy editor is plain text (not full Office editor), Excel preview is cached cell text, PDF preview read-only. Real device verification and optional Koog lane still need independent results.
