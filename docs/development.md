# Development

## Build and test

```sh
./test.sh    # compile the library and its suites, and run the suites
./build.sh   # compile the library and pack out/sideroots-core.jar
```

Both scripts write to `out/`, and to temporary files and directories that they delete.

## Where things are

- `core/dev/sideroots/core/` has the sources: the packages `json` and `check`, which the module
  exports, and `internal`, which both of them need.
- `core/dev/sideroots/core/build/` is a third package, which the module does not export. Its
  class `Project` compiles a small project, packs it into a jar and runs its suites. This
  repository's own build uses it, and so do the sideroots projects.
- `core/test/` has the suites.
- `tools/Build.java` is the build that both scripts run.

## Contributing

Bug reports and fixes are welcome. See the organization's
[contributing guide](https://github.com/sideroots/.github/blob/main/CONTRIBUTING.md) and
[security policy](https://github.com/sideroots/.github/blob/main/SECURITY.md).
