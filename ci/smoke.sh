#!/usr/bin/env bash
set -euo pipefail
mkdir -p logs
exec > >(tee logs/smoke.log) 2>&1
# The simulator needs only Ubuntu packages. Do not wait on unrelated runner repositories.
apt_options=(-o Acquire::Retries=2 -o Acquire::http::Timeout=15 -o Acquire::https::Timeout=15)
if [[ -s /etc/apt/sources.list.d/ubuntu.sources ]]; then
    apt_options+=(-o Dir::Etc::sourcelist=/etc/apt/sources.list.d/ubuntu.sources -o Dir::Etc::sourceparts=-)
fi
echo "Refreshing Ubuntu indexes for Mesa and Xvfb"
sudo timeout -k 15s 120s apt-get "${apt_options[@]}" update
echo "Installing software Vulkan and virtual display"
sudo timeout -k 15s 180s apt-get "${apt_options[@]}" install -y --no-install-recommends xvfb xauth mesa-vulkan-drivers vulkan-tools flite1-dev
echo "Starting Vulkan client check"
java -version
export XDG_RUNTIME_DIR="$(mktemp -d)"
export SDL_AUDIODRIVER=dummy
export ALSOFT_DRIVERS=null
xvfb-run -a vulkaninfo --summary
# Isolate the installed JAR from Loom's development outputs on this disposable runner.
test "${GITHUB_ACTIONS:-}" = true
mkdir -p run/mods
cp vkxy-mc26.4-vulkan-macos.jar build/smoke/vkxy-probe.jar run/mods/
python3 ci/targets.py > run/targets.txt
mv build/classes/java/main "$XDG_RUNTIME_DIR/classes"
mv build/resources/main "$XDG_RUNTIME_DIR/resources"
restore_outputs() {
    mv "$XDG_RUNTIME_DIR/classes" build/classes/java/main
    mv "$XDG_RUNTIME_DIR/resources" build/resources/main
    # Only publish the crash header and frames, never environment or process memory.
    for report in run/hs_err_pid*.log; do
        if [[ -f "$report" ]]; then
            sed -n '1,15p; /Native frames:/,/^$/p; /Java frames:/,/^$/p' "$report" >> logs/native-crash.txt
        fi
    done
}
trap restore_outputs EXIT
timeout --kill-after=10s 240s xvfb-run -a -s "-screen 0 1280x720x24" ./gradlew --no-daemon --stacktrace --console=plain runClient -PvkxySmoke=true -x compileJava -x processResources
grep -F 'VulkanBridge released transient pools and fences' run/logs/latest.log
grep -F 'VKXY_SMOKE_CLIENT_STARTED Java 25' run/logs/latest.log
grep -F 'VKXY_SMOKE_PIPELINES_CREATED' run/logs/latest.log
grep -F 'Initialized Vulkan backend via VulkanBridge' run/logs/latest.log
grep -F 'VKXY_SMOKE_JAR_TARGETS' run/logs/latest.log
grep -F 'VKXY_SMOKE_STORAGE' run/logs/latest.log
grep -F 'VKXY_SMOKE_MODEL_IDS_OK 65536' run/logs/latest.log
grep -F 'VKXY_SMOKE_READBACK_OK' run/logs/latest.log
sha256sum --check logs/SHA256SUMS
cmp vkxy-mc26.4-vulkan-macos.jar run/mods/vkxy-mc26.4-vulkan-macos.jar
