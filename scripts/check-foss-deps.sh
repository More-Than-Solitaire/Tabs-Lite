#!/usr/bin/env bash
# Fails if the foss flavor's release build depends on any non-free Google or Sentry library:
# Firebase, Google Play services and the other Play libraries (com.google.android.play), Google
# sign-in (com.google.android.libraries.identity), Play Billing or Sentry. F-Droid builds the foss
# flavor and rejects builds that contain them. Run it from anywhere in the repository:
#
#   scripts/check-foss-deps.sh
#
# CI runs it in the build job (.github/workflows/ci.yml).
set -euo pipefail

cd "$(dirname "$0")/.."

forbidden='com\.google\.firebase|com\.google\.android\.gms|com\.google\.android\.libraries|com\.google\.android\.play|io\.sentry|com\.android\.billingclient'

deps="$(./gradlew -q :app:dependencies --configuration fossReleaseRuntimeClasspath)"

if [ -z "$deps" ] || ! grep -q -- '--- ' <<<"$deps"; then
    echo "Couldn't list the foss release dependencies:" >&2
    echo "$deps" >&2
    exit 1
fi

if found="$(grep -E "$forbidden" <<<"$deps")"; then
    echo "The foss flavor depends on non-free libraries:" >&2
    echo "$found" >&2
    exit 1
fi

echo "The foss release build has no Firebase, Google Play services or Play libraries, Google sign-in, Play Billing or Sentry dependencies."
