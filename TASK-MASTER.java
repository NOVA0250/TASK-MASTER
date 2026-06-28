import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.time.format.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import java.util.regex.*;
import java.util.stream.*;

// ── ENUM: Priority ──────────────────────────────────────────────────────────
enum Priority {
    LOW("\u001B[32m", "LOW"),
    MEDIUM("\u001B[33m", "MED"),
    HIGH("\u001B[31m", "HIGH"),
    CRITICAL("\u001B[35m", "CRIT");

    final String color;
    final String label;

    Priority(String color, String label) {
        this.color = color;
        this.label = label;
    }

    static Priority fromInt(int n) {
        return switch (n) {
            case 1 -> LOW;
            case 2 -> MEDIUM;
            case 3 -> HIGH;
            default -> CRITICAL;
        };
    }
}

// ── ENUM: TaskStatus ────────────────────────────────────────────────────────
enum TaskStatus { PENDING, IN_PROGRESS, DONE, OVERDUE }

// ── INTERFACE: Displayable ──────────────────────────────────────────────────
interface Displayable {
    void display();
    default String badge(String text, String color) {
        return color + "[" + text + "]" + Colors.RESET;
    }
}

// ── INTERFACE: Persistable ──────────────────────────────────────────────────
interface Persistable {
    String serialize();
    void deserialize(String data);
}

// ── Colors utility ──────────────────────────────────────────────────────────
class Colors {
    static final String RESET  = "\u001B[0m";
    static final String BOLD   = "\u001B[1m";
    static final String CYAN   = "\u001B[36m";
    static final String YELLOW = "\u001B[33m";
    static final String GREEN  = "\u001B[32m";
    static final String RED    = "\u001B[31m";
    static final String PURPLE = "\u001B[35m";
    static final String BLUE   = "\u001B[34m";
    static final String WHITE  = "\u001B[37m";

    static String colorize(String text, String color) { return color + text + RESET; }
    static String bold(String text) { return BOLD + text + RESET; }
}

// ── GENERIC Repository interface ────────────────────────────────────────────
interface Repository<T, ID> {
    void add(T item);
    Optional<T> findById(ID id);
    List<T> findAll();
    boolean remove(ID id);
}

// ── ABSTRACT base entity ────────────────────────────────────────────────────
abstract class BaseEntity implements Serializable, Displayable {
    protected final String id;
    protected final LocalDateTime createdAt;

    protected BaseEntity() {
        this.id = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        this.createdAt = LocalDateTime.now();
    }

    protected BaseEntity(String id, LocalDateTime createdAt) {
        this.id = id;
        this.createdAt = createdAt;
    }

    public String getId() { return id; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}

// ── TASK entity ─────────────────────────────────────────────────────────────
class Task extends BaseEntity implements Persistable, Comparable<Task> {

    private String title;
    private String description;
    private Priority priority;
    private TaskStatus status;
    private LocalDate dueDate;
    private String tag;

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter DT_FMT   = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    Task(String title, String description, Priority priority, LocalDate dueDate, String tag) {
        super();
        this.title       = title;
        this.description = description;
        this.priority    = priority;
        this.status      = TaskStatus.PENDING;
        this.dueDate     = dueDate;
        this.tag         = tag;
    }

    Task(String id, LocalDateTime createdAt, String title, String description,
         Priority priority, TaskStatus status, LocalDate dueDate, String tag) {
        super(id, createdAt);
        this.title       = title;
        this.description = description;
        this.priority    = priority;
        this.status      = status;
        this.dueDate     = dueDate;
        this.tag         = tag;
    }

    public String getTitle()               { return title; }
    public void   setTitle(String t)       { this.title = t; }
    public String getDescription()         { return description; }
    public void   setDescription(String d) { this.description = d; }
    public Priority getPriority()          { return priority; }
    public void   setPriority(Priority p)  { this.priority = p; }
    public TaskStatus getStatus()          { return status; }
    public void   setStatus(TaskStatus s)  { this.status = s; }
    public LocalDate getDueDate()          { return dueDate; }
    public void   setDueDate(LocalDate d)  { this.dueDate = d; }
    public String getTag()                 { return tag; }
    public void   setTag(String t)         { this.tag = t; }

