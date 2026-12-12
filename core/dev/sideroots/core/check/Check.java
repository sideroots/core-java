package dev.sideroots.core.check;

import module java.base;

/// The result of an assertion, which the assertion returns instead of throwing.
///
/// [#equal] and [#throwing] return a [Passed] or a [Failed]. They catch anything the code under test
/// throws, and the checks after a failed one still run. [#report] prints the results of a list of
/// checks and returns the suite's exit code.
///
/// A suite is a program whose `main` builds a list of checks and reports it:
///
///     void main() {
///         System.exit(Check.report("Integer", List.of(
///                 Check.equal("parseInt parses a number", () -> Integer.parseInt("42"), 42),
///                 Check.throwing("parseInt rejects a word", NumberFormatException.class,
///                         () -> Integer.parseInt("forty-two")))));
///     }
///
/// If all checks pass, the report is one line. Otherwise it prints the label, the expected value and
/// the actual value of the checks that failed. A suite with no checks fails.
///
/// A check clears the thread's interrupt status after it runs the code under test. An interrupt does
/// not reach the next check.
///
/// To run the suites in a directory, use [Suites].
public sealed interface Check {

    /// A check that passed.
    ///
    /// @param label the check's description
    record Passed(String label) implements Check {

        /// Creates a passed check.
        ///
        /// @throws NullPointerException if the label is null
        public Passed {
            Objects.requireNonNull(label, "label");
        }
    }

    /// A check that failed.
    ///
    /// @param label  the check's description
    /// @param reason the expected value and the actual value, as text
    record Failed(String label, String reason) implements Check {

        /// Creates a failed check.
        ///
        /// @throws NullPointerException if the label or the reason is null
        public Failed {
            Objects.requireNonNull(label, "label");
            Objects.requireNonNull(reason, "reason");
        }
    }

    /// The exit code of a suite whose checks all passed.
    int ALL_PASSED = 0;

    /// The exit code of a suite with a failed check, or with no checks at all.
    int SOME_FAILED = 1;

    /// Supplies the value under test. It can throw anything, including a checked exception or an
    /// `Error`, and [#equal] turns whatever it throws into a failed check.
    ///
    /// @param <T> the type of the value
    /// @param <X> the type the code under test may throw. It only matters when you declare a variable of
    ///            type `Value`. A lambda passed straight to [#equal] can throw anything
    @FunctionalInterface
    interface Value<T, X extends Throwable> {

        /// {@return the value under test}
        ///
        /// @throws X if the code under test throws it
        T get() throws X;
    }

    /// The code under test for [#throwing], which checks the exception it throws.
    ///
    /// @param <X> the type the code under test may throw. It only matters when you declare a variable of
    ///            type `Action`. A lambda passed straight to [#throwing] can throw anything
    @FunctionalInterface
    interface Action<X extends Throwable> {

        /// Runs the code under test.
        ///
        /// @throws X if the code under test throws it
        void run() throws X;
    }

    /// Checks that a value equals the expected value. Arrays are compared by their elements, as by
    /// `Objects.deepEquals`. Note that an array inside a collection is only equal to itself.
    ///
    /// The value comes from calling `actual`. If that call throws, the check fails. It also fails if
    /// `equals` or `toString` throws while the two values are compared or formatted.
    ///
    /// @param label    a short description of the check, printed if it fails
    /// @param actual   supplies the value under test
    /// @param expected the value it must equal
    /// @return a [Passed] if the values are equal, otherwise a [Failed]
    /// @throws NullPointerException if `label` or `actual` is null
    static Check equal(String label, Value<?, ?> actual, Object expected) {
        Objects.requireNonNull(label, "label");
        Objects.requireNonNull(actual, "actual");
        Object value;
        try {
            value = actual.get();
        } catch (Throwable thrown) {
            return new Failed(label, "threw " + Format.exception(thrown, Format.simpleName(thrown.getClass())));
        } finally {
            // clear the interrupt status, so it doesn't leak into the next check
            Thread.interrupted();
        }
        try {
            return Objects.deepEquals(value, expected) ? new Passed(label)
                    : new Failed(label, Format.difference(expected, value));
        } catch (Throwable thrown) {
            // equals and toString belong to the code under test too
            return new Failed(label, "comparing or formatting the values threw "
                    + Format.exception(thrown, Format.simpleName(thrown.getClass())));
        } finally {
            Thread.interrupted();
        }
    }

