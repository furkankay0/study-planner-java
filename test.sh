#!/usr/bin/env bash
# End-to-end smoke and regression tests (no external dependencies).
set -euo pipefail
cd "$(dirname "$0")"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
db="$work/tasks.tsv"
run() { java StudyPlanner.java --file "$db" "$@"; }
contains() {
    if ! grep -Fq -- "$2" <<< "$1"; then
        printf 'Expected "%s" in:\n%s\n' "$2" "$1" >&2
        exit 1
    fi
}
fails() {
    if run "$@" > "$work/error.log" 2>&1; then
        printf 'Expected command to fail: %s\n' "$*" >&2
        exit 1
    fi
    contains "$(cat "$work/error.log")" "Error:"
}

# Empty state, unique IDs, Unicode text and deadline ordering.
contains "$(run list)" "No matching tasks."
contains "$(run add Java 'Review collections' 2099-01-03 90)" "Added #1"
contains "$(run add Datenbanken 'Übungsblatt lösen' 2099-01-02 45)" "Added #2"
contains "$(run add Mathe 'Repeat proof' 2000-01-01 30)" "Added #3"
listing="$(run list)"
contains "$listing" "Übungsblatt lösen"
contains "$listing" "overdue"
first="$(sed -n '2p' <<< "$listing")"
contains "$first" "#3"
second="$(sed -n '3p' <<< "$listing")"
contains "$second" "#2"
contains "$(run summary)" "Remaining estimate: 165 min"
contains "$(run summary)" "Overdue: 1"

# Data survives separate process invocations; completion is idempotent.
contains "$(run complete 2)" "Completed #2"
contains "$(run complete 2)" "already completed"
contains "$(run list done)" "Übungsblatt lösen"
if run list open | grep -Fq 'Übungsblatt lösen'; then
    echo "Completed task appeared in open list" >&2; exit 1
fi
contains "$(run list all)" "Übungsblatt lösen"
contains "$(run summary)" "Completed: 1"
contains "$(run summary)" "Remaining estimate: 120 min"

# Bad input must not change existing records.
cp "$db" "$work/before.tsv"
fails add Java Test 2027-02-29 30
fails add Java Test 2027-01-01 0
fails add Java Test 2027-01-01 1441
fails add "" Test 2027-01-01 30
fails add Java $'not\tvalid' 2027-01-01 30
fails complete 999
fails list wrong
cmp "$db" "$work/before.tsv"

# A corrupt file must never be silently reset by a write command.
printf 'study-planner-v1\nbad\trow\n' > "$db"
cp "$db" "$work/before.tsv"
fails add Java Test 2099-01-01 30
cmp "$db" "$work/before.tsv"

echo "All study planner tests passed."
