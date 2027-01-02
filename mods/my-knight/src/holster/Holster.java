package holster;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class Holster implements Mod {
    private static final Spot HAND = new Spot("bone_shield", 0, 0, 0, 0, 0, 0, 1);
    private static final String BACK_SHIELD = "bone_shield_away";
    /** The game's equipment slots: weapons are 6 to 9. */
    private static final int WEAPON = 6;
    private static final float LOOK = 0.5f;
    /** What a knight is in a level; in town the game does not tell what it holds. */
    private static final String LEVELS = "com.threerings.projectx.dungeon.data.actor.Dungeoneer";

    /** One thing that the knight wears. */
    private final class Worn {
        private Object model, on, reference;
        private Spot spot;

        void show(Object knight, Object reference, Spot spot) throws Throwable {
            boolean there = model != null && on == knight && reference != null && reference.equals(this.reference) && spot == this.spot && ((List<?>) game.call("model.children", knight)).contains(model);
            if (there) return;
            remove();
            if (reference == null) return;
            model = game.call("model.new", null, game.call("scene.ctx", scene), reference);
            on = knight;
            this.reference = reference;
            this.spot = spot;
            put(spot);
            game.call("model.add", knight, spot.bone(), model, false);
        }

        void put(Spot s) throws Throwable {
            double a = Math.toRadians(s.rx()) / 2, b = Math.toRadians(s.ry()) / 2, c = Math.toRadians(s.rz()) / 2;
            double sa = Math.sin(a), ca = Math.cos(a), sb = Math.sin(b), cb = Math.cos(b), sc = Math.sin(c), cc = Math.cos(c);
            // about x first, then y, then z
            Object turn = game.call("quaternion.new", null, (float) (sa * cb * cc - ca * sb * sc), (float) (ca * sb * cc + sa * cb * sc), (float) (ca * cb * sc - sa * sb * cc), (float) (ca * cb * cc + sa * sb * sc));
            game.call("model.place", model, game.call("transform", null, game.call("vector.new", null, s.x(), s.y(), s.z()), turn, s.size()));
        }

        void remove() throws Throwable {
            if (model == null) return;
            Object m = model;
            model = null;
            game.call("model.detach", on, m);
            game.call("model.dispose", m);
        }
    }

    /** All weapons that one knight wears. */
    private final class Belt {
        private final List<Worn> worn = new ArrayList<>();

        void show(Object knight, int color, Spot[] spots, List<Rack.Weapon> weapons) throws Throwable {
            while (worn.size() < weapons.size()) worn.add(new Worn());
            for (int i = 0; i < worn.size(); i++) {
                Spot spot = i < spots.length ? spots[i] : null;
                worn.get(i).show(knight, spot == null ? null : game.call("colored", null, color, weapons.get(i).model()), spot);
            }
        }

        void remove() throws Throwable { for (Worn w : worn) w.remove(); }
    }

    /** Another knight: the game tells only what it holds, so what it wears is what this screen saw in its hand before. */
    private static final class Other {
        final Rack rack = new Rack();
        Object item;
        Belt belt;
    }

    private final Map<Object, Other> others = new HashMap<>();
    private ModContext game;
    private Object scene;
    private Belt belt = new Belt();
    private Worn shield = new Worn();
    /** The shield that the game itself hangs on the back in towns, while this mod hides it. */
    private Object hidden;
    private boolean levels, hand, party, all;
    private float wait;

    @Override public void start(ModContext game) {
        this.game = game;
        levels = game.settings().on("levels");
        hand = game.settings().on("shield");
        party = game.settings().on("others");
        all = game.settings().on("all");
        game.onPatch("updated", (self, args) -> { if (party && levels && scene != null) seen(self, args[0]); return null; });
        game.onPatch("gone", (self, args) -> { others.remove(self); return null; });
        game.onTick(dt -> {
            Object now = game.scene();
            // the old knight goes with the old place, and what it wears goes with it
            if (now != scene) { scene = now; belt = new Belt(); shield = new Worn(); hidden = null; others.clear(); }
            if (scene == null || (wait -= dt) > 0) return;
            wait = LOOK;
            try { dress(); } catch (Throwable t) { throw new IllegalStateException(t); }
        });
    }

    @Override public void stop() {
        try {
            for (Other o : others.values()) if (o.belt != null) o.belt.remove();
            belt.remove();
            shield.remove();
            hide(null);
        } catch (Throwable t) { game.log("left on: " + t); }
    }

    /** Runs for every step of every knight, so it looks closer only when the hand holds something else. */
    private void seen(Object knight, Object actor) throws Throwable {
        if (actor == null || !game.is(LEVELS, actor)) return;
        Object item = game.call("held", actor);
        Other o = others.get(knight);
        if (item == null || o != null && item == o.item) return;
        if (o == null) others.put(knight, o = new Other());
        o.item = item;
        o.rack.hold(weapon(item, game.call("ctx.configs", game.call("scene.ctx", scene))));
    }

    private void dressOthers(Object own) throws Throwable {
        for (Map.Entry<Object, Other> e : others.entrySet()) {
            Object knight = e.getKey(), model = game.call("knight.model", knight);
            Other o = e.getValue();
            if (knight == own || model == null) continue;
            if (o.belt == null) o.belt = new Belt();
            wear(o.belt, model, (int) game.call("knight.color", knight), o.rack.seen(), o.rack.held(), all);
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
        List<Rack.Weapon> weapons = new ArrayList<>();
        // a slot that the player has no longer may still name a weapon
        for (int i = 0; i < Math.min(Rack.MOST, (int) game.call("player.weapons", player)) && (levels || !level); i++) weapons.add(weapon(game.call("player.slot", player, WEAPON + i), configs));
        wear(belt, knight, color, weapons, Rack.find(weapons, level ? weapon(game.call("held", actor), configs) : null), all);
        shield(own, knight, hand && !level);
    }

    private void wear(Belt belt, Object knight, int color, List<Rack.Weapon> weapons, int held, boolean all) throws Throwable {
        List<Rack.Weapon> shown = new ArrayList<>();
        List<Spot> spots = new ArrayList<>();
        for (Rack.Place p : Rack.places(weapons, held, all)) { shown.add(p.weapon()); spots.add(p.spot()); }
        belt.show(knight, color, spots.toArray(new Spot[0]), shown);
    }

    /** The game hangs the shield, or the costume in its place, on the back in towns: this takes that one in the hand. */
    private void shield(Object own, Object knight, boolean on) throws Throwable {
        Object look = on ? game.call("knight.look", own) : null;
        Object[] parts = look == null ? null : (Object[]) game.call("look.parts", look);
        List<?> children = (List<?>) game.call("model.children", knight);
        for (int i = 0; parts != null && i < Math.min(parts.length, children.size()); i++) {
            Object part = parts[i], model = part == null || !BACK_SHIELD.equals(game.call("part.bone", part)) ? null : game.call("part.model", part);
            if (model == null) continue;
            hide(children.get(i));
            shield.show(knight, model, HAND);
            return;
        }
        hide(null);
        shield.remove();
    }

    private void hide(Object model) throws Throwable {
        if (model == hidden) return;
        if (hidden != null) game.call("model.visible", hidden, true);
        hidden = model;
        if (model != null) game.call("model.visible", model, false);
    }

    /** Null for an empty slot and for what is no weapon. */
    private Rack.Weapon weapon(Object item, Object configs) throws Throwable {
        Object config = item == null ? null : game.call("item.config", item, configs);
        Rack.Kind kind = is(config, "Handgun") ? Rack.Kind.GUN : is(config, "Sword") ? Rack.Kind.SWORD : is(config, "Bomb") ? Rack.Kind.BOMB : null;
        Object model = kind == null ? null : game.call("weapon.model", config);
        return model == null ? null : new Rack.Weapon(Objects.toString(game.call("item.key", item), ""), kind, model);
    }

    private boolean is(Object o, String kind) { return game.is("com.threerings.projectx.item.config.ItemConfig$" + kind, o); }
}
