#!/bin/sh
# build.sh: compile the library into out/ and pack it as out/sideroots-core.jar.
#
#   ./build.sh
#
# Checks the JDK version, compiles the package the build is written with, then runs the
# build (tools/Build.java) from source.
# Uses $JAVA_HOME/bin/java if JAVA_HOME is set, otherwise the java on PATH.
set -eu
here="$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)"
java="${JAVA_HOME:+$JAVA_HOME/bin/}java"
"$java" "$here/tools/Requires.java"
rm -rf "$here/out/build"
"$java" --module jdk.compiler/com.sun.tools.javac.Main -d "$here/out/build" \
  "$here"/core/dev/sideroots/core/build/*.java
exec "$java" -cp "$here/out/build" "$here/tools/Build.java" build "$here"
