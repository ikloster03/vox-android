# Design — Kotlin quality ratchet

## Context

Large orchestration classes already exist. Enabling all style rules globally would bury new complexity in historical findings. Related implementation steps 06.

## Goals / Non-Goals

- Goal — Reject new complexity and formatting violations while allowing explicitly inventoried legacy findings to be reduced.
- Scope — preserve unrelated Vox behavior and existing user data. Owner authorized OpenSpec apply / implementation on PR #90.

## Decisions

Pin compatible Detekt and ktlint versions and publish per-rule source locations in CI. Separate Compose and DSL exceptions from ordinary Kotlin and keep baseline regeneration out of normal checks.

## Risks / Trade-offs

Line-number exceptions drift after formatting. Scope exemptions to stable identifiers and review baseline growth explicitly.

## Verification

```bash
./gradlew kotlinQualityCheck
./gradlew writeQualityCliClasspaths && python3 -B scripts/test_quality_fixture_failures.py
python3 scripts/test_kotlin_quality_ratchet.py
./scripts/check-architecture-adrs.sh
openspec validate add-kotlin-quality-baselines --strict
```

Fixture expectations (`scripts/test_kotlin_quality_ratchet.py`):

| Case | Expected diagnostic |
|------|---------------------|
| legacy_baselined | Detekt exit 0 with inventoried `legacyHotspot` |
| new_complex | Detekt exit ≠0 naming `newlyAddedNestedBranch` |
| bad_format | ktlint exit 1 reporting `standard:indent` in `BadFormat.kt` |
| compose_ok | Detekt and ktlint exit 0 without baseline (config exceptions) |
| fix_legacy | Detekt exit 0 after removing baseline exemption; unrelated sources untouched |

Baseline regeneration (explicit only): `./gradlew generateKotlinQualityBaselines`
