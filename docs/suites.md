# Writing and running suites

## Writing a suite

A suite is a file named `<Name>Test.java`, with no package declaration, whose `main` ends with
`System.exit(Check.report(...))`, as in the [README](../README.md)'s example. `<Name>Test` must be
a Java identifier.

`Check.equal` and `Check.throwing` catch whatever the code under test throws, and the checks
after a failed one still run.

## Running the suites

Say your project has the jar in its root and its suites in `test/`. Compile the suites, and pass
`Suites` the directory and the class path:

```sh
javac -cp sideroots-core.jar -d suites test/*Test.java
java -cp sideroots-core.jar dev.sideroots.core.check.Suites test suites:sideroots-core.jar
```

Each suite runs in a JVM of its own, with no time limit.

- A suite that passes prints one line.
- A suite that fails prints the failed checks, with the expected value and the actual value.
- A suite that exits without a report fails, and so does one that reports a failure but exits
  with 0.

## Exit codes

| Code | Meaning                                                                           |
| ---- | --------------------------------------------------------------------------------- |
| 0    | All suites passed                                                                 |
| 1    | A suite failed                                                                    |
| 2    | The suites could not be run, for example because the directory contains no suite |

## JVM options

A suite's JVM gets the options `Suites` was started with. For example, `-ea` before `-cp` runs
the suites with assertions enabled.

Don't pass an option that reserves a port or a file for one JVM, such as a debugger's options. A
suite's JVM would try to reserve it again.
