package dev.sideroots.core.check;

import module java.base;
import module java.management;

/// Runs the check suites in a directory and reports whether all of them passed.
///
///     java -cp <core classes> dev.sideroots.core.check.Suites <test dir> <classpath>
///
/// A suite is a file named `<Name>Test.java` directly in the directory (subdirectories are not
/// searched). The name before `.java` must be a Java identifier. The suites run in name order, and a
/// suite runs even if an earlier one failed.
///
/// A suite runs in a JVM of its own, started as `java -cp <classpath> <Name>` with the JDK that runs
/// this program. A suite's output is not captured.
///
/// A suite's JVM gets the options this JVM was started with. For example, `java -ea -cp <core
/// classes> dev.sideroots.core.check.Suites ...` runs the suites with assertions enabled. Do not
/// pass an option that reserves a port or a file for one JVM, such as a debugger's options, because
/// a suite's JVM would try to reserve it again. Note that options the JVM reads from the environment
/// variables `JAVA_TOOL_OPTIONS` and `JDK_JAVA_OPTIONS` are applied to a suite twice.
///
/// A suite passes if it exits with 0 after reporting at least one check and no failed check.
/// [Check#report] records what a suite reported in a file this program names. A suite that fails by
/// its own report has already printed why. This program prints a line to standard output for a suite
/// that fails in any other way:
///
/// - It exits with 0 without a report. Its `main` has no checks, or returns before the report.
/// - It exits with 0 after reporting a failure. Its `main` ignores the value [Check#report] returns.
/// - It exits with another code without a report, as after an uncaught exception.
/// - It exits with another code after reporting no failures.
/// - Its file's name before `.java` is not a Java identifier. No JVM is started for it.
///
/// Exit codes:
///
/// - 0 if all suites passed
/// - 1 if a suite failed, or this program was interrupted
/// - 2 if the arguments are wrong, the directory cannot be read or contains no suite, or no
///   temporary directory can be created for the reports
public final class Suites {
    private static final int PASSED = 0;
    private static final int FAILED = 1;
    private static final int BAD_USAGE = 2;

    private static final String SOURCE_SUFFIX = ".java";
    private static final String SUITE_SUFFIX = "Test" + SOURCE_SUFFIX;

    private Suites() {
        throw new AssertionError("no instances");
    }

    /// Runs the suites in a directory and exits with the result.
    ///
    /// @param args the suite directory, then the class path to run the suites with
    public static void main(String[] args) {
        System.exit(run(args));
    }

    /// Runs the suites in a directory and returns the exit code.
    private static int run(String[] args) {
        if (args.length != 2) {
            printError("usage: java -cp <core classes> dev.sideroots.core.check.Suites <test dir> <classpath>");
            return BAD_USAGE;
        }
        try {
            var suites = suiteNames(Path.of(args[0]));
            if (suites.isEmpty()) {
                printError("no *" + SUITE_SUFFIX + " suite in " + args[0]);
                return BAD_USAGE;
            }
            return runAll(suites, args[1]) ? PASSED : FAILED;
        } catch (UncheckedIOException e) {
            printError(e.getMessage() + ": " + e.getCause());
            return BAD_USAGE;
        }
    }

    private static List<String> suiteNames(Path dir) {
        try (var files = Files.list(dir)) {
            return files.filter(Files::isRegularFile)
                    .map(file -> file.getFileName().toString())
                    .filter(name -> name.endsWith(SUITE_SUFFIX))
                    .map(name -> name.substring(0, name.length() - SOURCE_SUFFIX.length()))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read " + dir, e);
        }
    }

