package lockboxinfo;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;
import com.sirdank.gethooked.api.ModContext.Answer;
import java.util.Map;

public final class LockboxInfo implements Mod {

    @Override public void start(ModContext game) {
        game.onPatch("text", (self, args) -> {
            String more = about((String) game.call("nameKey", self), (String) game.call("code", self));
            return more == null ? null : new Answer(args[0] + "\n\n" + more + (more.contains("%") ? "\n\nChances from an old drop table" : ""));
        });
    }

    /** The name is a key of the game's translations. Every slime box with markings has the same one, and its code as the description. */
    static String about(String name, String code) {
        if (!"m.slime_lockbox".equals(name)) return name == null ? null : Boxes.CONTENTS.get(name);
        if ("QQQ".equals(code)) return Boxes.NODE_SLIME;
        String colour = code == null ? null : Boxes.VARIANTS.get(code);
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
            Map.entry("A10", "Ruby"), Map.entry("A12", "Peridot"), Map.entry("A14", "Sapphire"), Map.entry("A16", "Opal"), Map.entry("A17", "Citrine"),
            Map.entry("A18", "Turquoise"), Map.entry("A19", "Garnet"), Map.entry("A1A", "Amethyst"), Map.entry("A1H", "Diamond"), Map.entry("A1I", "Emerald"),
            Map.entry("A1J", "Pearl"), Map.entry("B1B", "Aquamarine"), Map.entry("40G", "Hunter"), Map.entry("40N", "Glacial"), Map.entry("41C", "Dangerous"),
            Map.entry("41D", "Hazardous"), Map.entry("509", "Shadow"), Map.entry("50E", "Wicked"));

        private static String box(String common, String uncommon, String rare, String rarest) {
            return tiers("Accessory: 98.04%, Shadow Key: 1.96%\n\nAccessory", common, uncommon, rare, rarest) + COLOURS;
        }

        private static String tiers(String title, String common, String uncommon, String rare, String rarest) {
            return title + "\n76.78%  " + common + "\n19.19%  " + uncommon + "\n3.84%  " + rare + "\n0.19%  " + rarest;
        }
    }
}
