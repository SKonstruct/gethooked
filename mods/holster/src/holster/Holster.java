package holster;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class Holster implements Mod {
    /** Where on a bone something sits: position, turns about x, y and z in degrees, size. */
    private record Spot(String bone, float x, float y, float z, float rx, float ry, float rz, float size) {}

    private static final Spot BACK = new Spot("Bip01 Spine1", 0.3f, -0.28f, -0.2f, 0, -45, 0, 0.95f), HIP = new Spot("Bip01 Pelvis", 0, 0, -0.36f, -90, -90, -15, 0.75f);
    private static final Spot HAND = new Spot("bone_shield", 0, 0, 0, 0, 0, 0, 1);
    /** The game's equipment slots: 2 is the shield, weapons follow from 6 on. */
    private static final int SHIELD = 2, WEAPON = 6, WEAPONS = 4;
    private static final float LOOK = 0.5f;
    /** What a knight is in a level; in town the game does not tell what it holds. */
    private static final String LEVELS = "com.threerings.projectx.dungeon.data.actor.Dungeoneer";

    /** One thing that the knight wears. */
    private final class Worn {
        private Object model, on, reference;

        void show(Object knight, Object reference, Spot spot) throws Throwable {
            boolean there = model != null && on == knight && reference != null && reference.equals(this.reference) && ((List<?>) game.call("model.children", knight)).contains(model);
            if (there) return;
            remove();
            if (reference == null) return;
            model = game.call("model.new", null, game.call("scene.ctx", scene), reference);
            on = knight;
            this.reference = reference;
            put(spot);
            game.call("model.attach", knight, spot.bone, model);
        }

        void put(Spot s) throws Throwable {
            double a = Math.toRadians(s.rx) / 2, b = Math.toRadians(s.ry) / 2, c = Math.toRadians(s.rz) / 2;
            double sa = Math.sin(a), ca = Math.cos(a), sb = Math.sin(b), cb = Math.cos(b), sc = Math.sin(c), cc = Math.cos(c);
            // about x first, then y, then z
            Object turn = game.call("quaternion.new", null, (float) (sa * cb * cc - ca * sb * sc), (float) (ca * sb * cc + sa * cb * sc), (float) (ca * cb * sc - sa * sb * cc), (float) (ca * cb * cc + sa * sb * sc));
            game.call("model.place", model, game.call("transform", null, game.call("vector.new", null, s.x, s.y, s.z), turn, s.size));
        }

        void remove() throws Throwable {
            if (model == null) return;
            Object m = model;
            model = null;
            game.call("model.detach", on, m);
            game.call("model.dispose", m);
        }
    }

    /** Another knight: the game tells only what it holds, so what it wears is what this screen saw it put away last. */
    private static final class Other {
        Object item, held, away;
        boolean gun, awayGun;
        Worn worn;
    }

    private final Map<Object, Other> others = new HashMap<>();
    private ModContext game;
    private Object scene;
    private final Worn weapon = new Worn(), shield = new Worn();
    private boolean levels, town, party;
    private float wait;

    @Override public void start(ModContext game) {
        this.game = game;
        levels = game.settings().on("levels");
        town = game.settings().on("shield");
        party = game.settings().on("others");
        game.onPatch("updated", (self, args) -> { if (party && levels && scene != null) seen(self, args[0]); return null; });
        game.onPatch("gone", (self, args) -> { others.remove(self); return null; });
        game.onTick(dt -> {
            Object now = game.scene();
            // the old knight goes with the old place, and what it wears goes with it
            if (now != scene) { scene = now; weapon.model = shield.model = null; others.clear(); }
            if (scene == null || (wait -= dt) > 0) return;
            wait = LOOK;
            try { dress(); } catch (Throwable t) { throw new IllegalStateException(t); }
        });
    }

    @Override public void stop() { try { for (Other o : others.values()) if (o.worn != null) o.worn.remove(); weapon.remove(); shield.remove(); } catch (Throwable t) { game.log("left on: " + t); } }

    /** Runs for every step of every knight, so it looks closer only when the hand holds something else. */
    private void seen(Object knight, Object actor) throws Throwable {
        if (actor == null || !game.is(LEVELS, actor)) return;
        Object item = game.call("held", actor);
        Other o = others.get(knight);
        if (item == null || o != null && item.equals(o.item)) return;
        Object config = game.call("item.config", item, game.call("ctx.configs", game.call("scene.ctx", scene)));
        if (config == null) return;
        if (o == null) others.put(knight, o = new Other());
        o.item = item;
        boolean gun = is(config, "Handgun"), sword = is(config, "Sword");
        Object model = gun || sword ? game.call("weapon.model", config) : null;
        if (o.held != null && !o.held.equals(model)) { o.away = o.held; o.awayGun = o.gun; }
        o.held = model;
        o.gun = gun;
    }

    private void dressOthers(Object own) throws Throwable {
        for (Map.Entry<Object, Other> e : others.entrySet()) {
            Object knight = e.getKey(), model = game.call("knight.model", knight);
            Other o = e.getValue();
            if (knight == own || model == null || o.away == null) continue;
            if (o.worn == null) o.worn = new Worn();
            o.worn.show(model, o.away.equals(o.held) ? null : game.call("colored", null, (int) game.call("knight.color", knight), o.away), o.awayGun ? HIP : BACK);
        }
    }

    private void dress() throws Throwable {
        Object own = game.knight(), ctx = game.call("scene.ctx", scene), player = game.call("ctx.player", ctx);
        if (player == null) return;
        dressOthers(own);
        if (own == null) return;
        Object knight = game.call("knight.model", own), actor = game.call("knight.actor", own), configs = game.call("ctx.configs", ctx);
        if (knight == null || actor == null) return;
        boolean level = game.is(LEVELS, actor);
        int color = (int) game.call("knight.color", own);
        Object hand = level ? game.call("held", actor) : null, held = hand == null ? null : game.call("item.config", hand, configs);
        Object reference = null;
        Spot spot = BACK;
        for (int i = 0; i < WEAPONS && reference == null && (levels || !level); i++) {
            Object item = game.call("player.slot", player, WEAPON + i), config = item == null ? null : game.call("item.config", item, configs);
            boolean gun = config != null && is(config, "Handgun");
            if (config == null || !gun && !is(config, "Sword")) continue;
            Object model = game.call("weapon.model", config);
            if (model == null || held != null && model.equals(game.call("weapon.model", held))) continue;
            reference = game.call("colored", null, color, model);
            spot = gun ? HIP : BACK;
        }
        weapon.show(knight, reference, spot);
        Object item = town && !level ? game.call("player.slot", player, SHIELD) : null, config = item == null ? null : game.call("item.config", item, configs);
        Object model = config == null || !is(config, "Gear") ? null : game.call("gear.model", config);
        shield.show(knight, model == null ? null : game.call("colored", null, color, model), HAND);
    }

    private boolean is(Object o, String kind) { return game.is("com.threerings.projectx.item.config.ItemConfig$" + kind, o); }
}
