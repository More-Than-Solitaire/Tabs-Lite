"""Print the UDID of the newest available iPhone simulator (an iPhone 16 if there is one).
Reads `xcrun simctl list devices available -j` on stdin."""
import json
import re
import sys

devices = json.load(sys.stdin)["devices"]
best = None
for runtime, items in devices.items():
    match = re.search(r"iOS-(\d+)-(\d+)", runtime)
    if not match:
        continue
    version = (int(match.group(1)), int(match.group(2)))
    for device in items:
        if not device.get("isAvailable", True) or not device["name"].startswith("iPhone"):
            continue
        rank = (version, device["name"] == "iPhone 16", "Pro" not in device["name"])
        if best is None or rank > best[0]:
            best = (rank, device["udid"], device["name"], runtime)
if best is None:
    sys.exit("No iPhone simulator available")
print(best[1])
print(f"{best[2]} ({best[3]})", file=sys.stderr)
