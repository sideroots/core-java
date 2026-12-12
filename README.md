<div align="center">

<a href="https://github.com/sideroots"><img alt="sideroots" width="150"
  src="https://raw.githubusercontent.com/sideroots/.github/main/profile/sideroots-mark.svg"></a>

# core-java

A JSON reader and tests written as plain programs, on nothing but the JDK.

[![CI][ci-badge]][ci] [![Release][release-badge]](CHANGELOG.md)
[![Java 25+][java-badge]](#requirements) [![License: MIT][license-badge]](LICENSE)

</div>

core-java is the small Java library shared by the [sideroots](https://github.com/sideroots)
projects. It depends only on the JDK and has two public packages under `dev.sideroots.core`:

- `json` reads a small JSON document whose shape you know, such as a configuration file, and
  returns values from it by dotted path.
- `check` is for tests written as plain programs. `Check` makes assertions that return their
  result instead of throwing, and `Suites` runs the suites in a directory.

A third package, `build`, is not exported by the module. Its class `Project` compiles a small
project, packs it into a jar and runs its suites, and this repository's own build uses it.

The library is at version 0, and anything may change between releases. Don't depend on this
repository from your own project. If the code is useful to you, fork it or copy it and make it
yours. The build instructions below are for trying the library out, and for the sideroots
projects.

```java
import dev.sideroots.core.check.Check;
import dev.sideroots.core.json.Json;

void main() {
    var settings = Json.parse("{\"theme\": {\"name\": \"dark\"}, \"width\": 80}");
    System.exit(Check.report("settings", List.of(
            Check.equal("theme is dark", () -> settings.text("theme.name"), Optional.of("dark")),
            Check.equal("width is 80", () -> settings.number("width"), Optional.of(80.0)))));
}
```

## Requirements

- JDK 25 or newer. `build.sh` and `test.sh` use the one in `JAVA_HOME` if that is set. The other
  commands in this README use the `java` and `javac` on your `PATH`, which must be 25 or newer
  too. The library is built and tested with [Eclipse Temurin](https://adoptium.net/).
- macOS or Linux with a POSIX shell, for `build.sh` and `test.sh`. The classes themselves are
  plain Java.

## Build

The library is not published to a package registry. Clone a release and build the jar:

```sh
git clone --branch v0.1.0 https://github.com/sideroots/core-java.git
cd core-java
./build.sh
```

`build.sh` writes `out/sideroots-core.jar`. Put the jar on the class path, or on the module path,
where it is the module `dev.sideroots.core`. To build the latest commit instead, leave out
`--branch v0.1.0`.

To try the example above, save it as `Example.java` and run it with the jar:

```sh
java -cp out/sideroots-core.jar Example.java
```

It prints `settings: 2 checks passed` and exits with 0.

If you would rather copy the code, take the directories `json/`, `check/` and `internal/` from
`core/dev/sideroots/core/` into your source tree. Both `json/` and `check/` need `internal/`. In a
module, `check/` also needs `requires java.management;`. Keep [`LICENSE`](LICENSE) with the copy.

## Reading JSON

`Json.parse` reads a document into an immutable tree. `at` returns the value at a dotted path, as
an `Optional` that is empty if the path doesn't exist. `text`, `number` and `flag` return a
string, a number or a boolean the same way, and are also empty if the value is of another type.
A document that is not valid JSON ([RFC 8259](https://www.rfc-editor.org/rfc/rfc8259)) is
rejected with an `IllegalArgumentException` that gives the offset of the error.

`Json` does not write JSON, and it keeps the whole document in memory. It has these limits:

- A number is read as a `double`. An integer beyond 2^53 loses precision, a number too large for
  a `double` is rejected, and a number too close to zero for one is read as zero.
- Objects and arrays can be nested 64 levels deep. A deeper document is rejected.
- A path only steps through objects. To read an array, match on `Json.Arr`. To read a member
  whose name is empty or contains a `.`, use `members()` on a `Json.Obj`.
- If a name appears twice in an object, the last value is kept.

## Writing and running suites

A suite is a file named `<Name>Test.java`, with no package declaration, whose `main` ends with
`System.exit(Check.report(...))`, as in the example. `<Name>Test` must be a Java identifier.
`Check.equal` and `Check.throwing` catch whatever the code under test throws, and the checks
after a failed one still run.

Say your project has the jar in its root and its suites in `test/`. To run the suites, compile
them and pass `Suites` the directory and the class path:

```sh
javac -cp sideroots-core.jar -d suites test/*Test.java
java -cp sideroots-core.jar dev.sideroots.core.check.Suites test suites:sideroots-core.jar
```

A suite runs in a JVM of its own, with no time limit. A suite that passes prints one line. A suite
that fails prints the failed checks, with the expected value and the actual value. `Suites` also
fails a suite that exits without a report, and a suite that reports a failure but exits with 0.

`Suites` exits with 0 if all suites passed, with 1 if a suite failed, and with 2 if it could not
run them, for example because the directory contains no suite.

A suite's JVM gets the options `Suites` was started with. For example, `-ea` before `-cp` runs
the suites with assertions enabled. Don't pass an option that reserves a port or a file for one
JVM, such as a debugger's options, because a suite's JVM would try to reserve it again.

## Development

```sh
./test.sh    # compile the library and its suites, and run the suites
./build.sh   # compile the library and pack out/sideroots-core.jar
```

The sources are in `core/dev/sideroots/core/` and the suites in `core/test/`. Both scripts run
the build in `tools/Build.java`, which writes to `out/`, and to temporary files and directories
that it deletes.

Bug reports and fixes are welcome. See the organization's
[contributing guide](https://github.com/sideroots/.github/blob/main/CONTRIBUTING.md) and
[security policy](https://github.com/sideroots/.github/blob/main/SECURITY.md).

## License

[MIT](LICENSE).

Java is a registered trademark of Oracle and/or its affiliates. This project is independent and is
not affiliated with or endorsed by Oracle.

[ci]: https://github.com/sideroots/core-java/actions/workflows/ci.yml
[ci-badge]: https://github.com/sideroots/core-java/actions/workflows/ci.yml/badge.svg
[release-badge]: https://img.shields.io/github/v/tag/sideroots/core-java?label=release&sort=semver
[java-badge]: https://img.shields.io/badge/Java-25%2B-blue
[license-badge]: https://img.shields.io/github/license/sideroots/core-java
