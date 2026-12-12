import dev.sideroots.core.check.Check;

// The suite for Suites. It writes small suites to a temporary directory, each made to pass or to
// fail in one particular way, compiles them, and runs Suites on them in a separate JVM.

static final int PASSED = 0;
static final int FAILED = 1;
static final int BAD_USAGE = 2;

static final String RUNNER = "dev.sideroots.core.check.Suites";
static final String CLASS_PATH = System.getProperty("java.class.path");
static final String USAGE = "usage: java -cp <core classes> " + RUNNER + " <test dir> <classpath>";

// The lines Suites prints about a suite, without the suite's name in front.
static final String NO_REPORT = ": exited with 0 without a report. End main with System.exit(Check.report(...))";
static final String IGNORED_FAILURE = ": reported a failure but exited with 0. Pass the result of Check.report to"
        + " System.exit";
static final String CRASHED = ": exited with 1 without a report";
static final String FAILED_LATE = ": exited with 3 after reporting no failures";
static final String NOT_IDENTIFIER = ": not run because its name is not a Java identifier";

// The name of a fixture suite ends in Test, so this picks out the lines Suites prints about one.
static final String SUITE_LINE = "Test: ";

void main() throws IOException {
    var tmp = Files.createTempDirectory("suites-test-");
    int code;
    try {
        var checks = new ArrayList<Check>();
        checks.addAll(verdicts(tmp));
        checks.addAll(output(tmp));
        checks.addAll(jvm(tmp));
        checks.addAll(errors(tmp));
        checks.addAll(stopping(tmp));
        code = Check.report("Suites", checks);
    } finally {
        Fixtures.deleteRecursively(tmp);
    }
    System.exit(code);
}

