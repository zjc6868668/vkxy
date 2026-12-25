#!/usr/bin/env bash
set -euo pipefail
mkdir -p logs delivery
exec > >(tee logs/build.log) 2>&1
echo "Commit: $GITHUB_SHA"
java -version
./gradlew --no-daemon --console=plain --stacktrace --continue -PincludeOtherArchs=true inspectRenderApi build runShaderTest smokeMod
shopt -s nullglob
jars=(build/libs/*.jar)
if (( ${#jars[@]} != 1 )); then
    echo "Expected one production jar, got ${#jars[@]}"
    exit 1
fi
jar=vkxy-mc26.4-vulkan-macos.jar
cp "${jars[0]}" "$jar"
python3 ci/verify.py "$jar"
sha256sum "$jar" | tee logs/SHA256SUMS
# Public forks must not expose a downloadable plaintext build.
openssl cms -encrypt -binary -aes-256-cbc -in "$jar" -outform DER -out "delivery/$jar.cms" ci/recipient.pem
# Record launcher-provided renderer libraries from Loom's Mojang version metadata.
python3 - <<'PY'
from pathlib import Path
import os, json
root = Path(os.environ.get("GRADLE_USER_HOME", Path.home()/".gradle"))/"caches/fabric-loom"
for f in root.rglob("*.json"):
    if '26.4' not in str(f): continue
    meta = json.loads(f.read_bytes())
    if isinstance(meta, dict) and meta.get("id") == "26.4" and "libraries" in meta:
        print("Game JVM", meta.get("javaVersion"))
        for lib in meta["libraries"]:
            name = lib["name"]
            if name.startswith("org.lwjgl:") and name.split(":")[1] in {"lwjgl", "lwjgl-vulkan", "lwjgl-vma", "lwjgl-shaderc"}:
                if "natives" not in name or "macos" in name: print("Game library", name)
        break
PY