    public boolean isOverdue() {
        return dueDate != null && LocalDate.now().isAfter(dueDate) && status != TaskStatus.DONE;
    }

    public TaskStatus computedStatus() {
        if (status == TaskStatus.DONE) return TaskStatus.DONE;
        return isOverdue() ? TaskStatus.OVERDUE : status;
    }

    @Override
    public int compareTo(Task other) {
        return other.priority.ordinal() - this.priority.ordinal();
    }

    @Override
    public void display() {
        TaskStatus cs = computedStatus();
        String statusColor = switch (cs) {
            case DONE        -> Colors.GREEN;
            case OVERDUE     -> Colors.RED;
            case IN_PROGRESS -> Colors.CYAN;
            default          -> Colors.YELLOW;
        };
        String statusStr = badge(cs.name(), statusColor);
        String prioStr   = badge(priority.label, priority.color);
        String due       = dueDate != null
            ? Colors.colorize(dueDate.format(DATE_FMT), Colors.BLUE)
            : Colors.colorize("No date", Colors.WHITE);
        String tagStr    = tag.isEmpty() ? "" : Colors.colorize("  #" + tag, Colors.PURPLE);

        System.out.printf("  %s%s%s  %-28s %s %s  %s%s%n",
            Colors.BOLD, Colors.CYAN, id, Colors.RESET + title,
            prioStr, statusStr, due, tagStr);
        if (!description.isEmpty())
            System.out.println("       " + Colors.colorize("-> " + description, Colors.WHITE));
    }

    @Override
    public String serialize() {
        return String.join("|",
            id,
            createdAt.format(DT_FMT),
            escapePipe(title),
            escapePipe(description),
            priority.name(),
            status.name(),
            dueDate != null ? dueDate.format(DATE_FMT) : "null",
            escapePipe(tag)
        );
    }

    @Override public void deserialize(String data) { /* handled in factory */ }

    static Task fromSerialized(String line) {
        String[] p = line.split("\\|", -1);
        if (p.length < 8) throw new IllegalArgumentException("Bad line: " + line);
        return new Task(
            p[0],
            LocalDateTime.parse(p[1], DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")),
            unescapePipe(p[2]), unescapePipe(p[3]),
            Priority.valueOf(p[4]), TaskStatus.valueOf(p[5]),
            p[6].equals("null") ? null : LocalDate.parse(p[6]),
            unescapePipe(p[7])
        );
    }

    private static String escapePipe(String s)   { return s.replace("|", "\\pipe"); }
    private static String unescapePipe(String s) { return s.replace("\\pipe", "|"); }
}

// ── LOG ENTRY ───────────────────────────────────────────────────────────────
class LogEntry implements Serializable {
    private final LocalDateTime time;
    private final String message;
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    LogEntry(String message) {
        this.time    = LocalDateTime.now();
        this.message = message;
    }

    @Override
    public String toString() {
        return Colors.colorize(time.format(FMT), Colors.CYAN) + "  " + message;
    }

    public String toFileString() { return time.format(FMT) + "  " + message; }
}

// ── USER ────────────────────────────────────────────────────────────────────
class User extends BaseEntity {
    private final String username;
    private final String passwordHash;

    User(String username, String password) {
        super();
        this.username     = username;
        this.passwordHash = Integer.toHexString(password.hashCode());
    }

    User(String id, LocalDateTime created, String username, String passwordHash) {
        super(id, created);
        this.username     = username;
        this.passwordHash = passwordHash;
    }

    public String getUsername()           { return username; }
    public String getPasswordHash()       { return passwordHash; }
    public boolean checkPassword(String pw) {
        return this.passwordHash.equals(Integer.toHexString(pw.hashCode()));
    }

