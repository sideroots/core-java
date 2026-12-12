package dev.sideroots.core.build;

import module java.base;

/// Builds a small Java project with the JDK's own tools. It compiles the sources, packs one jar and
/// runs the check suites.
///
/// To use it, extend this class in one file (by convention `tools/Build.java`) and tell it where the
/// sources and the suites are:
///
///     import module java.base;
///     import dev.sideroots.core.build.Project;
///
///     final class Build extends Project {
///         Build(Path root) {
///             super("example", root);
///         }
///
///         @Override
///         protected List<Path> sources() {
///             return List.of(root().resolve("src"));
///         }
///
///         @Override
///         protected Path suites() {
///             return root().resolve("test");
///         }
///
///         public static void main(String[] args) {
///             System.exit(Project.start(Build::new, args));
///         }
///     }
///
/// The JDK runs that file from source, with this library on the class path:
///
///     java -cp sideroots-core.jar tools/Build.java build <project root>
///     java -cp sideroots-core.jar tools/Build.java test <project root>
///
/// `build` compiles the Java files under the source directories into `out/classes` and packs the
/// classes as `out/<name>.jar`, together with the project's `LICENSE` file if there is one. `test`
/// compiles the sources and the suites into `out/test` and runs the suites. It does not change the
/// jar. To pass an option to all JVMs in a build, set `JDK_JAVA_OPTIONS`.
///
/// To add a step, override [#build] or [#test], call the inherited method and continue from its
/// result. [#run] starts a process and waits for it. [#runner] returns the command that runs the
/// suites in a directory.
///
/// A step returns false when the compiler, the `jar` tool or a suite fails. They have printed the
/// reason by then. The methods of this class throw an [UncheckedIOException] or a [Failure] when
/// they cannot do their work, and [#start] prints either as one line. Any other exception is a bug
/// in the build program and is left to the JVM to report.
///
/// Exit codes of [#start]:
///
/// - 0 if the step succeeded
/// - 1 if the step failed, or a check did
/// - 2 if the arguments are wrong, or the directory is not the project's root
public abstract class Project {

    // Classes are compiled for the oldest JDK this library runs on.
    private static final int RELEASE = 25;

    private static final int DONE = 0;
    private static final int FAILED = 1;
    private static final int BAD_USAGE = 2;

    private static final String BUILD = "build";
    private static final String TEST = "test";
    private static final String USAGE = "usage: <build program> " + BUILD + "|" + TEST + " <project root>";

    // A name rather than Suites.class, because this package uses no other class of the library. The
    // library's own build compiles it first, before the rest exists.
    private static final String SUITE_RUNNER = "dev.sideroots.core.check.Suites";

    private static final String SOURCE_SUFFIX = ".java";
    private static final String SUITE_SUFFIX = "Test" + SOURCE_SUFFIX;
    private static final String LICENSE = "LICENSE";

    // The two directories under out. A build writes to the first and a test to the second.
    private static final String CLASSES_DIR = "classes";
    private static final String TEST_DIR = "test";

    private final String name;
    private final Path root;

    /// Creates a build for a project.
    ///
    /// @param name the project's name. The lines that [#say] and [#warn] print start with it, and the
    ///             jar is named after it
    /// @param root the project's root directory
    /// @throws IllegalArgumentException if the name is blank or contains a file separator
    /// @throws NullPointerException     if the name or the root is null
    protected Project(String name, Path root) {
        if (name.isBlank() || name.contains(File.separator)) {
            throw new IllegalArgumentException(
                    "project name must not be blank or contain a file separator: \"" + name + "\"");
        }
        this.name = name;
        this.root = root.toAbsolutePath().normalize();
    }

    /// Returns the directories that contain the program's sources. The Java files under them are
    /// compiled, at any depth, except the files under [#suites] (which may be inside a source
    /// directory). A `module-info.java` among the sources makes the program a module. There must be at
    /// least one source directory, and the root cannot be one, because it also contains the build
    /// program and the output.
    ///
    /// @return the source directories, absolute or relative to the root
    protected abstract List<Path> sources();

    /// Returns the directory that contains the check suites. A suite is a file named `<Name>Test.java`
    /// directly in the directory. Other Java files directly in it are compiled with the suites, for code
    /// that the suites share.
    ///
    /// @return the suite directory, absolute or relative to the root
    protected abstract Path suites();

