package dk.sbot;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.ItemStack;

import java.util.*;

public class Team {
    public enum Mode { FOLLOW, STAY, ATTACK, HUNT, GUARD, MINE, CONSTRUCT, GOTO, GATHER, RETREAT }

    public enum Formation {
        GRID, CIRCLE, LINE, WEDGE, WALL, SQUARE;
        public Formation next() { return values()[(ordinal() + 1) % values().length]; }
    }

    public enum PvpStyle { AUTO, SWORD, AXE, MACE, ELYTRA, BOW }

    /** What a goat horn does. */
    public enum Horn { OFF, FOLLOW, STAY, HUNT, GUARD, HOLD, RALLY, CIRCLE, CYCLE, INVIS, PORTAL, BUILD, REBUILD, CLEANUP, UNDO, CREATIVE, STYLE, RETREAT }

    public record HornCfg(Horn type, String arg) { }
    public record Placement(int x, int y, int z, BlockData data) { }
    public record Undo(World w, int x, int y, int z, BlockData prev) { }

    public static class Record {
        public final String name;
        public final List<Undo> list = new ArrayList<>();
        public Record(String name) { this.name = name; }
    }

    public final UUID owner;
    public String name;

    // behaviour
    public Mode mode = Mode.FOLLOW;
    public Formation formation = Formation.GRID;
    public int rows = 5, cols = 10;
    public double spacing = 1.6;

    // look & stats
    public EntityType type = EntityType.HUSK;
    public boolean invisible, glow, retaliate = true;
    public double speedMult = 1.0, maxHealth = 40, damageMult = 1.0, scale = 1.0;
    public String nameTag;
    public String huntFilter = "all";

    // combat
    public PvpStyle style = PvpStyle.AUTO;
    public int skill = 6;
    public int retreatHp = 0;                   // auto-retreat below this health % (0 = off)
    public int counter = 0;                     // last bot number handed out                       // 1..10
    public UUID followUuid, attackPlayer;
    public Team attackTeam;
    public final Set<UUID> friends = new HashSet<>();
    public Location anchor;
    public float anchorYaw;
    public UUID gotoPlayer;
    public Location gotoFixed;
    public boolean gotoAllow;

    // building
    public boolean scaffold = true;             // pillar/bridge while following/fighting
    public Material buildMat = Material.COBBLESTONE;
    public Palette palette = Palette.preset("medieval");
    public boolean creative, fast, autoGather, signs = true, infinite, mineToStock;
    public Project project;
    public int version;
    public final List<Bot> waiting = new ArrayList<>();
    public int lastMissingMsg = -10000, lastSignTick = -10000;
    public Location signLoc;
    public Location boardLoc;
    public int lastBoardTick = -10000;
    public Location depot;
    public double depotDx, depotDz;
    public final Map<Material, Integer> stock = new LinkedHashMap<>();
    public final Deque<Record> history = new ArrayDeque<>();
    public Record scaffoldRec;
    public final Deque<Placement> fastQueue = new ArrayDeque<>();
    public World fastWorld;
    public final Deque<Undo> cleanupQueue = new ArrayDeque<>();
    public String lastBuildName;

    // mining & gathering
    public Area mine;
    public Area gather;
    public Material gatherMat, gatherFailMat;
    public double gatherLeft, gatherRatio, gatherAcc;

    public final ItemStack[] gear = new ItemStack[6];   // head, chest, legs, feet, main hand, off hand
    public final List<Bot> bots = new ArrayList<>();
    public final Map<String, HornCfg> horns = new HashMap<>();   // tone -> action ("any" = all tones)
    public final List<LivingEntity> huntCache = new ArrayList<>();
    public final List<LivingEntity> guardCache = new ArrayList<>();

    public Team(UUID owner, String name) {
        this.owner = owner;
        this.name = name;
    }

    // ---------------------------------------------------------- state
    public void setMode(Mode m) {
        mode = m;
        attackPlayer = null;
        attackTeam = null;
        gotoPlayer = null;
        gotoFixed = null;
        mine = null;
        clearGather();
        clearConstruct();
    }

    public void clearGather() { gather = null; gatherMat = null; gatherLeft = 0; gatherAcc = 0; }

    public void clearConstruct() {
        project = null;
        waiting.clear();
        version++;
        removeSign();
    }

    public void removeSign() {
        if (signLoc != null && signLoc.getWorld() != null) {
            Block b = signLoc.getBlock();
            if (b.getState() instanceof Sign) b.setType(Material.AIR);
        }
        signLoc = null;
    }

    public void removeBoard() {
        if (boardLoc != null && boardLoc.getWorld() != null) {
            Block b = boardLoc.getBlock();
            if (b.getState() instanceof Sign) b.setType(Material.AIR);
        }
        boardLoc = null;
    }

    public boolean freeBlocks() { return infinite || creative; }

