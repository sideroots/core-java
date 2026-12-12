import dev.sideroots.core.check.Check;
import dev.sideroots.core.json.Json;

// The suite for Check. The other suites rely on Check to report a failure as a failure, so that
// is what this one tests first.

// How a message ends when the two values print the same, even with their types.
static final String POSSIBLE_CAUSES = ", got a value that prints the same but is not equal. Possible causes: a type"
        + " that does not override equals, a toString that leaves out a field equals compares, an array inside"
        + " another object (compared by identity), or a difference nested too deep to print (past the ...)";

// How a message starts when a value's equals or toString throws.
static final String FORMAT_THREW = "comparing or formatting the values threw ";

// A failed check prints this many levels of nested collections. TOO_DEEP is well beyond that.
static final int MAX_DEPTH = 64;
static final int TOO_DEEP = 100;
static final String TRUNCATED_LISTS = "[".repeat(MAX_DEPTH) + "[...]" + "]".repeat(MAX_DEPTH);

// A failed check follows this many causes of an exception.
static final int MAX_CAUSES = 1000;

void main() throws IOException {
    System.exit(Check.report("Check", Stream
            .of(equal(), results(), strings(), containers(), types(), nesting(), faulty(), exceptions(), interrupts(),
                    throwing(), report())
            .flatMap(List::stream)
            .toList()));
}

List<Check> equal() {
    return List.of(
            Check.equal("equal passes when the values are equal", () -> Check.equal("x", () -> 1, 1),
                    new Check.Passed("x")),
            Check.equal("equal fails with both values when they differ", () -> Check.equal("x", () -> 1, 2),
                    new Check.Failed("x", "expected 2, got 1")),
            Check.equal("equal passes for null and null", () -> Check.equal("x", () -> null, null),
                    new Check.Passed("x")),
            Check.equal("equal fails for null and a value", () -> Check.equal("x", () -> null, 1),
                    new Check.Failed("x", "expected 1, got null")),
            Check.equal("equal compares with equals, not by identity",
                    () -> Check.equal("x", () -> List.of(1, 2), List.of(1, 2)), new Check.Passed("x")),
            Check.equal("equal compares arrays by their elements",
                    () -> Check.equal("x", () -> "a,b".split(","), new String[] { "a", "b" }), new Check.Passed("x")),
            Check.equal("equal compares primitive arrays by their elements",
                    () -> Check.equal("x", () -> new int[] { 1, 2 }, new int[] { 1, 2 }), new Check.Passed("x")),
            Check.equal("equal accepts code that may throw any Throwable",
                    () -> Check.equal("x", () -> MethodHandles.constant(Integer.class, 1).invoke(), 1),
                    new Check.Passed("x")),
            Check.throwing("equal rejects a null supplier", NullPointerException.class,
                    () -> Check.equal("x", null, 1)),
            Check.throwing("equal rejects a null label", NullPointerException.class,
                    () -> Check.equal(null, () -> 1, 2)));
}

List<Check> results() {
    return List.of(
            Check.throwing("Passed rejects a null label", NullPointerException.class, () -> new Check.Passed(null)),
            Check.throwing("Failed rejects a null label", NullPointerException.class,
                    () -> new Check.Failed(null, "why")),
            Check.throwing("Failed rejects a null reason", NullPointerException.class,
                    () -> new Check.Failed("x", null)));
}

