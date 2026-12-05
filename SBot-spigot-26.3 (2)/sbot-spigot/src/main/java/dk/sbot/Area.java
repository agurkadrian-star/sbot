package dk.sbot;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

/** A cuboid bots dig through top-down. Shared cursor so bots never take the same block. */
public class Area {
    public final World w;
    private final int minX, minY, minZ, maxX, maxY, maxZ;
    private final Predicate<Material> filter;
    public boolean done;
    public final Set<Long> claimed = new HashSet<>();
    private final Set<Long> skipped = new HashSet<>();
    private int mx, my, mz, passClaims;
    private boolean foundAny, relaxed;

    private static final BlockFace[] FACES = { BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH,
            BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST };

    public Area(World w, int x1, int y1, int z1, int x2, int y2, int z2, Predicate<Material> filter) {
        this.w = w;
        minX = Math.min(x1, x2); maxX = Math.max(x1, x2);
        minY = Math.min(y1, y2); maxY = Math.max(y1, y2);
        minZ = Math.min(z1, z2); maxZ = Math.max(z1, z2);
        this.filter = filter;
        mx = minX; my = maxY; mz = minZ;
    }

    public static long volume(int x1, int y1, int z1, int x2, int y2, int z2) {
        return (long) (Math.abs(x1 - x2) + 1) * (Math.abs(y1 - y2) + 1) * (Math.abs(z1 - z2) + 1);
    }

    private static boolean exposed(Block b) {
        for (BlockFace f : FACES) if (b.getRelative(f).getType().isAir()) return true;
        return false;
    }

    public void skip(Block b) {
        long k = Team.pack(b.getX(), b.getY(), b.getZ());
        skipped.add(k);
        claimed.remove(k);
    }

    public void release(Block b) { claimed.remove(Team.pack(b.getX(), b.getY(), b.getZ())); }

    public Block next() {
        int steps = 0;
        while (steps++ < 3000) {
            if (my < minY) {
                if (!foundAny) { done = true; return null; }
                if (passClaims == 0) relaxed = true;
                foundAny = false; passClaims = 0;
                mx = minX; my = maxY; mz = minZ;
                continue;
            }
            int x = mx, y = my, z = mz;
            mz++;
            if (mz > maxZ) { mz = minZ; mx++; if (mx > maxX) { mx = minX; my--; } }
            long key = Team.pack(x, y, z);
            if (skipped.contains(key)) continue;
            Block b = w.getBlockAt(x, y, z);
            Material m = b.getType();
            if (m.isAir() || b.isLiquid() || m.getHardness() < 0) continue;
            if (filter != null && !filter.test(m)) continue;
            foundAny = true;
            if (claimed.contains(key)) continue;
            if (!relaxed && !exposed(b)) continue;
            claimed.add(key);
            passClaims++;
            return b;
        }
        return null;
    }
}
