# Architecture fitness fixtures

Deliberate pass/fail inputs for dependency fitness checks (PR #89).
Not part of the production source set.

## Local command

```bash
# Clean checkout — must exit 0
./scripts/check-architecture-fitness.sh
# equivalent:
./gradlew checkArchitectureFitness
```

## Fixture matrix

| Fixture | Check | Expected |
|---------|-------|----------|
| `passing/` | `KonsistNoDataImportsPresentation` | exit/assert success (no data→ui imports) |
| `failing-new-data-ui/` | `KonsistNoDataImportsPresentation` | fail: new forbidden import; names source, target, ADR boundary |
| `failing-import-alias/` | `KonsistNoDataImportsPresentation` | fail: alias still counts as presentation FQN |
| `failing-empty-sources/` | `KonsistSourceDiscovery` | discovered=0 diagnostic |
| `failing-module-cycle/graph.edges` | `GradleNoModuleCycles` | fail with `cycle:` detail |
| `failing-feature-to-app/graph.edges` | `GradleForbiddenModuleEdges` | fail `source=:feature-a11y target=:app` |
| `domain-with-android/` | `KonsistNoDomainImportsAndroid` | fail when domain roots overridden/active |
| `domain-pure/` | `KonsistNoDomainImportsAndroid` | pass when domain active |
| `domain-inactive-marker/` | `KonsistNoDomainImportsAndroid` | production run reports `INACTIVE` explicitly |

## Expected diagnostic substrings (failing cases)

- `KonsistNoDataImportsPresentation: source=` … `target=ru.vox.assistant.ui` … `boundary=ADR-000`
- `new forbidden data→ui import`
- `obsolete baseline entry`
- `GradleNoModuleCycles` … `cycle:`
- `GradleForbiddenModuleEdges` … `source=:feature-a11y target=:app`
- `KonsistNoDomainImportsAndroid` … `domain imports Android` / or production `INACTIVE: no domain`

Unit tests that exercise these fixtures:

```bash
./gradlew :architecture-fitness:test
```
