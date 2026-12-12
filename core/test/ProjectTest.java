import dev.sideroots.core.build.Project;
import dev.sideroots.core.check.Check;

// The suite for Project. It writes a small project to a temporary directory, with a build program
// that extends Project, and runs that program from source in a separate JVM, the way a project's
// scripts do.

static final int DONE = 0;
static final int FAILED = 1;
static final int BAD_USAGE = 2;

// The class file version of Java 25, the release a project is compiled for.
static final int CLASS_FILE_VERSION = 69;

static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();
static final String USAGE = "usage: <build program> build|test <project root>";
static final String PACKED = "fixture: packed out/fixture.jar";
static final String EXTRA_STEP = "fixture: the extra step ran";
static final String NO_SUITE = "fixture: no <Name>Test.java file directly in test";
static final String BAD_SOURCES = "fixture: sources() must return at least one directory, and none of them may be the"
        + " project root";
static final String NO_SRC = " is not the project root: directory src not found";
static final String HELLO_CLASS = "Hello.class";
static final String STOPPED = "fixture: stopped " + JAVA + " because the JVM is shutting down";

// The environment variables the fixture's build program reads.
static final String SUITES = "FIXTURE_SUITES";
static final String LIBRARY = "FIXTURE_LIBRARY";
static final String JAR = "FIXTURE_JAR";
static final String INTO = "FIXTURE_INTO";
static final String RUN = "FIXTURE_RUN";
static final String SOURCES = "FIXTURE_SOURCES";
static final String BUG = "FIXTURE_BUG";
static final String COMMAND = "FIXTURE_COMMAND";
static final String PID = "FIXTURE_PID";
static final String AT_EXIT = "FIXTURE_AT_EXIT";

void main() throws IOException, InterruptedException {
    var tmp = Files.createTempDirectory("project-test-");
    int code;
    try {
        var checks = new ArrayList<Check>();
        checks.addAll(building(tmp));
        checks.addAll(packing(tmp));
        checks.addAll(testing(tmp));
        checks.addAll(relativePaths(tmp));
        checks.addAll(errors(tmp));
        checks.addAll(running(tmp));
        checks.addAll(terminating(tmp));
        code = Check.report("Project", checks);
    } finally {
        Fixtures.deleteRecursively(tmp);
    }
    System.exit(code);
}

List<Check> building(Path tmp) throws IOException, InterruptedException {
    var broken = Map.of("src/Broken.java", BROKEN, "test/HelloTest.java", PASSES);
    var reads = Map.of("src/Reads.java", READS);
    var accent = Map.of("src/Hello.java", ACCENT);
    var sourcesOnly = Map.of("src/Hello.java", HELLO);
    var latin1 = Map.of(RUN, "yes", "JDK_JAVA_OPTIONS", "-Dfile.encoding=ISO-8859-1");
    var oddJar = Map.of(JAR, "out/odd\u001b[31m.jar");
    // one build, for the checks that look at what a build of the simple project prints and writes
    var root = project(tmp, "simple", SIMPLE);
    var simple = build(root, "build");
    return List.of(Check.equal("build prints the jar it packed", () -> simple.printed(PACKED), true),
            Check.equal("build exits with 0 after packing the jar", simple::exit, DONE),
            Check.equal("build runs an overriding step after the inherited one",
                    () -> inOrder(simple.lines(), PACKED, EXTRA_STEP), true),
            // can only fail on a JDK newer than 25, whose compiler targets a later release
            Check.equal("build compiles for Java 25", () -> classFileVersion(root), CLASS_FILE_VERSION),
            Check.equal("build ignores a directory named like a Java file",
                    () -> build(mkdirs(project(tmp, "directory", sourcesOnly), "src/Folder.java"), "build").exit(),
                    DONE),
            Check.equal("build succeeds without suites",
                    () -> build(project(tmp, "alone", sourcesOnly), "build").exit(), DONE),
            Check.equal("build reads the sources as UTF-8 when the default encoding is another",
                    () -> buildWith(project(tmp, "encoding", accent), "build", latin1).printed("the jar says 1"), true),
            Check.equal("build escapes control characters in the name of the jar it packed",
                    () -> buildWith(project(tmp, "odd-jar", sourcesOnly), "build", oddJar).lines().getFirst(),
                    "fixture: packed out/odd\\u001b[31m.jar"),
            Check.equal("build fails when a source does not compile",
                    () -> build(project(tmp, "broken", broken), "build").exit(), FAILED),
            Check.equal("build packs no jar and runs no later step when a source does not compile",
                    () -> failedBuildLeavesNothing(tmp, broken), true),
            Check.equal("build deletes the jar from an earlier build when it fails", () -> jarSurvivesFailedBuild(tmp),
                    false),
            Check.equal("build does not compile against its own class path",
                    () -> buildWith(project(tmp, "not-listed", reads), "build", Map.of()).exit(), FAILED),
            Check.equal("build compiles against the libraries the project lists",
                    () -> buildWith(project(tmp, "listed", reads), "build", Map.of(LIBRARY, libraryPath().toString()))
                            .exit(),
                    DONE));
}

