# Kotlin quality ratchet fixtures

Proof cases for OpenSpec `add-kotlin-quality-baselines` (PR #90).

Run:

```bash
./gradlew writeQualityCliClasspaths
python3 -B scripts/test_quality_fixture_failures.py
python3 scripts/test_kotlin_quality_ratchet.py
```

| Case | Expected |
|------|----------|
| `legacy_baselined` | Detekt exit 0 with baseline that inventories `legacyHotspot` |
| `new_complex` | Detekt exit ≠0 and diagnostics name `newlyAddedNestedBranch` |
| `bad_format` | ktlint exit 1 reporting `standard:indent` in `BadFormat.kt` |
| `compose_ok` | Detekt and ktlint exit 0 without baseline (config exceptions) |
| `fix_legacy` | Detekt exit 0 with empty baseline after the fix |
