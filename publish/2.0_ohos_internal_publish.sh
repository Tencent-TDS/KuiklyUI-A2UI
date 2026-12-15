#!/bin/sh
set -eu

SCRIPT_DIR="$(CDPATH= cd "$(dirname "$0")" && pwd)"
export KUIKLY_MAVEN_CHANNEL=internal
TASK=publishAllPublicationsToKuiklyInternalRepository
if [ "$#" -lt 2 ]; then
    exec sh "$SCRIPT_DIR/2.0_ohos_publish.sh" "${1:-all}" "$TASK"
fi
case "$2" in
    "$TASK"|publishToMavenLocal) ;;
    *) echo "Internal publication only supports $TASK or publishToMavenLocal" >&2; exit 1 ;;
esac
exec sh "$SCRIPT_DIR/2.0_ohos_publish.sh" "$@"
