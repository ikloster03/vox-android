# Architecture decision index

Versioned decisions for Vox Android. This index separates the **CURRENT** dependency
graph (what the repository actually builds today) from the **TARGET** boundaries
(what ADRs aim for). Target modules are never claimed to exist until they appear
in `settings.gradle.kts`.

Related OpenSpec change: `openspec/changes/define-architecture-decisions/` (roadmap 06/24, PR #88).

## How to place new policy (execution policy walkthrough)

When a contributor adds an **execution policy** (confirmation, send guards, Plan
status derivation, mic lifecycle, goal verification):

| Question | Answer today | Target |
|----------|--------------|--------|
| Domain owner | Pure Kotlin policy object next to the feature that owns the invariant (often under `app/.../ui/assistant` or `feature-a11y`), documented in [ADR-0001](adr-0001-feature-ownership.md) and [ADR-0004](adr-0004-tactical-ddd.md) | Same owner, but policy lives in a feature/domain package that presentation and data both depend on — not in `data` importing `ui` |
| Allowed dependency direction | Production code may depend downward in the CURRENT graph below; `data` → `ui` is a known debt, not an allowed new pattern | presentation → application/domain ← data/adapters. The inner layer owns the ports |
| Intended fitness check | Manual review + Release E2E / unit regression for the invariant | Active Konsist / Gradle checks named below (`./scripts/check-architecture-fitness.sh`) |

Standing product invariants (unchanged by this documentation work):

- No blind Telegram resend; honest partial status when goal verify fails
- Microphone / STT only while the assistant is open and the user is entering a task
- Delete always requires confirmation
- Overlay removed in `finally` on pause / cancel / delete / completion / error
- Orphaned Plan `IN_PROGRESS` → `PAUSED` on startup

## Fitness checks catalog

| Check id | Kind | Status | Source |
|----------|------|--------|--------|
| `ArchitectureAdrReview` | Script `scripts/check-architecture-adrs.sh` | **Active** | ADR docs change |
| `KonsistNoDataImportsPresentation` | Konsist | **Active** (3 reviewed baseline pairs) | `add-architecture-fitness-tests` / PR #89 |
| `KonsistNoDomainImportsAndroid` | Konsist | **Active** (explicitly INACTIVE until domain exists) | PR #89 |
| `KonsistLayerDependencyDirection` | Konsist | **Active** | PR #89 |
| `GradleForbiddenModuleEdges` | Gradle project graph | **Active** | PR #89 |
| `GradleNoModuleCycles` | Gradle project graph | **Active** | PR #89 |
| `DetektComplexityRatchet` | Detekt | **Active** (`./gradlew kotlinQualityCheck`) | `add-kotlin-quality-baselines` / PR #90 |
| `DetektBaselineInventory` | Detekt baseline | **Active** (`config/detekt/baselines/*-debug.xml`) | PR #90 |
| `KtlintFormatGate` | ktlint | **Active** (`./gradlew kotlinQualityCheck`) | PR #90 |

## CURRENT dependency graph (as of this index)

Gradle modules that exist in `settings.gradle.kts` (AGENTS.md historically omitted
`:core-data`; README already lists it):

```text
:app
  → :core-debug, :core-data, :core-llm, :core-agent, :core-audio-stt,
    :feature-voice-assistant, :feature-a11y
:core-agent → :core-debug, :core-llm
:core-llm → :core-debug
:core-audio-stt → :core-debug
:feature-voice-assistant → :core-debug, :core-audio-stt
:feature-a11y → :core-debug, :core-data
:core-data → (AndroidX / coroutines only)
:core-debug → (AndroidX only)
```

Inside `:app`, packages are not Gradle-enforced layers. Observed layout:

| Package prefix | Role today |
|----------------|------------|
| `ru.vox.assistant.ui.*` | Compose screens, overlay, Plan UI, assistant controllers |
| `ru.vox.assistant.data.*` | Plan repository, stores, explorers, scenarios, bridges |
| `ru.vox.assistant.device.*` | Device-facing helpers (apps catalog, navigation tools) |
| `ru.vox.assistant` | `VoxApp` composition root, `MainActivity` |

### Known CURRENT boundary debt (do not treat as target)

Three production files under `app/.../data` import presentation classes:

| Source (data) | Imports (presentation) |
|---------------|------------------------|
| `data/selfcheck/AndroidSelfCheckDeps.kt` | `ui.navigation.VoxNavigation` |
| `data/actionmemory/AndroidActionRecipeDeviceGateway.kt` | `ui.assistant.ActionTransparencyCoordinator` |
| `data/explorer/AppExplorerSession.kt` | `ui.navigation.VoxNavigation` |

Gradle cannot forbid these edges inside one module. Active check:
`KonsistNoDataImportsPresentation` (PR #89) baselines exactly these three pairs.
New code must not add further `data` → `ui` imports.

There is **no** `:core-domain` module and **no** androidx `ViewModel` usage today.
Assistant state is held by `AssistRuntime`, `AgentSessionController`, and Compose
state. DI is a manual composition root in `VoxApp` (see [ADR-0005](adr-0005-di-scopes-and-coroutine-safety.md)).

## TARGET boundaries (proposed — not implemented)

Label every transition. None of the following modules exist unless listed in
CURRENT above.

```text
TARGET (proposed):
  :app (shell / navigation)
    → feature-* presentation
  feature-*-presentation → feature-*-domain (or shared :core-domain)
  feature-*-domain → ports only (no Android framework)
  adapters / :core-data / :feature-a11y implement ports
  :core-agent stays orchestration + tools policy (pure where possible)
```

| Transition | Label | Fitness when active |
|------------|-------|---------------------|
| Extract pure policies out of `ui.assistant` into domain packages | TARGET-T1 | `KonsistLayerDependencyDirection` |
| Remove three `data` → `ui` edges (replace with ports / callbacks) | TARGET-T2 | `KonsistNoDataImportsPresentation` |
| Keep domain free of `android.*` | TARGET-T3 | `KonsistNoDomainImportsAndroid` |
| Preserve acyclic Gradle graph; forbid feature → app | TARGET-T4 | `GradleForbiddenModuleEdges`, `GradleNoModuleCycles` |
| Cap new complexity / format drift while ratcheting baselines | TARGET-T5 | `DetektComplexityRatchet`, `KtlintFormatGate` (**Active**) |

## Accepted ADRs

| ID | Title | Status |
|----|-------|--------|
| [ADR-0001](adr-0001-feature-ownership.md) | Feature ownership | Accepted |
| [ADR-0002](adr-0002-clean-architecture-lite.md) | Clean Architecture Lite | Accepted |
| [ADR-0003](adr-0003-mvvm-udf.md) | MVVM / UDF | Accepted |
| [ADR-0004](adr-0004-tactical-ddd.md) | Tactical DDD | Accepted |
| [ADR-0005](adr-0005-di-scopes-and-coroutine-safety.md) | DI scopes and coroutine safety | Accepted |

## Supersession example (fixtures stay discoverable)

| Record | Role |
|--------|------|
| [ADR-0098](examples/adr-0098-example-legacy-policy-placement.md) | Superseded — old “put policy anywhere in `:app`” example |
| [ADR-0099](examples/adr-0099-example-execution-policy-owner.md) | Accepted replacement — owner + direction + fitness |

Both remain in the tree so history is reviewable. See [ADR-0001](adr-0001-feature-ownership.md)
for the live rule.

## Request traces

- [Plan action through CURRENT and TARGET graphs](traces/plan-action.md)
- [Accessibility service through CURRENT and TARGET graphs](traces/accessibility-service.md)

## Review workflow

Commands and expected diagnostics:

```bash
# Clean checkout — must exit 0
./scripts/check-architecture-adrs.sh

# Deliberate failing fixture — must exit non-zero and print diagnostics
./scripts/check-architecture-adrs.sh docs/architecture/fixtures/invalid

# Dependency fitness (Konsist + Gradle module graph) — must exit 0
./scripts/check-architecture-fitness.sh
# equivalent: ./gradlew checkArchitectureFitness
```

Expected failing diagnostics for ADR review (substring match):

- `missing required front-matter field: status`
- `invalid status`
- `broken relative link`

Expected failing diagnostics for dependency fitness fixtures: see
[fixtures/fitness/README.md](fixtures/fitness/README.md)
(`new forbidden data→ui import`, `obsolete baseline entry`, `cycle:`,
`source=:feature-a11y target=:app`, domain `INACTIVE` / `domain imports Android`).

CI jobs: `Architecture ADR review` and `Architecture fitness` in
`.github/workflows/ci.yml`.

The ADR gate checks inline relative file links in the index, traces and decisions.
Every ADR needs a unique ID and a direct link from this index. When replacing
a decision, keep both links in the index, mark the old record Superseded,
set its `superseded_by` to the new ID and set `supersedes` on the replacement
to the old ID. Keep the rationale in the replacement's Context and Decision.
The example pair has its own history, separate from the live decisions.

Run the CI regression tests with `python3 scripts/test_check_architecture_adrs.py`.
They include the invalid fixtures, conflicting metadata and cycles.
Fitness fixture regressions live in `:architecture-fitness` unit tests.
