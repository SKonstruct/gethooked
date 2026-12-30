package com.sirdank.gethooked.resolve;

import com.sirdank.gethooked.resolve.GameIndex.Body;
import com.sirdank.gethooked.resolve.GameIndex.Field;
import com.sirdank.gethooked.resolve.GameIndex.Method;
import com.sirdank.gethooked.resolve.GameIndex.Ref;
import com.sirdank.gethooked.resolve.GameIndex.Type;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds game classes, methods and fields by what they are, not by their obfuscated name. A symbol is a set of facts
 * (kept names, strings, constants, types, relations to other symbols) that must all hold for exactly one thing. None or
 * several is a failure with a reason, never a guess. With "alt", every description that finds something must find the same.
 */
public final class Symbols {

    /** A class has only an owner. */
    public record Symbol(String owner, String name, String desc) {
        @Override public String toString() { return name == null ? owner : owner + "." + name + desc; }
    }

    public static final class Unresolved extends Exception {
        private static final long serialVersionUID = 1;

        Unresolved(String why) { super(why, null, false, false); }
    }

    private static final Set<String> KNOWN = Set.of("kind", "alt", "note", "in", "name", "package", "super", "superOf", "implements",
        "returnOf", "typeOf", "paramOf", "index", "strings", "numbers", "members", "interface", "inherited", "params", "returns",
        "static", "access", "calls", "calledBy", "type", "readBy", "writtenBy");

    private final GameIndex game;
    private final Map<String, Map<String, Object>> specs = new LinkedHashMap<>();
    private final Map<String, Object> done = new HashMap<>();
    private final Set<String> active = new HashSet<>();

    public Symbols(GameIndex game) { this.game = game; }

    /** {@code prefix} is empty for the core pack, else "modid:"; a mod can refer to core symbols but not replace them. */
    public void add(Map<String, Object> symbols, String prefix) {
        symbols.forEach((id, spec) -> {
            if (specs.putIfAbsent(prefix + id, Json.object(spec)) != null) throw new IllegalArgumentException("symbol " + prefix + id + " exists twice");
        });
    }

    /** Takes a result from an earlier run over the same jars. */
    public void seed(String id, Symbol s) { done.put(id, s); }

    /** Takes a failure from an earlier run. */
    public void fail(String id, String why) { done.put(id, why); }

    public Set<String> ids() { return specs.keySet(); }

    public Symbol get(String id) throws Unresolved {
        Object r = done.get(id);
        if (r == null) {
            Map<String, Object> spec = specs.get(id);
            if (spec == null) throw new Unresolved("no symbol named " + id);
            if (!active.add(id)) throw new Unresolved("symbol " + id + " refers to itself");
            try {
                r = find(id, spec);
            } catch (Unresolved e) {
                r = e.getMessage();
            } catch (RuntimeException e) {
                r = "symbol " + id + ": " + e;
            } finally {
                active.remove(id);
            }
            done.put(id, r);
        }
        if (r instanceof Symbol s) return s;
        throw new Unresolved((String) r);
    }

    private Symbol find(String id, Map<String, Object> spec) throws Unresolved {
        if (!spec.containsKey("alt")) return one(id, spec);
        Set<Symbol> found = new LinkedHashSet<>();
        List<String> why = new ArrayList<>();
        for (Object a : Json.list(spec.get("alt"))) {
            Map<String, Object> m = new HashMap<>(Json.object(a));
            m.putIfAbsent("kind", spec.get("kind"));
            try { found.add(one(id, m)); } catch (Unresolved e) { why.add(e.getMessage()); }
        }
        if (found.size() == 1) return found.iterator().next();
        throw new Unresolved(found.isEmpty() ? String.join("; ", why) : id + ": its descriptions disagree " + found);
    }

