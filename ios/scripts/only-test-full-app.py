#!/usr/bin/env python3
"""Takes the free app out of the apps an .xctestrun file installs for its tests.

Both editions have the same bundle ID, so installing the free one replaces the full one, which the UI tests are for.
  ios/scripts/only-test-full-app.py <path to the .xctestrun file>
"""
import plistlib
import sys

FREE_APP = "/TabsLiteFree.app"


def without_free_app(value):
    """`value` without the paths in or of the free app, and how many were left out"""
    if isinstance(value, dict):
        pairs = {key: without_free_app(item) for key, item in value.items()}
        return {key: item for key, (item, _) in pairs.items()}, sum(count for _, count in pairs.values())
    if isinstance(value, list):
        kept = [item for item in value if not (isinstance(item, str) and FREE_APP in item)]
        results = [without_free_app(item) for item in kept]
        return [item for item, _ in results], len(value) - len(kept) + sum(count for _, count in results)
    return value, 0


def main():
    path = sys.argv[1]
    with open(path, "rb") as file:
        contents = plistlib.load(file)
    contents, removed = without_free_app(contents)
    # none means Xcode's format changed (or the free app isn't built), so this may no longer do its job
    if removed == 0:
        sys.exit(f"::error::Found no free app to leave out in {path}")
    with open(path, "wb") as file:
        plistlib.dump(contents, file)
    print(f"Left the free app out of {path} ({removed} paths)")


if __name__ == "__main__":
    main()
