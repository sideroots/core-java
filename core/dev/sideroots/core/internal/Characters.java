package dev.sideroots.core.internal;

/// Character checks shared by the `json` and `check` packages.
public final class Characters {

    private Characters() {
        throw new AssertionError("no instances");
    }

    /// Returns true if a character should not be printed as is in a message. This covers control and
    /// format characters, unpaired surrogates, private-use and unassigned code points, and all space,
    /// line and paragraph separators other than U+0020.
    ///
    /// @param point the character's code point
    /// @return true if the character should not be printed as is
    public static boolean hidden(int point) {
        var type = Character.getType(point);
        return Character.isISOControl(point) || type == Character.FORMAT || type == Character.SURROGATE
                || type == Character.UNASSIGNED || type == Character.PRIVATE_USE
                || (Character.isSpaceChar(point) && point != ' ');
    }
}
