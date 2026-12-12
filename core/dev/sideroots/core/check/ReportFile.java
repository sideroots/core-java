package dev.sideroots.core.check;

import module java.base;

/// The file a suite uses to tell [Suites] what it reported.
///
/// [Suites] gives a suite a file path in the system property [#PROPERTY]. A call to
/// [Check#report] appends one line to that file, `<checks> <failed>`. When the suite exits,
/// [Suites] reads the file to see whether the suite reported anything and whether a check failed. A
/// suite that runs without [Suites] has no such property and writes no file.
final class ReportFile {

    /// The system property that contains the file's path.
    static final String PROPERTY = "dev.sideroots.core.check.reported";

    private static final String SEPARATOR = " ";

    private ReportFile() {
        throw new AssertionError("no instances");
    }

    /// Appends the counts of one report to the file. Does nothing if the property is not set.
    ///
    /// @throws UncheckedIOException if the file cannot be written
    static void append(int checks, int failed) {
        var file = System.getProperty(PROPERTY);
        if (file == null) {
            return;
        }
        try {
            Files.writeString(Path.of(file), checks + SEPARATOR + failed + System.lineSeparator(),
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot write the report file " + file, e);
        }
    }

    /// Returns true if all reports in a file have at least one check and no failures. Returns false for
    /// a file that cannot be read, is empty or contains anything else.
    static boolean isClean(Path file) {
        try {
            var lines = Files.readAllLines(file);
            return !lines.isEmpty() && lines.stream().allMatch(ReportFile::isClean);
        } catch (IOException | NumberFormatException e) {
            return false;
        }
    }

    private static boolean isClean(String line) {
        var counts = line.split(SEPARATOR);
        return counts.length == 2 && Integer.parseInt(counts[0]) > 0 && Integer.parseInt(counts[1]) == 0;
    }
}