List<Check> verdicts(Path tmp) {
    var malformed = Map.of("GarbageTest", writesReportFile("hello"), "EmptyFileTest", writesReportFile(""),
            "OneNumberTest", writesReportFile("1"), "WordsTest", writesReportFile("x y"));
    return List.of(
            Check.equal("Suites passes a suite whose checks pass",
                    () -> run(compile(tmp, "pass", Map.of("PassTest", PASSES))), new Run(PASSED, List.of())),
            Check.equal("Suites passes a suite that reports twice",
                    () -> run(compile(tmp, "twice", Map.of("TwiceTest", REPORTS_TWICE))), new Run(PASSED, List.of())),
            Check.equal("Suites fails a suite with a failed check",
                    () -> run(compile(tmp, "fails", Map.of("FailsTest", FAILS))), new Run(FAILED, List.of())),
            Check.equal("Suites fails a suite that reports no checks",
                    () -> run(compile(tmp, "no-checks", Map.of("NoChecksTest", NO_CHECKS))),
                    new Run(FAILED, List.of())),
            Check.equal("Suites fails a suite with an empty main",
                    () -> run(compile(tmp, "empty-main", Map.of("EmptyMainTest", EMPTY_MAIN))),
                    new Run(FAILED, List.of("EmptyMainTest" + NO_REPORT))),
            Check.equal("Suites fails a suite that throws",
                    () -> run(compile(tmp, "throws", Map.of("ThrowsTest", THROWS))),
                    new Run(FAILED, List.of("ThrowsTest" + CRASHED))),
            Check.equal("Suites fails a suite that ignores the exit code of a failed report",
                    () -> run(compile(tmp, "ignores", Map.of("IgnoresTest", IGNORES_FAILURE))),
                    new Run(FAILED, List.of("IgnoresTest" + IGNORED_FAILURE))),
            Check.equal("Suites fails a suite that ignores the exit code of an empty report",
                    () -> run(compile(tmp, "ignores-empty", Map.of("IgnoresEmptyTest", IGNORES_EMPTY))),
                    new Run(FAILED, List.of("IgnoresEmptyTest" + IGNORED_FAILURE))),
            Check.equal("Suites fails a suite whose first report failed and whose second passed",
                    () -> run(compile(tmp, "fails-first", Map.of("FailsFirstTest", FAILS_THEN_PASSES))),
                    new Run(FAILED, List.of("FailsFirstTest" + IGNORED_FAILURE))),
            Check.equal("Suites fails a suite that exits with 3 after a passing report",
                    () -> run(compile(tmp, "late", Map.of("LateTest", EXITS_LATE))),
                    new Run(FAILED, List.of("LateTest" + FAILED_LATE))),
            Check.equal("Suites fails a suite whose report file is empty or malformed",
                    () -> run(compile(tmp, "malformed", malformed)),
                    new Run(FAILED,
                            List.of("EmptyFileTest" + IGNORED_FAILURE, "GarbageTest" + IGNORED_FAILURE,
                                    "OneNumberTest" + IGNORED_FAILURE, "WordsTest" + IGNORED_FAILURE))),
            Check.equal("Suites prints a line only for the suite that made no report",
                    () -> run(compile(tmp, "two", Map.of("PassTest", PASSES, "EmptyMainTest", EMPTY_MAIN))),
                    new Run(FAILED, List.of("EmptyMainTest" + NO_REPORT))),
            Check.equal("Suites runs every suite in name order, even after one fails",
                    () -> run(compile(tmp, "both", Map.of("LaterTest", EMPTY_MAIN, "EarlyTest", THROWS))),
                    new Run(FAILED, List.of("EarlyTest" + CRASHED, "LaterTest" + NO_REPORT))),
            Check.equal("Suites does not run a class whose name does not end in Test",
                    () -> run(compile(tmp, "helper", Map.of("PassTest", PASSES, "Helper", HELPER))),
                    new Run(PASSED, List.of())),
            Check.equal("Suites ignores a suite in a subdirectory", () -> runWithSubdirectory(tmp),
                    new Run(PASSED, List.of())),
            Check.equal("Suites ignores a directory named like a suite", () -> runWithDirectoryNamedLikeSuite(tmp),
                    new Run(PASSED, List.of())),
            Check.equal("Suites fails a suite whose name starts with a hyphen and starts no JVM for it",
                    () -> runOddName(tmp, "hyphen", "-DfixtureTest"),
                    new Output(FAILED, List.of("-DfixtureTest" + NOT_IDENTIFIER), List.of())),
            Check.equal("Suites fails a suite whose name has a control character that Java allows in an identifier",
                    () -> runOddName(tmp, "allowed", "a\u001bcTest"),
                    new Output(FAILED, List.of("a\\u001bcTest" + NOT_IDENTIFIER), List.of())));
}

List<Check> output(Path tmp) {
    return List.of(
            Check.equal("Suites does not capture a suite's output",
                    () -> launch(suites(compile(tmp, "output", Map.of("FailsTest", FAILS)))).out(),
                    List.of("  FAIL always fails: expected 2, got 1", "fixture failure: 1 of 1 check FAILED")),
            Check.equal("Suites prints the line about a suite to standard output",
                    () -> launch(suites(compile(tmp, "streams", Map.of("EmptyMainTest", EMPTY_MAIN)))),
                    new Output(FAILED, List.of("EmptyMainTest" + NO_REPORT), List.of())),
            Check.equal("Suites escapes control characters in a suite's name",
                    () -> runOddName(tmp, "odd-name", "a\u001b[31mRED\nlineTest"),
                    new Output(FAILED, List.of("a\\u001b[31mRED\\nlineTest" + NOT_IDENTIFIER), List.of())));
}

List<Check> jvm(Path tmp) {
    return List.of(
            Check.equal("Suites passes its JVM options on to a suite",
                    () -> run(compile(tmp, "option", Map.of("OptionTest", NEEDS_OPTION)), "-Dfixture.option=set"),
                    new Run(PASSED, List.of())),
            Check.equal("Suites fails a suite that needs an option Suites was started without",
                    () -> run(compile(tmp, "no-option", Map.of("OptionTest", NEEDS_OPTION))),
                    new Run(FAILED, List.of())),
            Check.equal("Suites runs a suite with its own JDK when the PATH has no java", () -> runWithoutPath(tmp),
                    new Run(PASSED, List.of())));
}

