package dk.sbot;

import org.bukkit.Material;

import java.util.EnumMap;
import java.util.List;

/** Block palette used by the procedural generators. */
public class Palette {
    public enum Slot { WALL, TRIM, FLOOR, ROOF_STAIRS, ROOF_SLAB, GLASS, LIGHT, ACCENT, WOOD, FENCE, DOOR, AWNING_A, AWNING_B }

    public static final List<String> PRESETS = List.of("medieval", "dark", "light", "modern", "nether", "desert");

    public final EnumMap<Slot, Material> m = new EnumMap<>(Slot.class);
    public String name = "medieval";

    /** First material name that exists (names change between versions). */
    public static Material mat(String... names) {
        for (String n : names) {
            Material x = Material.matchMaterial(n);
            if (x != null) return x;
        }
        return Material.STONE;
    }

    public Material get(Slot s) { return m.getOrDefault(s, Material.STONE); }

    public Palette copy() {
        Palette p = new Palette();
        p.name = name;
        p.m.putAll(m);
        return p;
    }

    private void fill(String wall, String trim, String floor, String stairs, String slab, String glass, String light,
                      String accent, String wood, String fence, String door, String a1, String a2) {
        m.put(Slot.WALL, mat(wall)); m.put(Slot.TRIM, mat(trim)); m.put(Slot.FLOOR, mat(floor));
        m.put(Slot.ROOF_STAIRS, mat(stairs)); m.put(Slot.ROOF_SLAB, mat(slab)); m.put(Slot.GLASS, mat(glass));
        m.put(Slot.LIGHT, mat(light)); m.put(Slot.ACCENT, mat(accent)); m.put(Slot.WOOD, mat(wood));
        m.put(Slot.FENCE, mat(fence)); m.put(Slot.DOOR, mat(door));
        m.put(Slot.AWNING_A, mat(a1)); m.put(Slot.AWNING_B, mat(a2));
    }

    public static Palette preset(String n) {
        Palette p = new Palette();
        p.name = n.toLowerCase();
        switch (p.name) {
            case "dark" -> p.fill("POLISHED_BLACKSTONE_BRICKS", "DEEPSLATE_BRICKS", "DEEPSLATE_TILES", "BLACKSTONE_STAIRS",
                    "BLACKSTONE_SLAB", "BLACK_STAINED_GLASS_PANE", "SOUL_LANTERN", "CHISELED_POLISHED_BLACKSTONE",
                    "DARK_OAK_LOG", "DARK_OAK_FENCE", "DARK_OAK_DOOR", "BLACK_WOOL", "PURPLE_WOOL");
            case "light" -> p.fill("QUARTZ_BRICKS", "BIRCH_LOG", "BIRCH_PLANKS", "SPRUCE_STAIRS", "SPRUCE_SLAB",
                    "GLASS_PANE", "LANTERN", "SMOOTH_QUARTZ", "BIRCH_LOG", "BIRCH_FENCE", "BIRCH_DOOR", "WHITE_WOOL", "LIGHT_BLUE_WOOL");
            case "modern" -> p.fill("WHITE_CONCRETE", "GRAY_CONCRETE", "SMOOTH_STONE", "SMOOTH_QUARTZ_STAIRS",
                    "SMOOTH_QUARTZ_SLAB", "GLASS_PANE", "SEA_LANTERN", "LIGHT_GRAY_CONCRETE", "GRAY_CONCRETE", "IRON_BARS", "IRON_DOOR",
                    "GRAY_WOOL", "WHITE_WOOL");
            case "nether" -> p.fill("NETHER_BRICKS", "RED_NETHER_BRICKS", "POLISHED_BLACKSTONE", "NETHER_BRICK_STAIRS",
                    "NETHER_BRICK_SLAB", "RED_STAINED_GLASS_PANE", "SHROOMLIGHT", "CHISELED_NETHER_BRICKS", "CRIMSON_STEM",
                    "NETHER_BRICK_FENCE", "CRIMSON_DOOR", "RED_WOOL", "BLACK_WOOL");
            case "desert" -> p.fill("SANDSTONE", "CUT_SANDSTONE", "SMOOTH_SANDSTONE", "SANDSTONE_STAIRS", "SANDSTONE_SLAB",
                    "GLASS_PANE", "LANTERN", "CHISELED_SANDSTONE", "ACACIA_LOG", "ACACIA_FENCE", "ACACIA_DOOR", "ORANGE_WOOL", "YELLOW_WOOL");
            default -> { p.name = "medieval"; p.fill("STONE_BRICKS", "OAK_LOG", "SPRUCE_PLANKS", "DARK_OAK_STAIRS",
                    "DARK_OAK_SLAB", "GLASS_PANE", "LANTERN", "MOSSY_STONE_BRICKS", "OAK_LOG", "SPRUCE_FENCE", "SPRUCE_DOOR",
                    "RED_WOOL", "WHITE_WOOL"); }
        }
        return p;
    }
}