List<Check> packing(Path tmp) {
    var inPackage = Map.of("src/Hello.java", HELLO, "src/app/deep/Named.java", NAMED);
    var withLicense = Map.of("src/Hello.java", HELLO, "LICENSE", "the license");
    return List.of(
            Check.equal("build packs the program's classes without the suites",
                    () -> jarAfterBuild(project(tmp, "classes", SIMPLE), Map.of()), List.of(HELLO_CLASS)),
            Check.equal("build packs a class in a package",
                    () -> jarAfterBuild(project(tmp, "package", inPackage), Map.of()),
                    List.of(HELLO_CLASS, "app/deep/Named.class")),
            Check.equal("build leaves out suites that are inside the source directory",
                    () -> jarAfterBuild(project(tmp, "nested", SUITES_IN_SRC), Map.of(SUITES, "src/test")),
                    List.of(HELLO_CLASS)),
            Check.equal("build packs the LICENSE file under META-INF",
                    () -> jarAfterBuild(project(tmp, "license", withLicense), Map.of()),
                    List.of(HELLO_CLASS, "META-INF/LICENSE")),
            Check.equal("build leaves out a class whose source was deleted", () -> jarAfterDeletingSource(tmp),
                    List.of(HELLO_CLASS)));
}

List<Check> testing(Path tmp) throws IOException, InterruptedException {
    var failing = Map.of("src/Hello.java", HELLO, "test/HelloTest.java", FAILS);
    var doesNotCompile = Map.of("src/Hello.java", HELLO, "test/HelloTest.java", DOES_NOT_COMPILE);
    var passing = build(project(tmp, "passes", SIMPLE), "test");
    return List.of(Check.equal("test prints a suite's report", () -> passing.printed("Hello: 2 checks passed"), true),
            Check.equal("test exits with 0 when the suites pass", passing::exit, DONE),
            Check.equal("test fails when a check fails", () -> build(project(tmp, "fails", failing), "test").exit(),
                    FAILED),
            Check.equal("test fails when a suite does not compile",
                    () -> build(project(tmp, "does-not-compile", doesNotCompile), "test").exit(), FAILED),
            Check.equal("test runs suites that are inside the source directory",
                    () -> buildWith(project(tmp, "inside", SUITES_IN_SRC), "test", Map.of(SUITES, "src/test")).exit(),
                    DONE),
            Check.equal("test passes for a module that requires a library",
                    () -> buildWith(project(tmp, "modular", MODULAR), "test",
                            Map.of(LIBRARY, compileLibraryModule(tmp).toString())).exit(),
                    DONE),
            Check.equal("test does not change the output of build", () -> testKeepsBuildOutput(tmp), true),
            Check.equal("test compiles the current sources and does not use the jar", () -> testAfterSourceChange(tmp),
                    FAILED),
            Check.equal("test deletes what an earlier test left in out/test", () -> testKeepsStaleClass(tmp), false));
}