    private Symbol one(String id, Map<String, Object> q) throws Unresolved {
        for (String k : q.keySet()) if (!KNOWN.contains(k)) throw new Unresolved(id + ": unknown fact \"" + k + "\"");
        List<Symbol> hits = switch (String.valueOf(q.get("kind"))) {
            case "class" -> classes(q);
            case "method" -> {
                List<Symbol> l = new ArrayList<>();
                for (Type t : owners(q)) for (Method m : t.methods()) if (matches(t, m, q)) l.add(new Symbol(t.name, m.name, m.desc));
                yield l;
            }
            case "field" -> {
                List<Symbol> l = new ArrayList<>();
                for (Type t : owners(q)) for (Field f : t.fields()) if (matches(t, f, q)) l.add(new Symbol(t.name, f.name, f.desc));
                yield l;
            }
            default -> throw new Unresolved(id + ": kind must be class, method or field");
        };
        if (hits.size() == 1) return hits.getFirst();
        throw new Unresolved(id + (hits.isEmpty() ? " matches nothing" : " matches " + hits.size() + " things: "
            + hits.subList(0, Math.min(4, hits.size()))));
    }

    private Collection<Type> owners(Map<String, Object> q) throws Unresolved {
        if (!q.containsKey("in")) return game.all();
        Type t = game.get(className((String) q.get("in")));
        if (t == null) throw new Unresolved("class " + q.get("in") + " is not in the game");
        if (!Boolean.TRUE.equals(q.get("inherited"))) return List.of(t);
        List<Type> up = new ArrayList<>();
        for (; t != null; t = t.superName == null ? null : game.get(t.superName)) up.add(t);
        return up;
    }

    private List<Symbol> classes(Map<String, Object> q) throws Unresolved {
        Collection<Type> from = game.all();
        String direct = null;
        if (q.containsKey("name")) direct = ((String) q.get("name")).replace('.', '/');
        else if (q.containsKey("superOf")) direct = type((String) q.get("superOf")).superName;
        else if (q.containsKey("returnOf")) { String d = get(id(q.get("returnOf"))).desc(); direct = GameIndex.internal(d.substring(d.indexOf(')') + 1)); }
        else if (q.containsKey("typeOf")) direct = GameIndex.internal(get(id(q.get("typeOf"))).desc());
        else if (q.containsKey("paramOf")) direct = GameIndex.internal(params(get(id(q.get("paramOf"))).desc()).get(((Number) q.getOrDefault("index", 0)).intValue()));
        if (direct != null) { Type t = game.get(direct); from = t == null ? List.of() : List.of(t); }
        List<Symbol> hits = new ArrayList<>();
        for (Type t : from) if (matches(t, q)) hits.add(new Symbol(t.name, null, null));
        return hits;
    }

    private boolean matches(Type t, Map<String, Object> q) throws Unresolved {
        if (q.get("package") instanceof String p && !t.pkg().equals(p.replace('.', '/')) && !t.pkg().startsWith(p.replace('.', '/') + "/")) return false;
        if (q.get("interface") instanceof Boolean b && b != ((t.access & 0x200) != 0)) return false;
        if (q.get("super") instanceof String s && !className(s).equals(t.superName)) return false;
        for (String s : Json.strings(q.get("implements"))) if (!t.interfaces.contains(className(s))) return false;
        if (q.containsKey("strings") && !t.strings().containsAll(Json.strings(q.get("strings")))) return false;
        for (Object o : Json.list(q.get("members"))) {
            Map<String, Object> m = Json.object(o);
            boolean any = false;
            if ("field".equals(m.get("kind"))) { for (Field f : t.fields()) any |= matches(t, f, m); }
            else for (Method x : t.methods()) any |= matches(t, x, m);
            if (!any) return false;
        }
        return true;
    }

    private boolean matches(Type t, Method m, Map<String, Object> q) throws Unresolved {
        if (!common(m.name, m.access, q)) return false;
        if (q.containsKey("returns") && !is(m.desc.substring(m.desc.indexOf(')') + 1), (String) q.get("returns"))) return false;
        if (q.containsKey("params")) {
            List<String> want = Json.strings(q.get("params")), have = params(m.desc);
            if (want.size() != have.size()) return false;
            for (int i = 0; i < want.size(); i++) if (!is(have.get(i), want.get(i))) return false;
        }
        Body b = m.body();
        if (q.containsKey("strings") && !b.strings().containsAll(Json.strings(q.get("strings")))) return false;
        for (Object n : Json.list(q.get("numbers")))
            if (b.numbers().stream().noneMatch(x -> ((Number) x).doubleValue() == ((Number) n).doubleValue())) return false;
        for (String c : Json.strings(q.get("calls"))) if (!calls(b, c)) return false;
        if (q.get("calledBy") instanceof String by) {
            Symbol s = get(id(by));
            Method caller = method(s);
            if (caller == null || caller.body().calls().stream().noneMatch(r -> same(r, t.name, m.name, m.desc))) return false;
        }
        return true;
    }

