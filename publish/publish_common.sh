set -eu

cd "$PROJECT_ROOT"
MODULE=${1:-all}
PUBLISH_TASK=${2:-publishToMavenLocal}
if [ "$#" -gt 0 ]; then shift; fi
if [ "$#" -gt 0 ]; then shift; fi

export KUIKLY_USE_SOURCE=false
export A2UI_USE_SOURCE=true
export KUIKLY_MAVEN_CHANNEL=${KUIKLY_MAVEN_CHANNEL:-open}

case "$KUIKLY_MAVEN_CHANNEL" in
    open|internal) ;;
    *) echo "Invalid KUIKLY_MAVEN_CHANNEL: $KUIKLY_MAVEN_CHANNEL" >&2; exit 1 ;;
esac
case "$MODULE" in
    all) set -- ":a2ui:$PUBLISH_TASK" ":a2ui-compose:$PUBLISH_TASK" ":a2ui-render-android:$PUBLISH_TASK" "$@" ;;
    a2ui|a2ui-compose|a2ui-render-android) set -- ":$MODULE:$PUBLISH_TASK" "$@" ;;
    *) echo "Unknown publication module: $MODULE" >&2; exit 1 ;;
esac

if [ -e "gradle/wrapper/gradle-wrapper.properties.bak" ]; then
    echo "Existing Gradle Wrapper backup found; restore it before publishing." >&2
    exit 1
fi

restore_compatibility() {
    result=$?
    trap - 0 INT TERM
    if ! java publish/FileReplacer.java restore "$CONFIG_FILE"; then
        echo "Failed to restore compatibility files." >&2
        if [ "$result" -eq 0 ]; then result=1; fi
    fi
    exit "$result"
}
trap restore_compatibility 0
trap 'exit 130' INT
trap 'exit 143' TERM

java -version
printf '[A2UI] channel=%s, module=%s, task=%s, kotlin=%s\n' \
    "$KUIKLY_MAVEN_CHANNEL" "$MODULE" "$PUBLISH_TASK" "$KUIKLY_KOTLIN_VERSION"
java publish/FileReplacer.java replace "$CONFIG_FILE"
./gradlew -c "$SETTINGS_FILE" "$@" --stacktrace \
    "-Pkuikly.maven.channel=$KUIKLY_MAVEN_CHANNEL" \
    -Pkuikly.useSource=false -Pa2ui.useSource=true
