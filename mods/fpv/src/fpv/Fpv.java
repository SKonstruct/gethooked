package fpv;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;

public final class Fpv implements Mod {
    /** GLFW key codes. */
    private static final int ESCAPE = 256, RIGHT = 262, LEFT = 263, DOWN = 264, UP = 265, SPACE = 32, SHIFT = 340;
    private static final double START = 2.5;
    private static final float NEAR = 0.1f;

    private ModContext game;
    private Object camera;
    private ModContext.Panel panel;
    private ModContext.HudText numbers;
    private Drone drone;
    private boolean easy;
    private float[] lens;

    @Override public void start(ModContext game) {
        this.game = game;
        easy = !game.settings().get("style").equals("Freestyle");
        panel = game.panel("", 560, 60);
        panel.keys(true);
        numbers = game.hudLine("");
        game.onPlace(p -> land());
        game.onPatch("look", (self, args) -> {
            if (drone == null || self != camera) return null;
            float[] q = easy ? drone.steadyCamera() : drone.camera(Math.toRadians(20));
            game.call("transform.set", args[0], game.call("vector.new", null, (float) drone.x, (float) drone.y, (float) drone.z), game.call("quaternion.new", null, q[0], q[1], q[2], q[3]));
            return new ModContext.Answer(null);
        });
        game.onKey(k -> { if (k == ESCAPE) land(); });
        game.onTick(dt -> {
            if (drone == null) return;
            // no window of ours, no drone: a menu or the end of a level took over
            if (!panel.showing()) { land(); return; }
            drone.fly(dt, new Drone.Sticks(axis('W', 'S') + axis(SPACE, SHIFT), axis('D', 'A'), axis(UP, DOWN), axis(RIGHT, LEFT)), easy);
            try { game.call("orbit.update", camera); } catch (Throwable t) { throw new IllegalStateException(t); }
            numbers.set(String.format(java.util.Locale.ROOT, "Height %.1f  Speed %.0f", drone.z, drone.speed()));
        });
        game.command("fpv", a -> {
            if (drone != null) { land(); return null; }
            try { return fly(); } catch (Throwable t) { throw new IllegalStateException(t); }
        });
    }

    @Override public void stop() { land(); }

    private float axis(int more, int less) { return (game.held(more) ? 1 : 0) - (game.held(less) ? 1 : 0); }

    private String fly() throws Throwable {
        Object own = game.knight();
        if (own == null) return "The drone needs your knight on the ground.";
        Object at = game.call("place.point", game.call("model.place", game.call("knight.model", own)));
        if (at == null) return "Not here yet. Try again in a moment.";
        camera = game.call("view.camera", game.scene());
        lens = new float[]{(float) game.call("orbit.fov", camera), (float) game.call("orbit.near", camera), (float) game.call("orbit.far", camera)};
        // the game counts turns from east, the drone looks north when it has not turned
        drone = new Drone((float) game.call("point.x", at), (float) game.call("point.y", at), (float) game.call("point.z", at) + START, (float) game.call("actor.turn", game.call("knight.actor", own)) - Math.PI / 2);
        game.call("orbit.lens", camera, (float) Math.toRadians(Math.clamp(game.settings().number("view"), 60, 120)), NEAR, lens[2]);
        panel.clear();
        panel.text(0, 0, 560, 20, "W and S or Space and Shift: " + (easy ? "up and down" : "throttle") + ". A and D: turn. Arrows: " + (easy ? "fly" : "pitch and roll") + ".");
        panel.button(230, 26, 100, 28, "Land", this::land);
        panel.show(true);
        return null;
    }

    private void land() {
        if (drone == null) return;
        drone = null;
        panel.show(false);
        numbers.set("");
        try {
            game.call("orbit.lens", camera, lens[0], lens[1], lens[2]);
            game.call("orbit.update", camera);
        } catch (Throwable t) { game.log("camera: " + t); }
        camera = null;
    }
}
