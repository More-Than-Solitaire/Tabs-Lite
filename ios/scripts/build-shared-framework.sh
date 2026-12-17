#!/usr/bin/env bash
# The app targets' pre-build script (project.yml): build the shared Kotlin code as Shared.framework for this Xcode
# build's configuration and SDK. The TabsLite CI scheme builds both apps at once, and they share the framework's
# folder, so the second target waits for the first one's Gradle build (then it has nothing left to do).
set -euo pipefail
cd "$SRCROOT/.."
mkdir -p build
# macOS has no flock command, so perl takes the lock; it's released when perl exits
exec perl -MFcntl=:flock -e '
  open(my $lock, ">", shift) or die "lock: $!";
  flock($lock, LOCK_EX) or die "lock: $!";
  exit(system(@ARGV) == 0 ? 0 : 1);
' build/shared-framework.lock ./gradlew :shared:embedAndSignAppleFrameworkForXcode --console=plain
