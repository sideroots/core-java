import dev.sideroots.core.check.Check;
import dev.sideroots.core.json.Json;

static final String ORDERED = "{\"zeta\":1,\"alpha\":2,\"mu\":3,\"beta\":4,\"omega\":5,\"gamma\":6}";

void main() {
    var checks = Stream.of(accessors(), paths(), documents(), strings(), numbers(), malformed(), strict(), messages(),
            values());
    System.exit(Check.report("Json", checks.flatMap(List::stream).toList()));
}

List<Check> accessors() {
    return List.of(Check.equal("text returns a string", () -> Json.parse("{\"a\":\"x\"}").text("a"), Optional.of("x")),
            Check.equal("text returns an empty string", () -> Json.parse("{\"a\":\"\"}").text("a"), Optional.of("")),
            Check.equal("number returns a number", () -> Json.parse("{\"a\":7}").number("a"), Optional.of(7.0)),
            Check.equal("flag returns true", () -> Json.parse("{\"a\":true}").flag("a"), Optional.of(true)),
            Check.equal("flag returns false", () -> Json.parse("{\"a\":false}").flag("a"), Optional.of(false)),
            Check.equal("at returns Null for a null member", () -> Json.parse("{\"a\":null}").at("a"),
                    Optional.of(new Json.Null())),
            Check.equal("text returns empty for a missing member", () -> Json.parse("{\"a\":1}").text("nope"),
                    Optional.empty()),
            Check.equal("text returns empty for a number", () -> Json.parse("{\"a\":1}").text("a"), Optional.empty()),
            Check.equal("text returns empty for null", () -> Json.parse("{\"a\":null}").text("a"), Optional.empty()),
            Check.equal("flag returns empty for a number, and number for a boolean",
                    () -> List.of(Json.parse("{\"a\":1}").flag("a"), Json.parse("{\"a\":true}").number("a")),
                    List.of(Optional.empty(), Optional.empty())),
            Check.equal("flag returns empty for the string \"true\"", () -> Json.parse("{\"a\":\"true\"}").flag("a"),
                    Optional.empty()));
}

List<Check> paths() {
    return List.of(
            Check.equal("number follows a nested path", () -> Json.parse("{\"a\":{\"b\":{\"c\":7}}}").number("a.b.c"),
                    Optional.of(7.0)),
            Check.equal("at returns the value itself for an empty path", () -> Json.parse("{\"a\":1}").at(""),
                    Optional.of(Json.parse("{\"a\":1}"))),
            Check.equal("number ignores empty steps in a path",
                    () -> List.of(Json.parse("{\"a\":{\"b\":1}}").number("a..b"),
                            Json.parse("{\"a\":{\"b\":1}}").number(".a.b.")),
                    List.of(Optional.of(1.0), Optional.of(1.0))),
            Check.equal("number returns empty when the path goes through a number",
                    () -> Json.parse("{\"a\":1}").number("a.b"), Optional.empty()),
            Check.equal("at returns empty when the path goes through an array",
                    () -> Json.parse("{\"a\":[{\"b\":1}]}").at("a.0.b"), Optional.empty()),
            Check.equal("at returns empty for a name that contains a dot",
                    () -> Json.parse("{\"a.b\":1}") instanceof Json.Obj(var members)
                            ? List.of(members.get("a.b"), Json.parse("{\"a.b\":1}").at("a.b"))
                            : List.of(),
                    List.of(new Json.Num(1.0), Optional.empty())),
            Check.throwing("at rejects a null path", NullPointerException.class, () -> Json.parse("{}").at(null)),
            Check.throwing("text rejects a null path", NullPointerException.class, () -> Json.parse("{}").text(null)),
            Check.throwing("number rejects a null path", NullPointerException.class,
                    () -> Json.parse("{}").number(null)),
            Check.throwing("flag rejects a null path", NullPointerException.class, () -> Json.parse("{}").flag(null)));
}

