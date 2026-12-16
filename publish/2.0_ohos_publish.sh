#!/bin/sh
set -eu

SCRIPT_DIR="$(CDPATH= cd "$(dirname "$0")" && pwd)"
PROJECT_ROOT="$(CDPATH= cd "$SCRIPT_DIR/.." && pwd)"
CONFIG_FILE="publish/compatible/2.0_ohos.yaml"
SETTINGS_FILE="settings.2.0.ohos.gradle.kts"
export KUIKLY_AGP_VERSION="7.4.2"
export KUIKLY_KOTLIN_VERSION="${KUIKLY_KOTLIN_VERSION:-2.0.21-KBA-010}"

. "$SCRIPT_DIR/publish_common.sh"