List<Check> strings() {
    return List.of(
            Check.equal("equal quotes strings", () -> Check.equal("x", () -> "a ", "a"),
                    new Check.Failed("x", "expected \"a\", got \"a \"")),
            Check.equal("equal escapes line breaks, tabs, quotes and backslashes in a string",
                    () -> Check.equal("x", () -> "a\r\nb\t\"c\\", "a\nb"),
                    new Check.Failed("x", "expected \"a\\nb\", got \"a\\r\\nb\\t\\\"c\\\\\"")),
            Check.equal("equal escapes control characters and no-break spaces in a string",
                    () -> Check.equal("x", () -> "a\u001b[31m\u00a0", "a "),
                    new Check.Failed("x", "expected \"a \", got \"a\\u001b[31m\\u00a0\"")),
            Check.equal("equal escapes the delete, next-line and line separator characters",
                    () -> Check.equal("x", () -> "\u007f\u0085\u2028", ""),
                    new Check.Failed("x", "expected \"\", got \"\\u007f\\u0085\\u2028\"")),
            Check.equal("equal escapes format, unpaired surrogate, unassigned and private-use characters",
                    () -> Check.equal("x", () -> "\u200b\ud800\u0378\ue000", ""),
                    new Check.Failed("x", "expected \"\", got \"\\u200b\\ud800\\u0378\\ue000\"")),
            Check.equal("equal escapes an invisible supplementary character as two surrogates",
                    () -> Check.equal("x", () -> "\ud83c\udf89\udb40\udc01", ""),
                    new Check.Failed("x", "expected \"\", got \"\ud83c\udf89\\udb40\\udc01\"")),
            Check.equal("equal prints a char as a Java literal", () -> Check.equal("x", () -> ' ', '\u00a0'),
                    new Check.Failed("x", "expected '\\u00a0', got ' '")),
            Check.equal("equal escapes a quote and a backslash in a char",
                    () -> List.of(Check.equal("x", () -> '\'', 'a'), Check.equal("x", () -> '\\', 'a')),
                    List.of(new Check.Failed("x", "expected 'a', got '\\''"),
                            new Check.Failed("x", "expected 'a', got '\\\\'"))),
            Check.equal("equal escapes control characters in a char array",
                    () -> Check.equal("x", () -> new char[] { 'a', '\u001b', '\n' }, new char[] { 'a' }),
                    new Check.Failed("x", "expected [a], got [a, \\u001b, \\n]")),
            Check.equal("equal escapes control characters in the result of toString",
                    () -> Check.equal("x", () -> new StringBuilder("a\u001b"), "a"),
                    new Check.Failed("x", "expected \"a\", got a\\u001b")),
            Check.equal("equal doubles a backslash in the result of toString",
                    () -> Check.equal("x", () -> new Json.Text("a\\nb"), new Json.Text("a\nb")),
                    new Check.Failed("x", "expected Text[value=a\\nb], got Text[value=a\\\\nb]")),
            Check.equal("equal does not escape a quote in the result of toString",
                    () -> Check.equal("x", () -> new StringBuilder("a\"b"), "x"),
                    new Check.Failed("x", "expected \"x\", got a\"b")));
}

List<Check> containers() {
    return List.of(
            Check.equal("equal quotes a string inside an Optional",
                    () -> Check.equal("x", () -> Optional.of("a "), Optional.of("a")),
                    new Check.Failed("x", "expected Optional[\"a\"], got Optional[\"a \"]")),
            Check.equal("equal prints an empty Optional as Optional.empty",
                    () -> Check.equal("x", () -> Optional.empty(), Optional.of(1)),
                    new Check.Failed("x", "expected Optional[1], got Optional.empty")),
            Check.equal("equal prints the elements of an array",
                    () -> Check.equal("x", () -> new int[] { 1, 3 }, new int[] { 1, 2 }),
                    new Check.Failed("x", "expected [1, 2], got [1, 3]")),
            Check.equal("equal quotes strings inside an array",
                    () -> Check.equal("x", () -> new String[] { "a", "b" }, new String[] { "a, b" }),
                    new Check.Failed("x", "expected [\"a, b\"], got [\"a\", \"b\"]")),
            Check.equal("equal quotes strings inside a list",
                    () -> Check.equal("x", () -> List.of("a", "b"), List.of("a, b")),
                    new Check.Failed("x", "expected [\"a, b\"], got [\"a\", \"b\"]")),
            Check.equal("equal quotes strings inside a map",
                    () -> Check.equal("x", () -> Map.of("a", "b "), Map.of("a", "b")),
                    new Check.Failed("x", "expected {\"a\"=\"b\"}, got {\"a\"=\"b \"}")),
            Check.equal("equal keeps list elements in order",
                    () -> Check.equal("x", () -> List.of(2, 1), List.of(1, 2)),
                    new Check.Failed("x", "expected [1, 2], got [2, 1]")),
            // Sorted by their text, 10 comes before 2.
            Check.equal("equal sorts the elements of a HashSet",
                    () -> Check.equal("x", () -> new HashSet<>(List.of(2, 10, 1)), Set.of()),
                    new Check.Failed("x", "expected [], got [1, 10, 2]")),
            Check.equal("equal keeps the order of a TreeSet",
                    () -> Check.equal("x", () -> new TreeSet<>(List.of(2, 10, 1)), Set.of()),
                    new Check.Failed("x", "expected [], got [1, 2, 10]")),
            Check.equal("equal keeps the order of a LinkedHashSet",
                    () -> Check.equal("x", () -> new LinkedHashSet<>(List.of(2, 10, 1)), Set.of()),
                    new Check.Failed("x", "expected [], got [2, 10, 1]")),
            Check.equal("equal sorts the entries of a HashMap",
                    () -> Check.equal("x", () -> new HashMap<>(Map.of(2, "b", 10, "c", 1, "a")), Map.of()),
                    new Check.Failed("x", "expected {}, got {10=\"c\", 1=\"a\", 2=\"b\"}")),
            Check.equal("equal keeps the order of a TreeMap",
                    () -> Check.equal("x", () -> new TreeMap<>(Map.of(2, "b", 10, "c", 1, "a")), Map.of()),
                    new Check.Failed("x", "expected {}, got {1=\"a\", 2=\"b\", 10=\"c\"}")),
            Check.equal("equal keeps the order of a LinkedHashMap",
                    () -> Check.equal("x", () -> linkedMap(2, "b", 1, "a"), Map.of()),
                    new Check.Failed("x", "expected {}, got {2=\"b\", 1=\"a\"}")));
}

