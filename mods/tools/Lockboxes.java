import com.threerings.config.ManagedConfig;
import com.threerings.export.BinaryImporter;
import java.io.FileInputStream;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;

/**
 * Lists the lockboxes a game update brought or took, for Item tools' lockbox contents: those are not in the game's files.
 * Only reads the game's folder. With --write, lockboxes.txt becomes the list of this game.
 *
 *     java -cp "<game>/code/*" mods/tools/Lockboxes.java "<game>" mods/tools/lockboxes.txt [--write]
 */
public final class Lockboxes {
    public static void main(String[] a) throws Exception {
        Object group;
        try (var in = new FileInputStream(a[0] + "/rsrc/config/item.dat")) {
            Method read = Arrays.stream(BinaryImporter.class.getDeclaredMethods()).filter(m -> Modifier.isPublic(m.getModifiers())
                && m.getParameterCount() == 0 && m.getReturnType() == Object.class && !m.isBridge()).findFirst().orElseThrow();
            group = read.invoke(new BinaryImporter(in));
        }
        Set<String> now = new TreeSet<>();
        for (Field f : group.getClass().getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            f.setAccessible(true);
            if (f.get(group) instanceof Object[] all) for (Object o : all) if (o instanceof ManagedConfig c && c.getName().startsWith("Upgrade/Lockbox") && !c.getName().contains("/Parts/")) now.add(c.getName());
        }
        if (now.isEmpty()) throw new IllegalStateException("no lockbox found: the item config is built differently now");
        Path list = Path.of(a[1]);
        Set<String> known = new TreeSet<>(Files.exists(list) ? Files.readAllLines(list) : List.of());
        for (String n : now) if (!known.contains(n)) System.out.println("new   " + n);
        for (String n : known) if (!now.contains(n)) System.out.println("gone  " + n);
        System.out.println(now.size() + " lockboxes");
        if (a.length > 2 && a[2].equals("--write")) Files.write(list, now);
        else if (!now.equals(known)) System.exit(1);
    }
}
