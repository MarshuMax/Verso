#!/usr/bin/env bash
# Checks that the modules that move into verso-core have no edges back into
# the Kindle app (its own Store in app_store and its sleep module included),
# call none of its Store's own services (updates, Wi-Fi), and keep no Kindle
# message lookups; gfx, reader and guide are matched too until Phase 8 moves
# the core and the last of their shared parts:
#
#   scripts/check-core-edges.sh [SOURCE_ROOT]
#
# SOURCE_ROOT defaults to crates/verso/src; Phase 8 points it at
# crates/verso-core/src. Module paths are relative to SOURCE_ROOT.
#
# Reports every hit as file:line: text and the count at the end; exits 1 when
# there is a hit, 0 when none. Test code is included: it moves with the code.
set -euo pipefail

cd "$(dirname "$0")/.."

SOURCE_ROOT="${1:-crates/verso/src}"
# Modules that move to verso-core, with their <name>.rs file or folder.
MODULES=(document library annotations store stats koreader sync dictionary opds online)
# Parts of those modules that stay in the Kindle app.
STAYS=(document/prelayout library/sleep library/discovery)

files=()
for module in "${MODULES[@]}"; do
    if [ -f "$SOURCE_ROOT/$module.rs" ]; then
        files+=("$SOURCE_ROOT/$module.rs")
    fi
    [ -d "$SOURCE_ROOT/$module" ] || continue
    while IFS= read -r file; do
        rel="${file#"$SOURCE_ROOT/"}"
        stays=0
        for stay in "${STAYS[@]}"; do
            if [ "$rel" = "$stay.rs" ] || [ "${rel#"$stay/"}" != "$rel" ]; then
                stays=1
                break
            fi
        done
        [ "$stays" -eq 0 ] && files+=("$file")
    done < <(find "$SOURCE_ROOT/$module" -type f -name '*.rs' | sort)
done

if [ "${#files[@]}" -eq 0 ]; then
    echo "0 edges"
    exit 0
fi

awk '
# Whether line has an app module as a crate:: path.
function app_edges(line) {
    return line ~ /crate[[:space:]]*::[[:space:]]*(platform|screens|ui|app|app_store|update|transfer|calibre|gfx|reader|guide)([^A-Za-z0-9_]|$)/
}
# The app side of the library worker: library/sleep.rs. (thread::sleep( is
# not a path into it.)
function sleep_edge(line) {
    return line ~ /(^|[^A-Za-z0-9_])sleep[[:space:]]*::/ || line ~ /crate::library::sleep([^A-Za-z0-9_]|$)/
}
# Services only the Kindle Store has: its updater and Wi-Fi keeper.
function service_call(line) {
    return line ~ /\.(updates|wifi)[[:space:]]*\(\)/
}
# Whether line, inside a grouped use crate::{...}, names an app module.
function grouped_edges(line,    pos, start, prev, prev2, after, rest) {
    rest = line
    pos = 1
    while (match(rest, /(platform|screens|ui|app|app_store|update|transfer|calibre|gfx|reader|guide)/)) {
        start = pos + RSTART - 1
        prev = start > 1 ? substr(line, start - 1, 1) : ""
        prev2 = start > 2 ? substr(line, start - 2, 2) : ""
        after = start + RLENGTH <= length(line) ? substr(line, start + RLENGTH, 1) : ""
        if (prev !~ /[A-Za-z0-9_]/ && after !~ /[A-Za-z0-9_]/ && prev2 != "::") {
            return 1
        }
        pos = start + RLENGTH
        rest = substr(line, pos)
    }
    return 0
}
# Kindle message lookups: .t(...), .fmt(...), .count(id, ...),
# .keywords(...), and .get(...) on an l10n/L10n receiver.
function l10n_call(line,    s) {
    if (line ~ /\.(t|fmt)[[:space:]]*\(/) {
        return 1
    }
    if (line ~ /\.keywords[[:space:]]*\(/) {
        return 1
    }
    if (line ~ /\.count[[:space:]]*\(/) {
        s = line
        sub(/^.*\.count[[:space:]]*\(/, "", s)
        sub(/^[[:space:]]+/, "", s)
        if (s == "" || substr(s, 1, 1) != ")") {
            return 1
        }
    }
    if (line ~ /\.get[[:space:]]*\(/ && line ~ /(^|[^A-Za-z0-9_])(l10n|L10n)([^A-Za-z0-9_]|$)/) {
        return 1
    }
    return 0
}
function brace_delta(line,    opens, closes, copy) {
    copy = line
    opens = gsub(/\{/, "{", copy)
    copy = line
    closes = gsub(/\}/, "}", copy)
    return opens - closes
}
BEGIN {
    total = 0
    in_group = 0
    depth = 0
}
FNR == 1 {
    in_group = 0
    depth = 0
}
{
    hit = 0
    if (app_edges($0)) {
        hit = 1
    }
    if (service_call($0)) {
        hit = 1
    }
    if (sleep_edge($0)) {
        hit = 1
    }
    if (l10n_call($0)) {
        hit = 1
    }
    if (!in_group && $0 ~ /^[[:space:]]*(pub([[:space:]]*\([^)]*\))?[[:space:]]+)?use[[:space:]]+crate[[:space:]]*::[[:space:]]*\{/) {
        in_group = 1
        depth = 0
    }
    if (in_group) {
        if (grouped_edges($0)) {
            hit = 1
        }
        depth += brace_delta($0)
        if (depth <= 0 && $0 ~ /;/) {
            in_group = 0
            depth = 0
        }
    }
    if (hit) {
        print FILENAME ":" FNR ": " $0
        total++
    }
}
END {
    print total " edges"
    exit (total > 0 ? 1 : 0)
}
' "${files[@]}"
