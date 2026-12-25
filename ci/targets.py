"""Resolve all configured mixin targets in the Sodium + Iris test instance."""
from pathlib import Path
import json
import re

targets = set()
for config in sorted(Path("src/main/resources").glob("*.voxy.mixins.json")):
    info = json.loads(config.read_bytes())
    for name in info.get("client", []) + info.get("mixins", []):
        if name.startswith(("chunky.", "flashback.", "nvidium.")):
            continue
        src = Path("src/main/java", (info["package"] + "." + name).replace(".", "/") + ".java").read_text()
        mixin = re.search(r'@Mixin\(([^)]+)\)', src).group(1)
        if 'targets' in mixin:
            target, = re.findall(r'"([^"]+)"', mixin)
        else:
            simple, = re.findall(r'(\w+)\.class', mixin)
            target, = re.findall(r'^import ([\w.]+\.' + simple + r');', src, re.M)
        targets.add(target)
assert targets
print(*sorted(targets), sep="\n")
