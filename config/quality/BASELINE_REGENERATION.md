# Baseline regeneration

Normal checks **never** regenerate baselines:

- `./gradlew kotlinQualityCheck` / `detekt` / `ktlintCheck`
- CI job `Kotlin quality ratchet`

To refresh inventoried findings after deliberate cleanups or tool upgrades:

```bash
./gradlew generateKotlinQualityBaselines
```

Review the diff of `config/detekt/baselines/*.xml` and `config/ktlint/baselines/*.xml`.
Baseline growth must be visible and justified in the pull request. Prefer shrinking
baselines when fixing legacy findings; do not mass-reformat production sources.
