"""Print the UDID of the newest available iPhone simulator (an iPhone 17 if there is one), or with `ipad`,
of the newest iPad (an 11-inch iPad Air if there is one, else a full-size iPad rather than a mini), or with `appletv`,
of the newest Apple TV.
With an iOS version after the family, only simulators of that version count.
Reads `xcrun simctl list devices available -j` on stdin.
  xcrun simctl list devices available -j | python3 pick-simulator.py [iphone|ipad|appletv] [26.2]"""
import json
import re
import sys

family = sys.argv[1].lower() if len(sys.argv) > 1 else "iphone"
if family not in ("iphone", "ipad", "appletv"):
    sys.exit(f"Unknown device family {family!r}: use iphone, ipad or appletv")
only_version = tuple(int(part) for part in sys.argv[2].split(".")) if len(sys.argv) > 2 else None
prefix = {"iphone": "iPhone", "ipad": "iPad", "appletv": "Apple TV"}[family]
system = "tvOS" if family == "appletv" else "iOS"


def preference(name):
    """Higher is better, among simulators of the same iOS version"""
    if family == "iphone":
        return (name == "iPhone 17", "Pro" not in name)
    # a common, mid-sized iPad: an iPad Air 11-inch, then any non-Pro full-size iPad
    return (name.startswith("iPad Air 11-inch"), "mini" not in name, "Pro" not in name)


devices = json.load(sys.stdin)["devices"]
best = None
for runtime, items in devices.items():
    match = re.search(system + r"-(\d+)-(\d+)", runtime)
    if not match:
        continue
    version = (int(match.group(1)), int(match.group(2)))
    if only_version and version != only_version:
        continue
    for device in items:
        if not device.get("isAvailable", True) or not device["name"].startswith(prefix):
            continue
        rank = (version, preference(device["name"]))
        if best is None or rank > best[0]:
            best = (rank, device["udid"], device["name"], runtime)
if best is None:
    sys.exit(f"No {prefix} simulator available" + (f" with {system} {sys.argv[2]}" if only_version else ""))
print(best[1])
print(f"{best[2]} ({best[3]})", file=sys.stderr)
