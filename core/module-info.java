/// A small Java library that depends only on the JDK. It reads small JSON documents and runs tests
/// written as plain programs. The package `dev.sideroots.core.build` is what the sideroots projects
/// build with, and it is not exported.
module dev.sideroots.core {
    requires java.management;

    exports dev.sideroots.core.check;
    exports dev.sideroots.core.json;
}