List<Check> relativePaths(Path tmp) throws IOException, InterruptedException {
    // one project, built and tested once, whose build program names these paths relative to the root
    var root = project(tmp, "relative", MODULAR);
    var library = root.relativize(compileLibraryModule(root));
    var paths = Map.of(LIBRARY, library.toString(), JAR, "out/relative.jar", INTO, "out/again");
    buildWith(root, "build", paths);
    buildWith(root, "test", paths);
    return List.of(
            Check.equal("build compiles against a library at a path relative to the root",
                    () -> Files.exists(root.resolve("out/classes/program/Uses.class")), true),
            Check.equal("build packs the jar at a path relative to the root",
                    () -> Files.exists(root.resolve("out/relative.jar")), true),
            Check.equal("runner compiles suites into a directory at a path relative to the root",
                    () -> Files.exists(root.resolve("out/again/UsesTest.class")), true));
}

List<Check> errors(Path tmp) throws IOException, InterruptedException {
    var suitesOnly = Map.of("test/HelloTest.java", PASSES);
    var sourcesOnly = Map.of("src/Hello.java", HELLO);
    var deep = Map.of("src/Hello.java", HELLO, "test/deeper/HelloTest.java", PASSES);
    var noSuite = Map.of("src/Hello.java", HELLO, "test/Extra.java", EXTRA);
    var jar = tmp.resolve("jar-is-a-directory/out/fixture.jar");
    var thirdArgument = project(tmp, "third-argument", SIMPLE);
    var noArguments = build(project(tmp, "no-arguments", SIMPLE));
    var noSources = build(project(tmp, "no-src", suitesOnly), "build");
    var bug = buildWith(project(tmp, "bug", SIMPLE), "build", Map.of(BUG, "yes"));
    return List.of(Check.equal("start exits with 2 when it gets no arguments", noArguments::exit, BAD_USAGE),
            Check.equal("start prints the usage when it gets no arguments", () -> noArguments.printed(USAGE), true),
            Check.equal("start exits with 2 when it gets a step and no root",
                    () -> launch(project(tmp, "no-root", SIMPLE), Map.of(), List.of("build")).exit(), BAD_USAGE),
            Check.equal("start exits with 2 and prints the usage when it gets a third argument",
                    () -> launch(thirdArgument, Map.of(), List.of("build", thirdArgument.toString(), "extra")),
                    new Run(BAD_USAGE, List.of(USAGE))),
            Check.equal("start exits with 2 for an unknown step",
                    () -> build(project(tmp, "unknown", SIMPLE), "deploy").exit(), BAD_USAGE),
            Check.equal("start exits with 2 when the source directory is missing", noSources::exit, BAD_USAGE),
            Check.equal("start names the missing source directory",
                    () -> noSources.lines()
                            .stream()
                            .anyMatch(line -> line.startsWith("fixture: ") && line.endsWith(NO_SRC)),
                    true),
            Check.equal("start escapes control characters in the name of the project root",
                    () -> build(project(tmp, "odd\u001b[31m", suitesOnly), "build"),
                    new Run(BAD_USAGE, List.of("fixture: " + tmp.resolve("odd\\u001b[31m") + NO_SRC))),
            Check.equal("test fails when the suite directory is missing",
                    () -> build(project(tmp, "no-test", sourcesOnly), "test"), new Run(FAILED, List.of(NO_SUITE))),
            Check.equal("test fails when the suite directory has no suite",
                    () -> build(mkdirs(project(tmp, "empty-test", sourcesOnly), "test"), "test"),
                    new Run(FAILED, List.of(NO_SUITE))),
            Check.equal("test does not look for suites in subdirectories",
                    () -> build(project(tmp, "deep", deep), "test"), new Run(FAILED, List.of(NO_SUITE))),
            Check.equal("test fails when the suite directory has Java files but no suite",
                    () -> build(project(tmp, "no-suite", noSuite), "test"), new Run(FAILED, List.of(NO_SUITE))),
            Check.equal("build fails when a library is missing",
                    () -> buildWith(project(tmp, "no-library", sourcesOnly), "build",
                            Map.of(LIBRARY, "lib/missing.jar")),
                    new Run(FAILED, List.of("fixture: no library at lib/missing.jar"))),
            Check.equal("build fails when the source directory has no Java files",
                    () -> build(mkdirs(project(tmp, "empty-src", NO_FILES), "src"), "build"),
                    new Run(FAILED, List.of("fixture: no Java source files under src"))),
            Check.equal("build rejects the project root as a source directory",
                    () -> buildWith(project(tmp, "root-as-src", SIMPLE), "build", Map.of(SOURCES, ".")),
                    new Run(FAILED, List.of(BAD_SOURCES))),
            Check.equal("build rejects an empty list of source directories",
                    () -> buildWith(project(tmp, "no-sources", SIMPLE), "build", Map.of(SOURCES, "")),
                    new Run(FAILED, List.of(BAD_SOURCES))),
            Check.equal("start prints one line when the output directory cannot be created",
                    () -> failsInOneLine(buildWhereOutIsAFile(tmp), "fixture: cannot empty "), true),
            Check.equal("start prints one line when the jar from an earlier build cannot be deleted",
                    () -> build(mkdirs(project(tmp, "jar-is-a-directory", SIMPLE), "out/fixture.jar/not-empty"),
                            "build"),
                    new Run(FAILED,
                            List.of("fixture: cannot delete " + jar + ": java.nio.file.DirectoryNotEmptyException: "
                                    + jar))),
            Check.equal("start does not catch an exception that is not a Failure",
                    () -> List.of(bug.printedLineStarting("Exception in thread"), bug.printedLineStarting("fixture: ")),
                    List.of(true, false)),
            Check.equal("Project rejects a blank name", () -> nameRejection(" "),
                    "project name must not be blank or contain a file separator: \" \""),
            Check.throwing("Project rejects a name with a file separator", IllegalArgumentException.class,
                    () -> new Probe("a/b", tmp)),
            Check.equal("root returns a normalized path", () -> new Probe("probe", tmp.resolve("a/../b")).path(),
                    tmp.resolve("b")));
}

