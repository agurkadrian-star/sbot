package dk.sbot;

import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.entity.Player;

import java.util.function.Predicate;

/** Figures out what bots must mine to obtain a block, and starts gathering. */
public class Gather {
    public record Source(Predicate<Material> filter, double ratio, String label) { }

    private static final String[] SUFFIXES = { "_STAIRS", "_SLAB", "_WALL", "_FENCE_GATE", "_FENCE", "_PRESSURE_PLATE",
            "_BUTTON", "_DOOR", "_TRAPDOOR", "_SIGN", "_HANGING_SIGN" };
    private static final String[] WOODS = { "OAK", "SPRUCE", "BIRCH", "JUNGLE", "ACACIA", "DARK_OAK", "MANGROVE",
            "CHERRY", "BAMBOO", "CRIMSON", "WARPED", "PALE_OAK" };

    public static Source sourceFor(Material need) {
        String n = need.name();
        if (n.contains("DEEPSLATE"))
            return new Source(m -> m == Material.DEEPSLATE || m == Material.COBBLED_DEEPSLATE || m == Material.TUFF, 1, "deepslate");
        if (n.contains("BLACKSTONE"))
            return new Source(m -> m == Material.BLACKSTONE, 1, "blackstone");
        if (n.contains("SANDSTONE"))
            return new Source(m -> m.name().endsWith("SANDSTONE") || m == Material.SAND || m == Material.RED_SAND, 1, "sandstone/sand");
        if (n.contains("GLASS"))
            return new Source(m -> m == Material.SAND || m == Material.RED_SAND, 1, "sand");
        if (n.contains("NETHER_BRICK") || n.equals("NETHERRACK"))
            return new Source(m -> m == Material.NETHERRACK, 1, "netherrack");
        for (String w : WOODS) {
            if (n.startsWith(w + "_") && !n.startsWith("DARK_OAK") || n.startsWith("DARK_OAK") && w.equals("DARK_OAK")) {
                boolean planksLike = n.contains("PLANKS") || n.contains("STAIRS") || n.contains("SLAB") || n.contains("FENCE")
                        || n.contains("DOOR") || n.contains("SIGN") || n.contains("BUTTON") || n.contains("PRESSURE");
                return new Source(m -> Tag.LOGS.isTagged(m), planksLike ? 4 : 1, "logs");
            }
        }
        if (n.contains("STONE") || n.contains("COBBLE") || n.equals("ANDESITE") || n.equals("DIORITE") || n.equals("GRANITE"))
            return new Source(m -> m == Material.STONE || m == Material.COBBLESTONE || m == Material.ANDESITE
                    || m == Material.DIORITE || m == Material.GRANITE, 1, "stone");
        String base = n;
        for (String s : SUFFIXES) if (n.endsWith(s)) { base = n.substring(0, n.length() - s.length()); break; }
        Material bm = Material.matchMaterial(base);
        if (bm == null) bm = Material.matchMaterial(base + "S");
        if (bm == null) bm = Material.matchMaterial(base + "_BLOCK");
        final Material target = bm != null ? bm : need;
        if (!target.isBlock()) return null;
        return new Source(m -> m == target, 1, target.name().toLowerCase().replace('_', ' '));
    }

    /** Starts a gather region around the player. Returns an error message or null. */
    public static String start(Player p, Team t, Material need, int amount) {
        Source s = sourceFor(need);
        if (s == null) return "I don't know how to obtain " + Project.pretty(need) + ". Use /sbot deposit.";
        int px = p.getLocation().getBlockX(), py = p.getLocation().getBlockY(), pz = p.getLocation().getBlockZ();
        t.gather = new Area(p.getWorld(), px - 24, py - 12, pz - 24, px + 24, py + 20, pz + 24, s.filter());
        t.gatherMat = need;
        t.gatherRatio = s.ratio();
        t.gatherLeft = amount;
        t.gatherAcc = 0;
        t.gatherFailMat = null;
        return null;
    }
}
