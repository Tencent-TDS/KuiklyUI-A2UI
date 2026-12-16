#!/bin/sh
set -eu

file="${1:-build.2.0.ohos.gradle.kts}"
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
    urls[3] = "https://mirrors.tencent.com/repository/maven/kuikly"
}
{
    lines[NR] = $0
    if (!done) {
        if (!in_projects && /^[[:space:]]*allprojects[[:space:]]*\{/) {
            in_projects = 1
            projects_depth = 0
        }
        if (in_projects) {
            if (!in_repo && projects_depth == 1 && /^[[:space:]]*repositories[[:space:]]*\{/) {
                in_repo = 1
                repo_depth = 0
                repo_start = NR
                match($0, /^[[:space:]]*/)
                indent = substr($0, 1, RLENGTH) "    "
            }
            if (in_repo) {
                repo_depth += brace_delta($0)
                if (repo_depth == 0) {
                    repo_end = NR
                    in_repo = 0
                    done = 1
                }
            }
            projects_depth += brace_delta($0)
            if (projects_depth == 0) in_projects = 0
        }
    }
}
END {
    if (!done) {
        print "Cannot find a complete allprojects.repositories block" > "/dev/stderr"
        exit 1
    }
    for (n = repo_start + 1; n < repo_end; n++) {
        line = lines[n]
        if (line ~ /^[[:space:]]*\/\//) continue
        for (i = 1; i <= 3; i++) {
            if (index(line, "\"" urls[i] "\"")) seen[i] = 1
        }
    }
    for (i = 1; i <= 3; i++) {
        if (!seen[i]) missing++
    }
    for (n = 1; n <= NR; n++) {
        print lines[n]
        if (n == repo_start && missing) {
            print indent "if (MavenChannel.isInternal(project)) {"
            for (i = 1; i <= 3; i++) {
                if (!seen[i]) {
                    print indent "    maven {"
                    print indent "        url = uri(\"" urls[i] "\")"
                    print indent "    }"
                }
            }
            print indent "}"
        }
    }
}
' "$file" > "$tmp"

mv "$tmp" "$file"
printf 'Updated dependency repositories: %s\n' "$file"