    @Override
    public void display() {
        System.out.println(Colors.bold("User: " + username) + "  " +
            Colors.colorize("(ID: " + id + ")", Colors.CYAN));
    }
}

// ── TASK REPOSITORY ─────────────────────────────────────────────────────────
class TaskRepository implements Repository<Task, String> {

    private final List<Task>           taskList      = new ArrayList<>();
    private final Map<String, Task>    taskMap       = new HashMap<>();
    private final PriorityQueue<Task>  priorityQueue = new PriorityQueue<>();

    @Override public void add(Task task) {
        taskList.add(task);
        taskMap.put(task.getId(), task);
        priorityQueue.offer(task);
    }

    @Override public Optional<Task> findById(String id) {
        return Optional.ofNullable(taskMap.get(id));
    }

    @Override public List<Task> findAll() { return Collections.unmodifiableList(taskList); }

    @Override public boolean remove(String id) {
        Task t = taskMap.remove(id);
        if (t == null) return false;
        taskList.remove(t);
        priorityQueue.remove(t);
        return true;
    }

    public void update(Task updated) {
        taskMap.put(updated.getId(), updated);
        taskList.replaceAll(t -> t.getId().equals(updated.getId()) ? updated : t);
        priorityQueue.remove(updated);
        priorityQueue.offer(updated);
    }

    public List<Task> search(String keyword) {
        Pattern p = Pattern.compile(keyword, Pattern.CASE_INSENSITIVE);
        return taskList.stream()
            .filter(t -> p.matcher(t.getTitle()).find() || p.matcher(t.getDescription()).find())
            .collect(Collectors.toList());
    }

    public List<Task> filterByPriority(Priority prio) {
        return taskList.stream().filter(t -> t.getPriority() == prio).collect(Collectors.toList());
    }

    public List<Task> filterByTag(String tag) {
        return taskList.stream().filter(t -> t.getTag().equalsIgnoreCase(tag)).collect(Collectors.toList());
    }

    public List<Task> filterByStatus(TaskStatus status) {
        return taskList.stream().filter(t -> t.computedStatus() == status).collect(Collectors.toList());
    }

    public List<Task> getOverdue() {
        return taskList.stream().filter(Task::isOverdue).collect(Collectors.toList());
    }

    public Map<Priority, Long> countByPriority() {
        return taskList.stream().collect(Collectors.groupingBy(Task::getPriority, Collectors.counting()));
    }

    public Map<TaskStatus, Long> countByStatus() {
        return taskList.stream().collect(Collectors.groupingBy(Task::computedStatus, Collectors.counting()));
    }

    public Optional<Task> highestPriorityPending() {
        return taskList.stream()
            .filter(t -> t.getStatus() != TaskStatus.DONE)
            .max(Comparator.comparingInt(t -> t.getPriority().ordinal()));
    }

    public Optional<Task> peekTop() { return Optional.ofNullable(priorityQueue.peek()); }
    public int size()  { return taskList.size(); }
    public void clear(){ taskList.clear(); taskMap.clear(); priorityQueue.clear(); }
}

// ── FILE MANAGER ────────────────────────────────────────────────────────────
class FileManager {
    private static final String TASKS_FILE = "taskmaster_tasks.dat";
    private static final String USERS_FILE = "taskmaster_users.dat";
    private static final String LOGS_FILE  = "taskmaster_logs.txt";

    static void saveTasks(TaskRepository repo) throws IOException {
        List<String> lines = repo.findAll().stream().map(Task::serialize).collect(Collectors.toList());
        Files.write(Paths.get(TASKS_FILE), lines);
    }

    static void loadTasks(TaskRepository repo) throws IOException {
        Path path = Paths.get(TASKS_FILE);
        if (!Files.exists(path)) return;
        repo.clear();
        Files.readAllLines(path).stream()
            .filter(l -> !l.isBlank())
            .map(Task::fromSerialized)
            .forEach(repo::add);
    }

    static void saveUsers(List<User> users) throws IOException {
        List<String> lines = users.stream()
            .map(u -> u.getId() + "|" + u.getCreatedAt().toString() + "|"
                    + u.getUsername() + "|" + u.getPasswordHash())
            .collect(Collectors.toList());
        Files.write(Paths.get(USERS_FILE), lines);
    }

