#!/usr/bin/env bash
# The app targets' pre-build script (project.yml): build the shared Kotlin code as Shared.framework for this Xcode
# build's configuration and SDK. The TabsLite CI scheme builds both apps at once, and they share the framework's
# folder, so the second target waits for the first one's Gradle build (then it has nothing left to do).
# TABSLITE_BUILT_FRAMEWORK, a build setting only CI gives (ios.yml), names the framework it has just built, like
# "Debug-iphonesimulator". A build of just that uses it as it is: even with nothing to do, Gradle took 10 s per app.
set -euo pipefail
cd "$SRCROOT/.."

if [ "${TABSLITE_BUILT_FRAMEWORK:-}" = "Debug-iphonesimulator" ] && [ "$CONFIGURATION-$PLATFORM_NAME" = "Debug-iphonesimulator" ]; then
  built="$PWD/apple/build/bin/iosSimulatorArm64/debugFramework/Shared.framework"
  test -d "$built" || { echo "error: TABSLITE_BUILT_FRAMEWORK is set, but there's no $built"; exit 1; }
  # where FRAMEWORK_SEARCH_PATHS looks, and Gradle would link it
  folder="apple/build/xcode-frameworks/$CONFIGURATION/$SDK_NAME"
  mkdir -p "$folder"
  ln -sfn "$built" "$folder/Shared.framework"
  echo "Using the Shared.framework that's already built"
  exit 0
fi

mkdir -p build
# macOS has no flock command, so perl takes the lock; it's released when perl exits
exec perl -MFcntl=:flock -e '
  open(my $lock, ">", shift) or die "lock: $!";
  flock($lock, LOCK_EX) or die "lock: $!";
  exit(system(@ARGV) == 0 ? 0 : 1);
' build/shared-framework.lock ./gradlew :apple:embedAndSignAppleFrameworkForXcode --console=plain