List<Check> documents() {
    return List.of(Check.equal("parse accepts a scalar document", () -> Json.parse(" 7 "), new Json.Num(7.0)),
            Check.equal("parse reads an empty object", () -> Json.parse("{}"), new Json.Obj(Map.of())),
            Check.equal("parse reads an empty array", () -> Json.parse("[]"), new Json.Arr(List.of())),
            Check.equal("parse keeps an array's elements in order", () -> Json.parse("[1,\"a\",[true],{}]"),
                    new Json.Arr(List.of(new Json.Num(1.0), new Json.Text("a"),
                            new Json.Arr(List.of(new Json.Bool(true))), new Json.Obj(Map.of())))),
            Check.equal("parse keeps an object's members in document order",
                    () -> Json.parse(ORDERED) instanceof Json.Obj(var members) ? List.copyOf(members.keySet())
                            : List.of(),
                    List.of("zeta", "alpha", "mu", "beta", "omega", "gamma")),
            Check.equal("parse keeps the last value of a duplicate name",
                    () -> Json.parse("{\"a\":1,\"a\":2}").number("a"), Optional.of(2.0)),
            Check.throwing("parse returns an object with unmodifiable members", UnsupportedOperationException.class,
                    () -> ((Json.Obj) Json.parse("{\"a\":1}")).members().clear()),
            Check.throwing("parse returns an array with unmodifiable elements", UnsupportedOperationException.class,
                    () -> ((Json.Arr) Json.parse("[1]")).elements().clear()),
            Check.equal("parse ignores whitespace between tokens", () -> Json.parse(" {\t\"a\"\n:\r1 } ").number("a"),
                    Optional.of(1.0)),
            Check.equal("parse allows whitespace around the tokens of an array", () -> Json.parse(" [ 1 , [ ] , 2 ] "),
                    new Json.Arr(List.of(new Json.Num(1.0), new Json.Arr(List.of()), new Json.Num(2.0)))),
            Check.equal("parse allows whitespace around the tokens of an object",
                    () -> Json.parse(" { \"a\" : { } , \"b\" : 2 } ") instanceof Json.Obj(var members)
                            ? List.copyOf(members.keySet())
                            : List.of(),
                    List.of("a", "b")),
            Check.equal("parse accepts arrays nested to the limit",
                    () -> Json.parse("[".repeat(Json.MAX_DEPTH) + "]".repeat(Json.MAX_DEPTH)) instanceof Json.Arr,
                    true),
            Check.throwing("parse rejects arrays nested past the limit", IllegalArgumentException.class,
                    () -> Json.parse("[".repeat(Json.MAX_DEPTH + 1) + "]".repeat(Json.MAX_DEPTH + 1))),
            Check.equal("parse accepts objects nested to the limit",
                    () -> Json.parse(
                            "{\"a\":".repeat(Json.MAX_DEPTH) + "1" + "}".repeat(Json.MAX_DEPTH)) instanceof Json.Obj,
                    true),
            rejects("parse rejects objects nested past the limit",
                    "{\"a\":".repeat(Json.MAX_DEPTH + 1) + "1" + "}".repeat(Json.MAX_DEPTH + 1),
                    "nested more than 64 levels deep at offset 320"),
            Check.throwing("parse rejects a null document", NullPointerException.class, () -> Json.parse(null)));
}

List<Check> strings() {
    return List.of(
            Check.equal("parse returns a string's characters unchanged",
                    () -> Json.parse("\" Mixed case, two  spaces \""), new Json.Text(" Mixed case, two  spaces ")),
            Check.equal("parse decodes the two-character escapes", () -> Json.parse("\"q\\\"\\\\\\/\\b\\f\\n\\r\\t\""),
                    new Json.Text("q\"\\/\b\f\n\r\t")),
            Check.equal("parse decodes a unicode escape in either case", () -> Json.parse("\"\\u0041\\u00e9\\u00C9\""),
                    new Json.Text("A\u00e9\u00c9")),
            Check.equal("parse decodes every hexadecimal digit in a unicode escape",
                    () -> Json.parse("\"\\u0123\\u4567\\u89ab\\ucdef\\uABCD\\uEF01\""),
                    new Json.Text("\u0123\u4567\u89ab\ucdef\uabcd\uef01")),
            Check.equal("parse decodes an escaped surrogate pair", () -> Json.parse("\"\\ud83d\\ude00\""),
                    new Json.Text("\ud83d\ude00")),
            Check.equal("parse keeps a surrogate without its pair, escaped or not",
                    () -> List.of(Json.parse("\"\\ud800\""), Json.parse("\"\ud800\"")),
                    List.of(new Json.Text("\ud800"), new Json.Text("\ud800"))),
            Check.equal("parse accepts an unescaped delete character in a string", () -> Json.parse("\"\u007f\""),
                    new Json.Text("\u007f")));
}