    static List<User> loadUsers() throws IOException {
        Path path = Paths.get(USERS_FILE);
        if (!Files.exists(path)) return new ArrayList<>();
        return Files.readAllLines(path).stream()
            .filter(l -> !l.isBlank())
            .map(l -> { String[] p = l.split("\\|", 4);
                return new User(p[0], LocalDateTime.parse(p[1]), p[2], p[3]); })
            .collect(Collectors.toList());
    }

    static void appendLog(LogEntry entry) {
        try {
            Files.writeString(Paths.get(LOGS_FILE), entry.toFileString() + "\n",
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ignored) {}
    }

    static List<String> readLogs(int last) throws IOException {
        Path path = Paths.get(LOGS_FILE);
        if (!Files.exists(path)) return Collections.emptyList();
        List<String> all = Files.readAllLines(path);
        return all.subList(Math.max(0, all.size() - last), all.size());
    }
}

// ── AUTO-SAVE THREAD ────────────────────────────────────────────────────────
class AutoSaveThread extends Thread {
    private final TaskRepository repo;
    private final List<User>     users;
    private volatile boolean     running = true;
    private final int            intervalSec;

    AutoSaveThread(TaskRepository repo, List<User> users, int intervalSec) {
        super("AutoSave-Thread");
        setDaemon(true);
        this.repo        = repo;
        this.users       = users;
        this.intervalSec = intervalSec;
    }