List<Check> errors(Path tmp) {
    var none = tmp.resolve("none");
    var missing = tmp.resolve("missing\u001b[31m");
    var printed = tmp.resolve("missing\\u001b[31m");
    var withThirdArgument = List.of("-cp", CLASS_PATH, RUNNER, tmp.toString(), CLASS_PATH, "extra");
    return List.of(
            Check.equal("Suites exits with 2 and prints the usage when it gets no arguments",
                    () -> launch(Fixtures.java(List.of("-cp", CLASS_PATH, RUNNER))),
                    new Output(BAD_USAGE, List.of(), List.of(USAGE))),
            Check.equal("Suites exits with 2 and prints the usage when it gets a third argument",
                    () -> launch(Fixtures.java(withThirdArgument)), new Output(BAD_USAGE, List.of(), List.of(USAGE))),
            Check.equal("Suites exits with 2 for a directory with no suite",
                    () -> launch(suites(Files.createDirectories(none))),
                    new Output(BAD_USAGE, List.of(), List.of("no *Test.java suite in " + none))),
            Check.equal("Suites exits with 2 for a directory that does not exist", () -> launch(suites(missing)).exit(),
                    BAD_USAGE),
            Check.equal("Suites escapes control characters in the name of a directory it cannot read",
                    () -> launch(suites(missing)).err(),
                    List.of("cannot read " + printed + ": java.nio.file.NoSuchFileException: " + printed)),
            Check.equal("Suites exits with 2 when it cannot create a temporary directory",
                    () -> runWithoutTemporaryDirectory(tmp).exit(), BAD_USAGE),
            // the JVM prints a warning of its own first
            Check.equal("Suites says that it cannot create a temporary directory",
                    () -> runWithoutTemporaryDirectory(tmp).err().getLast().replaceFirst(": .*", ""),
                    "cannot create a temporary directory for the reports"));
}

List<Check> stopping(Path tmp) {
    return List.of(
            Check.equal("Suites deletes its temporary directory", () -> leftInTemporaryDirectory(tmp), List.of()),
            Check.equal("Suites kills the running suite when it is terminated",
                    () -> survives(compile(tmp, "sleeps", Map.of("SleepsTest", SLEEPS)), tmp.resolve("sleeps.pid")),
                    false),
            Check.equal("Suites kills a process the running suite started when it is terminated",
                    () -> survives(compile(tmp, "spawns", Map.of("SpawnsTest", SPAWNS, "Sleeper", SLEEPER)),
                            tmp.resolve("spawns.pid")),
                    false),
            Check.equal("Suites runs no other suite after it is terminated", () -> runsAfterTermination(tmp), false),
            Check.equal("Suites kills the running suite and runs no other when it is interrupted",
                    () -> interrupted(tmp),
                    List.of(FAILED, List.of("interrupted while waiting for FirstTest"), false, false)));
}

static final String PASSES = """
        import dev.sideroots.core.check.Check;

        void main() {
            System.exit(Check.report("fixture pass", List.of(Check.equal("1 equals 1", () -> 1, 1))));
        }
        """;
static final String REPORTS_TWICE = """
        import dev.sideroots.core.check.Check;

        void main() {
            Check.report("fixture first", List.of(Check.equal("1 equals 1", () -> 1, 1)));
            System.exit(Check.report("fixture second", List.of(Check.equal("2 equals 2", () -> 2, 2))));
        }
        """;
static final String FAILS = """
        import dev.sideroots.core.check.Check;

        void main() {
            System.exit(Check.report("fixture failure", List.of(Check.equal("always fails", () -> 1, 2))));
        }
        """;