List<Check> running(Path tmp) {
    return List.of(
            Check.equal("run prints a process's output when the command does not redirect it",
                    () -> buildWith(project(tmp, "runs", SIMPLE), "build", Map.of(RUN, "yes"))
                            .printed("the jar says hello"),
                    true),
            Check.equal("run prints a process's standard error",
                    () -> buildRunning(tmp, "stderr", TO_STDERR).printed("printed to standard error"), true),
            Check.equal("run gives a process no input",
                    () -> buildRunning(tmp, "stdin", READS_INPUT).printed("no input"), true),
            Check.equal("start prints one line when a command cannot be started",
                    () -> failsInOneLine(buildWith(project(tmp, "no-such-program", SIMPLE), "build",
                            Map.of(COMMAND, "no-such-program")), "fixture: cannot start no-such-program: "),
                    true),
            Check.equal("run terminates the process and fails when the JVM is already shutting down",
                    () -> buildRunningAtExit(tmp).printed(STOPPED), true),
            Check.equal("run terminates the process and fails when the wait is interrupted", () -> interruptedRun(tmp),
                    List.of("interrupted while waiting for " + JAVA, true, false)));
}

List<Check> terminating(Path tmp) {
    return List.of(
            Check.equal("test terminates the running suite when the build is terminated", () -> suiteSurvivesBuild(tmp),
                    false),
            Check.equal("run terminates a process's children when the build is terminated",
                    () -> childSurvivesBuild(tmp), false));
}