    @Override
    public void run() {
        while (running) {
            try {
                Thread.sleep(intervalSec * 1000L);
                FileManager.saveTasks(repo);
                FileManager.saveUsers(users);
                System.out.println("\n" + Colors.colorize("  [AUTO-SAVED] " +
                    LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")), Colors.GREEN));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (IOException ignored) {}
        }
    }

    public void stopSaving() { running = false; interrupt(); }
}

// ── DASHBOARD ───────────────────────────────────────────────────────────────
class Dashboard {

    static void show(TaskRepository repo) {
        banner("  STATISTICS DASHBOARD");
        Map<Priority, Long>   byPrio = repo.countByPriority();
        Map<TaskStatus, Long> byStat = repo.countByStatus();
        long total = repo.size();

        System.out.println(Colors.bold("  Total Tasks : ") + Colors.colorize(String.valueOf(total), Colors.CYAN));

        System.out.println(Colors.bold("\n  By Priority:"));
        for (Priority p : Priority.values()) {
            long cnt = byPrio.getOrDefault(p, 0L);
            String bar = "#".repeat((int) cnt) + ".".repeat((int) Math.max(0, 10 - cnt));
            System.out.printf("   %s%-5s%s  [%s]  %s%d%s%n",
                p.color, p.label, Colors.RESET, bar, Colors.CYAN, cnt, Colors.RESET);
        }

        System.out.println(Colors.bold("\n  By Status:"));
        for (TaskStatus s : TaskStatus.values()) {
            long cnt = byStat.getOrDefault(s, 0L);
            System.out.printf("   %-12s : %s%d%s%n", s, Colors.YELLOW, cnt, Colors.RESET);
        }

        repo.highestPriorityPending().ifPresent(t -> {
            System.out.println(Colors.bold("\n  Top Priority Pending:"));
            t.display();
        });

        List<Task> overdue = repo.getOverdue();
        if (!overdue.isEmpty()) {
            System.out.println(Colors.colorize("\n  Overdue Tasks: " + overdue.size(), Colors.RED));
            overdue.forEach(Task::display);
        }

        long done = byStat.getOrDefault(TaskStatus.DONE, 0L);
        if (total > 0) {
            int pct = (int)(done * 100 / total);
            String bar = Colors.colorize("#".repeat(pct / 5), Colors.GREEN) +
                         Colors.colorize(".".repeat(20 - pct / 5), Colors.WHITE);
            System.out.printf("%n  Completion  [%s] %s%d%%%s%n", bar, Colors.GREEN, pct, Colors.RESET);
        }
        separator();
    }

    static void banner(String title) {
        System.out.println(Colors.CYAN + Colors.BOLD);
        System.out.println("  +----------------------------------------------------------+");
        System.out.printf( "  |  %-56s|%n", title);
        System.out.println("  +----------------------------------------------------------+" + Colors.RESET);
    }

    static void separator() {
        System.out.println(Colors.colorize("  " + "-".repeat(58), Colors.CYAN));
    }
}

// ── VALIDATOR ───────────────────────────────────────────────────────────────
class Validator {
    private static final Pattern USERNAME = Pattern.compile("^[a-zA-Z0-9_]{3,20}$");
    private static final Pattern TAG      = Pattern.compile("^[a-zA-Z0-9_-]*$");
    private static final Pattern DATE     = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");

    static boolean isValidUsername(String s) { return USERNAME.matcher(s).matches(); }
    static boolean isValidTag(String s)      { return s.isEmpty() || TAG.matcher(s).matches(); }
    static boolean isValidDate(String s)     { return s.isEmpty() || DATE.matcher(s).matches(); }
}

// ── MAIN APPLICATION ────────────────────────────────────────────────────────
public class TaskMaster {

    private static final TaskRepository repo  = new TaskRepository();
    private static final List<User>     users = new ArrayList<>();
    private static final List<LogEntry> logs  = new ArrayList<>();
    private static User                 currentUser;
    private static AutoSaveThread       autoSave;
    private static final Scanner        sc    = new Scanner(System.in);

    public static void main(String[] args) {
        splashScreen();
        loadData();
        autoSave = new AutoSaveThread(repo, users, 60);
        autoSave.start();
        loginLoop();
        mainMenu();
        saveData();
        autoSave.stopSaving();
        System.out.println(Colors.colorize("\n  Goodbye, " + currentUser.getUsername() + "!\n", Colors.CYAN));
    }

    // ── Splash ────────────────────────────────────────────────────────────
    static void splashScreen() {
        System.out.println(Colors.CYAN + Colors.BOLD);
        System.out.println("  ================================================");
        System.out.println("       TASKMASTER PRO  - Productivity Manager      ");
        System.out.println("       Smart Terminal App  |  Java Edition v1.0    ");
        System.out.println("  ================================================");
        System.out.println(Colors.RESET);
    }

    // ── Login Loop ────────────────────────────────────────────────────────
    static void loginLoop() {
        while (currentUser == null) {
            Dashboard.banner("  USER LOGIN");
            System.out.println("  [1] Login");
            System.out.println("  [2] Register");
            System.out.println("  [0] Exit");
            Dashboard.separator();
            switch (prompt("Choice")) {
                case "1" -> doLogin();
                case "2" -> doRegister();
                case "0" -> { saveData(); System.exit(0); }
                default  -> warn("Invalid choice.");
            }
        }
    }

    static void doLogin() {
        String uname = prompt("Username");
        String pass  = prompt("Password");
        users.stream()
            .filter(u -> u.getUsername().equalsIgnoreCase(uname) && u.checkPassword(pass))
            .findFirst()
            .ifPresentOrElse(
                u -> { currentUser = u; log("Login: " + u.getUsername());
                       success("Welcome back, " + Colors.bold(u.getUsername()) + "!"); },
                () -> warn("Invalid credentials.")
            );
    }

    static void doRegister() {
        String uname = prompt("Username (3-20 chars, letters/digits/_)");
        if (!Validator.isValidUsername(uname)) { warn("Invalid username format."); return; }
        if (users.stream().anyMatch(u -> u.getUsername().equalsIgnoreCase(uname))) {
            warn("Username already taken."); return;
        }
        String pass = prompt("Password (min 4 chars)");
        if (pass.length() < 4) { warn("Password too short."); return; }
        users.add(new User(uname, pass));
        log("Registered: " + uname);
        success("Account created! You can now log in.");
    }

    // ── Main Menu ─────────────────────────────────────────────────────────
    static void mainMenu() {
        while (true) {
            Dashboard.banner("  TASKMASTER [" + currentUser.getUsername() + "]  " + repo.size() + " tasks");
            System.out.println("  [1] Add Task        [2] View All Tasks");
            System.out.println("  [3] Edit Task       [4] Delete Task");
            System.out.println("  [5] Mark Done       [6] Search & Filter");
            System.out.println("  [7] Statistics      [8] Activity Log");
            System.out.println("  [9] Save Now        [0] Logout / Exit");
            Dashboard.separator();
            switch (prompt("Choose")) {
                case "1" -> addTask();
                case "2" -> viewAllTasks();
                case "3" -> editTask();
                case "4" -> deleteTask();
                case "5" -> markDone();
                case "6" -> searchFilter();
                case "7" -> Dashboard.show(repo);
                case "8" -> showLogs();
                case "9" -> { saveData(); success("Saved!"); }
                case "0" -> { return; }
                default  -> warn("Unknown option.");
            }
        }
    }

    // ── CRUD ──────────────────────────────────────────────────────────────
    static void addTask() {
        Dashboard.banner("  ADD TASK");
        String title = prompt("Title");
        if (title.isBlank()) { warn("Title cannot be empty."); return; }
        String desc   = prompt("Description (optional)");
        Priority prio = pickPriority();
        LocalDate due = pickDate();
        String tag    = prompt("Tag e.g. work, personal (optional)");
        if (!Validator.isValidTag(tag)) { warn("Invalid tag."); return; }
        Task task = new Task(title.trim(), desc.trim(), prio, due, tag.trim());
        repo.add(task);
        log("Added task: " + title);
        success("Task added! ID: " + Colors.bold(task.getId()));
    }

    static void viewAllTasks() {
        Dashboard.banner("  ALL TASKS");
        List<Task> all = repo.findAll();
        if (all.isEmpty()) { warn("No tasks yet."); return; }
        all.stream()
            .sorted(Comparator.comparingInt((Task t) -> t.getPriority().ordinal()).reversed())
            .forEach(Task::display);
        Dashboard.separator();
    }

    static void editTask() {
        Dashboard.banner("  EDIT TASK");
        String id = prompt("Task ID");
        repo.findById(id).ifPresentOrElse(task -> {
            System.out.println("  Editing: " + Colors.bold(task.getTitle()));
            System.out.println("  (Press Enter to keep current value)");
            String title = prompt("New title [" + task.getTitle() + "]");
            if (!title.isBlank()) task.setTitle(title);
            String desc = prompt("New description [" + task.getDescription() + "]");
            if (!desc.isBlank()) task.setDescription(desc);
            if (prompt("Change priority? (y/n)").equalsIgnoreCase("y"))
                task.setPriority(pickPriority());
            if (prompt("Change due date? (y/n)").equalsIgnoreCase("y"))
                task.setDueDate(pickDate());
            String tag = prompt("New tag [" + task.getTag() + "]");
            if (!tag.isBlank() && Validator.isValidTag(tag)) task.setTag(tag);
            repo.update(task);
            log("Edited task: " + id);
            success("Task updated.");
        }, () -> warn("Task not found: " + id));
    }

    static void deleteTask() {
        Dashboard.banner("  DELETE TASK");
        String id = prompt("Task ID to delete");
        repo.findById(id).ifPresentOrElse(task -> {
            System.out.println("  Delete \"" + task.getTitle() + "\"? Type yes to confirm:");
            if (sc.nextLine().equalsIgnoreCase("yes")) {
                repo.remove(id);
                log("Deleted: " + task.getTitle());
                success("Task deleted.");
            } else {
                System.out.println("  Cancelled.");
            }
        }, () -> warn("Task not found: " + id));
    }

    static void markDone() {
        Dashboard.banner("  MARK DONE");
        String id = prompt("Task ID");
        repo.findById(id).ifPresentOrElse(task -> {
            task.setStatus(TaskStatus.DONE);
            repo.update(task);
            log("Completed: " + task.getTitle());
            success("Task marked DONE!");
        }, () -> warn("Task not found: " + id));
    }

    // ── Search & Filter ───────────────────────────────────────────────────
    static void searchFilter() {
        Dashboard.banner("  SEARCH & FILTER");
        System.out.println("  [1] Keyword search   [2] By priority");
        System.out.println("  [3] By tag           [4] By status");
        System.out.println("  [5] Overdue only");
        Dashboard.separator();
        List<Task> results = switch (prompt("Choice")) {
            case "1" -> repo.search(prompt("Keyword"));
            case "2" -> repo.filterByPriority(pickPriority());
            case "3" -> repo.filterByTag(prompt("Tag"));
            case "4" -> repo.filterByStatus(pickStatus());
            case "5" -> repo.getOverdue();
            default  -> { warn("Invalid."); yield Collections.emptyList(); }
        };
        if (results.isEmpty()) warn("No tasks match.");
        else {
            success("Found " + results.size() + " task(s):");
            results.forEach(Task::display);
        }
        Dashboard.separator();
    }

    // ── Logs ──────────────────────────────────────────────────────────────
    static void showLogs() {
        Dashboard.banner("  ACTIVITY LOG (last 20)");
        logs.stream().skip(Math.max(0, logs.size() - 20)).forEach(System.out::println);
        try {
            List<String> file = FileManager.readLogs(20);
            if (!file.isEmpty()) {
                System.out.println(Colors.colorize("  -- From saved log --", Colors.YELLOW));
                file.forEach(l -> System.out.println("  " + l));
            }
        } catch (IOException e) { warn("Could not read log file."); }
        Dashboard.separator();
    }

    // ── Helpers ───────────────────────────────────────────────────────────
    static String prompt(String label) {
        System.out.print(Colors.YELLOW + "  " + label + Colors.RESET + ": ");
        return sc.nextLine().trim();
    }

    static void success(String msg) { System.out.println(Colors.GREEN  + "  " + msg + Colors.RESET); }
    static void warn(String msg)    { System.out.println(Colors.RED    + "  ! " + msg + Colors.RESET); }

    static void log(String msg) {
        LogEntry e = new LogEntry(msg);
        logs.add(e);
        FileManager.appendLog(e);
    }

    static Priority pickPriority() {
        System.out.println("  Priority: [1] LOW  [2] MEDIUM  [3] HIGH  [4] CRITICAL");
        try { return Priority.fromInt(Integer.parseInt(prompt("Pick 1-4"))); }
        catch (Exception e) { return Priority.MEDIUM; }
    }

    static TaskStatus pickStatus() {
        System.out.println("  [1] PENDING  [2] IN_PROGRESS  [3] DONE  [4] OVERDUE");
        return switch (prompt("Pick 1-4")) {
            case "2" -> TaskStatus.IN_PROGRESS;
            case "3" -> TaskStatus.DONE;
            case "4" -> TaskStatus.OVERDUE;
            default  -> TaskStatus.PENDING;
        };
    }

    static LocalDate pickDate() {
        while (true) {
            String s = prompt("Due date (yyyy-MM-dd) or blank for none");
            if (s.isBlank()) return null;
            if (!Validator.isValidDate(s)) { warn("Bad format. Use yyyy-MM-dd"); continue; }
            try { return LocalDate.parse(s); }
            catch (Exception e) { warn("Invalid date."); }
        }
    }

    static void loadData() {
        try {
            FileManager.loadTasks(repo);
            users.addAll(FileManager.loadUsers());
            if (repo.size() > 0 || !users.isEmpty())
                success("Data loaded: " + repo.size() + " tasks, " + users.size() + " users.");
        } catch (IOException e) { warn("Could not load data: " + e.getMessage()); }
    }

    static void saveData() {
        try {
            FileManager.saveTasks(repo);
            FileManager.saveUsers(users);
        } catch (IOException e) { warn("Could not save: " + e.getMessage()); }
    }
}
