package dk.sbot;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Door;

import java.util.*;

/** A blueprint placed in the world at a position/rotation, built block by block by the bots. */
public class Project {
    public enum Kind { GOT, NEEDS, BUSY, DONE }
    public record Pick(Kind kind, int index) { }

    public final String name;
    public final World w;
    public final int[] px, py, pz;
    public final BlockData[] data;
    public final boolean[] done, claimed;
    public final Material[] reserved;
    public final Team.Record record;
    public int remaining;
    private int scan;

    public Project(String name, World w, Blueprint bp, int rot, int ox, int oy, int oz, Team.Record record) {
        this.name = name;
        this.w = w;
        this.record = record;
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (Blueprint.Entry e : bp.map.values()) {
            minX = Math.min(minX, e.x()); maxX = Math.max(maxX, e.x());
            minZ = Math.min(minZ, e.z()); maxZ = Math.max(maxZ, e.z());
        }
        int cx = (minX + maxX) / 2, cz = (minZ + maxZ) / 2;
        List<Blueprint.Entry> es = new ArrayList<>(bp.map.values());
        int n = es.size();
        int[] rx = new int[n], rz = new int[n];
        for (int i = 0; i < n; i++) {
            int x = es.get(i).x() - cx, z = es.get(i).z() - cz;
            for (int r = 0; r < rot; r++) { int nx = -z, nz = x; x = nx; z = nz; }
            rx[i] = x; rz[i] = z;
        }
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        Arrays.sort(order, Comparator
                .comparingInt((Integer i) -> priority(es.get(i).data()))
                .thenComparingInt(i -> es.get(i).y())
                .thenComparingInt(i -> rx[i])
                .thenComparingInt(i -> rz[i]));
        px = new int[n]; py = new int[n]; pz = new int[n];
        data = new BlockData[n];
        done = new boolean[n]; claimed = new boolean[n]; reserved = new Material[n];
        for (int k = 0; k < n; k++) {
            int i = order[k];
            px[k] = ox + rx[i];
            py[k] = oy + es.get(i).y();
            pz[k] = oz + rz[i];
            data[k] = Blueprint.rotate(es.get(i).data(), rot);
        }
        remaining = n;
    }

    private static int priority(BlockData d) {
        Material m = d.getMaterial();
        if (m.isAir()) return 2;
        return m.isSolid() ? 0 : 1;
    }

    public int total() { return px.length; }
    public Block block(int i) { return w.getBlockAt(px[i], py[i], pz[i]); }

    public void markDone(int i) {
        claimed[i] = false;
        if (!done[i]) { done[i] = true; remaining--; }
    }

    public void release(int i, Team t) {
        if (claimed[i]) { claimed[i] = false; if (reserved[i] != null) t.refund(reserved[i]); }
    }

    public static boolean replaceable(Block b) {
        return b.getType().isAir() || b.isLiquid() || b.isPassable();
    }

    private boolean freeOfCharge(int i) {
        return data[i] instanceof Door d && d.getHalf() == org.bukkit.block.data.Bisected.Half.TOP;
    }

    public Pick next(Team t) {
        while (scan < px.length && done[scan]) scan++;
        if (remaining <= 0) return new Pick(Kind.DONE, -1);
        boolean missing = false;
        for (int i = scan; i < px.length; i++) {
            if (done[i] || claimed[i]) continue;
            Block b = block(i);
            Material target = data[i].getMaterial();
            if (target.isAir()) {                                   // carve
                if (b.getType().isAir()) { markDone(i); continue; }
                claimed[i] = true; reserved[i] = null;
                return new Pick(Kind.GOT, i);
            }
            if (!replaceable(b)) { markDone(i); continue; }         // terrain/other block is in the way
            if (freeOfCharge(i)) { claimed[i] = true; reserved[i] = null; return new Pick(Kind.GOT, i); }
            Material key = Team.keyFor(target);
            if (!t.reserve(key)) { missing = true; continue; }
            claimed[i] = true;
            reserved[i] = key;
            return new Pick(Kind.GOT, i);
        }
        if (remaining <= 0) return new Pick(Kind.DONE, -1);
        return new Pick(missing ? Kind.NEEDS : Kind.BUSY, -1);
    }

    public static String pretty(Material m) { return m.name().toLowerCase().replace('_', ' '); }

    /** Missing amounts (needed minus stock), largest first. */
    public LinkedHashMap<Material, Integer> missing(Team t) {
        Map<Material, Integer> need = new HashMap<>();
        for (int i = 0; i < px.length; i++) {
            if (done[i] || claimed[i] || data[i].getMaterial().isAir() || freeOfCharge(i)) continue;
            need.merge(Team.keyFor(data[i].getMaterial()), 1, Integer::sum);
        }
        List<Map.Entry<Material, Integer>> list = new ArrayList<>();
        for (Map.Entry<Material, Integer> e : need.entrySet()) {
            int deficit = (t.infinite || t.creative) ? 0 : e.getValue() - t.stockOf(e.getKey());
            if (deficit > 0) list.add(Map.entry(e.getKey(), deficit));
        }
        list.sort((a, b) -> b.getValue() - a.getValue());
        LinkedHashMap<Material, Integer> out = new LinkedHashMap<>();
        for (Map.Entry<Material, Integer> e : list) out.put(e.getKey(), e.getValue());
        return out;
    }

    public String missingReport(Team t) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Material, Integer> e : missing(t).entrySet()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(e.getValue()).append("x ").append(pretty(e.getKey()));
        }
        return sb.toString();
    }
}