    /// Returns the jars and class directories the program is compiled and tested against. The default
    /// is an empty list. They are put on the class path, and also on the module path if the program is a
    /// module. This library does not need to be listed for the suites, which are always compiled and run
    /// with it (see [#library]).
    ///
    /// @return the jars and directories the program needs, absolute or relative to the root
    protected List<Path> libraries() {
        return List.of();
    }

    /// Returns the path of the jar the build packs. The default is `out/<name>.jar`.
    ///
    /// @return the jar's path, absolute or relative to the root
    protected Path jar() {
        return out().resolve(name + ".jar");
    }

    /// Compiles the program into `out/classes` and packs it as [#jar]. The jar from an earlier build is
    /// deleted first, and a failed build leaves no jar.
    ///
    /// @return true if the jar was packed
    /// @throws UncheckedIOException if a file cannot be read, written or deleted
    /// @throws Failure              if a library is missing, there are no sources, or the JDK has no
    ///                              `javac` or `jar` tool
    protected boolean build() {
        var classes = out().resolve(CLASSES_DIR);
        var jar = root.resolve(jar());
        empty(classes);
        delete(jar);
        if (!compile(classes, classpath(), programSources())) {
            return false;
        }
        copyLicense(classes);
        if (runTool("jar", "--create", "--file", jar.toString(), "-C", classes.toString(), ".") != DONE) {
            return false;
        }
        say("packed " + root.relativize(jar));
        return true;
    }

    /// Compiles the program and the suites, then runs the suites, each in a separate JVM. It writes
    /// under `out/test`, where it first deletes what an earlier test left, and the suite runner writes
    /// to a temporary directory that it deletes. The output of [#build] is not changed.
    ///
    /// @return true if all suites passed
    /// @throws UncheckedIOException if a file cannot be read, written or deleted, or a JVM cannot be
    ///                              started
    /// @throws Failure              if a library is missing, there are no sources or no suites, the JDK
    ///                              has no `javac` tool, or the wait for the suites is interrupted
    protected boolean test() {
        empty(out().resolve(TEST_DIR));
        return compile(testClasses(), classpath(), programSources())
                && runner(suites(), out().resolve(TEST_DIR).resolve("suites")).map(this::run).orElse(FAILED) == DONE;
    }

    /// {@return the project's root directory, as an absolute and normalized path}
    protected final Path root() {
        return root;
    }

    /// {@return the directory everything is built into, `out` under the root}
    protected final Path out() {
        return root.resolve("out");
    }

    /// {@return the `java` launcher of the JDK that runs this build}
    protected final Path java() {
        return Path.of(System.getProperty("java.home"), "bin", "java");
    }

    /// {@return the jar or directory this library was loaded from}
    protected final Path library() {
        var location = Project.class.getProtectionDomain().getCodeSource().getLocation();
        return Path.of(URI.create(location.toString()));
    }

    /// Compiles the suites in a directory and returns the command that runs them. Call this method
    /// after the inherited [#test], because the suites are compiled against the classes it compiled. The
    /// command is not started. Redirect its output if you need to, then pass it to [#run].
    ///
    /// @param directory the suite directory, absolute or relative to the root
    /// @param into      the directory their classes are written to, absolute or relative to the root
    /// @return the command, or empty if the suites did not compile
    /// @throws Failure              if the directory contains no suite, a library is missing or the JDK
    ///                              has no `javac` tool
    /// @throws UncheckedIOException if the directory cannot be listed
    protected final Optional<ProcessBuilder> runner(Path directory, Path into) {
        var suites = root.resolve(directory).normalize();
        var files = Files.isDirectory(suites) ? javaFiles(suites, 1) : List.<Path>of();
        if (files.stream().noneMatch(file -> file.getFileName().toString().endsWith(SUITE_SUFFIX))) {
            throw new Failure("no <Name>" + SUITE_SUFFIX + " file directly in " + relative(suites));
        }
        var program = prepend(testClasses(),
                Stream.concat(classpath().stream(), Stream.of(library())).distinct().toList());
        var classes = root.resolve(into);
        if (!compile(classes, program, files)) {
            return Optional.empty();
        }
        return Optional.of(new ProcessBuilder(java().toString(), "-cp", join(program), SUITE_RUNNER, suites.toString(),
                join(prepend(classes, program))));
    }

