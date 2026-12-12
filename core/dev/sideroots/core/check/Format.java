package dev.sideroots.core.check;

import module java.base;
import dev.sideroots.core.internal.Characters;

/// Formats values, types and exceptions for failure messages.
///
/// The text comes from the code under test and is not trusted. Characters that are not safe to print
/// are written as escapes, the way Java writes them in a string literal. A value nested deeper than
/// [#MAX_DEPTH] is cut off with an ellipsis, and so is a value that contains itself. An exception
/// whose own methods throw is still reported by its type.
final class Format {

    private static final int MAX_DEPTH = 64;
    private static final int MAX_CAUSES = 1000;
    private static final String ELLIPSIS = "...";

    // The names of this library's classes start with the parent package's name and a dot.
    private static final String LIBRARY_PREFIX = Format.class.getPackageName().replaceFirst("[^.]+$", "");

    /// Which name of its type is printed after a value.
    private enum TypeNames {
        NONE, SIMPLE, FULL
    }

    private Format() {
        throw new AssertionError("no instances");
    }

    /// Returns the message for two values that are not equal, in the form "expected X, got Y". If both
    /// print the same, they are printed again with the type of every value and the kind of every
    /// collection, e.g. `[1 (Integer)] (List)` and `[1 (Long)] (Set)`. If they still print the same,
    /// they are printed with the full names of the types, which tells apart two classes with the same
    /// simple name. If they print the same even then, the message lists the possible causes.
    static String difference(Object expected, Object actual) {
        var plainExpected = value(expected, TypeNames.NONE, MAX_DEPTH, newPath());
        var plainActual = value(actual, TypeNames.NONE, MAX_DEPTH, newPath());
        if (!plainExpected.equals(plainActual)) {
            return "expected " + plainExpected + ", got " + plainActual;
        }
        var typedExpected = value(expected, TypeNames.SIMPLE, MAX_DEPTH, newPath());
        var typedActual = value(actual, TypeNames.SIMPLE, MAX_DEPTH, newPath());
        if (!typedExpected.equals(typedActual)) {
            return "expected " + typedExpected + ", got " + typedActual;
        }
        var namedExpected = value(expected, TypeNames.FULL, MAX_DEPTH, newPath());
        var namedActual = value(actual, TypeNames.FULL, MAX_DEPTH, newPath());
        if (!namedExpected.equals(namedActual)) {
            return "expected " + namedExpected + ", got " + namedActual;
        }
        return "expected " + plainExpected + ", got a value that prints the same but is not equal. Possible causes:"
                + " a type that does not override equals, a toString that leaves out a field equals compares,"
                + " an array inside another object (compared by identity), or a difference nested too deep to print"
                + " (past the " + ELLIPSIS + ")";
    }

    /// Returns the simple name of a type, or its full name if it has no simple name (an anonymous
    /// class) or the simple name cannot be read.
    static String simpleName(Class<?> type) {
        String simple;
        try {
            simple = type.getSimpleName();
        } catch (LinkageError e) {
            // thrown when the enclosing class can't be loaded
            simple = "";
        }
        return escape(simple.isEmpty() ? type.getName() : simple, "");
    }

    /// Returns the full name of a type, which includes its package. An array type is named as in Java
    /// source, e.g. `int[]`.
    static String fullName(Class<?> type) {
        return escape(type.getTypeName(), "");
    }

    /// Describes an exception for a failure message. The description starts with `typeName` and
    /// continues with the exception's message, the last cause in its chain and the stack frame that
    /// threw it, if there are any. The frame is the first one outside the JDK and this library, or the
    /// first of the trace if all frames are inside them.
    static String exception(Throwable thrown, String typeName) {
        try {
            return typeName + message(thrown) + lastCause(thrown)
                    + callerFrame(thrown).map(frame -> ", at " + escape(frame.toString(), "")).orElse("");
        } catch (Throwable e) {
            // getMessage, getCause and getStackTrace can be overridden, and may throw
            return typeName + " (describing it threw " + simpleName(e.getClass()) + ")";
        }
    }

    private static Set<Object> newPath() {
        return Collections.newSetFromMap(new IdentityHashMap<>());
    }

    /// Formats a value. Strings are quoted and characters are written as Java literals, also inside an
    /// `Optional`, a collection, a map or an array, to make an empty or padded string visible.
    ///
    /// @param names which name of its type follows every value. A container is followed by its kind
    ///              unless this is `NONE`
    /// @param depth the number of containers that may still be opened
    /// @param path  the containers that are open right now, to catch a value that contains itself
    private static String value(Object value, TypeNames names, int depth, Set<Object> path) {
        return switch (value) {
            case null                     -> "null";
            case Optional<?> optional     ->
                optional.map(element -> present(optional, element, names, depth, path)).orElse("Optional.empty");
            case Collection<?> collection -> collection(collection, names, depth, path);
            case Map<?, ?> map            -> map(map, names, depth, path);
            case Object[] array           -> array(array, names, depth, path);
            case String text              -> quoted(text, '"') + typeSuffix(text, names);
            case Character character      -> quoted(character.toString(), '\'') + typeSuffix(character, names);
            default                       -> escape(text(value), "\\") + typeSuffix(value, names);
        };
    }

    // Formats an Optional that holds an element. The Optional itself is what `path` keeps track of.
    private static String present(Object optional, Object element, TypeNames names, int depth, Set<Object> path) {
        return "Optional[" + contents(optional, depth, path, () -> value(element, names, depth - 1, path)) + "]";
    }