// The fixture's build program. Its sources are in src and its suites in test, unless
// FIXTURE_SOURCES or FIXTURE_SUITES names another directory. It uses the library that
// FIXTURE_LIBRARY names, if that is set. With FIXTURE_BUG set, its build throws an
// IllegalStateException. After the inherited build it prints a line, then runs the program from
// its jar if FIXTURE_RUN is set, or the command in FIXTURE_COMMAND (one argument per line). With
// FIXTURE_AT_EXIT set, it runs the command when its JVM exits, and waits there for the process.
// An empty FIXTURE_SOURCES means no source directory. The jar is the one FIXTURE_JAR names, if
// that is set. With FIXTURE_INTO set, the inherited test is followed by a second run of the
// suites, compiled into the directory it names.
static final String BUILD = """
        import module java.base;
        import dev.sideroots.core.build.Project;

        public final class Build extends Project {
            Build(Path root) {
                super("fixture", root);
            }

            @Override
            protected List<Path> sources() {
                var sources = Optional.ofNullable(System.getenv("FIXTURE_SOURCES")).orElse("src");
                return sources.isEmpty() ? List.of() : List.of(Path.of(sources));
            }

            @Override
            protected Path suites() {
                return Path.of(Optional.ofNullable(System.getenv("FIXTURE_SUITES")).orElse("test"));
            }

            @Override
            protected List<Path> libraries() {
                return Optional.ofNullable(System.getenv("FIXTURE_LIBRARY")).map(Path::of).stream().toList();
            }

            @Override
            protected Path jar() {
                return Optional.ofNullable(System.getenv("FIXTURE_JAR")).map(Path::of).orElseGet(super::jar);
            }

            @Override
            protected boolean build() {
                if (System.getenv("FIXTURE_BUG") != null) {
                    throw new IllegalStateException("a bug in the build program");
                }
                if (!super.build()) {
                    return false;
                }
                say("the extra step ran");
                var command = System.getenv("FIXTURE_COMMAND");
                if (command != null && System.getenv("FIXTURE_AT_EXIT") != null) {
                    Runtime.getRuntime().addShutdownHook(new Thread(() -> runAtExit(command)));
                    return true;
                }
                if (command != null) {
                    return run(new ProcessBuilder(command.split("\\n"))) == 0;
                }
                return System.getenv("FIXTURE_RUN") == null
                        || run(new ProcessBuilder(java().toString(), "-cp", jar().toString(), "Hello")) == 0;
            }

            private void runAtExit(String command) {
                try {
                    run(new ProcessBuilder(command.split("\\n")));
                } catch (Failure e) {
                    warn(e.getMessage());
                } finally {
                    ProcessHandle.current().children().forEach(child -> child.onExit().join());
                }
            }

            @Override
            protected boolean test() {
                if (!super.test()) {
                    return false;
                }
                var into = System.getenv("FIXTURE_INTO");
                return into == null || runner(suites(), Path.of(into)).map(this::run).orElse(1) == 0;
            }

            public static void main(String[] args) {
                System.exit(Project.start(Build::new, args));
            }
        }
        """;

// The fixture's sources.
static final String HELLO = """
        public final class Hello {
            public static String greeting() {
                return "hello";
            }

            public static void main(String[] args) {
                System.out.println("the jar says " + greeting());
            }
        }
        """;
static final String CHANGED = HELLO.replace("return \"hello\"", "return \"changed\"");
// The source contains the letter itself, which is one character only if the file is read as UTF-8.
static final String ACCENT = """
        public final class Hello {
            public static void main(String[] args) {
                System.out.println("the jar says " + "%c".length());
            }
        }
        """.formatted('é');
static final String EXTRA = """
        public final class Extra {}
        """;
static final String NAMED = """
        package app.deep;

        public final class Named {}
        """;
static final String BROKEN = """
        public final class Broken {
            int missing = ;
        }
        """;
static final String READS = """
        import dev.sideroots.core.json.Json;

        public final class Reads {
            public static Json empty() {
                return Json.parse("{}");
            }
        }
        """;

// The fixture's suites.
static final String PASSES = """
        import dev.sideroots.core.check.Check;

        void main() {
            System.exit(Check.report("Hello", List.of(Check.equal("greeting returns hello", Hello::greeting, "hello"),
                    Check.equal("greeting has five letters", () -> Hello.greeting().length(), 5))));
        }
        """;
static final String FAILS = PASSES.replace("\"hello\"),", "\"goodbye\"),");
static final String DOES_NOT_COMPILE = """
        void main() {
            System.exit(NoSuchClass.report());
        }
        """;
static final String SLEEPS = """
        void main() throws IOException, InterruptedException {
            Files.writeString(Path.of(System.getenv("FIXTURE_PID")), String.valueOf(ProcessHandle.current().pid()));
            Thread.sleep(Duration.ofMinutes(10));
        }
        """;

// Programs the fixture's build starts through FIXTURE_COMMAND, each run from its source file.
static final String TO_STDERR = """
        void main() {
            System.err.println("printed to standard error");
        }
        """;
static final String READS_INPUT = """
        void main() throws IOException {
            System.out.println(System.in.read() < 0 ? "no input" : "some input");
        }
        """;
static final String SPAWNS = """
        void main(String[] args) throws IOException, InterruptedException {
            var java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
            var child = new ProcessBuilder(java, args[0]).inheritIO().start();
            Files.writeString(Path.of(System.getenv("FIXTURE_PID")), String.valueOf(child.pid()));
            child.waitFor();
        }
        """;