    /// Starts a process and waits for it to exit. Output that the command does not redirect goes to
    /// this build's output. The process has no input unless the command redirects one to it. If this
    /// build is terminated or the wait is interrupted, the process and its descendants are terminated
    /// too.
    ///
    /// @param process the command to start
    /// @return the process's exit code
    /// @throws UncheckedIOException if the process cannot be started
    /// @throws Failure              if the wait is interrupted, or the JVM is shutting down
    protected final int run(ProcessBuilder process) {
        var program = process.command().getFirst();
        // PIPE is the default, and nothing here would read the pipe.
        if (process.redirectOutput() == ProcessBuilder.Redirect.PIPE) {
            process.redirectOutput(ProcessBuilder.Redirect.INHERIT);
        }
        if (process.redirectError() == ProcessBuilder.Redirect.PIPE && !process.redirectErrorStream()) {
            process.redirectError(ProcessBuilder.Redirect.INHERIT);
        }
        Process started;
        try {
            started = process.start();
            if (process.redirectInput() == ProcessBuilder.Redirect.PIPE) {
                // close stdin, so a process that reads it sees the end and doesn't wait forever
                started.getOutputStream().close();
            }
        } catch (IOException e) {
            throw new UncheckedIOException("cannot start " + program, e);
        }
        var hook = new Thread(() -> terminate(started));
        try {
            Runtime.getRuntime().addShutdownHook(hook);
        } catch (IllegalStateException e) {
            // the JVM is already shutting down, and no hook can be added to terminate the process
            terminate(started);
            throw new Failure("stopped " + program + " because the JVM is shutting down", e);
        }
        try {
            return started.waitFor();
        } catch (InterruptedException e) {
            terminate(started);
            Thread.currentThread().interrupt();
            throw new Failure("interrupted while waiting for " + program, e);
        } finally {
            unhook(hook);
        }
    }

    private static void unhook(Thread hook) {
        try {
            Runtime.getRuntime().removeShutdownHook(hook);
        } catch (IllegalStateException _) {
            // the JVM is already shutting down, so the hook is running or has run
        }
    }

    /// Prints a line of progress to standard output, after the project's name. Control characters,
    /// including line breaks, are printed as escapes.
    ///
    /// @param line the text to print
    protected final void say(String line) {
        System.out.println(escaped(name + ": " + line));
    }

    /// Prints an error to standard error, after the project's name. Control characters, including line
    /// breaks, are printed as escapes.
    ///
    /// @param line the text to print
    protected final void warn(String line) {
        System.err.println(escaped(name + ": " + line));
    }

    /// Returns a line with each control character written as a Java escape. A path or an exception's
    /// text in the line may contain anything.
    private static String escaped(String line) {
        var out = new StringBuilder();
        line.codePoints().forEach(point -> {
            if (Character.isISOControl(point)) {
                out.append(String.format("\\u%04x", point));
            } else {
                out.appendCodePoint(point);
            }
        });
        return out.toString();
    }

    /// Runs one step of a build. A build program's `main` passes its arguments to this method and exits
    /// with the result.
    ///
    /// @param project   creates the project from its root directory, usually a constructor reference
    /// @param arguments the step (`build` or `test`), then the project's root directory
    /// @return the exit code (see the class comment)
    public static int start(Function<Path, ? extends Project> project, String... arguments) {
        if (arguments.length != 2) {
            System.err.println(USAGE);
            return BAD_USAGE;
        }
        var build = project.apply(Path.of(arguments[1]));
        try {
            return build.step(arguments[0]);
        } catch (UncheckedIOException failure) {
            build.warn(failure.getMessage() + ": " + failure.getCause());
            return FAILED;
        } catch (Failure failure) {
            build.warn(failure.getMessage());
            return FAILED;
        }
    }

    /// Thrown when a step cannot do its work, for example when a library is missing. [#start] prints
    /// its message as one line and returns the exit code for a failed step.
    public static final class Failure extends RuntimeException {
        private static final long serialVersionUID = 1L;

        /// Creates a failure.
        ///
        /// @param message the line to print
        public Failure(String message) {
            super(message);
        }

