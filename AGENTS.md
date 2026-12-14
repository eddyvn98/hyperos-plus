# Mimi engineering rules

Before declaring a fix complete, inspect the actual current branch and relevant runtime, not only a prior summary.

- Every bug report should become a targeted regression test where feasible. Use synthetic inputs, never real user emails, credentials, personal transcripts, or API keys.
- Keep agent intent selection model-driven. Validate tool schemas and enforce execution permissions in the runtime; do not hardcode example user utterances.
- Run the quality gate: build, local tests, Android Lint, and emulator instrumentation. See docs/MIMI_QUALITY_GATE.md.
- Check GitHub Actions for the exact commit. If CI fails, inspect the failing step and logs, fix the cause, and rerun. Never disable tests, suppress lint globally, or weaken assertions merely to turn CI green.
- Distinguish source changes, tests added, tests executed, and tests passed. A pushed commit or a compiled APK alone is not a successful end-to-end test.
- Never uninstall or clear a personal device automatically. Never send email, place calls, purchase, or modify accounts during tests. Use mock transport and disposable emulator data.
- Real DashScope, audio, cross-app and HyperOS-specific behavior requires separate live-device validation. Report any untested gap.

The CI artifact is a debug APK for testing, not a release-signed production APK.
