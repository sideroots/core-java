import module java.base;
import dev.sideroots.core.check.Check;

/// Helpers for the suites that write files to a temporary directory and start programs on them. The
/// runner does not take this class for a suite, because its name does not end in Test.
final class Fixtures {

    /// How long a process started by a suite gets to start, and to exit.
    static final Duration TIMEOUT = Duration.ofSeconds(30);

    private static final Duration POLL_INTERVAL = Duration.ofMillis(50);

    /// Returns a command that starts a JVM of the JDK that runs this suite. The variables a JVM reads
    /// options from are removed from the command's environment, because a JVM that finds one prints a
    /// line about it.
    static ProcessBuilder java(List<String> arguments) {
        var command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString()));
        command.addAll(arguments);
        var java = new ProcessBuilder(command);
        java.environment().keySet().removeAll(List.of("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS"));
        return java;
    }

    /// Polls a condition until it is true. Returns false if it is still false after the time limit.
    static boolean waitFor(Duration limit, Check.Value<Boolean, IOException> condition)
            throws IOException, InterruptedException {
        var start = System.nanoTime();
        while (!condition.get()) {
            if (System.nanoTime() - start > limit.toNanos()) {
                return false;
            }
            Thread.sleep(POLL_INTERVAL);
        }
        return true;
    }

    /// Waits for a process to exit and returns its exit code. A process that is still running when the
    /// time limit ends is killed with its descendants, and the wait fails.
    static int exitCode(Process process) throws InterruptedException {
        if (!process.waitFor(TIMEOUT)) {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
            process.destroyForcibly();
            throw new IllegalStateException("a process was still running after " + TIMEOUT.toSeconds() + " seconds");
        }
        return process.exitValue();
    }

    /// Returns the lines of a file that a process wrote its output to.
    static List<String> lines(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8).lines().toList();
    }

    /// Waits for a process to write its ID to a file and returns the ID.
    static long processId(Path file) throws IOException, InterruptedException {
        if (!waitFor(TIMEOUT, () -> Files.exists(file) && !Files.readString(file).isEmpty())) {
            throw new IllegalStateException("no process ID was written to " + file);
        }
        return Long.parseLong(Files.readString(file));
    }

    /// Returns true if a process is still alive when the time limit ends. Such a process is killed.
    static boolean staysAlive(long pid) throws IOException, InterruptedException {
        var process = ProcessHandle.of(pid);
        var gone = waitFor(TIMEOUT, () -> process.filter(ProcessHandle::isAlive).isEmpty());
        process.ifPresent(ProcessHandle::destroyForcibly);
        return !gone;
    }

    /// Returns true if a process is still alive after the program that started it was terminated. The
    /// process writes its ID to `pid`. This method starts the program, waits for the ID, terminates the
    /// program the way a signal would, and gives the process time to exit.
    static boolean survives(ProcessBuilder program, Path pid) throws IOException, InterruptedException {
        var started = program.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        try {
            var process = processId(pid);
            started.destroy();
            started.waitFor(TIMEOUT);
            return staysAlive(process);
        } finally {
            started.destroyForcibly();
        }
    }

    /// Deletes a directory and everything in it.
    static void deleteRecursively(Path dir) throws IOException {
        try (var tree = Files.walk(dir)) {
            for (var path : tree.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }
}
