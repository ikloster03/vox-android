# Architecture fitness fixtures

Deliberate pass/fail inputs for dependency fitness checks (PR #89).
Not part of the production source set.

`:architecture-fitness` is a JVM harness only. It is **excluded** from
positive discovery (the remaining Gradle subprojects are scanned automatically) and is not a `:feature-*` module, so it cannot
trigger `GradleForbiddenModuleEdges`.

## Local command

```bash
# Clean checkout — must exit 0
./scripts/check-architecture-fitness.sh
# equivalent:
./gradlew checkArchitectureFitness
```

## Incremental / stale-run proof (must fail without clean)

Gradle declares inputs so the gate cannot stay UP-TO-DATE after a new forbidden
production import or a new project dependency edge:

- `exportArchitectureModuleGraph` inputs: all `settings.gradle(.kts)` and
  `*/build.gradle(.kts)` scripts. The graph is re-exported on every run to include property-driven edges.
- `:architecture-fitness:test` inputs: baseline JSON, exported module graph,
  and every scanned module's `src/main/{java,kotlin}`

Recorded locally (no clean between green run and inject):

```bash
# 1) Green
./gradlew checkArchitectureFitness   # BUILD SUCCESSFUL

# 2) Forbidden import — inject into a production data file, then:
./gradlew checkArchitectureFitness
# Expect: :architecture-fitness:test EXECUTED (not UP-TO-DATE), BUILD FAILED
# Diagnostic includes: KonsistNoDataImportsPresentation … new forbidden data→ui import
# Revert the inject before committing.

# 3) Forbidden Gradle edge — inject `implementation(project(":app"))` into a
#    feature module build script, then:
./gradlew checkArchitectureFitness
# Expect: :exportArchitectureModuleGraph EXECUTED (not UP-TO-DATE),
#         :architecture-fitness:test FAILED with GradleForbiddenModuleEdges
#         source=:feature-… target=:app
# Revert the inject before committing.
```

## Fixture matrix

| Fixture | Check | Expected |
|---------|-------|----------|
| `mixed/` | Discovery and import rules | scan both Java and Kotlin roots, detect domain by declared package even outside a domain directory |
| `passing/` | `KonsistNoDataImportsPresentation` | exit/assert success (no data→ui imports) |
| `failing-new-data-ui/` | `KonsistNoDataImportsPresentation` | fail: new forbidden import; names source, target, ADR boundary |
| `failing-import-alias/` | `KonsistNoDataImportsPresentation` | fail: alias still counts as presentation FQN |
| `failing-empty-sources/` | `KonsistSourceDiscovery` | discovered=0 diagnostic |
| `failing-module-cycle/graph.edges` | `GradleNoModuleCycles` | fail with `cycle:` detail |
| `failing-feature-to-app/graph.edges` | `GradleForbiddenModuleEdges` | fail `source=:feature-a11y target=:app` |
| `domain-with-android/` | `KonsistNoDomainImportsAndroid` | fail when domain is present |
| `domain-pure/` | `KonsistNoDomainImportsAndroid` | pass when domain active |
| `domain-inactive-marker/` | `KonsistNoDomainImportsAndroid` | sources without a domain report `INACTIVE` explicitly |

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