        /// Creates a failure that an exception caused.
        ///
        /// @param message the line to print
        /// @param cause   the exception
        public Failure(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private int step(String mode) {
        if (!mode.equals(BUILD) && !mode.equals(TEST)) {
            System.err.println(USAGE);
            return BAD_USAGE;
        }
        var missing = sourceRoots().stream().filter(Predicate.not(Files::isDirectory)).findFirst();
        if (missing.isPresent()) {
            warn(root + " is not the project root: directory " + relative(missing.get()) + " not found");
            return BAD_USAGE;
        }
        return (mode.equals(BUILD) ? build() : test()) ? DONE : FAILED;
    }

    private List<Path> sourceRoots() {
        var roots = sources().stream().map(dir -> root.resolve(dir).normalize()).toList();
        if (roots.isEmpty() || roots.contains(root)) {
            throw new Failure("sources() must return at least one directory, and none of them may be the project root");
        }
        return roots;
    }

    private List<Path> classpath() {
        var libraries = libraries().stream().map(root::resolve).toList();
        for (var library : libraries) {
            if (Files.notExists(library)) {
                throw new Failure("no library at " + relative(library));
            }
        }
        return libraries;
    }

    /// Returns the Java files under the source directories, except those under the suite directory.
    private List<Path> programSources() {
        var suites = root.resolve(suites()).normalize();
        var files = sourceRoots().stream()
                .flatMap(dir -> javaFiles(dir, Integer.MAX_VALUE).stream())
                .filter(file -> !file.startsWith(suites))
                .toList();
        if (files.isEmpty()) {
            throw new Failure("no Java source files under "
                    + sourceRoots().stream().map(this::relative).map(Path::toString).collect(Collectors.joining(", ")));
        }
        return files;
    }

    private Path testClasses() {
        return out().resolve(TEST_DIR).resolve(CLASSES_DIR);
    }

    private boolean compile(Path into, List<Path> classpath, List<Path> files) {
        // -cp is always passed, even when there are no libraries. Without it javac would fall back
        // to the CLASSPATH variable or to the class path of this build.
        var arguments = new ArrayList<>(List.of("--release", String.valueOf(RELEASE), "-encoding", "UTF-8", "-cp",
                join(prepend(into, classpath)), "-d", into.toString()));
        // A module reads its libraries from the module path.
        var module = files.stream().anyMatch(file -> file.endsWith("module-info.java"));
        if (module && !classpath.isEmpty()) {
            arguments.addAll(List.of("--module-path", join(classpath)));
        }
        files.stream().map(Path::toString).forEach(arguments::add);
        return runTool("javac", arguments.toArray(String[]::new)) == DONE;
    }

    private void copyLicense(Path classes) {
        var license = root.resolve(LICENSE);
        if (!Files.isRegularFile(license)) {
            return;
        }
        try {
            var copy = Files.createDirectories(classes.resolve("META-INF")).resolve(LICENSE);
            Files.copy(license, copy, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot copy " + license, e);
        }
    }

    private static void empty(Path dir) {
        try {
            // Delete what is in the directory and keep the directory itself, so that its attributes
            // (an exclusion from backups, for example) are kept too.
            Files.createDirectories(dir);
            try (var walk = Files.walk(dir)) {
                for (var path : walk.filter(Predicate.not(dir::equals)).sorted(Comparator.reverseOrder()).toList()) {
                    Files.delete(path);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("cannot empty " + dir, e);
        }
    }

    private static void delete(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot delete " + file, e);
        }
    }

    private static void terminate(Process process) {
        process.descendants().forEach(ProcessHandle::destroy);
        process.destroy();
    }

    /// Runs one of the JDK's tools in this JVM and returns its exit code.
    private static int runTool(String name, String... arguments) {
        var tool = ToolProvider.findFirst(name).orElseThrow(() -> new Failure("this JDK has no " + name));
        return tool.run(System.out, System.err, arguments);
    }

    private static List<Path> javaFiles(Path dir, int depth) {
        try (var walk = Files.walk(dir, depth)) {
            return walk.filter(Files::isRegularFile)
                    .filter(file -> file.getFileName().toString().endsWith(SOURCE_SUFFIX))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("cannot list " + dir, e);
        }
    }

    private Path relative(Path path) {
        return path.startsWith(root) ? root.relativize(path) : path;
    }

    private static List<Path> prepend(Path first, List<Path> others) {
        return Stream.concat(Stream.of(first), others.stream()).toList();
    }

    private static String join(List<Path> entries) {
        return entries.stream().map(Path::toString).collect(Collectors.joining(File.pathSeparator));
    }
}