static final String NO_CHECKS = """
        import dev.sideroots.core.check.Check;

        void main() {
            System.exit(Check.report("fixture with no checks", List.of()));
        }
        """;
static final String EMPTY_MAIN = "void main() {}\n";
static final String THROWS = """
        void main() {
            throw new IllegalStateException("fixture: a suite that throws");
        }
        """;
static final String IGNORES_FAILURE = """
        import dev.sideroots.core.check.Check;

        void main() {
            Check.report("fixture ignoring a failure", List.of(Check.equal("always fails", () -> 1, 2)));
        }
        """;
static final String IGNORES_EMPTY = """
        import dev.sideroots.core.check.Check;

        void main() {
            Check.report("fixture ignoring an empty report", List.of());
        }
        """;
static final String FAILS_THEN_PASSES = """
        import dev.sideroots.core.check.Check;

        void main() {
            Check.report("fixture first, failing", List.of(Check.equal("always fails", () -> 1, 2)));
            System.exit(Check.report("fixture second, passing", List.of(Check.equal("2 equals 2", () -> 2, 2))));
        }
        """;
static final String EXITS_LATE = """
        import dev.sideroots.core.check.Check;

        void main() {
            Check.report("fixture passing, then exiting with 3", List.of(Check.equal("1 equals 1", () -> 1, 1)));
            System.exit(3);
        }
        """;
static final String HELPER = """
        void main() {
            throw new IllegalStateException("fixture: a helper that must not be run as a suite");
        }
        """;
static final String NEEDS_OPTION = """
        import dev.sideroots.core.check.Check;

        void main() {
            System.exit(Check.report("fixture option", List.of(
                    Check.equal("fixture.option is set", () -> System.getProperty("fixture.option"), "set"))));
        }
        """;
static final String NEEDS_HOME = """
        import dev.sideroots.core.check.Check;

        void main() {
            System.exit(Check.report("fixture home", List.of(Check.equal("java.home is the runner's",
                    () -> System.getProperty("java.home"), System.getProperty("fixture.home")))));
        }
        """;

// The suites below get the paths of the files they write from the options of the JVM that runs
// Suites.
static final String SLEEPS = """
        void main() throws IOException, InterruptedException {
            var pid = String.valueOf(ProcessHandle.current().pid());
            Files.writeString(Path.of(System.getProperty("fixture.pid")), pid);
            Thread.sleep(Duration.ofMinutes(10));
        }
        """;
static final String SPAWNS = """
        void main() throws IOException, InterruptedException {
            var java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
            var sleeper = new ProcessBuilder(java, "-cp", System.getProperty("java.class.path"), "Sleeper")
                    .inheritIO()
                    .start();
            Files.writeString(Path.of(System.getProperty("fixture.pid")), String.valueOf(sleeper.pid()));
            sleeper.waitFor();
        }
        """;
static final String SLEEPER = """
        void main() throws InterruptedException {
            Thread.sleep(Duration.ofMinutes(10));
        }
        """;
static final String LEAVES_MARK = """
        void main() throws IOException {
            Files.createFile(Path.of(System.getProperty("fixture.mark")));
        }
        """;

// A suite that terminates the Suites that runs it, and then waits to be killed. It first fills the
// directory of its report file. Suites deletes that directory before its JVM halts, which gives
// a Suites that goes on to the next suite the time to start it.
static final String TERMINATES_RUNNER = """
        void main() throws IOException, InterruptedException {
            var reports = Path.of(System.getProperty("dev.sideroots.core.check.reported")).getParent();
            for (var file = 0; file < 2000; file++) {
                Files.createFile(reports.resolve("file" + file));
            }
            ProcessHandle.current().parent().orElseThrow().destroy();
            Thread.sleep(Duration.ofSeconds(%d));
        }
        """.formatted(Fixtures.TIMEOUT.toSeconds());