List<Check> numbers() {
    return List.of(Check.equal("parse reads zero", () -> Json.parse("0"), new Json.Num(0.0)),
            Check.equal("parse reads negative zero", () -> Json.parse("-0"), new Json.Num(-0.0)),
            Check.equal("parse reads a fraction", () -> Json.parse("0.25"), new Json.Num(0.25)),
            Check.equal("parse reads a negative number with an exponent", () -> Json.parse("-1.5e2"),
                    new Json.Num(-150.0)),
            Check.equal("parse reads a signed exponent in either case",
                    () -> List.of(Json.parse("1E+2"), Json.parse("1e-2")),
                    List.of(new Json.Num(100.0), new Json.Num(0.01))),
            Check.equal("parse reads a number too close to zero for a double as zero", () -> Json.parse("1e-999"),
                    new Json.Num(0.0)));
}

List<Check> malformed() {
    return List.of(rejects("parse rejects an empty document", "", "unexpected end of document at offset 0"),
            rejects("parse rejects trailing content", "{} junk", "trailing content after the document at offset 3"),
            rejects("parse rejects a truncated document", "{\"a\":", "unexpected end of document at offset 5"),
            rejects("parse rejects an unknown escape", "\"\\q\"", "invalid escape: '\\' followed by 'q' at offset 2"),
            rejects("parse rejects the escape \\v", "\"\\v\"", "invalid escape: '\\' followed by 'v' at offset 2"),
            rejects("parse rejects an escaped space", "\"\\ \"", "invalid escape: '\\' followed by ' ' at offset 2"),
            rejects("parse rejects a truncated unicode escape", "\"\\u00\"", "truncated \\u escape at offset 2"),
            rejects("parse rejects a string that ends after a unicode escape", "\"\\u0041",
                    "unexpected end of document at offset 7"),
            rejects("parse rejects a missing comma", "{\"a\":1 \"b\":2}",
                    "expected ',' or '}' in object, got '\"' at offset 7"),
            rejects("parse rejects a semicolon between elements", "[1;2]",
                    "expected ',' or ']' in array, got ';' at offset 2"),
            rejects("parse rejects a semicolon between members", "{\"a\":1;\"b\":2}",
                    "expected ',' or '}' in object, got ';' at offset 6"),
            rejects("parse rejects a trailing comma in an array", "[1,]", "expected a value, got ']' at offset 3"),
            rejects("parse rejects a trailing comma in an object", "{\"a\":1,}", "expected '\"', got '}' at offset 7"),
            rejects("parse rejects an unclosed array", "[1,2", "unexpected end of document at offset 4"),
            rejects("parse rejects a misspelled literal", "{\"a\":tru}", "expected 'true' at offset 5"),
            rejects("parse rejects a bare word", "[x]", "expected a value, got 'x' at offset 1"),
            rejects("parse rejects single quotes", "'a'", "expected a value, got ''' at offset 0"),
            rejects("parse rejects an unquoted name", "{a:1}", "expected '\"', got 'a' at offset 1"));
}