    private static boolean runAll(List<String> suites, String classpath) {
        var reports = newReportDirectory();
        var stopping = new AtomicBoolean();
        var running = new AtomicReference<Process>();
        // Runs when this JVM exits, also when it is terminated while a suite is running. The main
        // thread goes on until the JVM halts, and the flag keeps it from starting another suite.
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            stopping.set(true);
            Optional.ofNullable(running.get()).ifPresent(Suites::kill);
            delete(reports);
        }));
        var jvm = new ArrayList<String>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString()));
        jvm.addAll(ManagementFactory.getRuntimeMXBean().getInputArguments());
        var allPassed = true;
        for (var suite : suites) {
            // an interrupt is a request to stop
            if (stopping.get() || Thread.currentThread().isInterrupted()) {
                return false;
            }
            if (!isIdentifier(suite)) {
                printFailure(suite, "not run because its name is not a Java identifier");
                allPassed = false;
                continue;
            }
            // The file appears when the suite reports, and problem() takes a missing file to mean
            // that it never did.
            var report = reports.resolve(suite + ".reported");
            var command = new ArrayList<>(jvm);
            command.addAll(List.of("-D" + ReportFile.PROPERTY + "=" + report, "-cp", classpath, suite));
            allPassed &= exitCode(command, running, stopping).map(exit -> passed(suite, exit, report)).orElse(false);
        }
        return allPassed;
    }

    private static Path newReportDirectory() {
        try {
            return Files.createTempDirectory("suites-");
        } catch (IOException e) {
            throw new UncheckedIOException("cannot create a temporary directory for the reports", e);
        }
    }

    /// Returns true if a name is a Java identifier with none of the characters that the compiler
    /// ignores in one. Those are control and format characters, and no class has one in its name.
    private static boolean isIdentifier(String name) {
        IntPredicate part = point -> Character.isJavaIdentifierPart(point) && !Character.isIdentifierIgnorable(point);
        return Character.isJavaIdentifierStart(name.codePointAt(0)) && name.codePoints().allMatch(part);
    }

    /// Runs a suite and returns its exit code, or empty if its JVM cannot be started or the wait is
    /// interrupted. `running` refers to the suite's process while it runs. A suite that starts while
    /// this JVM is `stopping` is killed.
    private static Optional<Integer> exitCode(List<String> command, AtomicReference<Process> running,
            AtomicBoolean stopping) {
        Process suite;
        try {
            suite = new ProcessBuilder(command).inheritIO().start();
        } catch (IOException e) {
            printError("cannot run " + command.getLast() + ": " + e.getMessage());
            return Optional.empty();
        }
        running.set(suite);
        // The shutdown hook may have looked for a running suite before this one was set.
        if (stopping.get()) {
            kill(suite);
        }
        try {
            return Optional.of(suite.waitFor());
        } catch (InterruptedException e) {
            kill(suite);
            Thread.currentThread().interrupt();
            printError("interrupted while waiting for " + command.getLast());
            return Optional.empty();
        } finally {
            running.set(null);
        }
    }

    private static boolean passed(String suite, int exit, Path report) {
        var problem = problem(exit, report);
        problem.ifPresent(reason -> printFailure(suite, reason));
        return exit == PASSED && problem.isEmpty();
    }

    /// Prints the line that says why a suite failed. Control characters in the suite's name are written
    /// as escapes.
    private static void printFailure(String suite, String reason) {
        System.out.println(Format.escape(suite + ": " + reason, ""));
    }

    /// Returns what was wrong with the way a suite ended, if anything.
    private static Optional<String> problem(int exit, Path report) {
        if (Files.notExists(report)) {
            var hint = exit == PASSED ? ". End main with System.exit(Check.report(...))" : "";
            return Optional.of("exited with " + exit + " without a report" + hint);
        }
        var clean = ReportFile.isClean(report);
        if (exit == PASSED && !clean) {
            return Optional.of("reported a failure but exited with 0. Pass the result of Check.report to System.exit");
        }
        if (exit != PASSED && clean) {
            return Optional.of("exited with " + exit + " after reporting no failures");
        }
        // Either the suite passed, or it failed by its own report and has already printed why.
        return Optional.empty();
    }

    private static void kill(Process suite) {
        suite.descendants().forEach(ProcessHandle::destroyForcibly);
        suite.destroyForcibly();
    }

    private static void delete(Path reports) {
        try (var files = Files.list(reports)) {
            for (var file : files.toList()) {
                Files.deleteIfExists(file);
            }
            Files.deleteIfExists(reports);
        } catch (IOException _) {
            // what cannot be deleted is left in the temporary directory
        }
    }

    /// Prints a line to standard error. A file name or an argument in it may contain anything, and
    /// control characters are written as escapes.
    private static void printError(String line) {
        System.err.println(Format.escape(line, ""));
    }
}
