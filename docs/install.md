# Install

The three steps of the README's Quick Start, each with a little more detail, and then how to use
the library in a project.

## Requirements

- JDK 25 or newer. The library is tested with [Eclipse Temurin](https://adoptium.net/).
- macOS or Linux, for `build.sh` and `test.sh`. The classes themselves are plain Java.

## 1. Download

```sh
git clone https://github.com/sideroots/core-java.git
cd core-java
```

This is the latest version. To stay on a release instead, check out its tag, e.g.
`git checkout v0.1.0`. The [changelog](../CHANGELOG.md) lists the releases.

## 2. Build

```sh
./build.sh
```

It writes `out/sideroots-core.jar`. The library is not published to a package registry, so the
jar you build is the way to get it.

## 3. Try it

Save the [README](../README.md)'s example as `Example.java` and run it with the jar:

```sh
java -cp out/sideroots-core.jar Example.java
```

```
settings: 2 checks passed
```

## Use the jar in a project

Put the jar on the class path. Or put it on the module path, where it is the module
`dev.sideroots.core`.

## Copy the code instead

Take the directories `json/`, `check/` and `internal/` from `core/dev/sideroots/core/` into your
source tree. Both `json/` and `check/` need `internal/`. In a module, `check/` also needs
`requires java.management;`. Keep [`LICENSE`](../LICENSE) with the copy.