static final String WAITS = """
        void main() throws InterruptedException {
            Thread.sleep(Duration.ofMinutes(10));
        }
        """;

// A library that is a module, a program that is a module and requires it, and the program's suite.
static final String LIBRARY_MODULE = """
        module fixture.library {
            exports library;
        }
        """;
static final String LIBRARY_CLASS = """
        package library;

        public final class Lib {
            public static String name() {
                return "library";
            }
        }
        """;
static final String PROGRAM_MODULE = """
        module fixture.program {
            requires fixture.library;

            exports program;
        }
        """;
static final String PROGRAM_CLASS = """
        package program;

        public final class Uses {
            public static String name() {
                return library.Lib.name();
            }
        }
        """;
static final String PROGRAM_SUITE = """
        import dev.sideroots.core.check.Check;

        void main() {
            System.exit(Check.report("Uses",
                    List.of(Check.equal("name returns the library's name", program.Uses::name, "library"))));
        }
        """;

// The files of a project, by their path under its root. The build program is added to them.
static final Map<String, String> SIMPLE = Map.of("src/Hello.java", HELLO, "test/HelloTest.java", PASSES);
static final Map<String, String> SUITES_IN_SRC = Map.of("src/Hello.java", HELLO, "src/test/HelloTest.java", PASSES);
static final Map<String, String> MODULAR = Map.of("src/module-info.java", PROGRAM_MODULE, "src/program/Uses.java",
        PROGRAM_CLASS, "test/UsesTest.java", PROGRAM_SUITE);
static final Map<String, String> NO_FILES = Map.of();

/// The result of running a build program.
///
/// @param exit  the exit code
/// @param lines the lines that the program and the processes it started printed, to either stream
record Run(int exit, List<String> lines) {

    boolean printed(String line) {
        return lines.contains(line);
    }

    boolean printedLineStarting(String start) {
        return lines.stream().anyMatch(line -> line.startsWith(start));
    }
}

/// A project in this JVM, for what cannot be seen from outside a build program.
static final class Probe extends Project {

    Probe(String name, Path root) {
        super(name, root);
    }

    @Override
    protected List<Path> sources() {
        return List.of(Path.of("src"));
    }

    @Override
    protected Path suites() {
        return Path.of("test");
    }

    Path path() {
        return root();
    }

    int start(ProcessBuilder command) {
        return run(command);
    }
}

/// Writes a project to a new directory under `tmp`, with the build program and the given files, and
/// returns its root.
Path project(Path tmp, String name, Map<String, String> files) throws IOException {
    var root = Files.createDirectories(tmp.resolve(name));
    var all = new HashMap<>(files);
    all.put("tools/Build.java", BUILD);
    for (var file : all.entrySet()) {
        var path = root.resolve(file.getKey());
        Files.createDirectories(path.getParent());
        Files.writeString(path, file.getValue());
    }
    return root;
}

Path mkdirs(Path root, String... names) throws IOException {
    for (var name : names) {
        Files.createDirectories(root.resolve(name));
    }
    return root;
}

/// Runs a project's build program with the given step and the project's root, or with no arguments
/// if no step is given.
Run build(Path root, String... step) throws IOException, InterruptedException {
    var arguments = new ArrayList<>(List.of(step));
    if (!arguments.isEmpty()) {
        arguments.add(root.toString());
    }
    return launch(root, Map.of(), arguments);
}

Run buildWith(Path root, String step, Map<String, String> environment) throws IOException, InterruptedException {
    return launch(root, environment, List.of(step, root.toString()));
}

/// Runs a project's build program from source in a separate JVM, with this library on the class
/// path, the way a project's scripts do. Its output goes to a file and not to a pipe, which a
/// process it leaves behind would keep open.
Run launch(Path root, Map<String, String> environment, List<String> arguments)
        throws IOException, InterruptedException {
    var output = Files.createTempFile("project-test-", ".out");
    try {
        var process = command(root, arguments).redirectErrorStream(true).redirectOutput(output.toFile());
        process.environment().putAll(environment);
        return new Run(Fixtures.exitCode(process.start()), Fixtures.lines(output));
    } finally {
        Files.delete(output);
    }
}