List<Check> types() {
    return List.of(
            Check.equal("equal adds types to values that print the same", () -> Check.equal("x", () -> 1L, 1),
                    new Check.Failed("x", "expected 1 (Integer), got 1 (Long)")),
            Check.equal("equal adds element types to lists that print the same",
                    () -> Check.equal("x", () -> new ArrayList<>(List.of(1L, 2L)), List.of(1, 2)),
                    new Check.Failed("x",
                            "expected [1 (Integer), 2 (Integer)] (List), got [1 (Long), 2 (Long)] (List)")),
            Check.equal("equal adds element types to arrays that print the same",
                    () -> Check.equal("x", () -> new Object[] { 1L }, new Object[] { 1 }),
                    new Check.Failed("x", "expected [1 (Integer)] (array), got [1 (Long)] (array)")),
            Check.equal("equal adds the array type to primitive arrays that print the same",
                    () -> Check.equal("x", () -> new int[] { 1 }, new long[] { 1 }),
                    new Check.Failed("x", "expected [1] (long[]), got [1] (int[])")),
            Check.equal("equal adds types to maps that print the same",
                    () -> Check.equal("x", () -> Map.of("a", 1L), Map.of("a", 1)),
                    new Check.Failed("x",
                            "expected {\"a\" (String)=1 (Integer)} (Map), got {\"a\" (String)=1 (Long)} (Map)")),
            Check.equal("equal adds the value's type to Optionals that print the same",
                    () -> Check.equal("x", () -> Optional.of(1L), Optional.of(1)),
                    new Check.Failed("x", "expected Optional[1 (Integer)], got Optional[1 (Long)]")),
            Check.equal("equal tells a set from a list with the same elements",
                    () -> Check.equal("x", () -> Set.of(1), List.of(1)),
                    new Check.Failed("x", "expected [1 (Integer)] (List), got [1 (Integer)] (Set)")),
            Check.equal("equal tells a set from a list inside a list",
                    () -> Check.equal("x", () -> List.of(Set.of(1)), List.of(List.of(1))),
                    new Check.Failed("x", "expected [[1 (Integer)] (List)] (List), got [[1 (Integer)] (Set)] (List)")),
            Check.equal("equal tells a list from an array with the same elements",
                    () -> Check.equal("x", () -> List.of("a"), new String[] { "a" }),
                    new Check.Failed("x", "expected [\"a\" (String)] (array), got [\"a\" (String)] (List)")),
            Check.equal("equal labels a collection that is neither a list nor a set",
                    () -> Check.equal("x", () -> Map.of("a", 1).values(), List.of(1)),
                    new Check.Failed("x", "expected [1 (Integer)] (List), got [1 (Integer)] (Collection)")),
            Check.equal("equal prints full class names when values that print the same have the same simple name",
                    () -> Check.equal("x", () -> DayOfWeek.MONDAY, java.time.DayOfWeek.MONDAY),
                    new Check.Failed("x", "expected MONDAY (java.time.DayOfWeek), got MONDAY (CheckTest$DayOfWeek)")),
            Check.equal("equal prints full type names for the elements of an array",
                    () -> Check.equal("x", () -> withArray(DayOfWeek.MONDAY), withArray(java.time.DayOfWeek.MONDAY)),
                    new Check.Failed("x",
                            "expected [MONDAY (java.time.DayOfWeek), [1] (int[])] (array),"
                                    + " got [MONDAY (CheckTest$DayOfWeek), [1] (int[])] (array)")),
            Check.equal("equal lists possible causes when the values print the same even with types",
                    () -> Check.equal("x", () -> new StringBuilder("a"), new StringBuilder("a")),
                    new Check.Failed("x", "expected a" + POSSIBLE_CAUSES)),
            Check.equal("equal lists possible causes for equal arrays inside lists",
                    () -> Check.equal("x", () -> List.of(new int[] { 1 }), List.of(new int[] { 1 })),
                    new Check.Failed("x", "expected [[1]]" + POSSIBLE_CAUSES)));
}

