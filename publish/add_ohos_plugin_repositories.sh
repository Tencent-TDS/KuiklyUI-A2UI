#!/bin/sh
set -eu

file="${1:-settings.2.0.ohos.gradle.kts}"
[ -f "$file" ] || { printf 'File not found: %s\n' "$file" >&2; exit 1; }

tmp="$(mktemp "${file}.XXXXXX")"
trap 'rm -f "$tmp"' 0
trap 'exit 1' HUP INT TERM
cp -p "$file" "$tmp"

awk '
function brace_delta(line, opens, closes) {
    gsub(/"([^"\\]|\\.)*"/, "", line)
    sub(/\/\/.*/, "", line)
    opens = gsub(/\{/, "", line)
    closes = gsub(/\}/, "", line)
    return opens - closes
}
BEGIN {
    urls[1] = "https://mirrors.tencent.com/repository/maven/tencentvideo"
    urls[2] = "https://mirrors.tencent.com/repository/maven/tmm-snapshot"
}
/^[[:space:]]*pluginManagement[[:space:]]*\{/ && !done {
    plugin = 1
    plugin_depth = 0
}
{
    if (plugin) {
        if (!repo && plugin_depth == 1 && /^[[:space:]]*repositories[[:space:]]*\{/) {
            repo = 1
            repo_depth = 0
            match($0, /^[[:space:]]*/)
            indent = substr($0, 1, RLENGTH) "    "
        }
        if (repo) {
            line = $0
            if (line ~ /^[[:space:]]*\/\//) line = ""
            sub(/[[:space:]]+\/\/.*/, "", line)
            for (i = 1; i <= 2; i++) {
                if (index(line, "\"" urls[i] "\"") || index(line, "\"" urls[i] "/\"")) seen[i] = 1
            }
            repo_depth += brace_delta($0)
            if (repo_depth == 0) {
                for (i = 1; i <= 2; i++) {
                    if (!seen[i]) {
                        print indent "maven {"
                        print indent "    url = uri(\"" urls[i] "\")"
                        print indent "}"
                    }
                }
                repo = 0
                done = 1
            }
        }
        plugin_depth += brace_delta($0)
        if (plugin_depth == 0) plugin = 0
    }
    print
}
END {
    if (!done) {
        print "Cannot find a complete pluginManagement.repositories block" > "/dev/stderr"
        exit 1
    }
}
' "$file" > "$tmp"

mv "$tmp" "$file"
printf 'Updated plugin repositories: %s\n' "$file"