    private boolean matches(Type t, Field f, Map<String, Object> q) throws Unresolved {
        if (!common(f.name, f.access, q) || q.containsKey("type") && !is(f.desc, (String) q.get("type"))) return false;
        for (String key : new String[]{"readBy", "writtenBy"}) {
            if (!(q.get(key) instanceof String by)) continue;
            Method m = method(get(id(by)));
            List<Ref> refs = m == null ? List.of() : key.equals("readBy") ? m.body().reads() : m.body().writes();
            if (refs.stream().noneMatch(r -> same(r, t.name, f.name, f.desc))) return false;
        }
        return true;
    }

    private static boolean common(String name, int access, Map<String, Object> q) {
        if (q.containsKey("name") ? !name.equals(q.get("name")) : name.startsWith("<")) return false;
        if (q.get("static") instanceof Boolean b && b != ((access & 8) != 0)) return false;
        if ((access & 0x1040) != 0 && !q.containsKey("name")) return false; // compiler-made bridges and accessors
        return !(q.get("access") instanceof String a) || a.equals((access & 1) != 0 ? "public" : (access & 4) != 0 ? "protected" : (access & 2) != 0 ? "private" : "package");
    }

    /** "@symbol" or "owner.name" with real names. */
    private boolean calls(Body b, String want) throws Unresolved {
        if (want.startsWith("@")) { Symbol s = get(id(want)); return b.calls().stream().anyMatch(r -> same(r, s.owner, s.name, s.desc)); }
        int dot = want.lastIndexOf('.');
        String owner = want.substring(0, dot).replace('.', '/'), name = want.substring(dot + 1);
        return b.calls().stream().anyMatch(r -> r.name().equals(name) && r.owner().equals(owner));
    }

    /** The owner written in a call may be a subclass of the one that declares the method. */
    private boolean same(Ref r, String owner, String name, String desc) {
        return r.name().equals(name) && r.desc().equals(desc) && game.isA(r.owner(), owner);
    }

    private Method method(Symbol s) {
        Type t = game.get(s.owner);
        if (t != null) for (Method m : t.methods()) if (m.name.equals(s.name) && m.desc.equals(s.desc)) return m;
        return null;
    }

    private static String id(Object ref) {
        String s = String.valueOf(ref);
        if (!s.startsWith("@")) throw new IllegalArgumentException("expected @symbol, got " + s);
        return s.substring(1);
    }

    private String className(String ref) throws Unresolved { return ref.startsWith("@") ? get(id(ref)).owner : ref.replace('.', '/'); }

    private Type type(String ref) throws Unresolved {
        Type t = game.get(className(ref));
        if (t == null) throw new Unresolved("class " + ref + " is not in the game");
        return t;
    }

    private boolean is(String desc, String want) throws Unresolved {
        if (want.equals("*")) return true;
        int dims = 0;
        while (want.endsWith("[]")) { want = want.substring(0, want.length() - 2); dims++; }
        String base = switch (want) {
            case "void" -> "V"; case "boolean" -> "Z"; case "byte" -> "B"; case "char" -> "C"; case "short" -> "S";
            case "int" -> "I"; case "long" -> "J"; case "float" -> "F"; case "double" -> "D";
            case "String" -> "Ljava/lang/String;"; case "Object" -> "Ljava/lang/Object;";
            default -> "L" + className(want) + ";";
        };
        return desc.equals("[".repeat(dims) + base);
    }

    public static List<String> params(String desc) {
        List<String> l = new ArrayList<>();
        for (int i = 1; desc.charAt(i) != ')'; ) {
            int from = i;
            while (desc.charAt(i) == '[') i++;
            i = desc.charAt(i) == 'L' ? desc.indexOf(';', i) + 1 : i + 1;
            l.add(desc.substring(from, i));
        }
        return l;
    }
}