    /// Checks that an action throws an exception of the expected type. A subclass also passes, since a
    /// `catch` of the expected type would catch it.
    ///
    /// @param label    a short description of the check, printed if it fails
    /// @param expected the type of exception the action must throw
    /// @param action   the code under test
    /// @return a [Passed] if the action throws the expected type, otherwise a [Failed]
    /// @throws NullPointerException if an argument is null
    static Check throwing(String label, Class<? extends Throwable> expected, Action<?> action) {
        Objects.requireNonNull(label, "label");
        Objects.requireNonNull(expected, "expected");
        Objects.requireNonNull(action, "action");
        try {
            action.run();
            return new Failed(label, "expected " + Format.simpleName(expected) + ", but nothing was thrown");
        } catch (Throwable thrown) {
            if (expected.isInstance(thrown)) {
                return new Passed(label);
            }
            // Two classes can have the same simple name. Print the full names then, or the message
            // would read "expected X, got X".
            var sameName = Format.simpleName(expected).equals(Format.simpleName(thrown.getClass()));
            return new Failed(label, "expected " + (sameName ? Format.fullName(expected) : Format.simpleName(expected))
                    + ", got " + Format.exception(thrown,
                            sameName ? Format.fullName(thrown.getClass()) : Format.simpleName(thrown.getClass())));
        } finally {
            Thread.interrupted();
        }
    }

    /// Returns the failed checks in a list, in order.
    ///
    /// @param checks the results of the checks
    /// @return the checks that failed
    /// @throws NullPointerException if the list is null
    static List<Failed> failures(List<? extends Check> checks) {
        return checks.stream().filter(Failed.class::isInstance).map(Failed.class::cast).toList();
    }

    /// Prints a suite's report to standard output. The report is one line if all checks passed.
    /// Otherwise it lists the failed checks, followed by a count. A suite with no checks is reported as
    /// failed.
    ///
    /// When [Suites] runs the suite, this method also writes the counts to the file that [Suites] reads.
    ///
    /// @param suite  the suite's name, printed at the start of the summary line
    /// @param checks the results of the checks
    /// @return [#ALL_PASSED], or [#SOME_FAILED] if a check failed or the list is empty. Pass it to
    ///         `System.exit`
    /// @throws NullPointerException if an argument or a check is null
    /// @throws UncheckedIOException if the file for [Suites] cannot be written
    static int report(String suite, List<? extends Check> checks) {
        var code = report(suite, checks, System.out::println);
        ReportFile.append(checks.size(), failures(checks).size());
        return code;
    }

    /// Sends a suite's report to a consumer, one line at a time, and writes nothing for [Suites]. Use
    /// it to test a report without printing it. Control characters in a line are written as escapes.
    ///
    /// @param suite  the suite's name, printed at the start of the summary line
    /// @param checks the results of the checks
    /// @param out    receives the lines of the report
    /// @return [#ALL_PASSED], or [#SOME_FAILED] if a check failed or the list is empty
    /// @throws NullPointerException if an argument or a check is null
    static int report(String suite, List<? extends Check> checks, Consumer<String> out) {
        Objects.requireNonNull(suite, "suite");
        Objects.requireNonNull(out, "out");
        checks.forEach(check -> Objects.requireNonNull(check, "check"));
        var name = Format.escape(suite, "");
        if (checks.isEmpty()) {
            out.accept(name + ": FAILED, no checks ran");
            return SOME_FAILED;
        }
        var failures = failures(checks);
        for (var failure : failures) {
            // escaping a reason that equal or throwing made changes nothing
            out.accept(Format.escape("  FAIL " + failure.label() + ": " + failure.reason(), ""));
        }
        if (failures.isEmpty()) {
            out.accept(name + ": " + count(checks.size()) + " passed");
            return ALL_PASSED;
        }
        out.accept(name + ": " + failures.size() + " of " + count(checks.size()) + " FAILED");
        return SOME_FAILED;
    }

    private static String count(int checks) {
        return checks == 1 ? "1 check" : checks + " checks";
    }
}