List<Check> nesting() {
    return List.of(
            Check.equal("equal prints an ellipsis for a list that contains itself",
                    () -> Check.equal("x", () -> listContainingItself(1), List.of()),
                    new Check.Failed("x", "expected [], got [[...]]")),
            Check.equal("equal prints an ellipsis for both places where a list contains itself",
                    () -> Check.equal("x", () -> listContainingItself(2), 1),
                    new Check.Failed("x", "expected 1, got [[...], [...]]")),
            Check.equal("equal prints a list in full both times when another list holds it twice",
                    () -> Check.equal("x", () -> Collections.nCopies(2, List.of(1)), 1),
                    new Check.Failed("x", "expected 1, got [[1], [1]]")),
            Check.equal("equal prints nested lists down to the depth limit",
                    () -> Check.equal("x", () -> nestedLists(TOO_DEEP, List.of()), List.of()),
                    new Check.Failed("x", "expected [], got " + TRUNCATED_LISTS)),
            Check.equal("equal prints nested lists down to the depth limit on the expected side",
                    () -> Check.equal("x", () -> List.of(), nestedLists(TOO_DEEP, List.of())),
                    new Check.Failed("x", "expected " + TRUNCATED_LISTS + ", got []")),
            Check.equal("equal prints nested Optionals down to the depth limit",
                    () -> Check.equal("x", () -> nestedOptionals(TOO_DEEP), 1),
                    new Check.Failed("x",
                            "expected 1, got " + "Optional[".repeat(MAX_DEPTH) + "Optional[...]"
                                    + "]".repeat(MAX_DEPTH))),
            Check.equal("equal prints nested maps down to the depth limit",
                    () -> Check.equal("x", () -> nestedMaps(TOO_DEEP), 1),
                    new Check.Failed("x",
                            "expected 1, got " + "{\"k\"=".repeat(MAX_DEPTH) + "{...}" + "}".repeat(MAX_DEPTH))),
            Check.equal("equal lists possible causes when the values differ only past the depth limit",
                    () -> Check.equal("x", () -> nestedLists(TOO_DEEP, 1), nestedLists(TOO_DEEP, 2)),
                    new Check.Failed("x", "expected " + TRUNCATED_LISTS + POSSIBLE_CAUSES)));
}

// Values whose own methods misbehave.
List<Check> faulty() {
    return List.of(
            Check.equal("equal prints null when toString returns null", () -> Check.equal("x", () -> nullToString(), 1),
                    new Check.Failed("x", "expected 1, got null")),
            Check.equal("equal fails when toString throws an exception",
                    () -> message(Check.equal("x", () -> throwingToString(), 1)),
                    FORMAT_THREW + "IllegalStateException: no text"),
            Check.equal("equal fails when toString throws an Error",
                    () -> message(Check.equal("x", () -> errorToString(), 1)),
                    FORMAT_THREW + "AssertionError: no text"),
            Check.equal("equal fails when equals throws", () -> message(Check.equal("x", () -> throwingEquals(), 1)),
                    FORMAT_THREW + "IllegalStateException: no equals"),
            Check.equal("equal fails when the exception's getMessage throws",
                    () -> reason(Check.equal("x", thrower(throwingGetMessage()), 1))
                            .matches("threw CheckTest\\$\\d+ \\(describing it threw AssertionError\\)"),
                    true),
            Check.equal("throwing prints the full name of a class whose simple name cannot be read",
                    () -> Check.throwing("x", nestedInMissingClass(), () -> {}),
                    new Check.Failed("x", "expected Missing$Nested, but nothing was thrown")));
}