// A program that runs Suites on its main thread and interrupts that thread once the first suite
// has written its process ID.
static final String INTERRUPTS = """
        import dev.sideroots.core.check.Suites;

        void main(String[] args) {
            var main = Thread.currentThread();
            var pid = new File(System.getProperty("fixture.pid"));
            Thread.ofPlatform().daemon().start(() -> {
                while (pid.length() == 0) {
                    LockSupport.parkNanos(Duration.ofMillis(10).toNanos());
                }
                main.interrupt();
            });
            Suites.main(args);
        }
        """;

/// Returns the source of a suite that writes the given text to its report file, where the counts of
/// a report belong, and exits with 0.
String writesReportFile(String text) {
    return """
            void main() throws IOException {
                Files.writeString(Path.of(System.getProperty("dev.sideroots.core.check.reported")), "%s");
            }
            """.formatted(text);
}

/// What `Suites` said about the suites it ran.
///
/// @param exit  the exit code
/// @param lines the lines it printed to standard output about a suite
record Run(int exit, List<String> lines) {}

/// Everything a run of `Suites` printed, including what the suites printed.
///
/// @param exit the exit code
/// @param out  the lines printed to standard output
/// @param err  the lines printed to standard error
record Output(int exit, List<String> out, List<String> err) {

    Run aboutSuites() {
        return new Run(exit, out.stream().filter(line -> line.contains(SUITE_LINE)).toList());
    }
}

/// Writes the source of each suite to a new directory under `tmp`, compiles it there against this
/// library and returns the directory.
Path compile(Path tmp, String name, Map<String, String> suites) throws IOException {
    var dir = Files.createDirectories(tmp.resolve(name));
    var arguments = new ArrayList<String>(
            List.of("--release", String.valueOf(Runtime.version().feature()), "-cp", CLASS_PATH, "-d", dir.toString()));
    for (var suite : suites.entrySet()) {
        var source = dir.resolve(suite.getKey() + ".java");
        Files.writeString(source, suite.getValue());
        arguments.add(source.toString());
    }
    var javac = ToolProvider.findFirst("javac").orElseThrow();
    if (javac.run(System.out, System.err, arguments.toArray(String[]::new)) != PASSED) {
        throw new IllegalStateException("a fixture suite does not compile");
    }
    return dir;
}

/// Returns the command that runs `Suites` on a directory, in a separate JVM started with the
/// given options.
ProcessBuilder suites(Path dir, String... options) {
    var arguments = new ArrayList<>(List.of(options));
    arguments.addAll(List.of("-cp", CLASS_PATH, RUNNER, dir.toString(), dir + File.pathSeparator + CLASS_PATH));
    return Fixtures.java(arguments);
}

Run run(Path dir, String... options) throws IOException, InterruptedException {
    return launch(suites(dir, options)).aboutSuites();
}

/// Runs a command and waits for it to exit. Its output goes to files and not to pipes, which a
/// process it leaves behind would keep open.
Output launch(ProcessBuilder command) throws IOException, InterruptedException {
    var out = Files.createTempFile("suites-test-", ".out");
    var err = Files.createTempFile("suites-test-", ".err");
    try {
        var exit = Fixtures.exitCode(command.redirectOutput(out.toFile()).redirectError(err.toFile()).start());
        return new Output(exit, Fixtures.lines(out), Fixtures.lines(err));
    } finally {
        Files.delete(out);
        Files.delete(err);
    }
}

/// Runs `Suites` on a directory with a suite that passes and a subdirectory with the source of
/// another suite. No class was compiled from that source, so a JVM started for it would exit with 1.
Run runWithSubdirectory(Path tmp) throws IOException, InterruptedException {
    var dir = compile(tmp, "subdirectory", Map.of("PassTest", PASSES));
    Files.writeString(Files.createDirectory(dir.resolve("deeper")).resolve("DeepTest.java"), PASSES);
    return run(dir);
}

