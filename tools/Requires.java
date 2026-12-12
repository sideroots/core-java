/// Checks that the JDK is new enough for this project and, if it is not, prints which JDK is
/// needed.
///
///     java tools/Requires.java
///
/// The scripts run this file first. It is the only file in the project written in Java 11 syntax. A
/// JDK from 11 on can run it from source and print the message. (The other files do not compile on a
/// JDK that old.)
///
/// The exit code is 0 if the JDK is new enough and 2 if it is not.
public final class Requires {

    private static final int MIN_VERSION = 25;

    private static final int TOO_OLD = 2;

    public static void main(String[] args) {
        int running = Runtime.version().feature();
        if (running < MIN_VERSION) {
            System.err.println("This project requires JDK " + MIN_VERSION + " or newer, but this is JDK " + running
                    + " (" + System.getProperty("java.home") + ").");
            System.err.println("Set JAVA_HOME to a newer JDK, or unset it and put a newer java first on PATH.");
            System.exit(TOO_OLD);
        }
    }
}