    // ---------------------------------------------------------- stock
    /** The item that represents a block in the stockpile. */
    public static Material keyFor(Material m) {
        if (m.isItem()) return m;
        switch (m) {
            case REDSTONE_WIRE: return Material.REDSTONE;
            case WALL_TORCH: return Material.TORCH;
            case SOUL_WALL_TORCH: return Material.SOUL_TORCH;
            case REDSTONE_WALL_TORCH: return Material.REDSTONE_TORCH;
            default: break;
        }
        String n = m.name();
        for (String[] r : new String[][] { { "_WALL_SIGN", "_SIGN" }, { "_WALL_HANGING_SIGN", "_HANGING_SIGN" },
                { "_WALL_BANNER", "_BANNER" }, { "_WALL_HEAD", "_HEAD" }, { "_WALL_SKULL", "_SKULL" } }) {
            if (n.contains(r[0])) {
                Material x = Material.matchMaterial(n.replace(r[0], r[1]));
                if (x != null) return x;
            }
        }
        return m;
    }

    public int stockOf(Material m) { return stock.getOrDefault(m, 0); }
    public void addStock(Material m, int n) { stock.merge(m, n, Integer::sum); }

    public boolean reserve(Material m) {
        if (freeBlocks()) return true;
        int s = stockOf(m);
        if (s <= 0) return false;
        stock.put(m, s - 1);
        return true;
    }

    public void refund(Material m) { if (!freeBlocks() && m != null) addStock(m, 1); }

    // ---------------------------------------------------------- history / undo
    public Record scaffoldRecord() {
        if (scaffoldRec == null) { scaffoldRec = new Record("scaffold"); history.push(scaffoldRec); }
        return scaffoldRec;
    }

    public static void track(Record r, Block b) {
        if (r != null && r.list.size() < 150000) r.list.add(new Undo(b.getWorld(), b.getX(), b.getY(), b.getZ(), b.getBlockData()));
    }

    /** Queue the restore of one record (newest changes first). */
    public int queueUndo(Record r) {
        for (int i = r.list.size() - 1; i >= 0; i--) cleanupQueue.add(r.list.get(i));
        return r.list.size();
    }

    // ---------------------------------------------------------- pack
    public static long pack(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFFL);
    }

    // ---------------------------------------------------------- formation
    public Location slot(Location base, float yawDeg, int i, int n) {
        double yaw = Math.toRadians(yawDeg);
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);     // forward
        double rx = -Math.cos(yaw), rz = -Math.sin(yaw);    // right
        n = Math.max(1, n);
        World w = base.getWorld();
        double bx = base.getX(), by = base.getY() + (creative ? 1.5 : 0), bz = base.getZ();

        if (formation == Formation.CIRCLE) {
            int rings = Math.max(1, rows);
            double r0 = Math.max(2.5, spacing * 1.5);
            double total = 0;
            for (int k = 0; k < rings; k++) total += r0 + k * spacing * 1.5;
            int[] counts = new int[rings];
            int assigned = 0;
            for (int k = 0; k < rings; k++) {
                counts[k] = (int) Math.floor(n * (r0 + k * spacing * 1.5) / total);
                assigned += counts[k];
            }
            counts[rings - 1] += n - assigned;
            int idx = i, k = 0;
            while (k < rings - 1 && idx >= counts[k]) { idx -= counts[k]; k++; }
            double radius = r0 + k * spacing * 1.5;
            double a = 2 * Math.PI * idx / Math.max(1, counts[k]) + k * 0.35 + yaw;
            return new Location(w, bx + Math.cos(a) * radius, by, bz + Math.sin(a) * radius);
        }

        double lx, lz;
        switch (formation) {
            case LINE -> { lx = (i - (n - 1) / 2.0) * spacing; lz = -2 * spacing; }
            case WALL -> { lx = (i - (n - 1) / 2.0) * spacing; lz = 3 * spacing; }
            case WEDGE -> {
                if (i == 0) { lx = 0; lz = -2 * spacing; }
                else {
                    int r = (i + 1) / 2;
                    lx = (i % 2 == 1 ? -1 : 1) * r * spacing;
                    lz = -(r + 2) * spacing;
                }
            }
            case SQUARE -> {
                int d = 2, idx = i;
                while (idx >= 8 * d) { idx -= 8 * d; d++; }
                double px, pz;
                if (idx < 2 * d) { px = -d + idx; pz = -d; }
                else if (idx < 4 * d) { px = d; pz = -d + (idx - 2 * d); }
                else if (idx < 6 * d) { px = d - (idx - 4 * d); pz = d; }
                else { px = -d; pz = d - (idx - 6 * d); }
                lx = px * spacing; lz = pz * spacing;
            }
            default -> {
                int cc = Math.max(1, Math.min(cols, n));
                int r = i / cc, c = i % cc;
                lx = (c - (cc - 1) / 2.0) * spacing;
                lz = -(r + 2) * spacing;
            }
        }
        return new Location(w, bx + rx * lx + fx * lz, by, bz + rz * lx + fz * lz);
    }
}