List<Check> exceptions() {
    var chain = new IllegalStateException("outer", new RuntimeException("middle", new IOException("root")));
    var oddCause = new IOException("two\nlines\u001b[2J");
    return List.of(
            Check.equal("equal fails when the supplier throws",
                    () -> message(Check.equal("x", thrower(new IllegalStateException("boom")), 1)),
                    "threw IllegalStateException: boom"),
            Check.equal("equal fails when the supplier throws a checked exception",
                    () -> message(Check.equal("x", thrower(new IOException("boom")), 1)), "threw IOException: boom"),
            Check.equal("equal fails when the supplier throws an Error",
                    () -> message(Check.equal("x", thrower(new AssertionError("boom")), 1)),
                    "threw AssertionError: boom"),
            Check.equal("equal prints no message for an exception without one",
                    () -> message(Check.equal("x", thrower(new IllegalStateException()), 1)),
                    "threw IllegalStateException"),
            Check.equal("equal prints no message for an exception with an empty one",
                    () -> message(Check.equal("x", thrower(new IllegalStateException("")), 1)),
                    "threw IllegalStateException"),
            Check.equal("equal escapes line breaks and control characters in an exception's message",
                    () -> message(Check.equal("x", thrower(new IllegalStateException("two\nlines\u001b[2J")), 1)),
                    "threw IllegalStateException: two\\nlines\\u001b[2J"),
            Check.equal("equal does not escape a backslash in an exception's message",
                    () -> message(Check.equal("x", thrower(new IllegalStateException("C:\\new")), 1)),
                    "threw IllegalStateException: C:\\new"),
            Check.equal("equal reports the root cause of an exception",
                    () -> message(Check.equal("x", thrower(chain), 1)),
                    "threw IllegalStateException: outer (root cause: IOException: root)"),
            Check.equal("equal prints no message for a root cause without one",
                    () -> message(Check.equal("x", thrower(new IllegalStateException("outer", new IOException())), 1)),
                    "threw IllegalStateException: outer (root cause: IOException)"),
            Check.equal("equal escapes line breaks and control characters in a root cause's message",
                    () -> message(Check.equal("x", thrower(new IllegalStateException("outer", oddCause)), 1)),
                    "threw IllegalStateException: outer (root cause: IOException: two\\nlines\\u001b[2J)"),
            Check.equal("equal reports the root cause of a chain of 1000 causes",
                    () -> message(Check.equal("x", thrower(causeChain(MAX_CAUSES)), 1)),
                    "threw IllegalStateException: link 0 (root cause: IllegalStateException: link 1000)"),
            Check.equal("equal reports cause 1000 of a longer chain of causes",
                    () -> message(Check.equal("x", thrower(causeChain(MAX_CAUSES + 1)), 1)),
                    "threw IllegalStateException: link 0 (cause 1000 of a longer chain:"
                            + " IllegalStateException: link 1000)"),
            Check.equal("equal stops following an endless chain of causes",
                    () -> message(Check.equal("x", thrower(new EndlessCause(0)), 1)),
                    "threw EndlessCause: link 0 (cause 1000 of a longer chain: EndlessCause: link 1000)"),
            Check.equal("equal reports the last cause before a chain of causes repeats",
                    () -> message(Check.equal("x", thrower(circularCause()), 1)),
                    "threw IllegalStateException: first (last cause before the chain repeats:"
                            + " IllegalArgumentException: second)"),
            Check.equal("equal reports the line of the suite that threw",
                    () -> frame(Check.equal("x", thrower(new IllegalStateException("boom")), 1)).matches(LAMBDA_FRAME),
                    true),
            Check.equal("equal reports the suite's line for an exception thrown inside the JDK",
                    () -> frame(Check.equal("x", () -> Integer.parseInt("x"), 1)).matches(LAMBDA_FRAME), true),
            Check.equal("equal reports the suite's line for an exception thrown inside this library",
                    () -> frame(Check.equal("x", () -> Json.parse("{"), 1)).matches(LAMBDA_FRAME), true),
            Check.equal("equal reports the top frame when no frame is in the suite",
                    () -> frame(Check.equal("x", thrower(withStackTrace(JDK_FRAME)), 1)),
                    "java.base/java.lang.Thread.run(Thread.java:1)"),
            Check.equal("equal skips frames in the JDK's tool modules",
                    () -> frame(Check.equal("x", thrower(withStackTrace(JDK_TOOL_FRAME, SUITE_FRAME)), 1)),
                    "CheckTest.here(CheckTest.java:5)"),
            Check.equal("equal escapes a line break in a stack frame",
                    () -> frame(Check.equal("x", thrower(withStackTrace(MULTILINE_FRAME)), 1)),
                    "a.B.me\\nthod(B.java:7)"),
            Check.equal("equal reports an anonymous exception with no stack trace",
                    () -> reason(Check.equal("x", thrower(anonymousWithoutStackTrace()), 1))
                            .matches("threw CheckTest\\$\\d+: bare"),
                    true));
}

