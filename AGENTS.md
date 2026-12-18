# AGENTS.md — Vox Android

Rules for AI agents and developers working in this repository.

## Always do first

1. **OpenSpec** — for new features or large behavior changes, follow `openspec/AGENTS.md`:
   proposal → delta specs → tasks → implementation → archive.
   Read `openspec/project.md` and the relevant `openspec/specs/<capability>/spec.md` before coding.
2. **CodeGraph** — before broad `find`/`grep` crawls across modules, use the code graph:
   - Build/update: `./scripts/codegraph.sh` (or `npx --yes @colbymchenry/codegraph init` then `codegraph index`)
   - Config: `codegraph.json` (Kotlin multi-module excludes for `build/`, `.gradle/`, …)
   - MCP (Cursor): `.cursor/mcp.json` → prefer `codegraph_explore` / graph queries over reading whole trees
   - Index cache `.codegraph/` is gitignored — never commit it
3. **Conventional Commits** — every commit and PR title: `type(scope): summary`  
   Allowed types: `feat`, `fix`, `refactor`, `perf`, `test`, `docs`, `chore`, `ci`, `build`, `style`, `revert`.  
   Local check: `npx commitlint --edit` (see `commitlint.config.cjs`). CI validates PR title + commits.

## Do not break

- Release APK signing via GitHub Secrets `VOX_KEYSTORE_*` in `.github/workflows/release.yml`
- TalkBack coexistence (semantic a11y actions; no fighting focus)
- Confirmation gate for sensitive tools; honest tool results (no fake «отправлено»)
- Anti-flap **Release E2E** suite — must stay deterministic (mocked LLM/weather, no `Thread.sleep` races, no emulators)

## Verification commands

```bash
./gradlew lintDebug testDebugUnitTest assembleDebug
./gradlew releaseE2eSmokeTest   # anti-flap release gate (run ≥2× locally when touching voice/agent/STT)
```

Release workflow runs `releaseE2eSmokeTest` **before** assembling/publishing the APK.

## Module map (short)

See README / `openspec/project.md`: `:app`, `:core-*`, `:feature-voice-assistant`, `:feature-a11y`.

## Cursor rules

Project rules live under `.cursor/rules/` (OpenSpec + CodeGraph + commits). Keep them in sync with this file.