ProcessBuilder command(Path root, List<String> arguments) {
    var command = new ArrayList<>(
            List.of("-cp", System.getProperty("java.class.path"), root.resolve("tools/Build.java").toString()));
    command.addAll(arguments);
    var java = Fixtures.java(command);
    // the fixture reads only the variables a check sets
    java.environment().keySet().removeIf(name -> name.startsWith("FIXTURE_"));
    return java;
}

/// Builds a project whose build then runs a program from its source file.
Run buildRunning(Path tmp, String name, String program) throws IOException, InterruptedException {
    var root = project(tmp, name, Map.of("src/Hello.java", HELLO, "Program.java", program));
    return buildWith(root, "build", Map.of(COMMAND, JAVA + "\n" + root.resolve("Program.java")));
}

/// Builds a project whose build starts a program from a shutdown hook. The program would wait for
/// ten minutes, and the build's JVM exits when the program has.
Run buildRunningAtExit(Path tmp) throws IOException, InterruptedException {
    var root = project(tmp, "at-exit", Map.of("src/Hello.java", HELLO, "Waits.java", WAITS));
    return buildWith(root, "build", Map.of(COMMAND, JAVA + "\n" + root.resolve("Waits.java"), AT_EXIT, "yes"));
}

Run buildWhereOutIsAFile(Path tmp) throws IOException, InterruptedException {
    var root = project(tmp, "out-is-a-file", SIMPLE);
    Files.writeString(root.resolve("out"), "a file where the directory goes");
    return build(root, "build");
}

/// Returns true if a run failed with one line that starts with the given text, and no stack trace.
boolean failsInOneLine(Run run, String start) {
    return run.exit() == FAILED && run.lines().stream().filter(line -> line.startsWith(start)).count() == 1
            && run.lines().stream().noneMatch(line -> line.contains("Exception in thread"));
}

boolean inOrder(List<String> lines, String first, String second) {
    return lines.contains(first) && lines.indexOf(first) < lines.indexOf(second);
}

List<String> jarAfterBuild(Path root, Map<String, String> environment) throws IOException, InterruptedException {
    buildWith(root, "build", environment);
    return jarEntries(root);
}

List<String> jarEntries(Path root) throws IOException {
    try (var jar = new JarFile(root.resolve("out/fixture.jar").toFile())) {
        return jar.stream()
                .filter(Predicate.not(JarEntry::isDirectory))
                .map(JarEntry::getName)
                .filter(Predicate.not(JarFile.MANIFEST_NAME::equals))
                .sorted()
                .toList();
    }
}

List<String> jarAfterDeletingSource(Path tmp) throws IOException, InterruptedException {
    var root = project(tmp, "deleted-source", Map.of("src/Hello.java", HELLO, "src/Extra.java", EXTRA));
    build(root, "build");
    Files.delete(root.resolve("src/Extra.java"));
    build(root, "build");
    return jarEntries(root);
}

boolean failedBuildLeavesNothing(Path tmp, Map<String, String> broken) throws IOException, InterruptedException {
    var root = project(tmp, "leaves-nothing", broken);
    var run = build(root, "build");
    return !Files.exists(root.resolve("out/fixture.jar")) && !run.printed(EXTRA_STEP);
}

boolean jarSurvivesFailedBuild(Path tmp) throws IOException, InterruptedException {
    var root = project(tmp, "earlier-jar", SIMPLE);
    build(root, "build");
    Files.writeString(root.resolve("src/Broken.java"), BROKEN);
    build(root, "build");
    return Files.exists(root.resolve("out/fixture.jar"));
}

int classFileVersion(Path root) throws IOException {
    try (var in = new DataInputStream(Files.newInputStream(root.resolve("out/classes").resolve(HELLO_CLASS)))) {
        // skip the magic number and the minor version
        in.readInt();
        in.readUnsignedShort();
        return in.readUnsignedShort();
    }
}

Path libraryPath() throws URISyntaxException {
    return Path.of(Check.class.getProtectionDomain().getCodeSource().getLocation().toURI());
}

