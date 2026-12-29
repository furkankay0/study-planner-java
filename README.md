# Study Planner CLI

A local-first command-line study planner written in Java 17. It turns course assignments and revision goals into a deadline-ordered task list without an external database or dependencies.

**Portfolio learning demo:** the initial code and documentation were created with AI assistance as a starting point for studying Java, then tested through the command line. The application uses fictional examples, not personal student records.

## Features

- Add tasks by course, title, due date and estimated minutes.
- View open, completed or all tasks in chronological order.
- See overdue tasks, the next deadline and remaining estimated workload.
- Mark tasks completed and keep them saved between runs.
- Validate dates, durations and text; reject malformed storage rather than silently destroying it.

## Quick start

Requirements: Java 17 or newer. From this repository's directory, run the following in a terminal:

    java StudyPlanner.java help
    java StudyPlanner.java add Java "Review collections" 2099-01-03 90
    java StudyPlanner.java add Databases "Practice JOIN queries" 2099-01-02 45
    java StudyPlanner.java list
    java StudyPlanner.java complete 2
    java StudyPlanner.java summary

Example summary after the commands above:

    Tasks: 2
    Completed: 1
    Open: 1
    Overdue: 0
    Remaining estimate: 90 min
    Next deadline: #1 Review collections (2099-01-03)

Dates in the example are deliberately in the future. For real use, enter your own YYYY-MM-DD deadlines.

Tasks are stored locally at data/tasks.tsv, which is excluded from Git. To use a different file, specify it before the command:

    java StudyPlanner.java --file demo.tsv list all

## Design

| Area | Approach |
|---|---|
| Data model | Immutable Java record representing a task |
| Sorting / filtering | Comparator and Java Streams |
| Persistence | Versioned UTF-8 TSV file, replaced through a temporary file |
| Validation | Java LocalDate and explicit checks for fields, IDs and status |
| Testing | Isolated command-line integration tests |

Data files are intended for a single local user; simultaneous write processes are not supported. An atomic replace is used where the filesystem supports it.

## Tests

Run on macOS, Linux or Git Bash:

    bash test.sh

Tests check empty state, unique IDs, Unicode, deadline order, overdue detection, saved state, idempotent completion, summaries, invalid arguments and protection against malformed data. Tests write only to a temporary directory, not your personal planner.

## Possible next steps

- Add edit and archive commands.
- Add a weekly workload report grouped by course.
- Separate command handlers from storage into independently testable classes.
- Explore a JavaFX UI or a REST API.
