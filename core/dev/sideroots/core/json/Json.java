package dev.sideroots.core.json;

import module java.base;

/// A parsed JSON value. It is meant for small documents whose shape you already know, such as a
/// configuration file.
///
/// Use [#parse] to read a document, then [#text], [#number], [#flag] or [#at] to get a value by its
/// dotted path:
///
///     Json settings = Json.parse("{\"theme\": {\"name\": \"dark\"}}");
///     Optional<String> name = settings.text("theme.name");
///
/// These four methods return an empty `Optional` if the path does not exist, and they only throw for
/// a null path. [#text], [#number] and [#flag] also return an empty `Optional` if the value at the
/// path is of another type. [#parse] throws an [IllegalArgumentException] if the document is not
/// valid JSON as defined by [RFC 8259](https://www.rfc-editor.org/rfc/rfc8259). The exception's
/// message gives the offset of the error.
///
/// `Json` does not write JSON, and it keeps the whole document in memory.
///
/// Limits:
///
/// - Objects and arrays can be nested [#MAX_DEPTH] levels deep. A deeper document is rejected.
/// - A number is read as a `double`. An integer beyond 2^53 loses precision, a number too large for
///   a `double` is rejected, and a number too close to zero for one is read as zero.
/// - If a name appears twice in an object, the last value is kept.
/// - A path only steps through objects. To read an array, match on [Arr]. To read a member whose
///   name is empty or contains a `.`, use [Obj#members].
public sealed interface Json {

    /// A JSON object. The map is unmodifiable and keeps the members in document order.
    ///
    /// @param members the members' values by name
    record Obj(Map<String, Json> members) implements Json {

        /// Creates an object from a copy of the given map.
        ///
        /// @throws NullPointerException if the map, a name or a value is null
        public Obj {
            members.forEach((name, value) -> {
                Objects.requireNonNull(name, "name");
                Objects.requireNonNull(value, "value");
            });
            members = Collections.unmodifiableMap(new LinkedHashMap<>(members));
        }
    }

    /// A JSON array. The list is unmodifiable.
    ///
    /// @param elements the elements, in order
    record Arr(List<Json> elements) implements Json {

        /// Creates an array from a copy of the given list.
        ///
        /// @throws NullPointerException if the list or an element is null
        public Arr {
            elements = List.copyOf(elements);
        }
    }

    /// A JSON string. A surrogate without its pair is kept, whether the document escapes it or not.
    ///
    /// @param value the string's characters, with escapes already decoded
    record Text(String value) implements Json {

        /// Creates a string.
        ///
        /// @throws NullPointerException if the value is null
        public Text {
            Objects.requireNonNull(value, "value");
        }
    }

    /// A JSON number. JSON has one numeric type, and it is read as a `double`.
    ///
    /// @param value the number
    record Num(double value) implements Json {

        /// Creates a number.
        ///
        /// @throws IllegalArgumentException if the value is NaN or infinite
        public Num {
            if (!Double.isFinite(value)) {
                throw new IllegalArgumentException("a JSON number must be finite: " + value);
            }
        }
    }

    /// A JSON boolean.
    ///
    /// @param value the boolean
    record Bool(boolean value) implements Json {}

    /// The JSON literal `null`. Note that a member set to `null` is present, and [#at] returns a `Null`
    /// for it, not an empty `Optional`.
    record Null() implements Json {}

    /// The maximum depth of nested objects and arrays in a document. The limit keeps a deeply nested
    /// document from overflowing the stack.
    int MAX_DEPTH = 64;

    /// Parses a JSON document.
    ///
    /// @param document the JSON text
    /// @return the document's root value
    /// @throws NullPointerException     if the document is null
    /// @throws IllegalArgumentException if the document is not valid JSON, is nested deeper than
    ///                                  [#MAX_DEPTH] or contains a number too large for a `double`. The
    ///                                  message ends with the offset of the error, counted in `char`s
    static Json parse(String document) {
        Objects.requireNonNull(document, "document");
        var parser = new JsonParser(document);
        var value = parser.value(0);
        parser.expectEnd();
        return value;
    }

    /// Returns the value at a dotted path such as `"theme.colors.accent"`. An empty path returns this
    /// value. Empty steps are ignored (`"a..b"` is the same as `"a.b"`).
    ///
    /// @param path the member names to follow, separated by dots
    /// @return the value, or empty if a member is missing or a step leads through something other than
    ///         an object
    /// @throws NullPointerException if the path is null
    default Optional<Json> at(String path) {
        Objects.requireNonNull(path, "path");
        var current = this;
        for (var step : path.split("\\.")) {
            if (step.isEmpty()) {
                continue;
            }
            if (!(current instanceof Obj(var members))) {
                return Optional.empty();
            }
            current = members.get(step);
            if (current == null) {
                return Optional.empty();
            }
        }
        return Optional.of(current);
    }

    /// Returns the string at a dotted path.
    ///
    /// @param path the dotted path, as for [#at]
    /// @return the string, or empty if there is no value at the path or it is not a string
    /// @throws NullPointerException if the path is null
    default Optional<String> text(String path) {
        return at(path).flatMap(value -> value instanceof Text(var text) ? Optional.of(text) : Optional.empty());
    }

    /// Returns the number at a dotted path.
    ///
    /// @param path the dotted path, as for [#at]
    /// @return the number, or empty if there is no value at the path or it is not a number
    /// @throws NullPointerException if the path is null
    default Optional<Double> number(String path) {
        return at(path).flatMap(value -> value instanceof Num(var number) ? Optional.of(number) : Optional.empty());
    }

    /// Returns the boolean at a dotted path.
    ///
    /// @param path the dotted path, as for [#at]
    /// @return the boolean, or empty if there is no value at the path or it is not a boolean
    /// @throws NullPointerException if the path is null
    default Optional<Boolean> flag(String path) {
        return at(path).flatMap(value -> value instanceof Bool(var flag) ? Optional.of(flag) : Optional.empty());
    }
}
