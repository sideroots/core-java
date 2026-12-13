<div align="center">

<a href="https://github.com/sideroots"><img alt="sideroots" width="150"
  src="https://raw.githubusercontent.com/sideroots/.github/main/profile/sideroots-mark.svg"></a>

# core-java

**A JSON reader and tests written as plain programs, on nothing but the JDK.**

[![CI][ci-badge]][ci] [![Release][release-badge]](CHANGELOG.md)
[![Java 25+][java-badge]](docs/install.md#requirements) [![License: MIT][license-badge]](LICENSE)

</div>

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

> [!IMPORTANT]
> The library is at version 0, and anything may change between releases. Don't depend on this
> repository from your own project. If the code is useful to you, fork it or copy it and make it
> yours.

## Table of Contents

- [Packages](#packages)
- [Quick Start](#quick-start)
- [Install and use](docs/install.md)
- [Reading JSON](docs/json.md)
- [Writing and running suites](docs/suites.md)
- [Development](docs/development.md)
- [Contributing](#contributing)

## Packages

This is the small Java library shared by the [sideroots](https://github.com/sideroots) projects.
It has two public packages under `dev.sideroots.core`:

| Package | What it is for                                                                          |
| ------- | --------------------------------------------------------------------------------------- |
| `json`  | Reading a small JSON document whose shape you know, and getting values by dotted path   |
| `check` | Tests written as plain programs, with assertions that return their result, not throw it |

## Quick Start

1. Download it:

   ```sh
   git clone https://github.com/sideroots/core-java.git
   ```

2. Build it:

   ```sh
   cd core-java
   ./build.sh
   ```

3. Try it. Save the example above as `Example.java` and run it with the jar:

   ```sh
   java -cp out/sideroots-core.jar Example.java
   ```

   It prints `settings: 2 checks passed` and exits with 0.

> [!NOTE]
> See [docs/install.md](docs/install.md) for the complete overview: the requirements, how to use
> the jar in a project, and how to copy the code instead.

## Contributing

Bug reports and fixes are welcome. [docs/development.md](docs/development.md) says how the library
is built and tested. See also the organization's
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
