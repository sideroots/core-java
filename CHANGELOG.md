# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [0.1.0] - 2026-12-11

### Added

- The package `dev.sideroots.core.json`. `Json` parses a JSON document (RFC 8259) into an
  immutable tree and returns values from the tree by dotted path.
- The package `dev.sideroots.core.check`. `Check` makes assertions that return their result
  instead of throwing, and reports a suite of them. `Suites` runs the `*Test.java` suites in a
  directory, each in its own JVM.
- The module `dev.sideroots.core`. It exports these two packages.
- The package `dev.sideroots.core.build`, for the sideroots projects' own builds. `Project`
  compiles a small project, packs one jar and runs its suites. The module does not export it.
- `build.sh` packs the library as `out/sideroots-core.jar`, and `test.sh` runs its suites. Both
  need only JDK 25 or newer.

[0.1.0]: https://github.com/sideroots/core-java/releases/tag/v0.1.0
