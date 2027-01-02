#!/usr/bin/env bash
# Run only on a fresh CI emulator. Keep failed partial output out of the parser.
set -euo pipefail
out=build/cold-start
mkdir -p "$out"
printf '{"api":%s,"abi":"%s","device":"pixel_6","target":"google_apis","runner":"ubuntu-24.04"}\n' \
  "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" \
  "$(adb shell getprop ro.product.cpu.abi | tr -d '\r')" > "$out/profile.json"
output=macrobenchmark/build/outputs/connected_android_test_additional_output
measure() {
  local name=$1
  local target="$out/$1"
  mkdir "$target"
  if ! ./gradlew :macrobenchmark:connectedBenchmarkAndroidTest --stacktrace; then
    target="$out/$name-partial"
    mkdir "$target"
  fi
  if [[ -d "$output" ]]; then
    mv "$output" "$target/raw"
  fi
}
measure first
gate=(python3 scripts/check_cold_start.py --profile "$out/profile.json" --run "$out/first")
status=0
"${gate[@]}" --output "$out/summary.json" || status=$?
if [[ "$status" == 2 ]]; then
  mv "$out/summary.json" "$out/first-decision.json"
  measure retry
  "${gate[@]}" --retry "$out/retry" --output "$out/summary.json"
else
  exit "$status"
fi
