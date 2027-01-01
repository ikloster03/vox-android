## Change

<!-- Link issue/spec, explain the root cause, expected behavior and risks. -->

## Verification

<!-- Commands and results, regression tests, CI links, skipped checks and reasons. Redact private data. -->

## Independent LLM review

<!-- For generated code follow CONTRIBUTING.md and paste or link the full docs/llm-review.md report here. Otherwise explain N/A. -->
- Generators and independent reviewer (family, version, evaluation links, reasoning settings) —
- Base and reviewed head SHAs —
- Results for 01–11, findings, fixes, retests and verdict —
- [ ] I verified the evidence and take responsibility for the patch.

<!-- Keep the following section for overlay, accessibility, STT/TTS, messaging or Plan changes. Specify actual device and gaps. -->

### Device Verification Checklist
Target: Xiaomi 17 / Android 16 / HyperOS / TalkBack

- [ ] Overlay attach / geometry (incl. tiny or pre-layout bounds)
- [ ] TalkBack coexistence (no focus fight; overlay not announced)
- [ ] STT mic lifecycle (starts only while assistant open + entering task; stops on close/background/text)
- [ ] Messaging / Telegram goal-state verify (honest partial on failure)
- [ ] Plan status + orphaned IN_PROGRESS → PAUSED on startup
- [ ] Still needs on-device verification: _list gaps_
