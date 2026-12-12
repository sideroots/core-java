import dev.sideroots.core.check.Check;

// A suite that must fail. The build runs it after the library's own suites and expects the runner
// to report a failure. If this suite ever passes, `Check` or `Suites` has stopped reporting
// failures, and the results of the other suites cannot be trusted.

void main() {
    System.exit(Check.report("canary", List.of(Check.equal("this check always fails", () -> 1, 2))));
}
