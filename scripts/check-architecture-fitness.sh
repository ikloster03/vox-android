#!/usr/bin/env bash
# Architecture dependency fitness gate (Konsist + Gradle module graph).
#
# Usage:
#   ./scripts/check-architecture-fitness.sh
#
# Expected: exit 0 on a clean checkout with the reviewed data→ui baseline.
# Fixtures and expected diagnostics: docs/architecture/fixtures/fitness/README.md
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
exec ./gradlew --no-daemon checkArchitectureFitness