Path compileLibraryModule(Path tmp) throws IOException {
    var sources = Files.createDirectories(tmp.resolve("library-sources").resolve("library"));
    var descriptor = Files.writeString(sources.resolveSibling("module-info.java"), LIBRARY_MODULE);
    var source = Files.writeString(sources.resolve("Lib.java"), LIBRARY_CLASS);
    var classes = tmp.resolve("library");
    var javac = ToolProvider.findFirst("javac").orElseThrow();
    if (javac.run(System.out, System.err, "--release", "25", "-d", classes.toString(), descriptor.toString(),
            source.toString()) != DONE) {
        throw new IllegalStateException("the fixture library does not compile");
    }
    return classes;
}

boolean testKeepsBuildOutput(Path tmp) throws IOException, InterruptedException {
    var root = project(tmp, "keeps-output", SIMPLE);
    build(root, "build");
    var before = buildOutput(root);
    build(root, "test");
    return !before.isEmpty() && before.equals(buildOutput(root));
}

/// Returns the modification times of the files under `out`, except those under `out/test`.
Map<Path, FileTime> buildOutput(Path root) throws IOException {
    var testDir = root.resolve("out/test");
    var times = new TreeMap<Path, FileTime>();
    try (var walk = Files.walk(root.resolve("out"))) {
        for (var path : walk.filter(Files::isRegularFile).filter(path -> !path.startsWith(testDir)).toList()) {
            times.put(path, Files.getLastModifiedTime(path));
        }
    }
    return times;
}

int testAfterSourceChange(Path tmp) throws IOException, InterruptedException {
    var root = project(tmp, "source-change", SIMPLE);
    build(root, "build");
    Files.writeString(root.resolve("src/Hello.java"), CHANGED);
    // The suite still expects what the old source returned, so the test must fail.
    return build(root, "test").exit();
}

boolean testKeepsStaleClass(Path tmp) throws IOException, InterruptedException {
    var root = mkdirs(project(tmp, "stale-class", SIMPLE), "out/test/classes");
    var stale = Files.writeString(root.resolve("out/test/classes/Stale.class"), "left by an earlier test");
    build(root, "test");
    return Files.exists(stale);
}

String nameRejection(String name) {
    try {
        return "accepted by " + new Probe(name, Path.of(""));
    } catch (IllegalArgumentException e) {
        return e.getMessage();
    }
}

/// Starts a process on a thread that is already interrupted, so that the wait for it fails at once.
/// Returns the failure's message, whether the thread is still interrupted, and whether the process
/// is still alive.
List<Object> interruptedRun(Path tmp) throws IOException, InterruptedException {
    var waits = Files.writeString(tmp.resolve("Waits.java"), WAITS);
    var command = Fixtures.java(List.of(waits.toString())).redirectOutput(ProcessBuilder.Redirect.DISCARD);
    var message = "no failure";
    Thread.currentThread().interrupt();
    try {
        new Probe("probe", tmp).start(command);
    } catch (Project.Failure e) {
        message = e.getMessage();
    }
    var interrupted = Thread.interrupted();
    var gone = Fixtures.waitFor(Fixtures.TIMEOUT,
            () -> ProcessHandle.current().children().noneMatch(ProcessHandle::isAlive));
    ProcessHandle.current().children().forEach(ProcessHandle::destroyForcibly);
    return List.of(message, interrupted, !gone);
}

boolean suiteSurvivesBuild(Path tmp) throws IOException, InterruptedException {
    var root = project(tmp, "sleeps", Map.of("src/Hello.java", HELLO, "test/SleepsTest.java", SLEEPS));
    var pid = root.resolve("pid");
    var build = command(root, List.of("test", root.toString()));
    build.environment().put(PID, pid.toString());
    return Fixtures.survives(build, pid);
}

/// Returns true if a process is still alive after the build that ran its parent was terminated. The
/// build runs a command that starts the process and writes its ID to a file.
boolean childSurvivesBuild(Path tmp) throws IOException, InterruptedException {
    var root = project(tmp, "child", Map.of("src/Hello.java", HELLO, "Spawns.java", SPAWNS, "Waits.java", WAITS));
    var pid = root.resolve("pid");
    var build = command(root, List.of("build", root.toString()));
    build.environment().put(PID, pid.toString());
    build.environment()
            .put(COMMAND, String.join("\n", JAVA, root.resolve("Spawns.java").toString(),
                    root.resolve("Waits.java").toString()));
    return Fixtures.survives(build, pid);
}
