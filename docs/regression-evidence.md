# Domain and device evidence

From a clean checkout with JDK 17 and Android SDK 35, run

```sh
./gradlew :core-domain:koverXmlReport :core-domain:koverHtmlReport
python3 scripts/regression_evidence.py coverage core-domain/build/reports/kover/domain.xml scopes.json
python3 -B scripts/test_regression_evidence.py
```

Open the domain-coverage artifact at html/index.html and inspect domain.xml and scopes.json.
The policies share vox.domain. Report ActionSafety and ConsentSession separately from
PlanExecution using exact class names. Generated factory, injection and Hilt bindings
are excluded from the raw reports. The negative fixture reports ActionSafety 0/1
even with a large covered factory. Missing policies fail. Before the new routing tests,
ActionSafety.kt lines 15, 16 and 40 each missed one branch. PlanExecution.kt still
reports the START arm after the early START return.

Use a disposable, freshly provisioned API 35 x86_64 emulator without user data.

```sh
./gradlew :app:connectedDebugAndroidTest -PvoxDeviceTest=true -Pandroid.testInstrumentationRunnerArguments.class=ru.vox.assistant.DeviceRegressionTest
python3 scripts/regression_evidence.py device app/build/outputs/androidTest-results/connected device.json --outcome success
```

Pass success only after a completed Gradle run. Substitute failure to simulate
a disconnect even after XML was written. Expect a nonzero exit and incomplete
device.json. Missing and skipped tests also fail. The emulator build omits native
speech binaries. Service callbacks use fake actions. Physical TalkBack and real
speech checks require separate device review.
