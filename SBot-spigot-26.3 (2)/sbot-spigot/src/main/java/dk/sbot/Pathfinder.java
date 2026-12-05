package dk.sbot;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.*;

/**
 * A* over block cells. Normal mode only walks (step up 1, drop up to 3). With allow=true it may also
 * dig through blocks, bridge over gaps, pillar up and dig down.
 */
public class Pathfinder {
    public static class Step {
        public final int x, y, z;
        public final int[][] breaks;   // blocks to break before moving
        public final int[] place;      // block to place before moving (or null)
        Step(int x, int y, int z, int[][] breaks, int[] place) { this.x = x; this.y = y; this.z = z; this.breaks = breaks; this.place = place; }
    }

    private static class Node {
        final int x, y, z;
        double g, f, cost;
        Node parent;
        Step step;
        boolean closed;
        Node(int x, int y, int z) { this.x = x; this.y = y; this.z = z; }
    }

    private final World w;
    private final boolean allow;
    private final Map<Long, Byte> cache = new HashMap<>();
    private int gx, gy, gz;

    public Pathfinder(World w, boolean allow) { this.w = w; this.allow = allow; }

    // 0 passable, 1 breakable solid, 2 hazard, 3 water, 4 unbreakable solid
    private byte cls(int x, int y, int z) {
        long k = Team.pack(x, y, z);
        Byte c = cache.get(k);
        if (c == null) { c = compute(x, y, z); cache.put(k, c); }
        return c;
    }

    private byte compute(int x, int y, int z) {
        if (y < w.getMinHeight() || y >= w.getMaxHeight()) return 4;
        Block b = w.getBlockAt(x, y, z);
        Material m = b.getType();
        if (m.isAir()) return 0;
        String n = m.name();
        if (n.contains("FIRE") || n.contains("CACTUS") || n.contains("MAGMA") || n.contains("BERRY_BUSH")
                || n.contains("WITHER_ROSE") || n.contains("POWDER_SNOW") || n.contains("COBWEB") || n.contains("CAMPFIRE"))
            return 2;
        if (b.isLiquid()) return m == Material.WATER ? (byte) 3 : (byte) 2;
        if (b.isPassable()) return 0;
        if (m.getHardness() < 0) return 4;
        return 1;
    }

    /** Extra cost to stand at (x,y,z) or -1 if impossible. Fills breaks/place. */
    private double eval(int x, int y, int z, List<int[]> br, int[][] placeOut) {
        double c = 0;
        for (int dy = 0; dy <= 1; dy++) {
            byte k = cls(x, y + dy, z);
            if (k == 0) continue;
            if (k == 1 && allow) { br.add(new int[] { x, y + dy, z }); c += 3; continue; }
            return -1;
        }
        byte f = cls(x, y - 1, z);
        if (f == 1 || f == 4) return c;
        if ((f == 0 || f == 3) && allow) { placeOut[0] = new int[] { x, y - 1, z }; return c + 3; }
        return -1;
    }

    private void tryAdd(Node p, int nx, int ny, int nz, double base, List<int[]> pre, List<Node> out) {
        List<int[]> br = new ArrayList<>(pre);
        int[][] pl = new int[1][];
        double e = eval(nx, ny, nz, br, pl);
        if (e < 0) return;
        Node n = new Node(nx, ny, nz);
        n.cost = base + e;
        n.step = new Step(nx, ny, nz, br.toArray(new int[0][]), pl[0]);
        out.add(n);
    }

    private static final int[][] DIRS = { { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } };

    private List<Node> neighbors(Node n) {
        List<Node> out = new ArrayList<>();
        int x = n.x, y = n.y, z = n.z;
        for (int[] d : DIRS) {
            int nx = x + d[0], nz = z + d[1];
            tryAdd(n, nx, y, nz, 1.0, List.of(), out);                       // level
            List<int[]> head = new ArrayList<>();                           // step up
            byte hc = cls(x, y + 2, z);
            boolean ok = true;
            if (hc == 1 && allow) head.add(new int[] { x, y + 2, z }); else if (hc != 0) ok = false;
            if (ok) tryAdd(n, nx, y + 1, nz, 1.4 + head.size() * 3, head, out);
            for (int k = 1; k <= 3; k++) {                                  // drop down
                boolean free = true;
                for (int yy = y - k + 1; yy <= y + 1; yy++) if (cls(nx, yy, nz) != 0) { free = false; break; }
                if (!free) break;
                tryAdd(n, nx, y - k, nz, 1.0 + 0.4 * k, List.of(), out);
            }
        }
        if (allow) {
            List<int[]> head = new ArrayList<>();                           // pillar up
            byte hc = cls(x, y + 2, z);
            if (hc == 0 || hc == 1) {
                if (hc == 1) head.add(new int[] { x, y + 2, z });
                tryAdd(n, x, y + 1, z, 3.5 + head.size() * 3, head, out);
            }
            tryAdd(n, x, y - 1, z, 1.0, List.of(), out);                    // dig down
        }
        return out;
    }

    private double h(Node n) {
        double dx = n.x - gx, dz = n.z - gz;
        return Math.sqrt(dx * dx + dz * dz) + Math.abs(n.y - gy) * 1.5;
    }

    private boolean goal(Node n) {
        return Math.abs(n.x - gx) <= 1 && Math.abs(n.z - gz) <= 1 && Math.abs(n.y - gy) <= 1;
    }

    private List<Step> path(Node end) {
        LinkedList<Step> l = new LinkedList<>();
        for (Node n = end; n != null && n.parent != null; n = n.parent) l.addFirst(n.step);
        return l;
    }

    /** Returns steps to the goal (or toward it if no full path within maxNodes). Empty list = no progress. */
    public List<Step> find(int sx, int sy, int sz, int goalX, int goalY, int goalZ, int maxNodes) {
        gx = goalX; gy = goalY; gz = goalZ;
        PriorityQueue<Node> open = new PriorityQueue<>(Comparator.comparingDouble(n -> n.f));
        Map<Long, Node> seen = new HashMap<>();
        Node start = new Node(sx, sy, sz);
        start.f = h(start);
        open.add(start);
        seen.put(Team.pack(sx, sy, sz), start);
        Node best = start;
        double bestH = h(start);
        int expanded = 0;
        while (!open.isEmpty() && expanded < maxNodes) {
            Node cur = open.poll();
            if (cur.closed) continue;
            cur.closed = true;
            expanded++;
            if (goal(cur)) return path(cur);
            double hh = h(cur);
            if (hh < bestH) { bestH = hh; best = cur; }
            for (Node nb : neighbors(cur)) {
                long k = Team.pack(nb.x, nb.y, nb.z);
                double ng = cur.g + nb.cost;
                Node ex = seen.get(k);
                if (ex == null || ng < ex.g) {
                    nb.g = ng;
                    nb.f = ng + 1.1 * h(nb);
                    nb.parent = cur;
                    seen.put(k, nb);
                    open.add(nb);
                }
            }
        }
        return path(best);
    }
}
