package com.sirdank.gethooked.resolve;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Small JSON reader. Accepts what real mod.json files contain: a byte order mark and a comma before a closing bracket. */
public final class Json {
    private final String s;
    private int i;
    private int depth;

    private Json(String s) { this.s = s; }

    public static Object parse(String text) {
        Json j = new Json(text.startsWith("\uFEFF") ? text.substring(1) : text);
        Object v = j.value();
        j.space();
        if (j.i != j.s.length()) throw j.bad("text after the end");
        return v;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> object(Object o) { return o instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of(); }

    /** A list, or a single value as a list of one, or an empty list. */
    public static List<?> list(Object o) { return o == null ? List.of() : o instanceof List<?> l ? l : List.of(o); }

    public static List<String> strings(Object o) { return list(o).stream().map(String::valueOf).toList(); }

    private IllegalArgumentException bad(String why) { return new IllegalArgumentException("JSON, position " + i + ": " + why); }

    private void space() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }

    private char peek() {
        space();
        if (i >= s.length()) throw bad("ends too early");
        return s.charAt(i);
    }

    private Object value() {
        if (++depth > 64) throw bad("nested too deeply");
        try {
            char c = peek();
            if (c == '{') {
                i++;
                Map<String, Object> m = new LinkedHashMap<>();
                while (peek() != '}') {
                    String k = string();
                    if (peek() != ':') throw bad("expected ':'");
                    i++;
                    m.put(k, value());
                    if (peek() == ',') i++; else if (peek() != '}') throw bad("expected ',' or '}'");
                }
                i++;
                return m;
            }
            if (c == '[') {
                i++;
                List<Object> l = new ArrayList<>();
                while (peek() != ']') {
                    l.add(value());
                    if (peek() == ',') i++; else if (peek() != ']') throw bad("expected ',' or ']'");
                }
                i++;
                return l;
            }
            if (c == '"') return string();
            int from = i;
            while (i < s.length() && ",]} \t\r\n".indexOf(s.charAt(i)) < 0) i++;
            String w = s.substring(from, i);
            return switch (w) {
                case "true" -> true;
                case "false" -> false;
                case "null" -> null;
                default -> {
                    try { yield Double.valueOf(w); } catch (NumberFormatException e) { i = from; throw bad("unexpected '" + w + "'"); }
                }
            };
        } finally {
            depth--;
        }
    }

    private String string() {
        if (peek() != '"') throw bad("expected a string");
        StringBuilder b = new StringBuilder();
        for (i++; ; i++) {
            if (i >= s.length()) throw bad("unfinished string");
            char c = s.charAt(i);
            if (c == '"') { i++; return b.toString(); }
            if (c != '\\') { b.append(c); continue; }
            if (++i >= s.length()) throw bad("unfinished string");
            c = s.charAt(i);
            switch (c) {
                case 'n' -> b.append('\n');
                case 't' -> b.append('\t');
                case 'r' -> b.append('\r');
                case 'b' -> b.append('\b');
                case 'f' -> b.append('\f');
                case 'u' -> {
                    if (i + 4 >= s.length()) throw bad("unfinished string");
                    b.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
                    i += 4;
                }
                default -> b.append(c);
            }
        }
    }
}