// Input that Double.parseDouble, Integer.parseInt or Character.isWhitespace would accept, but that
// isn't valid JSON.
List<Check> strict() {
    return List.of(rejects("parse rejects a leading plus", "+1", "expected a value, got '+' at offset 0"),
            rejects("parse rejects a leading zero", "01", "trailing content after the document at offset 1"),
            rejects("parse rejects a number with no digit before the point", ".5",
                    "expected a value, got '.' at offset 0"),
            rejects("parse rejects a number with no digit after the point", "1.", "expected a digit at offset 2"),
            rejects("parse rejects an exponent with no digits", "1e", "expected a digit at offset 2"),
            rejects("parse rejects a lone minus", "-", "expected a digit at offset 1"),
            rejects("parse rejects a number too large for a double", "1e999", "number too large at offset 0"),
            rejects("parse rejects a negative number too large for a double", "-1e999", "number too large at offset 0"),
            rejects("parse rejects NaN", "NaN", "expected a value, got 'N' at offset 0"),
            rejects("parse rejects a non-ASCII digit", "\u0661", "expected a value, got '\u0661' at offset 0"),
            rejects("parse rejects a sign in a unicode escape", "\"\\u+041\"",
                    "invalid \\u escape: expected four hexadecimal digits at offset 2"),
            rejects("parse rejects non-ASCII digits in a unicode escape", "\"\\u\uff10\uff10\uff14\uff11\"",
                    "invalid \\u escape: expected four hexadecimal digits at offset 2"),
            rejects("parse rejects a raw line feed in a string", "\"a\nb\"",
                    "unescaped control character in a string at offset 2"),
            rejects("parse rejects a raw tab in a string", "\"\t\"",
                    "unescaped control character in a string at offset 1"),
            rejects("parse rejects an unescaped U+001F in a string", "\"\u001f\"",
                    "unescaped control character in a string at offset 1"),
            rejects("parse rejects a vertical tab as whitespace", "\u000b1",
                    "expected a value, got U+000B at offset 0"),
            rejects("parse rejects a form feed as whitespace", "\f1", "expected a value, got U+000C at offset 0"),
            rejects("parse rejects a no-break space as whitespace", "\u00a01",
                    "expected a value, got U+00A0 at offset 0"),
            rejects("parse rejects a line separator as whitespace", "\u20281",
                    "expected a value, got U+2028 at offset 0"),
            rejects("parse rejects a byte order mark", "\ufeff{}", "expected a value, got U+FEFF at offset 0"));
}

// How an error message shows the character it found.
List<Check> messages() {
    return List.of(
            rejects("parse quotes a supplementary character whole", "{\ud83c\udf89",
                    "expected '\"', got '\ud83c\udf89' at offset 1"),
            rejects("parse counts the offset of an error in chars", "\"\ud83c\udf89\" x",
                    "trailing content after the document at offset 5"),
            rejects("parse reports an unpaired surrogate by its code point", "\ud800",
                    "expected a value, got U+D800 at offset 0"),
            rejects("parse reports an unassigned character by its code point", "\u0378",
                    "expected a value, got U+0378 at offset 0"),
            rejects("parse reports a private-use character by its code point", "\ue000",
                    "expected a value, got U+E000 at offset 0"),
            rejects("parse reports a control character after a backslash by its code point", "\"\\\u001b\"",
                    "invalid escape: '\\' followed by U+001B at offset 2"),
            rejects("parse reports a control character after an element by its code point", "[1\u001b",
                    "expected ',' or ']' in array, got U+001B at offset 2"),
            rejects("parse reports a control character after a member by its code point", "{\"a\":1\u001b",
                    "expected ',' or '}' in object, got U+001B at offset 6"),
            rejects("parse reports a control character in place of a name by its code point", "{\u001b",
                    "expected '\"', got U+001B at offset 1"),
            rejects("parse does not echo the characters after an invalid unicode escape", "\"\\u\u001b[2J\"",
                    "invalid \\u escape: expected four hexadecimal digits at offset 2"));
}

// Values that are built by hand rather than parsed.
List<Check> values() {
    var source = new LinkedHashMap<String, Json>(Map.of("a", new Json.Num(1.0)));
    var built = new Json.Obj(source);
    source.clear();
    var elements = new ArrayList<Json>(List.of(new Json.Num(1.0)));
    var array = new Json.Arr(elements);
    elements.clear();
    return List.of(Check.equal("Obj copies the map it is given", () -> built.number("a"), Optional.of(1.0)),
            Check.equal("Arr copies the list it is given", array::elements, List.of(new Json.Num(1.0))),
            Check.throwing("Obj rejects a null name", NullPointerException.class,
                    () -> new Json.Obj(Collections.singletonMap(null, new Json.Num(1.0)))),
            Check.throwing("Obj rejects a null value", NullPointerException.class,
                    () -> new Json.Obj(Collections.singletonMap("a", null))),
            Check.throwing("Arr rejects a null element", NullPointerException.class,
                    () -> new Json.Arr(Arrays.asList((Json) null))),
            Check.throwing("Text rejects null", NullPointerException.class, () -> new Json.Text(null)),
            Check.throwing("Num rejects NaN", IllegalArgumentException.class, () -> new Json.Num(Double.NaN)),
            Check.throwing("Num rejects an infinity", IllegalArgumentException.class,
                    () -> new Json.Num(Double.POSITIVE_INFINITY)));
}

Check rejects(String label, String document, String message) {
    return Check.equal(label, () -> {
        try {
            return "parsed as " + Json.parse(document);
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
    }, message);
}
