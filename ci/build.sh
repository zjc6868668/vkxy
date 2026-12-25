#!/usr/bin/env bash
set -euo pipefail
mkdir -p logs delivery
exec > >(tee logs/build.log) 2>&1
echo "Commit: $GITHUB_SHA"
java -version
./gradlew --no-daemon --console=plain --stacktrace --continue -PincludeOtherArchs=true inspectRenderApi build runShaderTest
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