    private static String collection(Collection<?> collection, TypeNames names, int depth, Set<Object> path) {
        // A set with no order of its own is sorted. Its order can change from one run to the next.
        var sorted = collection instanceof Set && !(collection instanceof SequencedCollection);
        var elements = contents(collection, depth, path,
                () -> join(collection.stream().map(element -> value(element, names, depth - 1, path)), sorted));
        return "[" + elements + "]" + kindSuffix(kind(collection), names);
    }

    private static String map(Map<?, ?> map, TypeNames names, int depth, Set<Object> path) {
        var sorted = !(map instanceof SequencedMap);
        var entries = contents(map, depth, path,
                () -> join(map.entrySet().stream().map(entry -> entry(entry, names, depth - 1, path)), sorted));
        return "{" + entries + "}" + kindSuffix("Map", names);
    }

    private static String entry(Map.Entry<?, ?> entry, TypeNames names, int depth, Set<Object> path) {
        return value(entry.getKey(), names, depth, path) + "=" + value(entry.getValue(), names, depth, path);
    }

    private static String array(Object[] array, TypeNames names, int depth, Set<Object> path) {
        var elements = contents(array, depth, path,
                () -> join(Arrays.stream(array).map(element -> value(element, names, depth - 1, path)), false));
        return "[" + elements + "]" + kindSuffix("array", names);
    }

    private static String quoted(String text, char quote) {
        return quote + escape(text, quote + "\\") + quote;
    }

    /// Returns the text of a value that is not a string, a character or a container.
    private static String text(Object value) {
        if (value.getClass().isArray()) {
            // Arrays.deepToString takes an Object[]. Wrap the primitive array and strip the outer
            // brackets.
            var wrapped = Arrays.deepToString(new Object[] { value });
            return wrapped.substring(1, wrapped.length() - 1);
        }
        return Objects.requireNonNullElse(value.toString(), "null");
    }

    /// Returns the formatted contents of a container, or an ellipsis if the container is nested too
    /// deep or is already open (it contains itself).
    private static String contents(Object container, int depth, Set<Object> path, Supplier<String> inner) {
        if (depth == 0 || !path.add(container)) {
            return ELLIPSIS;
        }
        try {
            return inner.get();
        } finally {
            path.remove(container);
        }
    }

    private static String join(Stream<String> elements, boolean sorted) {
        return (sorted ? elements.sorted() : elements).collect(Collectors.joining(", "));
    }

    private static String typeSuffix(Object value, TypeNames names) {
        return switch (names) {
            case NONE   -> "";
            case SIMPLE -> " (" + simpleName(value.getClass()) + ")";
            case FULL   -> " (" + fullName(value.getClass()) + ")";
        };
    }

    private static String kindSuffix(String kind, TypeNames names) {
        return names == TypeNames.NONE ? "" : " (" + kind + ")";
    }

    private static String kind(Collection<?> collection) {
        return switch (collection) {
            case List<?> _ -> "List";
            case Set<?> _  -> "Set";
            default        -> "Collection";
        };
    }

    /// Escapes text so that it is safe to print and fits on one line. Line breaks, tabs and the
    /// characters for which [Characters#hidden] returns true are written as Java escapes. Text that is
    /// already escaped is returned unchanged, unless `special` adds a backslash to it.
    ///
    /// @param special characters that get a backslash in front of them. Pass the quote and the backslash
    ///                when the result goes between quotes
    static String escape(String text, String special) {
        var out = new StringBuilder();
        text.codePoints().forEach(point -> {
            switch (point) {
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default   -> {
                    if (Characters.hidden(point)) {
                        // one escape per UTF-16 unit, as in Java source
                        Character.toString(point).chars().forEach(unit -> out.append(String.format("\\u%04x", unit)));
                    } else {
                        out.append(special.indexOf(point) < 0 ? "" : "\\").appendCodePoint(point);
                    }
                }
            }
        });
        return out.toString();
    }

    private static String message(Throwable thrown) {
        var message = thrown.getMessage();
        return message == null || message.isEmpty() ? "" : ": " + escape(message, "");
    }

    /// Describes the last cause in an exception's chain, or returns an empty string if the exception
    /// has no cause. The walk stops at a cause it has already seen and after [#MAX_CAUSES] causes, and
    /// the description says when the cause it stopped at is not the root cause.
    private static String lastCause(Throwable thrown) {
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        seen.add(thrown);
        Throwable last = null;
        var next = thrown.getCause();
        while (next != null && seen.size() <= MAX_CAUSES && seen.add(next)) {
            last = next;
            next = next.getCause();
        }
        if (last == null) {
            return "";
        }
        String kind;
        if (next == null) {
            kind = "root cause";
        } else if (seen.size() > MAX_CAUSES) {
            kind = "cause " + MAX_CAUSES + " of a longer chain";
        } else {
            kind = "last cause before the chain repeats";
        }
        return " (" + kind + ": " + simpleName(last.getClass()) + message(last) + ")";
    }

    private static Optional<StackTraceElement> callerFrame(Throwable thrown) {
        var trace = Arrays.asList(thrown.getStackTrace());
        return trace.stream().filter(Format::isCallerCode).findFirst().or(() -> trace.stream().findFirst());
    }

    private static boolean isCallerCode(StackTraceElement frame) {
        var module = frame.getModuleName();
        var jdk = module != null && (module.startsWith("java.") || module.startsWith("jdk."));
        return !jdk && !frame.getClassName().startsWith(LIBRARY_PREFIX);
    }
}
