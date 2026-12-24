#!/bin/bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
cd "$SCRIPT_DIR"

command -v xcodegen >/dev/null || { echo "XcodeGen is required"; exit 1; }
command -v pod >/dev/null || { echo "CocoaPods is required"; exit 1; }
source "$REPO_ROOT/scripts/lib/kuikly-mode.sh"
if kuikly_use_source; then
    bash "$REPO_ROOT/scripts/link-kuikly.sh"
fi
"$REPO_ROOT/gradlew" -p "$REPO_ROOT" :demo:generateDummyFramework
bash "$REPO_ROOT/sync_demo_assets.sh" ios
xcodegen generate
pod install

echo "Open A2UIComposeApp.xcworkspace in Xcode to build and run."
