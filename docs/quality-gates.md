# Stage 7 review

Use a clean checkout, JDK 17 and Android SDK 35. Fetch the PR base before comparison.

```sh
./gradlew :core-domain:koverXmlReport :core-domain:koverHtmlReport
python3 -B scripts/quality_gate.py --base origin/main --report core-domain/build/reports/kover/domain.xml
python3 -B scripts/test_quality_gate.py
python3 -B scripts/test_check_cold_start.py
./gradlew checkArchitectureFitness kotlinQualityCheck :app:releaseE2eSmokeTest
```

PR checks compare baseline entries against the base SHA, including replacements
and duplicates. Adding a Detekt, ktlint or architecture exception fails with the file
and rule. Remove the violation or pursue a separate policy review. The Kover floors
are the observed branch ratios from #105, 12/12 for ActionSafety, 6/6 for
ConsentSession and 20/21 for PlanExecution. A missing XML file fails. A simulated
12/13 ActionSafety report identifies the policy and the domain-coverage artifact.

## Startup review

Both PR and release call startup.yml. The release job waits for it and keeps its
own signing inputs and E2E smoke gate. The measurement job has read-only access
and uses a debug-signed, non-debuggable, profileable build without ARM speech binaries.
It measures launcher time to initial display, not microphone readiness.

Run bash scripts/run_cold_start.sh with one fresh Pixel 6 AVD as configured in
startup.yml (API 35, google_apis, x86_64, two cores, 2048 MB RAM, no snapshots,
animations disabled, ubuntu-24.04). Each run measures ten cold starts without
precompilation. Inspect cold-start-evidence for profile.json, summary.json and
raw AndroidX reports. Missing or invalid data triggers one fresh attempt.
A second inconclusive run blocks promotion. The synthetic tests include an
over-budget median followed by another over-budget median and expect blocked.

Initially config/performance/cold-start.json is in calibration mode. Collect
several comparable CI medians on the same image and review their dispersion.
In a reviewed change, set mode to enforce, fingerprint to the exact reported
image and medianBudgetMs to the agreed limit. Until then valid measurements
are recorded without enforcing a latency threshold. A changed image requires
recalibration. Never substitute sample test numbers for device measurements.
