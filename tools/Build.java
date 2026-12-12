import module java.base;
import dev.sideroots.core.build.Project;

/// Builds and tests this library with its own [Project] class.
///
///     java -cp out/build tools/Build.java build <repository root>
///     java -cp out/build tools/Build.java test <repository root>
///
/// Use `build.sh` and `test.sh` to run it. They first compile the package `dev.sideroots.core.build`
/// into `out/build`, because the jar that contains the package does not exist before this build.
///
/// This file adds three checks to the inherited steps. After a build it checks which packages the
/// module exports. After a test it runs a suite that must fail, and then the README's example.
///
/// The exit codes are those of [Project#start].
public final class Build extends Project {

    // What the suite runner exits with when a suite failed.
    private static final int SOME_FAILED = 1;

    private static final Set<String> EXPORTED = Set.of("dev.sideroots.core.check", "dev.sideroots.core.json");

    private static final String CANARY = "canary";
    private static final String TEST = "test";

    // The README's first java block, and the line the README says the block prints.
    private static final Pattern EXAMPLE = Pattern.compile("```java\\n(.*?)```", Pattern.DOTALL);
    private static final Pattern EXAMPLE_OUTPUT = Pattern.compile("It prints `([^`]+)` and exits with 0\\.");

    Build(Path root) {
        super("core", root);
    }

    public static void main(String[] args) {
        System.exit(Project.start(Build::new, args));
    }

    @Override
    protected List<Path> sources() {
        return List.of(root().resolve("core"));
    }

    @Override
    protected Path suites() {
        return root().resolve("core").resolve("test");
    }

    @Override
    protected Path jar() {
        return out().resolve("sideroots-core.jar");
    }

    @Override
    protected boolean build() {
        return super.build() && checkExports();
    }

    @Override
    protected boolean test() {
        return super.test() && checkCanary() && checkExample();
    }

    /// Checks that the jar is a module that exports exactly the packages in [#EXPORTED]. The suites
    /// cannot check this, because they use the library on the class path, where a module descriptor has
    /// no effect.
    private boolean checkExports() {
        var exports = ModuleFinder.of(jar())
                .findAll()
                .stream()
                .flatMap(module -> module.descriptor().exports().stream())
                .map(ModuleDescriptor.Exports::source)
                .collect(Collectors.toCollection(TreeSet::new));
        if (exports.equals(EXPORTED)) {
            return true;
        }
        warn("the module in the jar exports " + exports + ", expected " + new TreeSet<>(EXPORTED));
        // The jar must not be used, so it is deleted.
        try {
            Files.deleteIfExists(jar());
        } catch (IOException e) {
            throw new UncheckedIOException("cannot delete " + jar(), e);
        }
        return false;
    }

    /// Runs a suite that must fail, and checks that the runner exits as it does for a failed suite. If
    /// `Check` or `Suites` ever reported every suite as passed, the library's own suites would still
    /// pass, but this check would fail.
    private boolean checkCanary() {
        var canary = runner(root().resolve("tools").resolve(CANARY), out().resolve(TEST).resolve(CANARY))
                .orElseThrow(() -> new Failure("the suite that must fail does not compile"));
        var code = run(canary.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD));
        if (code != SOME_FAILED) {
            warn("the suite that must fail exited with " + code + ", expected " + SOME_FAILED
                    + ". Check or Suites no longer reports failures");
        }
        return code == SOME_FAILED;
    }

    /// Runs the README's example against the classes that were just tested, and checks that it prints
    /// the line the README says it prints and exits with 0.
    private boolean checkExample() {
        var directory = out().resolve(TEST).resolve("example");
        var source = directory.resolve("Example.java");
        var output = directory.resolve("output.txt");
        String expected;
        try {
            var readme = Files.readString(root().resolve("README.md"));
            var example = EXAMPLE.matcher(readme);
            var stated = EXAMPLE_OUTPUT.matcher(readme);
            if (!example.find() || !stated.find()) {
                warn("README.md must have a java block and say what it prints");
                return false;
            }
            expected = stated.group(1);
            Files.createDirectories(directory);
            Files.writeString(source, example.group(1));
        } catch (IOException e) {
            throw new UncheckedIOException("cannot prepare the README's example", e);
        }
        var classes = out().resolve(TEST).resolve("classes");
        // Only standard output is compared. A JVM that reads options from the environment prints a
        // line about them to standard error.
        var code = run(new ProcessBuilder(java().toString(), "-cp", classes.toString(), source.toString())
                .redirectOutput(output.toFile()));
        String printed;
        try {
            printed = Files.readString(output).strip();
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read " + output, e);
        }
        if (code == 0 && printed.equals(expected)) {
            return true;
        }
        // warn prints the control characters in the line as escapes
        var firstLine = printed.lines().findFirst().orElse("");
        warn("the README's example exited with " + code + ". Its first line of output is \"" + firstLine
                + "\". The README says it prints \"" + expected + "\"");
        return false;
    }
}