/// Runs `Suites` on a directory with a suite that passes and a directory whose name is that of a
/// suite's file.
Run runWithDirectoryNamedLikeSuite(Path tmp) throws IOException, InterruptedException {
    var dir = compile(tmp, "directory", Map.of("PassTest", PASSES));
    Files.createDirectory(dir.resolve("DirectoryTest.java"));
    return run(dir);
}

/// Runs `Suites` on a new directory with one file, named like a suite's but with a name that is not
/// a Java identifier. A JVM started for it would print an error to standard error.
Output runOddName(Path tmp, String directory, String name) throws IOException, InterruptedException {
    var dir = Files.createDirectories(tmp.resolve(directory));
    Files.writeString(dir.resolve(name + ".java"), EMPTY_MAIN);
    return launch(suites(dir));
}

/// Runs a suite that passes only if its JVM is the one that runs this suite.
Run runWithoutPath(Path tmp) throws IOException, InterruptedException {
    var dir = compile(tmp, "home", Map.of("HomeTest", NEEDS_HOME));
    var command = suites(dir, "-Dfixture.home=" + System.getProperty("java.home"));
    command.environment().put("PATH", tmp.resolve("no-java").toString());
    return launch(command).aboutSuites();
}

Output runWithoutTemporaryDirectory(Path tmp) throws IOException, InterruptedException {
    return launch(suites(compile(tmp, "no-tmpdir", Map.of("PassTest", PASSES)),
            "-Djava.io.tmpdir=" + tmp.resolve("no-such-directory")));
}

/// Runs `Suites` with a temporary directory of its own and returns what is left in the directory.
List<Path> leftInTemporaryDirectory(Path tmp) throws IOException, InterruptedException {
    var temporary = Files.createDirectories(tmp.resolve("temporary"));
    run(compile(tmp, "cleans", Map.of("PassTest", PASSES)), "-Djava.io.tmpdir=" + temporary);
    try (var left = Files.list(temporary)) {
        return left.toList();
    }
}

/// Returns true if the process that writes its ID to `pid` is still alive after the `Suites` that
/// ran the suites in a directory was terminated.
boolean survives(Path dir, Path pid) throws IOException, InterruptedException {
    return Fixtures.survives(suites(dir, "-Dfixture.pid=" + pid), pid);
}

/// Runs two suites with a `Suites` that the first suite terminates, and returns true if the second
/// suite ran. The output of `Suites` goes to a pipe, which a suite keeps open while it runs. The
/// pipe has closed when the output has been read, so a second suite that was started has exited.
boolean runsAfterTermination(Path tmp) throws IOException, InterruptedException {
    var dir = compile(tmp, "terminated", Map.of("FirstTest", TERMINATES_RUNNER, "SecondTest", LEAVES_MARK));
    var mark = tmp.resolve("terminated.mark");
    var runner = suites(dir, "-Dfixture.mark=" + mark).redirectErrorStream(true).start();
    try (var output = runner.getInputStream()) {
        output.transferTo(OutputStream.nullOutputStream());
    }
    Fixtures.exitCode(runner);
    return Files.exists(mark);
}

/// Runs two suites with a `Suites` that is interrupted while the first one sleeps. Returns the exit
/// code, what was printed to standard error, whether the first suite is still alive and whether the
/// second suite ran.
List<Object> interrupted(Path tmp) throws IOException, InterruptedException {
    var suites = Map.of("Interrupts", INTERRUPTS, "FirstTest", SLEEPS, "SecondTest", LEAVES_MARK);
    var dir = compile(tmp, "interrupted", suites);
    var pid = tmp.resolve("interrupted.pid");
    var mark = tmp.resolve("interrupted.mark");
    var classpath = dir + File.pathSeparator + CLASS_PATH;
    var output = launch(Fixtures.java(List.of("-Dfixture.pid=" + pid, "-Dfixture.mark=" + mark, "-cp", classpath,
            "Interrupts", dir.toString(), classpath)));
    return List.of(output.exit(), output.err(), Fixtures.staysAlive(Fixtures.processId(pid)), Files.exists(mark));
}
