import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A dependency-free, local-first study planning command-line application. */
public class StudyPlanner {
    private static final String HEADER = "study-planner-v1";
    private static final Comparator<Task> BY_DEADLINE = Comparator
            .comparing(Task::due).thenComparingInt(Task::id);

    public static void main(String[] args) {
        try {
            run(args);
        } catch (IllegalArgumentException | IOException e) {
            System.err.println("Error: " + e.getMessage());
            System.exit(1);
        }
    }

    private static void run(String[] args) throws IOException {
        int start = 0;
        Path file = Path.of("data", "tasks.tsv");
        if (args.length > 0 && args[0].equals("--file")) {
            if (args.length < 2) throw new IllegalArgumentException("--file requires a path");
            file = Path.of(args[1]);
            start = 2;
        }
        if (args.length == start || args[start].equals("help")) {
            printHelp();
            return;
        }

        String command = args[start];
        int count = args.length - start - 1;
        switch (command) {
            case "add" -> {
                requireCount(count, 4, "add <course> <title> <YYYY-MM-DD> <minutes>");
                // Validate all input before attempting to alter the stored plan.
                String course = cleanText(args[start + 1], "Course", 80);
                String title = cleanText(args[start + 2], "Title", 160);
                LocalDate due = parseDate(args[start + 3]);
                int minutes = parsePositiveInt(args[start + 4], "Minutes");
                if (minutes > 1440) throw new IllegalArgumentException("Minutes must be at most 1440");

                List<Task> tasks = load(file);
                int maxId = tasks.stream().mapToInt(Task::id).max().orElse(0);
                if (maxId == Integer.MAX_VALUE) throw new IllegalArgumentException("ID limit reached");
                Task task = new Task(maxId + 1, course, title, due, minutes, false);
                tasks.add(task);
                save(file, tasks);
                System.out.printf("Added #%d: %s (%s)%n", task.id(), task.title(), task.due());
            }
            case "list" -> {
                if (count > 1) throw new IllegalArgumentException("Usage: list [open|done|all]");
                String filter = count == 0 ? "open" : args[start + 1];
                if (!Set.of("open", "done", "all").contains(filter)) {
                    throw new IllegalArgumentException("Filter must be open, done, or all");
                }
                List<Task> tasks = load(file).stream()
                        .filter(t -> filter.equals("all") || (filter.equals("done") == t.done()))
                        .sorted(BY_DEADLINE).toList();
                printTasks(tasks);
            }
            case "complete" -> {
                requireCount(count, 1, "complete <id>");
                int id = parsePositiveInt(args[start + 1], "ID");
                List<Task> tasks = load(file);
                for (int i = 0; i < tasks.size(); i++) {
                    Task task = tasks.get(i);
                    if (task.id() != id) continue;
                    if (task.done()) {
                        System.out.println("Task #" + id + " is already completed.");
                        return;
                    }
                    tasks.set(i, task.completed());
                    save(file, tasks);
                    System.out.println("Completed #" + id + ": " + task.title());
                    return;
                }
                throw new IllegalArgumentException("No task with ID " + id);
            }
            case "summary" -> {
                requireCount(count, 0, "summary");
                printSummary(load(file), LocalDate.now());
            }
            default -> throw new IllegalArgumentException("Unknown command: " + command + ". Use help.");
        }
    }

    private static void printHelp() {
        System.out.println("""
                Study Planner | Java 17+

                add <course> <title> <YYYY-MM-DD> <minutes>  Schedule a study task
                list [open|done|all]                          List tasks by deadline
                complete <id>                                Mark a task finished
                summary                                      Show progress and workload
                help                                         Print this guide

                Optional: --file <path> before any command (default: data/tasks.tsv)
                """);
    }

    private static void printTasks(List<Task> tasks) {
        if (tasks.isEmpty()) {
            System.out.println("No matching tasks.");
            return;
        }
        LocalDate today = LocalDate.now();
        System.out.printf("%-6s %-12s %-11s %-9s %s%n", "ID", "DUE", "STATUS", "MINUTES", "COURSE / TASK");
        for (Task task : tasks) {
            String status = task.done() ? "done" : task.due().isBefore(today) ? "overdue" : "open";
            System.out.printf("#%-5d %-12s %-11s %-9d %s / %s%n",
                    task.id(), task.due(), status, task.minutes(), task.course(), task.title());
        }
    }

