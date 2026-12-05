package dk.sbot;

import org.bukkit.Material;
import org.bukkit.block.BlockFace;

import java.util.Locale;
import java.util.Random;

import static dk.sbot.Palette.Slot.*;

/** Built-in procedural generators. The front door/gate of everything faces north (-z). */
public class Gen {

    private static boolean has(String s, String... words) {
        for (String w : words) if (s.contains(w)) return true;
        return false;
    }

    private static int firstInt(String s) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\b(\\d{1,2})\\b").matcher(s);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    private static double scaleOf(String s) {
        if (has(s, "giant", "massive", "gigantic")) return 2.0;
        if (has(s, "huge", "enormous")) return 1.7;
        if (has(s, "big", "large", "grand")) return 1.3;
        if (has(s, "small", "little")) return 0.75;
        if (has(s, "tiny", "mini")) return 0.6;
        return 1.0;
    }

    public static String slug(String s) {
        String r = s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (r.length() > 32) r = r.substring(0, 32);
        return r.isEmpty() ? "build" : r;
    }

    /** Pick a palette from words in the description, else use the team palette. */
    public static Palette paletteFor(String s, Palette base) {
        if (has(s, "black", "dark", "shadow", "night", "evil", "dungeon", "villain", "sinister")) return Palette.preset("dark");
        if (has(s, "nether", "hell", "demon", "lava")) return Palette.preset("nether");
        if (has(s, "desert", "sand", "egypt", "oasis")) return Palette.preset("desert");
        if (has(s, "modern", "futur", "concrete", "city", "sci")) return Palette.preset("modern");
        if (has(s, "white", "snow", "ice", "angel", "heaven", "light")) return Palette.preset("light");
        if (has(s, "medieval", "classic", "village")) return Palette.preset("medieval");
        return base.copy();
    }

    public static Blueprint generate(String desc, Palette base, Random r) {
        String s = desc.toLowerCase(Locale.ROOT);
        Palette p = paletteFor(s, base);
        double sc = scaleOf(s);
        int n = firstInt(s);
        Blueprint b = new Blueprint();
        b.desc = desc;
        if (has(s, "redstone") && has(s, "door")) rsDoor(b, p);
        else if (has(s, "redstone") && has(s, "lamp", "light")) rsLamp(b, p);
        else if (has(s, "castle", "fortress", "fort ", "keep", "citadel")) castle(b, p, n > 0 ? n : (int) (19 * sc));
        else if (has(s, "tower", "lighthouse", "spire")) tower(b, p, n > 0 ? n : (int) (14 * sc));
        else if (has(s, "pyramid", "temple")) pyramid(b, p, n > 0 ? n : (int) (13 * sc));
        else if (has(s, "wall", "gate")) wall(b, p, n > 0 ? n : (int) (15 * sc));
        else if (has(s, "bridge")) bridge(b, p, n > 0 ? n : (int) (21 * sc));
        else if (has(s, "market", "bazaar", "shop", "stall")) market(b, p, Math.max(2, Math.min(5, (int) Math.round(3 * sc))));
        else {
            int floors = has(s, "mansion", "tall", "tower house") || sc > 1.25 ? 2 : 1;
            if (sc > 1.6) floors = 3;
            house(b, p, ((int) (9 * sc)) | 1, ((int) (7 * sc)) | 1, floors);
        }
        b.name = slug(desc);
        return b;
    }

    // ------------------------------------------------------------------ house
    static void house(Blueprint b, Palette p, int w, int d, int floors) {
        int hw = w / 2, hd = d / 2;
        int wallTop = 4 * floors;
        Material wall = p.get(WALL), trim = p.get(TRIM), floor = p.get(FLOOR), wood = p.get(WOOD);
        b.box(-hw, 0, -hd, hw, 0, hd, floor);
        for (int y = 1; y <= wallTop; y++)
            for (int x = -hw; x <= hw; x++)
                for (int z = -hd; z <= hd; z++) {
                    if (Math.abs(x) != hw && Math.abs(z) != hd) continue;
                    boolean corner = Math.abs(x) == hw && Math.abs(z) == hd;
                    b.set(x, y, z, corner ? wood : (y % 4 == 0 ? trim : wall));
                }
        for (int f = 0; f < floors; f++) {
            int wy = 4 * f + 2;
            for (int x = -hw + 2; x <= hw - 2; x += 2) {
                b.pane(x, wy, -hd, p.get(GLASS), true);
                b.pane(x, wy, hd, p.get(GLASS), true);
            }
            for (int z = -hd + 2; z <= hd - 2; z += 2) {
                b.pane(-hw, wy, z, p.get(GLASS), false);
                b.pane(hw, wy, z, p.get(GLASS), false);
            }
        }
        // front door, porch and lanterns
        b.del(0, 1, -hd); b.del(0, 2, -hd);
        b.set(0, 1, -hd, p.get(DOOR), "[facing=north,half=lower,hinge=left,open=false]");
        b.set(0, 2, -hd, p.get(DOOR), "[facing=north,half=upper,hinge=left,open=false]");
        for (int x = -2; x <= 2; x++) b.set(x, 0, -hd - 1, floor);
        b.set(-2, 1, -hd - 1, p.get(LIGHT), "[hanging=false]");
        b.set(2, 1, -hd - 1, p.get(LIGHT), "[hanging=false]");
        // ceilings, ladder between floors, hanging lanterns
        for (int f = 1; f <= floors; f++) {
            for (int x = -hw + 1; x <= hw - 1; x++)
                for (int z = -hd + 1; z <= hd - 1; z++) {
                    if (f < floors && x == hw - 1 && z == 0) continue;
                    b.set(x, 4 * f, z, floor);
                }
            b.set(0, 4 * f - 1, 0, p.get(LIGHT), "[hanging=true]");
        }
        for (int y = 1; y < 4 * floors; y++) {
            if (y % 4 == 0 && y < 4 * floors) { /* ceiling hole stays open */ }
            b.set(hw - 1, y, 0, Material.LADDER, "[facing=west]");
        }
        // gable roof along x
        int top = wallTop + 1;
        for (int i = 0; i <= hd + 1; i++) {
            int zz = hd + 1 - i, y = top + i;
            for (int x = -hw - 1; x <= hw + 1; x++) {
                if (zz > 0) {
                    b.stairs(x, y, -zz, p.get(ROOF_STAIRS), BlockFace.SOUTH, false);
                    b.stairs(x, y, zz, p.get(ROOF_STAIRS), BlockFace.NORTH, false);
                } else {
                    b.set(x, y, 0, p.get(ROOF_SLAB));
                }
            }
            for (int gx : new int[] { -hw, hw })
                for (int z = -(hd - i); z <= hd - i; z++) b.set(gx, y, z, wall);
        }
        b.box(hw - 2, top, hd - 2, hw - 1, top + hd + 2, hd - 1, p.get(ACCENT));   // chimney
    }

    // ------------------------------------------------------------------ market
    static void market(Blueprint b, Palette p, int perSide) {
        int width = perSide * 4 + 1, hw = width / 2, hd = 6;
        for (int x = -hw; x <= hw; x++)
            for (int z = -hd; z <= hd; z++) b.set(x, 0, z, ((x + z) & 1) == 0 ? p.get(FLOOR) : p.get(ACCENT));
        for (int side = 0; side < 2; side++) {
            int zBack = side == 0 ? -hd + 1 : hd - 1;
            int zFront = side == 0 ? -hd + 3 : hd - 3;
            int step = side == 0 ? 1 : -1;
            BlockFace facing = side == 0 ? BlockFace.SOUTH : BlockFace.NORTH;
            for (int i = 0; i < perSide; i++) {
                int x0 = -hw + 1 + i * 4;
                for (int dx = 0; dx <= 2; dx += 2)
                    for (int dz = 0; dz <= 2; dz += 2) {
                        int pz = zBack + dz * step;
                        for (int y = 1; y <= 3; y++) b.set(x0 + dx, y, pz, p.get(FENCE));
                    }
                for (int dx = 0; dx <= 2; dx++)
                    for (int dz = 0; dz <= 2; dz++)
                        b.set(x0 + dx, 4, zBack + dz * step, ((x0 + dx + dz) & 1) == 0 ? p.get(AWNING_A) : p.get(AWNING_B));
                for (int dx = 0; dx <= 2; dx++) b.set(x0 + dx, 1, zFront, dx == 1 ? Material.BARREL : p.get(FLOOR));
                b.set(x0 + 1, 1, zBack, Material.CHEST, "[facing=" + facing.name().toLowerCase() + "]");
                b.set(x0 + 1, 3, zBack + step, p.get(LIGHT), "[hanging=true]");
            }
        }
        for (int sx : new int[] { -hw - 1, hw + 1 }) {
            for (int z : new int[] { -1, 1 }) for (int y = 1; y <= 4; y++) b.set(sx, y, z, p.get(TRIM));
            for (int z = -1; z <= 1; z++) b.set(sx, 5, z, p.get(ACCENT));
            b.set(sx, 4, 0, p.get(LIGHT), "[hanging=true]");
        }
    }

    // ------------------------------------------------------------------ bridge
    static void bridge(Blueprint b, Palette p, int len) {
        int a = -len / 2;
        for (int x = a; x < a + len; x++) {
            for (int z = -2; z <= 2; z++) b.set(x, 0, z, p.get(FLOOR));
            b.set(x, 1, -2, p.get(FENCE));
            b.set(x, 1, 2, p.get(FENCE));
            if ((x - a) % 6 == 0) {
                b.set(x, 2, -2, p.get(LIGHT), "[hanging=false]");
                b.set(x, 2, 2, p.get(LIGHT), "[hanging=false]");
                for (int y = -8; y <= -1; y++) { b.set(x, y, -2, p.get(WALL)); b.set(x, y, 2, p.get(WALL)); }
            }
        }
    }

    // ------------------------------------------------------------------ castle / tower / wall / pyramid
    static void castle(Blueprint b, Palette p, int size) {
        int s = Math.max(11, Math.min(41, size));
        if (s % 2 == 0) s++;
        int h = s / 2;
        Material wall = p.get(WALL), tower = p.get(TRIM);
        b.ring(0, 0, h, 0, 5, wall);
        b.crenel(0, 0, h, 6, wall);
        for (int sx = -1; sx <= 1; sx += 2)
            for (int sz = -1; sz <= 1; sz += 2) {
                int cx = sx * h, cz = sz * h;
                b.ring(cx, cz, 2, 0, 9, tower);
                b.crenel(cx, cz, 2, 10, tower);
                b.pane(cx, 5, cz - 2, p.get(GLASS), true); b.pane(cx, 5, cz + 2, p.get(GLASS), true);
                b.pane(cx - 2, 5, cz, p.get(GLASS), false); b.pane(cx + 2, 5, cz, p.get(GLASS), false);
                b.set(cx, 11, cz, p.get(LIGHT), "[hanging=false]");
            }
        for (int x = -1; x <= 1; x++) for (int y = 0; y <= 3; y++) b.del(x, y, -h);       // gate
        if (s >= 15) {                                                                        // keep
            b.ring(0, 0, 3, 0, 11, tower);
            b.filledSquare(0, 0, 3, 12, p.get(ROOF_SLAB));
            for (int y : new int[] { 5, 8 }) {
                b.pane(0, y, 3, p.get(GLASS), true); b.pane(3, y, 0, p.get(GLASS), false); b.pane(-3, y, 0, p.get(GLASS), false);
            }
            b.del(0, 0, -3); b.del(0, 1, -3);
            b.set(0, 0, -3, p.get(DOOR), "[facing=north,half=lower,hinge=left,open=false]");
            b.set(0, 1, -3, p.get(DOOR), "[facing=north,half=upper,hinge=left,open=false]");
        }
    }

    static void tower(Blueprint b, Palette p, int size) {
        int s = Math.max(8, Math.min(30, size));
        b.ring(0, 0, 2, 0, s - 1, p.get(TRIM));
        b.crenel(0, 0, 2, s, p.get(TRIM));
        for (int y = 4; y < s - 1; y += 4) {
            b.pane(0, y, 2, p.get(GLASS), true); b.pane(0, y, -2, p.get(GLASS), true);
            b.pane(2, y, 0, p.get(GLASS), false); b.pane(-2, y, 0, p.get(GLASS), false);
        }
        b.del(0, 0, -2); b.del(0, 1, -2);
        b.set(0, 0, -2, p.get(DOOR), "[facing=north,half=lower,hinge=left,open=false]");
        b.set(0, 1, -2, p.get(DOOR), "[facing=north,half=upper,hinge=left,open=false]");
        for (int y = 1; y < s - 1; y++) b.set(1, y, 1, Material.LADDER, "[facing=north]");
        b.set(0, s - 1, 0, p.get(LIGHT), "[hanging=false]");
    }

    static void wall(Blueprint b, Palette p, int len) {
        int s = Math.max(5, Math.min(60, len));
        int a = -s / 2;
        for (int x = a; x < a + s; x++) {
            for (int z = 0; z <= 1; z++) for (int y = 0; y <= 4; y++) b.set(x, y, z, p.get(WALL));
            if ((x & 1) == 0) b.set(x, 5, 0, p.get(WALL));
            if ((x - a) % 8 == 0) b.set(x, 5, 1, p.get(LIGHT), "[hanging=false]");
        }
    }

    static void pyramid(Blueprint b, Palette p, int size) {
        int s = Math.max(5, Math.min(31, size));
        if (s % 2 == 0) s++;
        int h = s / 2;
        for (int y = 0; y <= h; y++) b.filledSquare(0, 0, h - y, y, y % 3 == 2 ? p.get(TRIM) : p.get(WALL));
        for (int y = 0; y <= 2; y++) { b.del(0, y, -h + 1); b.del(0, y, -h + 2); }
        b.del(0, 0, -h);
        for (int y = 1; y <= 2; y++) b.del(0, y, -h);
    }

    // ------------------------------------------------------------------ redstone
    static void rsLamp(Blueprint b, Palette p) {
        b.box(-2, 0, -2, 2, 0, 2, p.get(FLOOR));
        b.set(0, 1, 0, Material.REDSTONE_LAMP, "[lit=false]");
        b.set(1, 1, 0, Material.LEVER, "[face=wall,facing=east,powered=false]");
        b.set(-1, 1, 0, p.get(LIGHT), "[hanging=false]");
    }

    static void rsDoor(Blueprint b, Palette p) {
        b.box(-4, 0, -4, 4, 0, 4, p.get(FLOOR));
        for (int x = -2; x <= 2; x++) for (int y = 1; y <= 3; y++) b.set(x, y, 0, p.get(WALL));
        b.del(0, 1, 0); b.del(0, 2, 0);
        b.set(0, 1, 0, Material.IRON_DOOR, "[facing=north,half=lower,hinge=left,open=false,powered=false]");
        b.set(0, 2, 0, Material.IRON_DOOR, "[facing=north,half=upper,hinge=left,open=false,powered=false]");
        b.set(0, 1, -1, Material.REDSTONE_WIRE, "[north=side,south=side,east=none,west=none,power=0]");
        b.set(0, 1, 1, Material.REDSTONE_WIRE, "[north=side,south=side,east=none,west=none,power=0]");
        b.set(0, 1, -2, Material.STONE_PRESSURE_PLATE, "[powered=false]");
        b.set(0, 1, 2, Material.STONE_PRESSURE_PLATE, "[powered=false]");
    }
}
