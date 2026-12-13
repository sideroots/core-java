# Reading JSON

`Json` reads a small JSON document whose shape you know, such as a configuration file. It does
not write JSON, and it keeps the whole document in memory.

## Reading values

```java
var settings = Json.parse("{\"theme\": {\"name\": \"dark\"}, \"width\": 80}");
settings.text("theme.name");   // Optional.of("dark")
settings.number("width");      // Optional.of(80.0)
settings.flag("missing");      // Optional.empty()
```

- `Json.parse` reads a document into an immutable tree.
- `at` returns the value at a dotted path, as an `Optional` that is empty if the path doesn't
  exist.
- `text`, `number` and `flag` return a string, a number or a boolean the same way. They are also
  empty if the value is of another type.

A document that is not valid JSON ([RFC 8259](https://www.rfc-editor.org/rfc/rfc8259)) is
rejected with an `IllegalArgumentException` that gives the offset of the error.

## Limits

- A number is read as a `double`. An integer beyond 2^53 loses precision, a number too large for
  a `double` is rejected, and a number too close to zero for one is read as zero.
- Objects and arrays can be nested 64 levels deep. A deeper document is rejected.
- A path only steps through objects. To read an array, match on `Json.Arr`. To read a member
  whose name is empty or contains a `.`, use `members()` on a `Json.Obj`.
- If a name appears twice in an object, the last value is kept.
