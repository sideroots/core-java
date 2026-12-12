package dev.sideroots.core.json;

import module java.base;
import dev.sideroots.core.internal.Characters;

/// A recursive descent parser for JSON as defined by RFC 8259. Use one instance per document.
final class JsonParser {

    private static final String HEX = "0123456789abcdefABCDEF";

    private final String source;
    private int cursor;

    JsonParser(String source) {
        this.source = source;
    }

    /// Parses the value at the cursor. `depth` is the number of objects and arrays around it.
    Json value(int depth) {
        skipWhitespace();
        var first = peek();
        return switch (first) {
            case '{' -> object(descend(depth));
            case '[' -> array(descend(depth));
            case '"' -> new Json.Text(string());
            case 't' -> literal("true", new Json.Bool(true));
            case 'f' -> literal("false", new Json.Bool(false));
            case 'n' -> literal("null", new Json.Null());
            default  -> {
                if (first != '-' && !isDigit(first)) {
                    throw error("expected a value, got " + current());
                }
                yield number();
            }
        };
    }

    private int descend(int depth) {
        if (depth == Json.MAX_DEPTH) {
            throw error("nested more than " + Json.MAX_DEPTH + " levels deep");
        }
        return depth + 1;
    }

    private Json object(int depth) {
        expect('{');
        var members = new LinkedHashMap<String, Json>();
        skipWhitespace();
        if (peek() == '}') {
            cursor++;
            return new Json.Obj(members);
        }
        while (true) {
            skipWhitespace();
            var name = string();
            skipWhitespace();
            expect(':');
            members.put(name, value(depth));
            skipWhitespace();
            var next = peek();
            if (next != '}' && next != ',') {
                throw error("expected ',' or '}' in object, got " + current());
            }
            cursor++;
            if (next == '}') {
                return new Json.Obj(members);
            }
        }
    }

    private Json array(int depth) {
        expect('[');
        var elements = new ArrayList<Json>();
        skipWhitespace();
        if (peek() == ']') {
            cursor++;
            return new Json.Arr(elements);
        }
        while (true) {
            elements.add(value(depth));
            skipWhitespace();
            var next = peek();
            if (next != ']' && next != ',') {
                throw error("expected ',' or ']' in array, got " + current());
            }
            cursor++;
            if (next == ']') {
                return new Json.Arr(elements);
            }
        }
    }

    private String string() {
        expect('"');
        var out = new StringBuilder();
        while (true) {
            var c = peek();
            if (c < ' ') {
                throw error("unescaped control character in a string");
            }
            cursor++;
            switch (c) {
                case '"'  -> {
                    return out.toString();
                }
                case '\\' -> out.append(escape());
                default   -> out.append(c);
            }
        }
    }

    private char escape() {
        var marker = peek();
        return switch (marker) {
            case '"', '\\', '/' -> simpleEscape(marker);
            case 'b'            -> simpleEscape('\b');
            case 'f'            -> simpleEscape('\f');
            case 'n'            -> simpleEscape('\n');
            case 'r'            -> simpleEscape('\r');
            case 't'            -> simpleEscape('\t');
            case 'u'            -> unicodeEscape();
            default             -> throw error("invalid escape: '\\' followed by " + current());
        };
    }

    private char simpleEscape(char value) {
        cursor++;
        return value;
    }

    private char unicodeEscape() {
        // four hexadecimal digits follow the u
        var start = cursor + 1;
        var end = start + 4;
        if (end > source.length()) {
            throw error("truncated \\u escape");
        }
        var digits = source.substring(start, end);
        // Integer.parseInt would also accept a sign or non-ASCII digits
        if (!digits.chars().allMatch(digit -> HEX.indexOf(digit) >= 0)) {
            throw error("invalid \\u escape: expected four hexadecimal digits");
        }
        cursor = end;
        return (char) Integer.parseInt(digits, 16);
    }

    private Json number() {
        // Scan the number by the JSON grammar first. Double.parseDouble alone would also accept
        // "+1", "01", ".5", "1." and "NaN".
        var start = cursor;
        if (nextIs('-')) {
            cursor++;
        }
        if (nextIs('0')) {
            cursor++;
        } else {
            digits();
        }
        if (nextIs('.')) {
            cursor++;
            digits();
        }
        if (nextIs('e') || nextIs('E')) {
            cursor++;
            if (nextIs('+') || nextIs('-')) {
                cursor++;
            }
            digits();
        }
        var value = Double.parseDouble(source.substring(start, cursor));
        if (Double.isInfinite(value)) {
            // report the offset where the number starts
            cursor = start;
            throw error("number too large");
        }
        return new Json.Num(value);
    }

    private void digits() {
        if (cursor >= source.length() || !isDigit(source.charAt(cursor))) {
            throw error("expected a digit");
        }
        while (cursor < source.length() && isDigit(source.charAt(cursor))) {
            cursor++;
        }
    }

    private static boolean isDigit(char c) {
        // Character.isDigit would also accept digits outside ASCII
        return c >= '0' && c <= '9';
    }

    private boolean nextIs(char expected) {
        return cursor < source.length() && source.charAt(cursor) == expected;
    }

    private Json literal(String word, Json parsed) {
        if (!source.startsWith(word, cursor)) {
            throw error("expected '" + word + "'");
        }
        cursor += word.length();
        return parsed;
    }

    /// Checks that nothing but whitespace follows the document's value.
    void expectEnd() {
        skipWhitespace();
        if (cursor < source.length()) {
            throw error("trailing content after the document");
        }
    }

    private void skipWhitespace() {
        while (nextIs(' ') || nextIs('\t') || nextIs('\n') || nextIs('\r')) {
            cursor++;
        }
    }

    private char peek() {
        if (cursor >= source.length()) {
            throw error("unexpected end of document");
        }
        return source.charAt(cursor);
    }

    private void expect(char expected) {
        var actual = peek();
        if (actual != expected) {
            throw error("expected '" + expected + "', got " + current());
        }
        cursor++;
    }

    /// Returns the character at the cursor for an error message, quoted if it is printable and as its
    /// code point otherwise (e.g. `U+001B`). This is the only place where a message quotes the document,
    /// and it never quotes a control character.
    private String current() {
        var point = source.codePointAt(cursor);
        return Characters.hidden(point) ? String.format("U+%04X", point) : "'" + Character.toString(point) + "'";
    }

    private IllegalArgumentException error(String reason) {
        return new IllegalArgumentException(reason + " at offset " + cursor);
    }
}
