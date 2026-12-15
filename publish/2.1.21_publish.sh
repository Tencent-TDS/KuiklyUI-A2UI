#!/bin/sh
set -eu

SCRIPT_DIR="$(CDPATH= cd "$(dirname "$0")" && pwd)"
PROJECT_ROOT="$(CDPATH= cd "$SCRIPT_DIR/.." && pwd)"
CONFIG_FILE="publish/compatible/2.1.21.yaml"
SETTINGS_FILE="settings.2.1.21.gradle.kts"
export KUIKLY_AGP_VERSION="7.4.2"
export KUIKLY_KOTLIN_VERSION="2.1.21"

. "$SCRIPT_DIR/publish_common.sh"
