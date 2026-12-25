#!/usr/bin/env bash
set -euo pipefail
mkdir -p logs
exec > >(tee logs/smoke.log) 2>&1
sudo apt-get update -qq
sudo apt-get install -y -qq xvfb xauth mesa-vulkan-drivers vulkan-tools
export XDG_RUNTIME_DIR="$(mktemp -d)"
export SDL_AUDIODRIVER=dummy
export ALSOFT_DRIVERS=null
xvfb-run -a vulkaninfo --summary
# Keep launch verification separate from package verification. A timeout is not a pass.
timeout --kill-after=10s 240s xvfb-run -a -s "-screen 0 1280x720x24" ./gradlew --no-daemon --stacktrace --console=plain runClient -PvkxySmoke=true
grep -F 'VKXY_SMOKE_CLIENT_STARTED' run/logs/latest.log
grep -F 'VKXY_SMOKE_PIPELINES_CREATED' run/logs/latest.log
grep -F 'Initialized Vulkan backend via VulkanBridge' run/logs/latest.log