List<Check> interrupts() {
    return List.of(
            Check.equal("equal clears an interrupt when the value is returned",
                    () -> interruptedAfter(() -> Check.equal("x", () -> interrupt(1), 1)), false),
            Check.equal("equal clears an interrupt when the supplier throws",
                    () -> interruptedAfter(() -> Check.equal("x", () -> interruptAndThrow(), 1)), false),
            Check.equal("equal clears an interrupt set by toString",
                    () -> List.of(Check.equal("x", () -> interruptingToString(), 1), Thread.interrupted()),
                    List.of(new Check.Failed("x", "expected 1, got a"), false)),
            Check.equal("throwing clears an interrupt when the expected exception is thrown",
                    () -> interruptedAfter(
                            () -> Check.throwing("x", IllegalStateException.class, () -> interruptAndThrow())),
                    false),
            Check.equal("throwing clears an interrupt when another exception is thrown",
                    () -> interruptedAfter(() -> Check.throwing("x", IOException.class, () -> interruptAndThrow())),
                    false),
            Check.equal("throwing clears an interrupt when nothing is thrown",
                    () -> interruptedAfter(() -> Check.throwing("x", IOException.class, () -> interrupt(1))), false));
}

List<Check> throwing() {
    Check.Action<RuntimeException> argument = () -> {
        throw new IllegalArgumentException("boom");
    };
    Check.Action<IOException> missing = () -> {
        throw new FileNotFoundException("gone");
    };
    Check.Action<Error> error = () -> {
        throw new AssertionError("boom");
    };
    return List.of(
            Check.equal("throwing passes when the expected type is thrown",
                    () -> Check.throwing("x", IllegalArgumentException.class, argument), new Check.Passed("x")),
            Check.equal("throwing passes when a subclass is thrown",
                    () -> Check.throwing("x", RuntimeException.class, argument), new Check.Passed("x")),
            Check.equal("throwing accepts an action that throws a checked exception",
                    () -> Check.throwing("x", IOException.class, missing), new Check.Passed("x")),
            Check.equal("throwing accepts an Error as the expected type",
                    () -> Check.throwing("x", AssertionError.class, error), new Check.Passed("x")),
            Check.equal("throwing fails when nothing is thrown",
                    () -> Check.throwing("x", RuntimeException.class, () -> {}),
                    new Check.Failed("x", "expected RuntimeException, but nothing was thrown")),
            Check.equal("throwing fails when another type is thrown",
                    () -> message(Check.throwing("x", IllegalStateException.class, argument)),
                    "expected IllegalStateException, got IllegalArgumentException: boom"),
            Check.equal("throwing prints full class names when the simple names are the same",
                    () -> message(Check.throwing("x", java.util.concurrent.TimeoutException.class,
                            thrower(new TimeoutException("mine"))::get)),
                    "expected java.util.concurrent.TimeoutException, got CheckTest$TimeoutException: mine"),
            // Expecting a RuntimeException here must not turn the NullPointerException into a pass.
            Check.throwing("throwing rejects a null action", NullPointerException.class,
                    () -> Check.throwing("x", RuntimeException.class, null)),
            Check.throwing("throwing rejects a null label", NullPointerException.class,
                    () -> Check.throwing(null, RuntimeException.class, argument)));
}