    private static void printSummary(List<Task> tasks, LocalDate today) {
        long done = tasks.stream().filter(Task::done).count();
        long overdue = tasks.stream().filter(t -> !t.done() && t.due().isBefore(today)).count();
        long pendingMinutes = tasks.stream().filter(t -> !t.done()).mapToLong(Task::minutes).sum();
        System.out.println("Tasks: " + tasks.size());
        System.out.println("Completed: " + done);
        System.out.println("Open: " + (tasks.size() - done));
        System.out.println("Overdue: " + overdue);
        System.out.println("Remaining estimate: " + pendingMinutes + " min");
        tasks.stream().filter(t -> !t.done()).min(BY_DEADLINE)
                .ifPresent(t -> System.out.printf("Next deadline: #%d %s (%s)%n",
                        t.id(), t.title(), t.due()));
    }

    private record Task(int id, String course, String title, LocalDate due, int minutes, boolean done) {
        Task completed() { return new Task(id, course, title, due, minutes, true); }

        String toTsv() {
            return String.join("\t", Integer.toString(id), course, title, due.toString(),
                    Integer.toString(minutes), done ? "done" : "open");
        }
    }

    private static List<Task> load(Path file) throws IOException {
        List<Task> tasks = new ArrayList<>();
        if (Files.notExists(file)) return tasks;
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        if (lines.isEmpty() || !lines.get(0).equals(HEADER)) {
            throw new IOException("Unknown or empty task file format: " + file);
        }
        Set<Integer> ids = new HashSet<>();
        for (int i = 1; i < lines.size(); i++) {
            try {
                String[] fields = lines.get(i).split("\t", -1);
                if (fields.length != 6) throw new IllegalArgumentException("Invalid column count");
                int id = parsePositiveInt(fields[0], "ID");
                if (!ids.add(id)) throw new IllegalArgumentException("Duplicate ID");
                String course = cleanText(fields[1], "Course", 80);
                String title = cleanText(fields[2], "Title", 160);
                LocalDate due = parseDate(fields[3]);
                int minutes = parsePositiveInt(fields[4], "Minutes");
                if (minutes > 1440) throw new IllegalArgumentException("Minutes must be at most 1440");
                if (!Set.of("open", "done").contains(fields[5])) {
                    throw new IllegalArgumentException("Invalid status");
                }
                tasks.add(new Task(id, course, title, due, minutes, fields[5].equals("done")));
            } catch (IllegalArgumentException e) {
                throw new IOException("Invalid task record at line " + (i + 1) + ": " + e.getMessage());
            }
        }
        return tasks;
    }

    /** Replace the data file only after the new contents have been written successfully. */
    private static void save(Path file, List<Task> tasks) throws IOException {
        Path target = file.toAbsolutePath().normalize();
        Path directory = target.getParent();
        Files.createDirectories(directory);
        Path temporary = Files.createTempFile(directory, "study-planner-", ".tmp");
        try {
            List<String> lines = new ArrayList<>();
            lines.add(HEADER);
            tasks.stream().map(Task::toTsv).forEach(lines::add);
            Files.write(temporary, lines, StandardCharsets.UTF_8);
            try {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static String cleanText(String value, String label, int limit) {
        // Tabs, line breaks and control characters would break the TSV format.
        if (value.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException(label + " must not contain control characters");
        }
        String trimmed = value.strip();
        if (trimmed.isEmpty() || trimmed.length() > limit) {
            throw new IllegalArgumentException(label + " must contain 1–" + limit + " characters");
        }
        return trimmed;
    }

    private static LocalDate parseDate(String value) {
        try {
            if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) throw new DateTimeParseException("", value, 0);
            LocalDate date = LocalDate.parse(value);
            if (date.getYear() < 1) throw new DateTimeParseException("", value, 0);
            return date;
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Date must be a real calendar date in YYYY-MM-DD format");
        }
    }

    private static int parsePositiveInt(String value, String label) {
        try {
            int number = Integer.parseInt(value);
            if (number < 1) throw new NumberFormatException();
            return number;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(label + " must be a positive whole number");
        }
    }

    private static void requireCount(int actual, int expected, String usage) {
        if (actual != expected) throw new IllegalArgumentException("Usage: " + usage);
    }
}
