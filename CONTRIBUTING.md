# Contributing to Vox

English and Russian reports are welcome. Follow the [code of conduct](CODE_OF_CONDUCT.md). Use the issue forms for reproducible bugs and proposals, and [SECURITY.md](SECURITY.md) for private reports.

1. Read [AGENTS.md](AGENTS.md). For new features or major behavior changes, follow [OpenSpec](openspec/AGENTS.md) before implementation. Use `./scripts/codegraph.sh` before broad module searches.
2. Branch from current main. Follow the [build instructions](README.md#build-and-test) and run `npm ci` to install commit hooks. Use Conventional Commits for every commit and PR title, e.g. `fix(audio): stop listening on background`.
3. Keep changes focused. Add an exact regression test for each device bug. Update both READMEs when changing setup or usage.
4. Run the [verification commands](AGENTS.md#verification-commands). Report failures and skipped checks. Include the device checklist for overlay, accessibility, STT/TTS, messaging or Plan changes.
5. Complete the PR template. The human contributor owns the patch, verifies the evidence and resolves findings before merge.

## Mandatory independent model review

If any code in a PR was generated or rewritten by an LLM, even a single accepted completion, **a different LLM must review the entire final diff before merge**. This includes tests, scripts, build logic and workflows. Human edits do not waive review. Prose-only contributions and entirely human-written code may mark this rule N/A with a reason.

Use a reviewer from a different model family from every generator. A new chat, alias, version or reasoning setting of the same family does not qualify. Name all model families and exact versions. If identity cannot be verified, the requirement remains open.

Both generators and reviewers must be maintained, versioned models with published evidence of repository-level coding ability (link the model card or evaluation). Choose a full-capability coding or reasoning model with sufficient context for the affected implementation, callers and tests. Use high reasoning effort where available. Autocomplete-only models and unidentifiable automatic routing do not qualify. The reviewer must be able to trace Kotlin/Android behavior across files and inspect tools or test logs.

Give the reviewer a fresh session with the task, base and head commits, complete diff, relevant sources, specs and sanitized test evidence. Withhold the generator's conclusions until the independent pass is complete. Only share material authorized for that provider. Never send secrets or real user data.

Require the [review checklist and report](docs/llm-review.md) in the PR. If a reviewer writes a patch, count it as another generator. Repeat review on the updated head after changes. Maintainers must check the report before merging. CI does not verify model identity.
