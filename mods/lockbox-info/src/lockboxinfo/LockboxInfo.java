package lockboxinfo;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;
import com.sirdank.gethooked.api.ModContext.Answer;
import java.util.Map;

public final class LockboxInfo implements Mod {

    @Override public void start(ModContext game) {
        game.onPatch("text", (self, args) -> {
            String more = about((String) game.call("nameKey", self));
            return more == null ? null : new Answer(args[0] + "\n\n" + more);
        });
    }

    /** Names are keys of the game's translations: "m.gold_lockbox", or "a.b1b|m.slime_lockbox" for a slime box with its variant. */
    static String about(String name) {
        if (name == null) return null;
        int bar = name.indexOf('|');
        if (bar < 0 || !name.endsWith("m.slime_lockbox")) return Boxes.CONTENTS.get(name);
        String variant = name.substring(0, bar);
        if (variant.equals("a.qqq")) return Boxes.NODE_SLIME;
        String colour = Boxes.VARIANTS.get(variant);
        return colour == null ? null : "Colour: " + colour;
    }

    static final class Boxes {
        private static final String COLOURS = "\n\nColours\n97.85%  Cool, Regal, Military, Heavy, Fancy, Dusky, Toasty\n1.96%  Divine, Volcanic\n0.19%  Prismatic";

        static final Map<String, String> CONTENTS = Map.of(
            "m.lockbox", "Helmet accessory: 80%, armor accessory: 20%"
                + tiers("\n\nHelmet accessory",
                    "Plume, Ribbon, Vented Visor, Binocular Visor, Knight Vision Goggles, Game Face, Helm-Mounted Display, Goggles, Com Unit, Mecha Wings, Helm Guards, Bolted Vee, Headband, Wide Vee, Maid Headband, Flower",
                    "Long Feather, Vertical Vents, Pipe, Glasses, Maedate",
                    "Scarf, Mustache, Mohawk",
                    "Dapper Combo, Toupee, Divine, Volcanic or Prismatic Halo")
                + tiers("\n\nArmor accessory",
                    "Vitakit, Canteen, Barrel Belly",
                    "Side Blade, Bomb Bandolier",
                    "Wolver Tail, Parrying Blade",
                    "Twinkle, Ghostly, Unclean, Twilight or Flame Aura, Wings")
                + "\n\nExtra, 3.84%: Mirrored Lockbox, Shadow Key" + COLOURS,
            "m.copper_lockbox", box("Binoculars, Flower, Headband, Plume", "Long Feather, Pipe", "Wolver Tail, Prismatic Glow Eyes", "Twinkle Aura, Twilight Aura"),
            "m.steel_lockbox", box("Bolted Vee, Wide Vee, Mecha Wings, Game Face", "Vertical Vents, Spike Mohawk", "Ankle Booster, Aero Fin", "Shoulder Booster, Flame Aura"),
            "m.silver_lockbox", box("Vitakit, Targeting Module, Binocular Visor, Helm-Mounted Display, Mech'tennas", "Maedate, Intel Tube", "Giga Shades", "Wings, Divine, Volcanic or Prismatic Halo"),
            "m.platinum_lockbox", box("Com Unit, Knight Vision Goggles, Goggles", "Sensor Unit, Bomb Bandolier", "Mohawk, Devious Horns, Scarf", "Unclean Aura, Ghostly Aura"),
            "m.gold_lockbox", box("Canteen, Ribbon, Maid Headband", "Monocle, Glasses", "Mustache, Round Shades", "Dapper Combo, Toupee"),
            "m.titanium_lockbox", box("Helm Guards, Munitions Pack, Barrel Belly, Vented Visor", "Headlamp, Side Blade", "Rebreather, Parrying Blade", "Vial Bandolier"),
            "m.lockbox_character", "90.91%  Eyes: Cheeky, Closed, Dot, Exed, Jolly, Delicate, Pill, Plus, Angry, Sad, Shifty, Sleepy, Spiral, Squinty, Sultry, Vacant"
                + "\n9.09%  Height: Extra Short, Extra Tall");

        static final String NODE_SLIME = "Can hold: Node Slime Mask, Node Slime Guards, Node Receiver, Node Container, Node Wall, Node Crusher, Slimed Aura, Writhing Tendrils, "
            + "Early Riser Ring, Dawn Bracelet, Daybreaker Band, Somnambulist's Totem, Node Field Aura";

        static final Map<String, String> VARIANTS = Map.ofEntries(
            Map.entry("a.a10", "Ruby"), Map.entry("a.a12", "Peridot"), Map.entry("a.a14", "Sapphire"), Map.entry("a.a16", "Opal"), Map.entry("a.a17", "Citrine"),
            Map.entry("a.a18", "Turquoise"), Map.entry("a.a19", "Garnet"), Map.entry("a.a1a", "Amethyst"), Map.entry("a.a1h", "Diamond"), Map.entry("a.a1i", "Emerald"),
            Map.entry("a.a1j", "Pearl"), Map.entry("a.b1b", "Aquamarine"), Map.entry("a.40g", "Hunter"), Map.entry("a.40n", "Glacial"), Map.entry("a.41c", "Dangerous"),
            Map.entry("a.41d", "Hazardous"), Map.entry("a.509", "Shadow"), Map.entry("a.50e", "Wicked"));

        private static String box(String common, String uncommon, String rare, String rarest) {
            return tiers("Accessory: 98.04%, Shadow Key: 1.96%\n\nAccessory", common, uncommon, rare, rarest) + COLOURS;
        }

        private static String tiers(String title, String common, String uncommon, String rare, String rarest) {
            return title + "\n76.78%  " + common + "\n19.19%  " + uncommon + "\n3.84%  " + rare + "\n0.19%  " + rarest;
        }
    }
}
