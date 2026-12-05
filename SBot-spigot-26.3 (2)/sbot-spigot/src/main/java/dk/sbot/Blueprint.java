package dk.sbot;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.bukkit.Bukkit;
import org.bukkit.Axis;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.MultipleFacing;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.data.Rotatable;
import org.bukkit.block.data.type.RedstoneWire;
import org.bukkit.block.data.type.Stairs;

import java.util.*;

/** A saved/generated build: blocks relative to an origin. Door of generated builds faces north (-z). */
public class Blueprint {
    public record Entry(int x, int y, int z, BlockData data) { }

    public String name = "build";
    public String desc = "";
    public final Map<Long, Entry> map = new LinkedHashMap<>();

    public int size() { return map.size(); }

    public void put(int x, int y, int z, BlockData d) { map.put(Team.pack(x, y, z), new Entry(x, y, z, d)); }
    public void set(int x, int y, int z, Material m) { put(x, y, z, m.createBlockData()); }

    public void set(int x, int y, int z, Material m, String state) {
        try { put(x, y, z, Bukkit.createBlockData(m, state)); }
        catch (IllegalArgumentException ex) { set(x, y, z, m); }
    }

    public void del(int x, int y, int z) { map.remove(Team.pack(x, y, z)); }

    public void box(int x1, int y1, int z1, int x2, int y2, int z2, Material m) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++)
                for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) set(x, y, z, m);
    }

    /** Square wall ring of radius r around (cx,cz). */
    public void ring(int cx, int cz, int r, int y1, int y2, Material m) {
        for (int y = y1; y <= y2; y++)
            for (int x = cx - r; x <= cx + r; x++)
                for (int z = cz - r; z <= cz + r; z++)
                    if (x == cx - r || x == cx + r || z == cz - r || z == cz + r) set(x, y, z, m);
    }

    public void crenel(int cx, int cz, int r, int y, Material m) {
        for (int x = cx - r; x <= cx + r; x++)
            for (int z = cz - r; z <= cz + r; z++)
                if ((x == cx - r || x == cx + r || z == cz - r || z == cz + r) && ((x + z) & 1) == 0) set(x, y, z, m);
    }

    public void filledSquare(int cx, int cz, int r, int y, Material m) {
        box(cx - r, y, cz - r, cx + r, y, cz + r, m);
    }

    public void stairs(int x, int y, int z, Material m, BlockFace facing, boolean top) {
        BlockData d = m.createBlockData();
        if (d instanceof Stairs s) {
            s.setFacing(facing);
            s.setHalf(top ? Bisected.Half.TOP : Bisected.Half.BOTTOM);
        }
        put(x, y, z, d);
    }

    public void pane(int x, int y, int z, Material m, boolean alongX) {
        BlockData d = m.createBlockData();
        if (d instanceof MultipleFacing mf) {
            if (alongX) { mf.setFace(BlockFace.EAST, true); mf.setFace(BlockFace.WEST, true); }
            else { mf.setFace(BlockFace.NORTH, true); mf.setFace(BlockFace.SOUTH, true); }
        }
        put(x, y, z, d);
    }

    // ------------------------------------------------------------ rotation
    private static final BlockFace[] RING = { BlockFace.NORTH, BlockFace.NORTH_NORTH_EAST, BlockFace.NORTH_EAST,
            BlockFace.EAST_NORTH_EAST, BlockFace.EAST, BlockFace.EAST_SOUTH_EAST, BlockFace.SOUTH_EAST,
            BlockFace.SOUTH_SOUTH_EAST, BlockFace.SOUTH, BlockFace.SOUTH_SOUTH_WEST, BlockFace.SOUTH_WEST,
            BlockFace.WEST_SOUTH_WEST, BlockFace.WEST, BlockFace.WEST_NORTH_WEST, BlockFace.NORTH_WEST,
            BlockFace.NORTH_NORTH_WEST };

    private static BlockFace cw(BlockFace f) {
        return switch (f) {
            case NORTH -> BlockFace.EAST;
            case EAST -> BlockFace.SOUTH;
            case SOUTH -> BlockFace.WEST;
            case WEST -> BlockFace.NORTH;
            default -> f;
        };
    }

    private static BlockFace cwRot(BlockFace f) {
        for (int i = 0; i < RING.length; i++) if (RING[i] == f) return RING[(i + 4) % RING.length];
        return f;
    }

    private static BlockData rot90(BlockData c) {
        if (c instanceof Directional dd) {
            BlockFace nf = cw(dd.getFacing());
            if (dd.getFaces().contains(nf)) dd.setFacing(nf);
        }
        if (c instanceof Rotatable r) r.setRotation(cwRot(r.getRotation()));
        if (c instanceof Orientable o) {
            if (o.getAxis() == Axis.X) o.setAxis(Axis.Z);
            else if (o.getAxis() == Axis.Z) o.setAxis(Axis.X);
        }
        if (c instanceof MultipleFacing mf) {
            Set<BlockFace> cur = new HashSet<>(mf.getFaces());
            for (BlockFace f : mf.getAllowedFaces()) mf.setFace(f, false);
            for (BlockFace f : cur) {
                BlockFace nf = cw(f);
                if (mf.getAllowedFaces().contains(nf)) mf.setFace(nf, true);
            }
        }
        if (c instanceof RedstoneWire rw) {
            BlockFace[] fs = { BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST };
            RedstoneWire.Connection[] old = new RedstoneWire.Connection[4];
            for (int i = 0; i < 4; i++) old[i] = rw.getFace(fs[i]);
            for (int i = 0; i < 4; i++) rw.setFace(fs[(i + 1) % 4], old[i]);
        }
        return c;
    }

    public static BlockData rotate(BlockData d, int rot) {
        if (rot <= 0) return d;
        BlockData c = d.clone();
        for (int i = 0; i < rot; i++) c = rot90(c);
        return c;
    }

    // ------------------------------------------------------------ capture / json
    /** Copy a world region (non-air blocks). Origin = minimum corner. */
    public static Blueprint capture(World w, int x1, int y1, int z1, int x2, int y2, int z2, String name) {
        Blueprint b = new Blueprint();
        b.name = name;
        int minX = Math.min(x1, x2), minY = Math.min(y1, y2), minZ = Math.min(z1, z2);
        int maxX = Math.max(x1, x2), maxY = Math.max(y1, y2), maxZ = Math.max(z1, z2);
        for (int x = minX; x <= maxX; x++)
            for (int y = minY; y <= maxY; y++)
                for (int z = minZ; z <= maxZ; z++) {
                    Block bl = w.getBlockAt(x, y, z);
                    if (!bl.getType().isAir()) b.put(x - minX, y - minY, z - minZ, bl.getBlockData());
                }
        return b;
    }

    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("name", name);
        o.addProperty("desc", desc);
        List<String> palette = new ArrayList<>();
        Map<String, Integer> idx = new HashMap<>();
        JsonArray arr = new JsonArray();
        for (Entry e : map.values()) {
            String s = e.data().getAsString();
            Integer i = idx.get(s);
            if (i == null) { i = palette.size(); palette.add(s); idx.put(s, i); }
            JsonArray a = new JsonArray();
            a.add(e.x()); a.add(e.y()); a.add(e.z()); a.add(i);
            arr.add(a);
        }
        JsonArray pal = new JsonArray();
        for (String s : palette) pal.add(s);
        o.add("palette", pal);
        o.add("blocks", arr);
        return o;
    }

    public static Blueprint fromJson(JsonObject o) {
        Blueprint b = new Blueprint();
        b.name = o.get("name").getAsString();
        b.desc = o.has("desc") ? o.get("desc").getAsString() : "";
        List<BlockData> pal = new ArrayList<>();
        for (var el : o.getAsJsonArray("palette")) {
            try { pal.add(Bukkit.createBlockData(el.getAsString())); }
            catch (IllegalArgumentException ex) { pal.add(Material.AIR.createBlockData()); }
        }
        for (var el : o.getAsJsonArray("blocks")) {
            JsonArray a = el.getAsJsonArray();
            b.put(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt(), pal.get(a.get(3).getAsInt()));
        }
        return b;
    }
}