// The reports go to a list and not to standard output, where the failures made up for these checks
// would look like real ones.
List<Check> report() throws IOException {
    var passed = new Check.Passed("a");
    var failed = new Check.Failed("b", "why");
    var directory = Files.createTempDirectory("check-test-");
    var unwritable = directory.resolve("missing").resolve("reported");
    try {
        return List.of(
                Check.equal("report prints one line and returns 0 when the only check passes",
                        () -> reportOf(List.of(passed)), List.of(Check.ALL_PASSED, List.of("probe: 1 check passed"))),
                Check.equal("report counts the checks of a passing suite", () -> reportOf(List.of(passed, passed)),
                        List.of(Check.ALL_PASSED, List.of("probe: 2 checks passed"))),
                Check.equal("report prints the failure and a count when a check fails",
                        () -> reportOf(List.of(passed, failed, passed)),
                        List.of(Check.SOME_FAILED, List.of("  FAIL b: why", "probe: 1 of 3 checks FAILED"))),
                Check.equal("report prints the singular when the only check fails", () -> reportOf(List.of(failed)),
                        List.of(Check.SOME_FAILED, List.of("  FAIL b: why", "probe: 1 of 1 check FAILED"))),
                Check.equal("report fails a suite with no checks", () -> reportOf(List.of()),
                        List.of(Check.SOME_FAILED, List.of("probe: FAILED, no checks ran"))),
                Check.equal("report escapes control characters in labels and suite names",
                        () -> reportOf("pro\u001bbe", List.of(new Check.Failed("a\nb", "why"))),
                        List.of(Check.SOME_FAILED, List.of("  FAIL a\\nb: why", "pro\\u001bbe: 1 of 1 check FAILED"))),
                Check.equal("report escapes control characters in a reason",
                        () -> reportOf(List.of(new Check.Failed("b", "bell\u0007\nbreak"))),
                        List.of(Check.SOME_FAILED,
                                List.of("  FAIL b: bell\\u0007\\nbreak", "probe: 1 of 1 check FAILED"))),
                Check.equal("report does not escape a reason from equal again",
                        () -> reportOf(List.of(Check.equal("b", () -> "a\\b\n", ""))),
                        List.of(Check.SOME_FAILED,
                                List.of("  FAIL b: expected \"\", got \"a\\\\b\\n\"", "probe: 1 of 1 check FAILED"))),
                Check.throwing("report rejects a null check", NullPointerException.class,
                        () -> Check.report("probe", Arrays.asList(passed, null), _ -> {})),
                Check.throwing("report rejects a null suite name", NullPointerException.class,
                        () -> Check.report(null, List.of(passed), _ -> {})),
                Check.throwing("report rejects a null list", NullPointerException.class,
                        () -> Check.report("probe", null, _ -> {})),
                Check.throwing("report rejects a null consumer", NullPointerException.class,
                        () -> Check.report("probe", List.of(passed), null)),
                Check.equal("report says which file for the runner it cannot write", () -> reportTo(unwritable, passed),
                        "cannot write the report file " + unwritable),
                Check.equal("failures returns the failed checks in order",
                        () -> Check.failures(List.of(new Check.Failed("a", "1"), passed, new Check.Failed("c", "2")))
                                .stream()
                                .map(Check.Failed::label)
                                .toList(),
                        List.of("a", "c")));
    } finally {
        Files.delete(directory);
    }
}

Map<Object, Object> linkedMap(Object firstKey, Object firstValue, Object secondKey, Object secondValue) {
    var map = new LinkedHashMap<>();
    map.put(firstKey, firstValue);
    map.put(secondKey, secondValue);
    return map;
}

List<Object> listContainingItself(int times) {
    var list = new ArrayList<Object>();
    for (var time = 0; time < times; time++) {
        list.add(list);
    }
    return list;
}

Object nestedLists(int depth, Object innermost) {
    Object value = innermost;
    for (var level = 0; level < depth; level++) {
        value = List.of(value);
    }
    return value;
}

Object nestedOptionals(int depth) {
    Object value = Optional.of("leaf");
    for (var level = 0; level < depth; level++) {
        value = Optional.of(value);
    }
    return value;
}

Object nestedMaps(int depth) {
    Object value = Map.of();
    for (var level = 0; level < depth; level++) {
        value = Map.of("k", value);
    }
    return value;
}

Object nullToString() {
    return new Object() {
        @Override
        public String toString() {
            return null;
        }
    };
}

Object throwingToString() {
    return new Object() {
        @Override
        public String toString() {
            throw new IllegalStateException("no text");
        }
    };
}

Object errorToString() {
    return new Object() {
        @Override
        public String toString() {
            throw new AssertionError("no text");
        }
    };
}

Object throwingEquals() {
    return new Object() {
        @Override
        public boolean equals(Object other) {
            throw new IllegalStateException("no equals");
        }

        @Override
        public int hashCode() {
            return 0;
        }
    };
}

Throwable throwingGetMessage() {
    return new IllegalStateException() {
        @Override
        public String getMessage() {
            throw new AssertionError("no message");
        }
    };
}

/// Returns a class nested in a class that does not exist. Its `getSimpleName` throws
/// a `NoClassDefFoundError`.
Class<? extends Throwable> nestedInMissingClass() throws IllegalAccessException {
    var name = ClassDesc.of("Missing$Nested");
    var nested = InnerClassInfo.of(name, Optional.of(ClassDesc.of("Missing")), Optional.of("Nested"), 0);
    var bytes = ClassFile.of()
            .build(name, type -> type.withSuperclass(ClassDesc.of("java.lang.RuntimeException"))
                    .with(InnerClassesAttribute.of(nested)));
    return MethodHandles.lookup().defineClass(bytes).asSubclass(Throwable.class);
}

