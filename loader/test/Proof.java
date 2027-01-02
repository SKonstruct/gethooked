import com.sirdank.gethooked.patch.Patcher;
import com.sirdank.gethooked.resolve.*;
import com.sirdank.gethooked.runtime.*;
import java.lang.classfile.*;
import java.lang.reflect.*;
import java.util.*;

/**
 * Offline proof against real game classes. Links every rewritten class in this JVM (the verifier runs), then calls the
 * rewritten methods on real game objects with stand-in contexts. Never touches ProjectXApp.main, the network or a window.
 */
public final class Proof {
    static int failed;
    static void check(String what, boolean ok) { if (!ok) failed++; System.out.println((ok ? "PASS  " : "FAIL  ") + what); }

    public static void main(String[] a) throws Throwable { run(Proof.class.getClassLoader()); }

    /** Calls start through the embedded loader the way the mobile boot code would. */
    public static final class Embedded {
        public static void main(String[] a) throws Throwable {
            var jars = Arrays.stream(a[0].split(java.io.File.pathSeparator)).map(java.nio.file.Path::of).toList();
            try (var l = new com.sirdank.gethooked.boot.GameLoader(jars, java.nio.file.Path.of(a[1]), Proof.class.getClassLoader())) { run(l); }
        }
    }

    static void run(ClassLoader game) throws Throwable {
        System.out.println("java " + Runtime.version() + ", game loader " + game.getClass().getSimpleName() + ", java.instrument " + ModuleLayer.boot().findModule("java.instrument").isPresent()
);
        GetHooked mods = GetHooked.current();
        Symbols sy = mods.symbols();

        // 1. every hooked class links in this JVM
        Set<String> owners = new TreeSet<>();
        for (String h : List.of("app.didInit", "root.tick", "root.dispatchKey", "location.didMoveTo", "chat.request", "chat.process", "knight.cameraModifiers", "view.wasAdded", "orbit.setCoordLimits")) try { owners.add(sy.get(h).owner().replace('/', '.')); } catch (Symbols.Unresolved e) { System.out.println("      not there: " + e.getMessage()); }
        owners.add("com.threerings.projectx.client.chat.ProjectXChatDirector");
        for (String o : owners) { String r; try { Class.forName(o, false, game).getDeclaredMethods(); r = null; } catch (Throwable t) { r = t.toString(); } check("links and passes the JVM verifier: " + o + (r == null ? "" : " " + r), r == null); }

        // controls: the same call must notice a bad class, and an untouched class must be fine
        byte[] good = game.getResourceAsStream("com/threerings/crowd/data/PlaceConfig.class").readAllBytes();
        ClassFile cf = ClassFile.of(ClassFile.StackMapsOption.DROP_STACK_MAPS);
        byte[] bad = cf.build(java.lang.constant.ClassDesc.of("Bad"), c -> c.withMethodBody("x", java.lang.constant.MethodTypeDesc.ofDescriptor("()Ljava/lang/String;"), 9, b -> b.iconst_1().areturn()));
        class L extends ClassLoader { L(ClassLoader p) { super(p); } Class<?> def(byte[] b) { return defineClass(null, b, 0, b.length); } }
        boolean caught = false; try { new L(game).def(bad).getDeclaredMethods(); } catch (VerifyError e) { caught = true; } check("control: the same step rejects a deliberately bad class", caught);
        Symbols.Symbol req = sy.get("chat.request");
        Patcher p = new Patcher(); p.add(new Patcher.Hook("control", new Symbols.Symbol(req.owner(), "nope", req.desc()), Patcher.At.ENTER, false));
        byte[] orig = game.getResourceAsStream(req.owner() + ".class").readAllBytes();
        check("control: a hook without a target leaves the class alone (" + p.transform(req.owner(), orig, game).length + " bytes) and says so", p.transform(req.owner(), orig, game) == orig && p.state().get("control").contains("could not be placed"));

        // 2. mods
        java.nio.file.Files.writeString(java.nio.file.Path.of("mods/off.txt"), "test-live\n");
        java.nio.file.Path data = java.nio.file.Path.of("mods/data"), before0 = java.nio.file.Path.of("mods/settings/test-before.properties"), parts = java.nio.file.Path.of("mods/settings/test-parts.properties");
        // on a second start in the same folder it is taken over already
        if (!java.nio.file.Files.exists(parts)) {
            java.nio.file.Files.createDirectories(data.resolve("test-before")); java.nio.file.Files.createDirectories(before0.getParent());
            java.nio.file.Files.writeString(data.resolve("test-before/kept.txt"), "x"); java.nio.file.Files.writeString(before0, "word=saved\n");
        }
        mods.start(game);
        mods.patcher().state().forEach((k, v) -> System.out.println("      hook " + k + ": " + v));
        mods.features().forEach((k, v) -> System.out.println("      feature " + k + ": " + v));
        mods.refusedMods().forEach((k, v) -> System.out.println("      refused " + k + ": " + v));
        check("hello-command and place-text run", mods.enabled("hello-command") && mods.enabled("place-text"));
        check("the mod that hides its network use is refused", mods.refusedMods().getOrDefault("test-network.zip", "").contains("network"));

        check("a mod that names the chat sending class is refused even though it declares it", mods.refusedMods().getOrDefault("test-sender.zip", "").contains("may not do"));
        check("a patch on the network code is refused", mods.refusedMods().getOrDefault("test-net-patch", "").contains("may not patch"));
        for (String h : List.of("frame", "key", "turn", "made", "town")) { String why = mods.patcher().state().getOrDefault("test-input-patch:" + h, "no state"); check("a patch on the input code is refused (" + h + "): " + why, why.contains("may not patch") && why.contains("handles the player's input")); }
        check("and the mod with it", mods.refusedMods().getOrDefault("test-input-patch", "").contains("may not patch"));
        check("a mod that names the input frame is refused even though it declares it", mods.refusedMods().getOrDefault("test-input-frame.zip", "").contains("may not do"));

        // 3. a real ChatDirector with a stand-in context and a stand-in window
        Class<?> cd = Class.forName(req.owner().replace('/', '.'), true, game);
        List<Object> shown = new ArrayList<>();
        Constructor<?> k = Arrays.stream(cd.getDeclaredConstructors()).filter(x -> x.getParameterCount() == 2).findFirst().orElseThrow(); k.setAccessible(true);
        for (Method m : k.getParameterTypes()[0].getMethods()) if (m.getName().equals("getMessageManager")) MANAGER = m.getReturnType().getName();
        Object director = k.newInstance(stub(game, k.getParameterTypes()[0]), "chat");
        for (Method m : cd.getDeclaredMethods()) if (m.getParameterCount() == 1 && m.getParameterTypes()[0].isInterface() && m.getReturnType() == boolean.class && Modifier.isPublic(m.getModifiers())) {
            Class<?> i = m.getParameterTypes()[0]; // the observer whose callbacks take a ChatMessage is the chat window
            if (Arrays.stream(i.getMethods()).noneMatch(x -> x.getParameterCount() == 2 && x.getParameterTypes()[0].getSimpleName().equals("ChatMessage") && x.getReturnType() == boolean.class)) continue;
            Object window = Proxy.newProxyInstance(game, new Class<?>[]{i}, (pr, me, ar) -> { if (me.getName().equals("equals")) return pr == ar[0]; if (me.getName().equals("hashCode")) return 1; if (ar != null && ar.length == 2) shown.add(ar[0]); return me.getReturnType() == boolean.class ? (Object) true : null; });
            if ((boolean) m.invoke(director, window)) break; // "add" says true, "remove" of something absent says false
        }
        Method typed = find(cd, req);
        Object r = typed.invoke(director, null, "/howdy Bob", true);
        check("typed \"/howdy Bob\": the rewritten game method answered " + r + " and the game's own chat showed " + texts(shown), "success".equals(r) && texts(shown).contains("Hello, Bob!"));
        shown.clear();
        Object miss = null; try { miss = typed.invoke(director, null, "/nosuchcommand", true); } catch (InvocationTargetException e) { miss = e.getCause(); }
        check("typed an unknown command: the game handles it as before (" + String.valueOf(miss).replace('\t', ' ') + ")", String.valueOf(miss).contains("m.unknown_command"));
        typed.invoke(director, null, "/another", true);
        check("a second mod patching the same method with answers of the wrong type never reached the game and is off", !mods.enabled("test-bad-answer") && mods.refusedMods().getOrDefault("test-bad-answer", "").contains("the game method returns"));
        for (int i = 0; i < 3; i++) typed.invoke(director, null, "/oops", true);
        check("a mod that fails three times is switched off, the game goes on", !mods.enabled("hello-command"));
        mods.enable("hello-command", game);
        check("and can be switched on again while running", mods.enabled("hello-command"));
        mods.disable("hello-command", "by the player");
        try { miss = typed.invoke(director, null, "/howdy", true); } catch (InvocationTargetException e) { miss = e.getCause(); }
        check("after switching it off /howdy is unknown to the game again", String.valueOf(miss).contains("m.unknown_command"));

        // the table was empty when the mods started here, so the first check is the one at typing, the second the one at registering
        int before = Hooks.fired("chat.typed"); boolean ran = mods.enabled("test-game-command");
        try { r = typed.invoke(director, null, "/tel", true); } catch (InvocationTargetException e) { r = e.getCause(); }
        check("a mod that took /tel (short for the game's /tell) never ran for it, the game answered " + String.valueOf(r).split("\n")[0], ran && Hooks.fired("chat.typed") == before + 1 && System.getProperty("test.taken") == null && !"success".equals(r));
        mods.disable("test-game-command", "again"); mods.enable("test-game-command", game);
        check("and is refused once the game has its commands: " + mods.refusedMods().get("test-game-command"), !mods.enabled("test-game-command") && mods.refusedMods().get("test-game-command").contains("the game has /"));

        // 4. received chat
        if (mods.has("chat.receive")) {
            Class<?> sm = Class.forName("com.threerings.crowd.chat.data.SystemMessage", true, game);
            Object msg = sm.getConstructor(String.class, String.class, byte.class).newInstance("m.unknown_command|~hi", "chat", (byte) 0);
            shown.clear(); find(cd, sy.get("chat.process")).invoke(director, msg, "placeChat");
            var set = new Properties(); try (var in = java.nio.file.Files.newBufferedReader(java.nio.file.Path.of("mods/settings/chat-log.properties"))) { set.load(in); } String seen = set.getProperty("last", "");
            check("the mod got the translated text, not the key: " + seen, seen.contains("hi") && !seen.contains("m.unknown") && !seen.contains("~"));
            check("a received line reached the hook (" + Hooks.fired("chat.in") + " times) and still the game's window " + texts(shown), Hooks.fired("chat.in") == 1 && texts(shown).equals(List.of(seen)));
        } else check("chat.receive is off on this build and the rest still works: " + mods.features().get("chat.receive"), !mods.enabled("chat-log") && mods.refusedMods().get("chat-log").contains("chat.receive"));

        shown.clear(); Method say = find(cd, req); mods.enable("hello-command", game); say.invoke(director, null, "/howdy m.unknown_command|x", true);
        check("text that looks like a translation key is shown as typed " + texts(shown), texts(shown).equals(List.of("Hello, m.unknown_command\u00a6x!")));

        // 4b. shared services
        java.util.concurrent.Callable<Properties> told = () -> { var q = new Properties(); try (var in = java.nio.file.Files.newBufferedReader(java.nio.file.Path.of("mods/settings/test-services.properties"))) { q.load(in); } return q; };
        String status = java.nio.file.Files.readString(java.nio.file.Path.of("mods/status.json"));
        check("status.json tells what runs and why not", ((Map<?, ?>) ((Map<?, ?>) Json.object(Json.parse(status)).get("mods")).get("place-text")).get("on").equals(true) && status.contains("\"test-input-patch\":{\"version\":\"1.0.0\",\"on\":false,\"why\":\"patch "));
        check("and the version of one that could not be read", status.contains("\"test-newer\":{\"version\":\"1.0.0\",\"on\":false"));
        if (mods.enabled("test-services")) {
            check("settings fall back to mod.json: " + told.call().getProperty("defaults"), "quiet 7 true []".equals(told.call().getProperty("defaults")));
            Class<?> sm = Class.forName("com.threerings.crowd.chat.data.SystemMessage", true, game);
            Method in = find(cd, sy.get("chat.process"));
            shown.clear(); in.invoke(director, sm.getConstructor(String.class, String.class, byte.class).newInstance("m.no_action|~x", "chat", (byte) 0), "placeChat");
            check("a hidden system line reached the mod (" + told.call().getProperty("chat") + ") and not the window " + texts(shown), "m.no_action false".equals(told.call().getProperty("chat")) && shown.isEmpty());
            Class<?> um = Class.forName("com.threerings.crowd.chat.data.UserMessage", true, game), nm = Class.forName("com.threerings.util.Name", true, game);
            for (var t : Map.of("UserMessage", true, "TellFeedbackMessage", false).entrySet()) {
                Object m = blank(Class.forName("com.threerings.crowd.chat.data." + t.getKey(), true, game)); um.getField("speaker").set(m, nm.getConstructor(String.class).newInstance("Bob")); um.getField("message").set(m, "hi");
                quiet(in, director, m, "userChat");
                check(t.getKey() + " is a whisper to this player: " + t.getValue(), (" " + t.getValue()).equals(told.call().getProperty("chat")));
            }
            Class<?> map = Class.forName("com.threerings.projectx.client.hud.Minimap", true, game);
            if (mods.has("ping")) quiet(find(map, sy.get("minimap.ping")), blank(map), 87);
            if (mods.has("player") && mods.has("status")) stage(game, sy);
            if (mods.has("emote")) {
                shown.clear(); typed.invoke(director, null, "/sneaky", true);
                check("an emote without a click is refused: " + texts(shown), texts(shown).toString().contains("needs a click"));
                shown.clear(); typed.invoke(director, null, "/runaway", true);
                check("a journey without a click is refused: " + texts(shown), texts(shown).toString().contains("a journey needs a click"));
            } else check("emote is off on this build: " + mods.features().get("emote"), game != null);
            shown.clear(); typed.invoke(director, null, "/services", true);
            check("ping, crowns, conditions and the kind of level: " + texts(shown), !mods.has("status") || texts(shown).toString().matches("\\[87 / 123 \\{\\} / \\[Status\\[name=.*[sS]hock.*, secondsLeft=2.5]] / LOBBY]"));
        }

        // 5. place, tick, key: enough of the object for the hook at the top of the method; the body may then fail on the empty object
        Symbols.Symbol loc = sy.get("location.didMoveTo");
        Object ld = blank(Class.forName(loc.owner().replace('/', '.'), true, game));
        for (String cfg : List.of("com.threerings.projectx.dungeon.data.LevelSceneConfig", "com.threerings.projectx.data.ProjectXSceneConfig")) quiet(find(ld.getClass(), loc), ld, 7, blank(Class.forName(cfg, false, game)));
        check("place hook ran in the real LocationDirector", Hooks.fired("place") == 2);
        Class<?> rootImpl = null; Class<?> root = Class.forName(sy.get("root").owner().replace('/', '.'), false, game);
        for (String d : List.of("C", "D")) { }
        for (var t : GameIndex.of(jars(game)).all()) if (root.getName().replace('.', '/').equals(t.superName) && (t.access & 0x400) == 0 && t.strings().stream().noneMatch(s -> s.contains("awt"))) { rootImpl = Class.forName(t.name.replace('/', '.'), false, game); break; }
        Object ro = blank(rootImpl);
        quiet(find(root, sy.get("root.tick")), ro, 0.5f); quiet(find(root, sy.get("root.dispatchKey")), ro, null, null);
        check("tick and key hooks ran in a real " + rootImpl.getName(), Hooks.fired("tick") == 1 && Hooks.fired("key") == 1);

        // 5b. what the player changes while the game runs
        java.util.concurrent.Callable<Properties> live = () -> { var q = new Properties(); var f = java.nio.file.Path.of("mods/settings/test-live.properties"); if (java.nio.file.Files.exists(f)) try (var in = java.nio.file.Files.newBufferedReader(f)) { q.load(in); } return q; };
        check("a mod that needs a later gethooked is refused: " + mods.refusedMods().get("test-newer.zip"), mods.refusedMods().getOrDefault("test-newer.zip", "").contains("needs gethooked 99.0.0"));
        check("a mod in off.txt is there, off and not refused", mods.modIds().contains("test-live") && !mods.enabled("test-live") && !mods.refusedMods().containsKey("test-live") && live.call().isEmpty());
        mods.byPlayer("test-live", true);
        check("the player's click starts it, and it is told where the player is: " + live.call(), mods.enabled("test-live") && "7".equals(live.call().getProperty("place")));
        check("the click is kept for the launcher", java.nio.file.Files.readString(java.nio.file.Path.of("mods/switched.txt")).strip().equals("test-live=on"));
        check("shared symbols work without a word in mod.json: " + live.call().getProperty("shared"), "Sword/Calibur true false".equals(live.call().getProperty("shared")));
        check("other symbols of gethooked do not: " + live.call().getProperty("refused"), live.call().getProperty("refused", "").contains("neither mod.json nor"));
        Properties set2 = live.call(); set2.setProperty("loud", "true"); set2.setProperty("style", "wide");
        try (var w = java.nio.file.Files.newBufferedWriter(java.nio.file.Path.of("mods/settings/test-live.properties"))) { set2.store(w, null); }
        quiet(find(root, sy.get("root.tick")), ro, 1.5f);
        check("settings saved by the launcher reach the running mod: " + live.call().getProperty("told"), "true wide".equals(live.call().getProperty("told")));
        shown.clear(); r = typed.invoke(director, null, "/mods", true);
        check("/mods belongs to gethooked (panel " + mods.features().get("panel") + ")", "success".equals(r) && texts(shown).isEmpty() == mods.has("panel"));
        mods.byPlayer("test-live", false);
        check("and off again", !mods.enabled("test-live") && java.nio.file.Files.readString(java.nio.file.Path.of("mods/switched.txt")).strip().equals("test-live=off"));

        // 5c. a mod of several parts
        java.util.function.Function<String, String> type = line -> { shown.clear(); Object said; try { said = typed.invoke(director, null, line, true); } catch (InvocationTargetException e) { return e.getCause().getMessage(); } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); } try { return shown.isEmpty() ? String.valueOf(said) : String.join("|", texts(shown)); } catch (Exception e) { throw new IllegalStateException(e); } };
        java.util.function.BiConsumer<String, String> choose = (key, value) -> { var q = new Properties(); try { try (var in = java.nio.file.Files.newBufferedReader(parts)) { q.load(in); } q.setProperty(key, value); try (var w = java.nio.file.Files.newBufferedWriter(parts)) { q.store(w, null); } quiet(find(root, sy.get("root.tick")), ro, 1.5f); } catch (Exception e) { throw new IllegalStateException(e); } };
        java.util.concurrent.Callable<Map<?, ?>> say2 = () -> (Map<?, ?>) ((Map<?, ?>) Json.object(Json.parse(java.nio.file.Files.readString(java.nio.file.Path.of("mods/status.json")))).get("mods")).get("test-parts");
        check("a part that cannot run leaves the others alone: " + mods.refusedMods().get("test-parts.broken"), mods.enabled("test-parts") && mods.refusedMods().containsKey("test-parts.broken") && !mods.refusedMods().containsKey("test-parts"));
        check("and status.json says so: " + say2.call(), say2.call().get("on").equals(true) && String.valueOf(say2.call().get("why")).startsWith("Broken: ") && !java.nio.file.Files.readString(java.nio.file.Path.of("mods/status.json")).contains("\"test-parts.broken\""));
        String one = type.apply("/partone");
        check("a part has the settings and files of the mod it was, and sees only its own: " + one, one.equals("test-parts.first saved kept 1 [own, word]") && !java.nio.file.Files.exists(before0) && !java.nio.file.Files.exists(data.resolve("test-before")));
        for (int i = 0; i < 3; i++) type.apply("/partbad");
        check("a part that fails three times is off, the others go on", mods.refusedMods().containsKey("test-parts.throws") && mods.enabled("test-parts") && type.apply("/partone").equals(one) && String.valueOf(say2.call().get("why")).contains("Throws: "));
        check("a part that the player has off is not there", type.apply("/partlate").contains("m.unknown_command"));
        choose.accept("later", "true");
        check("its switch starts it, and the others do not start anew: " + type.apply("/partone"), type.apply("/partlate").equals("here") && type.apply("/partone").equals(one));
        choose.accept("first.word", "new");
        check("a setting reaches only its part: " + type.apply("/partone"), type.apply("/partone").equals("test-parts.first new kept 2 [own, word]") && type.apply("/partlate").equals("here"));
        choose.accept("later", "false");
        check("its switch stops it", type.apply("/partlate").contains("m.unknown_command") && type.apply("/partone").contains(" 2 "));
        mods.disable("test-parts", null);
        check("with the mod, all its parts are off", !mods.enabled("test-parts") && type.apply("/partone").contains("m.unknown_command"));
        mods.enable("test-parts", game);
        check("and come back with it: " + type.apply("/partone"), mods.enabled("test-parts") && type.apply("/partone").contains(" new kept 3 "));

        // 6. camera, changed arguments and results, described calls. The patch adds 1 to the farthest distance
        boolean named = Arrays.stream(Class.forName("com.threerings.projectx.item.config.ItemConfig$Original", false, game).getMethods()).anyMatch(m -> m.getName().equals("getFlavorKey"));
        if (!named) check("test-powers is off, its symbol is not in this build: " + mods.refusedMods().get("test-powers"), mods.refusedMods().getOrDefault("test-powers", "").contains("test-powers:flavor"));
        else if (mods.has("camera")) {
            Class<?> kc = Class.forName(sy.get("knight").owner().replace('/', '.'), true, game), vc = Class.forName(sy.get("view").owner().replace('/', '.'), true, game), oc = Class.forName(sy.get("orbit").owner().replace('/', '.'), true, game);
            check("test-powers runs: " + mods.refusedMods().get("test-powers"), mods.enabled("test-powers"));
            Method flags = find(kc, sy.get("knight.cameraModifiers")), limits = find(oc, sy.get("orbit.setCoordLimits"));
            check("the camera drag answers to Ctrl and Shift", (int) flags.invoke(blank(kc)) == 24);
            Object view = blank(vc), orbit = blank(oc); Field cam = vc.getDeclaredField("_camhand"); cam.setAccessible(true); cam.set(view, orbit);
            limits.invoke(orbit, 0.2f, 1.5f, 2f, 50f);
            check("a patch changed one argument, the others stayed " + limits(orbit), limits(orbit).equals(List.of(0.2f, 1.5f, 2f, 51f)));
            quiet(find(vc, sy.get("view.wasAdded")), view);
            check("the mod's camera limits are on " + limits(orbit), limits(orbit).equals(List.of((float) Math.toRadians(-90), (float) Math.toRadians(90), 1f, 81f)));
            limits.invoke(orbit, 0f, 1f, 1f, 7f);
            check("an argument of the wrong type never reached the game " + limits(orbit), limits(orbit).equals(List.of(0f, 1f, 1f, 7f)));
            Class<?> ic = Class.forName("com.threerings.projectx.item.config.ItemConfig$Original", true, game); Object item = blank(ic);
            ic.getField("flavor").set(item, "f"); ic.getField("nameKey").set(item, "n");
            check("a patch changed a text result: " + ic.getMethod("getFlavorKey").invoke(item), "f+n+n".equals(ic.getMethod("getFlavorKey").invoke(item)));
            check("a patch changed a number result", (float) oc.getMethod("getFieldOfView").invoke(orbit) == 2f);
            var saw = new Properties(); try (var in = java.nio.file.Files.newBufferedReader(java.nio.file.Path.of("mods/settings/test-powers.properties"))) { saw.load(in); }
            check("described calls: " + saw.getProperty("seen"), saw.getProperty("seen").startsWith("distance 3.0, mods may not call this"));
            mods.disable("test-powers", "test");
            check("without the mod the limits are the game's again " + limits(orbit), limits(orbit).equals(List.of(0.2f, 1.5f, 2f, 51f)));
            Object off; try { off = flags.invoke(blank(kc)); } catch (InvocationTargetException e) { off = e.getCause(); }
            check("and the game decides about the drag again: " + off, off instanceof NullPointerException);
            check("and results are untouched", "f".equals(ic.getMethod("getFlavorKey").invoke(item)));
        } else check("camera is off on this build: " + mods.features().get("camera"), mods.refusedMods().getOrDefault("test-powers", "").contains("camera"));
        System.out.println("      hud: symbols linked to real methods, not drawn (needs a window): " + mods.features().get("hud"));
        System.out.println(failed == 0 ? "ALL PASSED" : failed + " FAILED");
        if (failed > 0) System.exit(1);
    }

    /** A scene of a player with 123 crowns whose knight is shocked for 2.5 s more; the other entries must not count. */
    static void stage(ClassLoader game, Symbols sy) throws Exception {
        Class<?> po = Class.forName("com.threerings.projectx.data.PlayerObject", true, game), party = Class.forName("com.threerings.projectx.dungeon.data.PartyObject", true, game);
        Class<?> st = Class.forName("com.threerings.projectx.dungeon.data.Status", true, game), ref = Class.forName("com.threerings.config.ConfigReference", true, game), set = Class.forName("com.threerings.presents.dobj.DSet", true, game);
        Class<?> level = Class.forName("com.threerings.projectx.dungeon.data.LevelPartyObject", true, game), kind = Class.forName("com.threerings.projectx.dungeon.data.DungeonCodes$LevelType", true, game);
        Object me = blank(po), group = blank(level), dir = blank(Class.forName(sy.get("party").owner().replace('/', '.'), true, game));
        set(group, "levelType", kind.getField("LOBBY").get(null)); set(me, "crowns", 123); set(me, "items", set.getConstructor().newInstance()); set(me, "_oid", 5);
        List<Object> all = new ArrayList<>();
        for (int[] e : new int[][]{{5, 12500}, {5, 9000}, {6, 99000}}) {
            Object s = blank(st), what = Array.newInstance(ref, 1);
            Array.set(what, 0, ref.getConstructor(String.class).newInstance("Base/Shock"));
            set(s, "_playerOid", e[0]); set(s, "conditions", what); set(s, "expires", new int[]{e[1]}); all.add(s);
        }
        Object entries = blank(set); Object arr = Array.newInstance(Class.forName("com.threerings.presents.dobj.DSet$Entry", true, game), 3);
        for (int i = 0; i < 3; i++) Array.set(arr, i, all.get(i));
        set(entries, "_entries", arr); set(entries, "_size", 3); set(group, "status", entries); set(dir, "_dobj", group);
        Class<?> cc = Class.forName(sy.get("ctx").owner().replace('/', '.'), true, game);
        Object ctx = Proxy.newProxyInstance(game, new Class<?>[]{cc}, (p, m, a) -> m.getReturnType() == po ? me : m.getReturnType() == dir.getClass() ? dir : m.getName().equals("xlate") ? String.valueOf(a[1]) : null);
        Class<?> sc = Class.forName(sy.get("scene").owner().replace('/', '.'), true, game);
        Object scene = blank(sc); set(scene, sy.get("scene.ctx").name(), ctx);
        for (Field f : Class.forName(sy.get("view").owner().replace('/', '.'), true, game).getDeclaredFields()) if (f.getType() == int.class && !Modifier.isStatic(f.getModifiers())) { f.setAccessible(true); f.setInt(scene, 10000); }
        quiet(find(sc, sy.get("scene.added")), scene);
    }
    static void set(Object o, String name, Object v) throws Exception {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) try { Field f = c.getDeclaredField(name); f.setAccessible(true); f.set(o, v); return; } catch (NoSuchFieldException e) { }
        throw new NoSuchFieldException(name);
    }

    static List<Float> limits(Object orbit) throws Exception { List<Float> l = new ArrayList<>(); for (String n : List.of("_minElevation", "_maxElevation", "_minDistance", "_maxDistance")) { Field f = orbit.getClass().getDeclaredField(n); f.setAccessible(true); l.add(f.getFloat(orbit)); } return l; }

    static List<java.nio.file.Path> jars(ClassLoader game) throws Exception {
        String cp = game instanceof java.net.URLClassLoader u ? String.join(java.io.File.pathSeparator, Arrays.stream(u.getURLs()).map(x -> { try { return java.nio.file.Path.of(x.toURI()).toString(); } catch (Exception e) { throw new RuntimeException(e); } }).toList()) : System.getProperty("java.class.path");
        return Arrays.stream(cp.split(java.io.File.pathSeparator)).filter(x -> x.endsWith(".jar") && !x.contains("lwjgl") && !x.endsWith("gethooked.jar")).map(java.nio.file.Path::of).toList();
    }
    static Method find(Class<?> c, Symbols.Symbol s) throws Exception {
        var t = java.lang.invoke.MethodType.fromMethodDescriptorString(s.desc(), c.getClassLoader());
        for (Class<?> x = c; x != null; x = x.getSuperclass()) try { Method m = x.getDeclaredMethod(s.name(), t.parameterArray()); m.setAccessible(true); return m; } catch (NoSuchMethodException e) { }
        throw new NoSuchMethodException(s.toString());
    }
    static void quiet(Method m, Object self, Object... args) throws Exception { try { m.invoke(self, args); } catch (InvocationTargetException e) { System.out.println("      (body after the hook: " + e.getCause() + ")"); } }
    static List<String> texts(List<Object> msgs) throws Exception { List<String> l = new ArrayList<>(); for (Object m : msgs) l.add(String.valueOf(m.getClass().getField("message").get(m))); return l; }
    @SuppressWarnings("removal") static Object blank(Class<?> c) throws Exception { var f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe"); f.setAccessible(true); return ((sun.misc.Unsafe) f.get(null)).allocateInstance(c); }

    /** An interface that answers with more stand-ins, blanks of plain classes, or nothing. */
    static Object stub(ClassLoader l, Class<?> i) {
        if (!i.isInterface()) return null;
        return Proxy.newProxyInstance(l, new Class<?>[]{i}, (p, m, a) -> {
            Class<?> r = m.getReturnType();
            if (r == boolean.class) return false;
            if (r.isPrimitive()) return r == void.class ? null : r == float.class ? (Object) 0f : r == long.class ? (Object) 0L : (Object) 0;
            if (r.isInterface()) return stub(l, r);
            if (r.getName().equals(MANAGER)) return manager(l, r);
            if (r.getName().startsWith("com.threerings.presents.client.") || r.getName().startsWith("com.threerings.crowd.client.")) return thing(l, r);
            return null;
        });
    }
    /** The game's own message manager over its own translation files. */
    static String MANAGER = ""; static Object MM;
    static Object manager(ClassLoader l, Class<?> r) throws Exception { if (MM == null) { var k = r.getDeclaredConstructor(String.class); k.setAccessible(true); MM = k.newInstance("rsrc.i18n"); } return MM; }

    /** A real object made with its own constructor from stand-ins, else an empty one. */
    static final Map<Class<?>, Object> THINGS = new HashMap<>();
    static Object thing(ClassLoader l, Class<?> c) throws Exception {
        if (THINGS.containsKey(c)) return THINGS.get(c);
        THINGS.put(c, blank(c));
        for (Constructor<?> k : c.getDeclaredConstructors()) {
            k.setAccessible(true);
            try { THINGS.put(c, k.newInstance(Arrays.stream(k.getParameterTypes()).map(t -> t.isInterface() ? stub(l, t) : null).toArray())); return THINGS.get(c); }
            catch (InvocationTargetException | IllegalArgumentException e) { System.out.println("      stand-in " + c.getName() + " is empty: " + e.getCause()); }
        }
        return THINGS.get(c);
    }
}
