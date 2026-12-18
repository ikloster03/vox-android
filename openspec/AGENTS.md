# OpenSpec Instructions

Instructions for AI coding assistants using OpenSpec for spec-driven development in **vox-android**.

## TL;DR Quick Checklist

- Search existing work: read `openspec/specs/*/spec.md`, list `openspec/changes/` (use `rg` for full-text)
- Decide scope: new capability vs modify existing capability
- Pick a unique `change-id`: kebab-case, verb-led (`add-`, `update-`, `remove-`, `refactor-`)
- Scaffold: `proposal.md`, `tasks.md`, `design.md` (only if needed), and delta specs per affected capability
- Write deltas: use `## ADDED|MODIFIED|REMOVED|RENAMED Requirements`; include at least one `#### Scenario:` per requirement
- Validate structure manually (or via `npx @fission-ai/openspec` / `openspec validate` when installed)
- Request approval: do not start large implementation until the proposal is reviewed

## Three-Stage Workflow

### Stage 1: Creating Changes

Create a proposal when you need to:

- Add features or functionality
- Make breaking changes (API, behavior contracts)
- Change architecture or cross-module patterns
- Optimize performance in a behavior-visible way
- Update security / confirmation / privacy patterns

**Skip proposal for:** bug fixes restoring already-spec'd behavior, typos, comments, non-breaking dependency bumps, pure test additions for existing behavior, CI config that does not change product behavior.

**Workflow**

1. Review `openspec/project.md`, existing specs, and active `openspec/changes/`.
2. Choose a unique verb-led `change-id` under `openspec/changes/<id>/`.
3. Draft `proposal.md`, `tasks.md`, optional `design.md`, and delta specs.
4. Share for review before coding (except tiny bugfixes as above).

### Stage 2: Implementing Changes

1. Read `proposal.md` / `design.md` / `tasks.md`
2. Prefer CodeGraph (`./scripts/codegraph.sh`) before broad file crawls
3. Implement tasks in order; keep Release E2E smoke green
4. Mark every task `- [x]` when done
5. Use Conventional Commits

### Stage 3: Archiving Changes

After merge/deploy:

- Move `changes/<id>/` → `changes/archive/YYYY-MM-DD-<id>/`
- Merge delta requirements into `openspec/specs/<capability>/spec.md`
- Keep archive history; do not delete without reason

## Directory Structure

```
openspec/
├── project.md              # Project conventions / stack
├── AGENTS.md               # This file
├── specs/                  # Current truth — what IS built
│   └── <capability>/
│       └── spec.md
└── changes/                # Proposals — what SHOULD change
    ├── <change-id>/
    │   ├── proposal.md
    │   ├── tasks.md
    │   ├── design.md       # optional
    │   └── specs/<capability>/spec.md
    └── archive/
```

## Spec Format (critical)

```markdown
### Requirement: Short Name
The system SHALL …

#### Scenario: Success case
- **WHEN** …
- **THEN** …
```

- Use `SHALL` / `MUST` for normative rules
- Every requirement needs ≥1 `#### Scenario:`
- Deltas use `## ADDED|MODIFIED|REMOVED|RENAMED Requirements`

## Vox-specific gates

Before implementing agent / STT / overlay / Telegram / weather changes, read the matching capability under `openspec/specs/` and ensure Release E2E scenarios in `ru.vox.assistant.releasee2e` still hold.