Check.Value<Object, Throwable> thrower(Throwable thrown) {
    return () -> {
        throw thrown;
    };
}

/// Returns an exception with a chain of that many causes. An exception's message is its position in
/// the chain, starting at 0.
Throwable causeChain(int causes) {
    Throwable cause = null;
    for (var link = causes; link >= 0; link--) {
        cause = new IllegalStateException("link " + link, cause);
    }
    return cause;
}

/// An exception whose chain of causes never ends, because `getCause` always returns a
/// new exception.
static final class EndlessCause extends RuntimeException {
    private static final long serialVersionUID = 1L;

    private final int link;

    EndlessCause(int link) {
        super("link " + link);
        this.link = link;
    }

    @Override
    public synchronized Throwable getCause() {
        return new EndlessCause(link + 1);
    }
}

Throwable circularCause() {
    var first = new IllegalStateException("first");
    var second = new IllegalArgumentException("second", first);
    first.initCause(second);
    return first;
}

// Matches the stack frame of a lambda in exceptions(), as a message prints it.
static final String LAMBDA_FRAME = "CheckTest\\.lambda\\$exceptions\\$\\d+\\(CheckTest\\.java:\\d+\\)";

static final StackTraceElement JDK_FRAME = new StackTraceElement(null, "java.base", null, "java.lang.Thread", "run",
        "Thread.java", 1);
static final StackTraceElement JDK_TOOL_FRAME = new StackTraceElement(null, "jdk.compiler", null, "com.sun.tools.X",
        "m", "X.java", 1);
static final StackTraceElement SUITE_FRAME = new StackTraceElement("CheckTest", "here", "CheckTest.java", 5);
static final StackTraceElement MULTILINE_FRAME = new StackTraceElement("a.B", "me\nthod", "B.java", 7);

Throwable withStackTrace(StackTraceElement... frames) {
    var thrown = new IllegalStateException("traced");
    thrown.setStackTrace(frames);
    return thrown;
}

Throwable anonymousWithoutStackTrace() {
    return new IllegalStateException("bare") {
        @Override
        public synchronized Throwable fillInStackTrace() {
            return this;
        }
    };
}

boolean interruptedAfter(Supplier<Check> check) {
    check.get();
    return Thread.interrupted();
}

int interrupt(int value) {
    Thread.currentThread().interrupt();
    return value;
}

int interruptAndThrow() {
    Thread.currentThread().interrupt();
    throw new IllegalStateException();
}

Object interruptingToString() {
    return new Object() {
        @Override
        public String toString() {
            Thread.currentThread().interrupt();
            return "a";
        }
    };
}

// Has the same simple name as java.time.DayOfWeek.
enum DayOfWeek {
    MONDAY
}

/// Returns an array with a value and a primitive array in it.
Object[] withArray(Object value) {
    return new Object[] { value, new int[] { 1 } };
}

// Has the same simple name as java.util.concurrent.TimeoutException.
static final class TimeoutException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    TimeoutException(String message) {
        super(message);
    }
}

List<Object> reportOf(List<? extends Check> checks) {
    return reportOf("probe", checks);
}

/// Returns a report's exit code, followed by its lines.
List<Object> reportOf(String suite, List<? extends Check> checks) {
    List<String> lines = new ArrayList<>();
    return List.of(Check.report(suite, checks, lines::add), lines);
}

/// Reports a check while the runner's system property names the given file, and returns the message
/// of the exception that the report throws. Standard output is discarded meanwhile, and both are
/// restored afterward.
String reportTo(Path file, Check check) {
    var property = "dev.sideroots.core.check.reported";
    var before = System.getProperty(property);
    var out = System.out;
    System.setProperty(property, file.toString());
    System.setOut(new PrintStream(OutputStream.nullOutputStream()));
    try {
        return "reported with " + Check.report("probe", List.of(check));
    } catch (UncheckedIOException e) {
        return e.getMessage();
    } finally {
        System.setOut(out);
        if (before == null) {
            System.clearProperty(property);
        } else {
            System.setProperty(property, before);
        }
    }
}

/// Returns a failed check's reason without the stack frame at its end.
String message(Check check) {
    return reason(check).replaceFirst(", at .*", "");
}

/// Returns the stack frame at the end of a failed check's reason.
String frame(Check check) {
    return reason(check).replaceFirst(".*, at ", "");
}

String reason(Check check) {
    return check instanceof Check.Failed(var _, var reason) ? reason : "passed";
}
