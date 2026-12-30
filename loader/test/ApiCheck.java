import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;

/**
 * API 1 only grows. Compares what mods can see with the list in api/1.txt: a line that is gone, or a new method that a mod
 * would have to write, breaks mods that are already out. {@code --write} adds what is new to the list.
 */
public final class ApiCheck {
    /** Written by mods, so every new method needs a body. */
    private static final Set<String> BY_MODS = Set.of("Mod", "ModContext$PatchHandler", "ModContext$Drag");

    public static void main(String[] a) throws Exception {
        Path list = Path.of(a[0]);
        Set<String> now = new TreeSet<>();
        for (String n : List.of("Mod", "ModContext")) add(now, Class.forName("com.sirdank.gethooked.api." + n));
        Set<String> before = Files.exists(list) ? new TreeSet<>(Files.readAllLines(list)) : new TreeSet<>(), gone = new TreeSet<>(before), more = new TreeSet<>(now);
        gone.removeAll(now); more.removeAll(before);
        boolean bad = !gone.isEmpty();
        gone.forEach(l -> System.out.println("FAIL  gone from the API: " + l));
        if (!before.isEmpty()) for (String l : more) if (l.contains(" abstract ") && BY_MODS.stream().anyMatch(m -> l.startsWith(m + ":"))) { bad = true; System.out.println("FAIL  mods would have to write this: " + l); }
        if (bad) System.exit(1);
        if (a.length > 1 && a[1].equals("--write")) Files.write(list, now);
        else if (!more.isEmpty()) { more.forEach(l -> System.out.println("FAIL  not in " + list + ", run ApiCheck with --write: " + l)); System.exit(1); }
        System.out.println("PASS  the API still has all " + now.size() + " parts");
    }

    private static void add(Set<String> out, Class<?> c) {
        String n = c.getName().substring(c.getPackageName().length() + 1);
        out.add(n + ": " + c.toGenericString());
        for (Method m : c.getDeclaredMethods()) if (Modifier.isPublic(m.getModifiers()) && !m.isSynthetic() && !m.getName().matches("equals|hashCode|toString")) out.add(n + ": " + m.toGenericString());
        for (Constructor<?> k : c.getDeclaredConstructors()) if (Modifier.isPublic(k.getModifiers())) out.add(n + ": " + k.toGenericString());
        for (Class<?> i : c.getDeclaredClasses()) add(out, i);
    }
}
