package dk.sbot;

import org.bukkit.Bukkit;
import org.bukkit.Effect;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Rotatable;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.*;

/**
 * All bot behaviour. Bots are AI-less mobs moved with velocity each tick:
 * formations, A* goto, PvP styles (sword/axe/mace/elytra/bow), scaffolding, mining, gathering,
 * blueprint construction with a request-sign queue, creative flight and instant builds.
 */
public class AI {
    private static final double WALK = 0.215;   // blocks per tick (about 4.3 b/s)

    private final SBotPlugin plugin;
    private final Random rnd = new Random();
    public int tick;
    private int pathBudget;

    public AI(SBotPlugin plugin) { this.plugin = plugin; }

    // =====================================================================
    //  Main loop
    // =====================================================================
    public void tick() {
        tick++;
        pathBudget = 1;
        plugin.factory.tickPortals();
        for (Team t : plugin.teams.all()) {
            plugin.teams.prune(t);
            Player owner = Bukkit.getPlayer(t.owner);
            processQueues(t, owner);
            updateBoard(t);
            if (t.bots.isEmpty()) continue;
            if (tick % 10 == 0) refreshCache(t, owner);
            List<Bot> list = new ArrayList<>(t.bots);
            int n = list.size();
            for (int i = 0; i < n; i++) {
                Bot b = list.get(i);
                if (!b.valid()) continue;
                b.index = i;
                try {
                    step(t, b, owner, n);
                } catch (Exception ex) {
                    if (tick % 200 == 0) plugin.getLogger().warning("Bot error: " + ex);
                }
            }
        }
    }

    private double speed(Team t) { return WALK * t.speedMult; }

    private void msg(Player p, String s) { if (p != null) p.sendMessage("§e[SBot] §f" + s); }

    private void processQueues(Team t, Player owner) {
        int per = plugin.getConfig().getInt(t.fast ? "fast-blocks-per-tick" : "normal-cleanup-per-tick", t.fast ? 6000 : 800);
        if (!t.fastQueue.isEmpty() && t.fastWorld != null) {
            List<Team.Placement> batch = new ArrayList<>();
            while (!t.fastQueue.isEmpty() && batch.size() < per) batch.add(t.fastQueue.poll());
            FastBuild.apply(t.fastWorld, batch, true);
            if (t.fastQueue.isEmpty()) msg(owner, "§aInstant build finished.");
        }
        if (!t.cleanupQueue.isEmpty()) {
            Map<World, List<Team.Placement>> by = new LinkedHashMap<>();
            int n = 0;
            while (!t.cleanupQueue.isEmpty() && n < per) {
                Team.Undo u = t.cleanupQueue.poll();
                by.computeIfAbsent(u.w(), k -> new ArrayList<>()).add(new Team.Placement(u.x(), u.y(), u.z(), u.prev()));
                n++;
            }
            for (Map.Entry<World, List<Team.Placement>> e : by.entrySet()) FastBuild.apply(e.getKey(), e.getValue(), t.fast);
            if (t.cleanupQueue.isEmpty()) msg(owner, "§aCleanup finished.");
        }
    }

    private void step(Team t, Bot b, Player owner, int n) {
        if (tick % 10 == b.index % 10) decide(t, b);
        if (b.curVersion != t.version) { b.cur = -1; b.curVersion = t.version; }
        if (b.mineBlock != null && t.mode != Team.Mode.MINE && t.mode != Team.Mode.GOTO
                && t.mode != Team.Mode.GATHER && !b.gathering) b.mineBlock = null;

        if (b.target != null) { pvp(t, b); return; }
        if (b.airState != 0) endAir(t, b);
        if (b.gathering) { gatherStep(t, b, owner); return; }
        switch (t.mode) {
            case MINE -> { if (t.mine != null) mineLoop(t, b, owner, t.mine, 0); else brake(b); }
            case GATHER -> gatherStep(t, b, owner);
            case CONSTRUCT -> construct(t, b, owner);
            case STAY -> brake(b);
            case GOTO -> gotoStep(t, b, owner, n);
            default -> formation(t, b, owner, n);
        }
    }

    // =====================================================================
    //  Targeting
    // =====================================================================
    private Player followPlayer(Team t, Player owner) {
        if (t.followUuid != null) {
            Player p = Bukkit.getPlayer(t.followUuid);
            if (p != null) return p;
        }
        return owner;
    }

    private void refreshCache(Team t, Player owner) {
        t.huntCache.clear();
        t.guardCache.clear();
        if (t.mode == Team.Mode.HUNT && owner != null) {
            for (Entity en : owner.getNearbyEntities(60, 30, 60))
                if (en instanceof LivingEntity le && huntable(t, le, owner)) t.huntCache.add(le);
        }
        if (t.mode == Team.Mode.GUARD) {
            Player c = followPlayer(t, owner);
            if (c != null)
                for (Entity en : c.getNearbyEntities(16, 8, 16))
                    if (en instanceof Monster m && m.isValid() && !plugin.teams.isBot(m)) t.guardCache.add(m);
        }
    }

    private boolean huntable(Team t, LivingEntity le, Player owner) {
        if (le == owner || t.friends.contains(le.getUniqueId()) || plugin.teams.isBot(le)) return false;
        if (!le.isValid() || le.isDead()) return false;
        if (le instanceof Player p && (p.getGameMode() == GameMode.SPECTATOR || p.getGameMode() == GameMode.CREATIVE)) return false;
        return switch (t.huntFilter) {
            case "all" -> le instanceof Monster || le instanceof Player;
            case "mobs" -> le instanceof Monster;
            case "players" -> le instanceof Player;
            default -> le.getType().name().equalsIgnoreCase(t.huntFilter);
        };
    }

    private boolean validTarget(Bot b, LivingEntity tg) {
        if (tg == null || !tg.isValid() || tg.isDead() || tg.getWorld() != b.e.getWorld()) return false;
        return !(tg instanceof Player p && (p.getGameMode() == GameMode.SPECTATOR || p.getGameMode() == GameMode.CREATIVE));
    }

    private LivingEntity nearest(List<LivingEntity> list, Bot b) {
        LivingEntity best = null;
        double bd = Double.MAX_VALUE;
        Location bl = b.e.getLocation();
        for (LivingEntity le : list) {
            if (!le.isValid() || le.isDead() || le.getWorld() != bl.getWorld()) continue;
            double d = le.getLocation().distanceSquared(bl);
            if (d < bd) { bd = d; best = le; }
        }
        return best;
    }

    private LivingEntity attackTarget(Team t, Bot b) {
        if (t.attackPlayer != null) {
            Player p = Bukkit.getPlayer(t.attackPlayer);
            return validTarget(b, p) ? p : null;
        }
        if (t.attackTeam != null) {
            LivingEntity best = null;
            double bd = Double.MAX_VALUE;
            Location bl = b.e.getLocation();
            for (Bot o : new ArrayList<>(t.attackTeam.bots)) {
                if (!o.valid() || o.e.getWorld() != bl.getWorld()) continue;
                double d = o.e.getLocation().distanceSquared(bl);
                if (d < bd) { bd = d; best = o.e; }
            }
            return best;
        }
        return null;
    }

    private double hpPct(Bot b) {
        var mh = b.e.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
        double max = mh == null ? 20 : mh.getValue();
        return 100.0 * b.e.getHealth() / Math.max(1, max);
    }

    private boolean retreatSprint(Team t, Bot b) { return t.mode == Team.Mode.RETREAT || b.retreating; }

    private void decide(Team t, Bot b) {
        if (t.retreatHp > 0) {
            double pct = hpPct(b);
            if (pct < t.retreatHp) b.retreating = true;
            else if (pct >= 90) b.retreating = false;
        } else b.retreating = false;
        if (t.mode == Team.Mode.RETREAT || b.retreating) { b.target = null; return; }
        LivingEntity tgt = null;
        switch (t.mode) {
            case ATTACK -> tgt = attackTarget(t, b);
            case HUNT -> tgt = nearest(t.huntCache, b);
            case GUARD -> tgt = nearest(t.guardCache, b);
            default -> { }
        }
        if (tgt == null && t.retaliate && t.mode != Team.Mode.ATTACK && t.mode != Team.Mode.STAY
                && b.retaliateTarget != null && tick < b.retaliateUntil && validTarget(b, b.retaliateTarget))
            tgt = b.retaliateTarget;
        b.target = tgt;
    }

    // =====================================================================
    //  Movement primitives
    // =====================================================================
    private static boolean solid(World w, int x, int y, int z) { return !w.getBlockAt(x, y, z).isPassable(); }

    private void face(LivingEntity e, double dx, double dz) {
        if (Math.abs(dx) < 1e-6 && Math.abs(dz) < 1e-6) return;
        e.setRotation((float) Math.toDegrees(Math.atan2(-dx, dz)), e.getLocation().getPitch());
    }

    private void brake(Bot b) {
        Vector v = b.e.getVelocity();
        double y = b.team.creative ? 0 : v.getY();
        if (Math.abs(v.getX()) + Math.abs(v.getZ()) > 0.002 || (b.team.creative && Math.abs(v.getY()) > 0.002))
            b.e.setVelocity(new Vector(0, y, 0));
    }

    private boolean fly(Bot b, double tx, double ty, double tz, double sp, double stop) {
        LivingEntity e = b.e;
        Location l = e.getLocation();
        double dx = tx - l.getX(), dy = ty - l.getY(), dz = tz - l.getZ();
        double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (d <= stop) { e.setVelocity(new Vector(0, 0, 0)); return true; }
        double s = Math.min(sp * 1.5, d * 0.5);
        e.setVelocity(new Vector(dx / d * s, dy / d * s, dz / d * s));
        face(e, dx, dz);
        return false;
    }

    /** Walk toward a point (hops 1-block steps). Creative bots fly instead. Returns true when arrived. */
    private boolean moveToward(Bot b, double tx, double ty, double tz, double sp, double stop) {
        if (b.team.creative) return fly(b, tx, ty, tz, sp, stop);
        LivingEntity e = b.e;
        Location l = e.getLocation();
        double dx = tx - l.getX(), dz = tz - l.getZ();
        double hd = Math.sqrt(dx * dx + dz * dz);
        Vector v = e.getVelocity();
        b.blockedHigh = false;
        if (hd <= stop) { brake(b); return true; }

        double nx = dx / hd, nz = dz / hd;
        World w = e.getWorld();
        int fx = (int) Math.floor(l.getX() + nx * 0.7), fz = (int) Math.floor(l.getZ() + nz * 0.7), fy = l.getBlockY();
        if (solid(w, fx, fy, fz)) {
            if (!solid(w, fx, fy + 1, fz) && !solid(w, fx, fy + 2, fz)) {
                if (e.isOnGround()) v.setY(0.42);
            } else {
                b.blockedHigh = true;
            }
        }
        if (e.isInWater() && v.getY() < 0.1) v.setY(0.1);
        e.setVelocity(new Vector(nx * sp, v.getY(), nz * sp));
        face(e, nx, nz);
        return false;
    }

    private void trackStuck(Bot b) {
        if (tick % 20 != b.index % 20) return;
        Location l = b.e.getLocation();
        double moved = Math.hypot(l.getX() - b.lastX, l.getZ() - b.lastZ);
        if (moved < 0.4) b.stuck += 20; else b.stuck = 0;
        b.lastX = l.getX();
        b.lastZ = l.getZ();
    }

    /** A place to stand at/near loc (scans downward). */
    public static Location safe(Location l) {
        World w = l.getWorld();
        int x = l.getBlockX(), z = l.getBlockZ();
        int y0 = l.getBlockY() + 3;
        for (int y = y0; y >= y0 - 10; y--) {
            Block bl = w.getBlockAt(x, y, z);
            if (!bl.isPassable() && w.getBlockAt(x, y + 1, z).isPassable() && w.getBlockAt(x, y + 2, z).isPassable())
                return new Location(w, x + 0.5, y + 1, z + 0.5, l.getYaw(), 0);
        }
        return l;
    }

    /** Standable spot next to a block (for teleporting a stuck builder close to its job). */
    private Location standNear(Block blk) {
        World w = blk.getWorld();
        int[][] offs = { { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 }, { 2, 0 }, { -2, 0 }, { 0, 2 }, { 0, -2 } };
        for (int[] o : offs)
            for (int dy = -2; dy <= 2; dy++) {
                int x = blk.getX() + o[0], y = blk.getY() + dy, z = blk.getZ() + o[1];
                if (!w.getBlockAt(x, y - 1, z).isPassable() && w.getBlockAt(x, y, z).isPassable() && w.getBlockAt(x, y + 1, z).isPassable())
                    return new Location(w, x + 0.5, y, z + 0.5);
            }
        return safe(blk.getLocation().add(0.5, 2, 0.5));
    }

    private void teleportTo(Bot b, Location l) {
        b.e.setVelocity(new Vector(0, 0, 0));
        b.e.teleport(b.team.creative ? l : safe(l));
        b.stuck = 0;
    }

    // =====================================================================
    //  Formation
    // =====================================================================
    private void formation(Team t, Bot b, Player owner, int n) {
        if (t.anchor != null && t.anchor.getWorld() != null) {
            formationTo(t, b, t.anchor, t.anchorYaw, retreatSprint(t, b), n);
            return;
        }
        Player p = followPlayer(t, owner);
        if (p == null || p.getWorld() != b.e.getWorld()) { brake(b); return; }
        formationTo(t, b, p.getLocation(), p.getLocation().getYaw(), p.isSprinting() || retreatSprint(t, b), n);
    }

    private void formationTo(Team t, Bot b, Location base, float yaw, boolean sprint, int n) {
        if (base.getWorld() != b.e.getWorld()) { teleportTo(b, t.slot(base, yaw, b.index, n)); return; }
        Location s = t.slot(base, yaw, b.index, n);
        Location l = b.e.getLocation();
        double dx = s.getX() - l.getX(), dz = s.getZ() - l.getZ(), dy = s.getY() - l.getY();
        double hd = Math.sqrt(dx * dx + dz * dz);
        double dist = Math.sqrt(hd * hd + dy * dy);

        if (dist > 50 || b.stuck > 200) { teleportTo(b, s); return; }
        double sp = speed(t) * (sprint ? 1.3 : 1.0);
        if (t.creative) {
            fly(b, s.getX(), s.getY(), s.getZ(), sp, 0.4);
            if (dist < 0.8) b.e.setRotation(yaw, 0f);
            return;
        }
        if (hd > 0.7) {
            moveToward(b, s.getX(), s.getY(), s.getZ(), sp, 0.5);
            assist(b, s.getX(), s.getY(), s.getZ());
            trackStuck(b);
        } else {
            brake(b);
            b.e.setRotation(yaw, 0f);
            b.stuck = 0;
        }
    }

    // =====================================================================
    //  Goto: A* pathfinding to a player or coordinates
    // =====================================================================
    private Location gotoTarget(Team t) {
        if (t.gotoPlayer != null) {
            Player p = Bukkit.getPlayer(t.gotoPlayer);
            return p == null ? null : p.getLocation();
        }
        return t.gotoFixed;
    }

    private void gotoStep(Team t, Bot b, Player owner, int n) {
        Location tgt = gotoTarget(t);
        if (tgt == null || tgt.getWorld() != b.e.getWorld()) { brake(b); return; }
        Location l = b.e.getLocation();
        double dx = tgt.getX() - l.getX(), dz = tgt.getZ() - l.getZ(), dy = tgt.getY() - l.getY();
        double hd = Math.sqrt(dx * dx + dz * dz);
        if (hd < 7 && Math.abs(dy) < 4) {                    // arrived: stand in formation around the target
            b.path = null;
            formationTo(t, b, tgt, tgt.getYaw(), false, n);
            return;
        }
        boolean need = b.path == null || b.pathIdx >= b.path.size() || ++b.pathAge > 240 || b.pathGoal == null
                || Math.abs(b.pathGoal[0] - tgt.getBlockX()) > 3 || Math.abs(b.pathGoal[2] - tgt.getBlockZ()) > 3;
        if (need) {
            if (pathBudget <= 0) { if (b.path == null) { brake(b); return; } }
            else {
                pathBudget--;
                Pathfinder pf = new Pathfinder(b.e.getWorld(), t.gotoAllow);
                b.path = pf.find(l.getBlockX(), l.getBlockY(), l.getBlockZ(), tgt.getBlockX(), tgt.getBlockY(), tgt.getBlockZ(), 2500);
                b.pathIdx = 0;
                b.pathAge = 0;
                b.pathGoal = new int[] { tgt.getBlockX(), tgt.getBlockY(), tgt.getBlockZ() };
                if (b.path.isEmpty()) {
                    if (++b.pathFails == 3)
                        msg(owner, "Bots can't find a path" + (t.gotoAllow ? "." : " (use 'goto <team> <target> allow' to let them dig and build)."));
                    brake(b);
                    return;
                }
                b.pathFails = 0;
            }
        }
        followPath(t, b, owner);
    }

    private void followPath(Team t, Bot b, Player owner) {
        if (b.path == null || b.pathIdx >= b.path.size()) { b.path = null; return; }
        Pathfinder.Step s = b.path.get(b.pathIdx);
        LivingEntity e = b.e;
        World w = e.getWorld();
        Location l = e.getLocation();

        for (int[] br : s.breaks) {                          // 1. dig
            Block bb = w.getBlockAt(br[0], br[1], br[2]);
            if (!bb.getType().isAir() && !bb.isLiquid()) {
                if (b.mineBlock == null || !b.mineBlock.equals(bb)) { b.mineBlock = bb; b.mineProgress = 0; b.mineNeed = needTicks(b, bb); }
                if (digTick(t, b, bb, owner, 2)) b.mineBlock = null;
                return;
            }
        }
        if (s.place != null) {                               // 2. bridge / pillar
            Block pb = w.getBlockAt(s.place[0], s.place[1], s.place[2]);
            if (Project.replaceable(pb)) {
                boolean ownCell = l.getBlockX() == s.place[0] && l.getBlockZ() == s.place[2] && l.getBlockY() == s.place[1];
                if (ownCell) {
                    if (e.isOnGround()) e.setVelocity(new Vector(0, 0.42, 0));
                    else if (e.getVelocity().getY() <= 0.15) placeScaffold(t, b, pb);
                } else if (tick - b.lastBuild >= 3) {
                    placeScaffold(t, b, pb);
                }
                return;
            }
        }
        double tx = s.x + 0.5, tz = s.z + 0.5;               // 3. move
        moveToward(b, tx, s.y, tz, speed(t), 0.2);
        trackStuck(b);
        if (Math.abs(l.getX() - tx) < 0.5 && Math.abs(l.getZ() - tz) < 0.5 && Math.abs(l.getY() - s.y) < 1.2) {
            b.pathIdx++;
            b.stuck = 0;
        }
        if (b.stuck > 100) { b.path = null; b.stuck = 0; b.pathFails++; }
    }

    // =====================================================================
    //  PvP
    // =====================================================================
    public static double weaponDamage(Material m) {
        String n = m.name();
        if (n.endsWith("_SWORD"))
            return n.startsWith("NETHERITE") ? 8 : n.startsWith("DIAMOND") ? 7 : n.startsWith("IRON") ? 6 : n.startsWith("STONE") ? 5 : 4;
        if (n.endsWith("_AXE"))
            return n.startsWith("NETHERITE") ? 10 : (n.startsWith("DIAMOND") || n.startsWith("IRON") || n.startsWith("STONE")) ? 9 : 7;
        if (m == Material.MACE) return 6;
        if (m == Material.TRIDENT) return 9;
        if (n.endsWith("_PICKAXE")) return n.startsWith("NETHERITE") ? 6 : n.startsWith("DIAMOND") ? 5 : 4;
        if (n.endsWith("_SHOVEL")) return 4;
        return 1;
    }

    private static int cooldownFor(Material m) {
        String n = m.name();
        if (n.endsWith("_AXE")) return 20;
        if (n.endsWith("_SWORD")) return 12;
        if (m == Material.MACE) return 25;
        return 10;
    }

    private Material hand(LivingEntity e) {
        EntityEquipment eq = e.getEquipment();
        return eq == null ? Material.AIR : eq.getItemInMainHand().getType();
    }

    private Team.PvpStyle style(Team t, Bot b) {
        if (t.style != Team.PvpStyle.AUTO) return t.style;
        Material h = hand(b.e);
        if (h == Material.MACE) return Team.PvpStyle.MACE;
        if (h.name().endsWith("_AXE")) return Team.PvpStyle.AXE;
        if (h == Material.BOW || h == Material.CROSSBOW) return Team.PvpStyle.BOW;
        EntityEquipment eq = b.e.getEquipment();
        if (eq != null && eq.getChestplate() != null && eq.getChestplate().getType() == Material.ELYTRA) return Team.PvpStyle.ELYTRA;
        return Team.PvpStyle.SWORD;
    }

    private void endAir(Team t, Bot b) {
        b.airState = 0;
        b.airTicks = 0;
        b.e.setGliding(false);
        b.e.setGravity(!t.creative);
        b.e.setFallDistance(0f);
    }

    private void pvp(Team t, Bot b) {
        LivingEntity tg = b.target;
        if (!validTarget(b, tg)) { b.target = null; return; }
        Team.PvpStyle st = style(t, b);
        if (b.airState != 0 && st != Team.PvpStyle.MACE && st != Team.PvpStyle.ELYTRA) endAir(t, b);
        switch (st) {
            case MACE -> mace(t, b);
            case ELYTRA -> elytra(t, b);
            case BOW -> bow(t, b);
            default -> melee(t, b);
        }
    }

    private void strafe(Team t, Bot b, double nx, double nz, double d, double dy) {
        LivingEntity e = b.e;
        double sk = t.skill, sp = speed(t);
        if (--b.strafeTicks <= 0) {
            b.strafeTicks = 12 + rnd.nextInt((int) Math.max(8, 34 - sk * 3));
            b.strafeDir = rnd.nextBoolean() ? 1 : -1;
        }
        double fwd = d < 1.8 ? -0.05 : 0.04;
        Vector v = e.getVelocity();
        double y = v.getY();
        if (t.creative) y = Math.max(-0.3, Math.min(0.3, dy * 0.15));
        else if (e.isOnGround() && rnd.nextDouble() < 0.01 + sk * 0.004) y = 0.42;
        e.setVelocity(new Vector(-nz * b.strafeDir * sp * 0.8 + nx * fwd, y, nx * b.strafeDir * sp * 0.8 + nz * fwd));
        face(e, nx, nz);
    }

    private void melee(Team t, Bot b) {
        LivingEntity e = b.e, tg = b.target;
        Location el = e.getLocation(), tl = tg.getLocation();
        double dx = tl.getX() - el.getX(), dz = tl.getZ() - el.getZ(), dy = tl.getY() - el.getY();
        double hd = Math.sqrt(dx * dx + dz * dz) + 1e-6;
        double d = Math.sqrt(hd * hd + dy * dy);
        double nx = dx / hd, nz = dz / hd;
        double sk = t.skill;
        double reach = 2.6 + sk * 0.06;
        b.atkCool--;

        if (d > reach + 0.3) {
            moveToward(b, tl.getX(), tl.getY(), tl.getZ(), speed(t) * 1.3, reach - 0.3);
            trackStuck(b);
        } else {
            strafe(t, b, nx, nz, d, dy);
        }
        assist(b, tl.getX(), tl.getY(), tl.getZ());

        if (d <= reach && b.atkCool <= 0 && e.hasLineOfSight(tg)) {
            Material h = hand(e);
            double dmg = weaponDamage(h) * t.damageMult;
            e.swingMainHand();
            if (rnd.nextDouble() <= 0.45 + sk * 0.055) {
                if (sk >= 6 && !t.creative && !e.isOnGround() && e.getVelocity().getY() < 0) {
                    dmg *= 1.5;
                    tg.getWorld().spawnParticle(Particle.CRIT, tg.getLocation().add(0, 1, 0), 12, 0.3, 0.5, 0.3, 0.1);
                }
                tg.damage(dmg, e);
            }
            b.atkCool = (int) Math.max(4, cooldownFor(h) * (1.5 - sk * 0.05));
        }
    }

    private void mace(Team t, Bot b) {
        LivingEntity e = b.e, tg = b.target;
        Location el = e.getLocation(), tl = tg.getLocation();
        double dx = tl.getX() - el.getX(), dz = tl.getZ() - el.getZ(), dy = tl.getY() - el.getY();
        double hd = Math.sqrt(dx * dx + dz * dz) + 1e-6;
        double d = Math.sqrt(hd * hd + dy * dy);
        double nx = dx / hd, nz = dz / hd;
        double sk = t.skill;
        b.atkCool--;

        if (b.airState == 0) {
            if (d > 9) {
                moveToward(b, tl.getX(), tl.getY(), tl.getZ(), speed(t) * 1.3, 4);
                assist(b, tl.getX(), tl.getY(), tl.getZ());
                trackStuck(b);
                return;
            }
            if ((e.isOnGround() || t.creative) && b.atkCool <= 0) {                 // launch
                e.setGravity(true);
                e.setVelocity(new Vector(nx * 0.12, 1.0, nz * 0.12));
                b.airState = 1; b.airTicks = 0; b.apexY = el.getY();
                return;
            }
            strafe(t, b, nx, nz, d, dy);
            return;
        }
        b.airTicks++;
        if (el.getY() > b.apexY) b.apexY = el.getY();
        Vector v = e.getVelocity();
        if (b.airState == 1) {                                                       // rising, steer over target
            double steer = Math.min(0.3, hd * 0.1) * (0.6 + sk * 0.04);
            e.setVelocity(new Vector(nx * steer, v.getY(), nz * steer));
            if (v.getY() <= 0.02 || b.airTicks > 30) b.airState = 2;
        } else {                                                                     // dive
            Vector dir = new Vector(dx, dy + 0.5, dz).normalize().multiply(0.95);
            e.setVelocity(dir);
            face(e, nx, nz);
            if (d <= 2.6 || e.isOnGround() || b.airTicks > 90) {
                double fall = Math.max(0, b.apexY - tl.getY());
                double dmg = 6 + (fall <= 3 ? 4 * fall : fall <= 8 ? 12 + 2 * (fall - 3) : 22 + (fall - 8));
                if (d <= 3.5 && rnd.nextDouble() <= 0.5 + sk * 0.05) {
                    tg.damage(Math.min(40, dmg) * t.damageMult, e);
                    tg.getWorld().spawnParticle(Particle.CRIT, tg.getLocation().add(0, 1, 0), 30, 0.5, 0.5, 0.5, 0.2);
                    tg.getWorld().playSound(tg.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 0.5f, 1.4f);
                }
                e.swingMainHand();
                b.airState = 0;
                b.atkCool = (int) (60 - sk * 3);
                e.setVelocity(new Vector(0, 0, 0));
            }
        }
    }

    private void elytra(Team t, Bot b) {
        LivingEntity e = b.e, tg = b.target;
        Location el = e.getLocation(), tl = tg.getLocation();
        double dx = tl.getX() - el.getX(), dz = tl.getZ() - el.getZ(), dy = tl.getY() - el.getY();
        double hd = Math.sqrt(dx * dx + dz * dz) + 1e-6;
        double d = Math.sqrt(hd * hd + dy * dy);
        double sk = t.skill;
        b.atkCool--;

        if (b.airState == 0) {
            e.setGravity(false);
            e.setGliding(true);
            e.setVelocity(new Vector(0, 0.9, 0));
            b.airState = 1; b.airTicks = 0;
            return;
        }
        b.airTicks++;
        Vector vel;
        if (b.airState == 1) {                                                       // climb / circle
            Vector goal = new Vector(dx, tl.getY() + 9 - el.getY(), dz);
            vel = goal.clone().normalize().multiply(0.85);
            if (b.atkCool <= 0 && hd < 18 && el.getY() > tl.getY() + 4) b.airState = 2;
        } else {                                                                     // dive pass
            vel = new Vector(dx, dy + 1.0, dz).normalize().multiply(1.1);
            if (d <= 2.8) {
                double dmg = weaponDamage(hand(e)) + 3 + sk * 0.6;
                if (rnd.nextDouble() <= 0.5 + sk * 0.05) tg.damage(dmg * t.damageMult, e);
                e.swingMainHand();
                b.airState = 1;
                b.atkCool = (int) (50 - sk * 3);
                vel = new Vector(0, 1.0, 0);
            }
        }
        e.setVelocity(vel);
        double len = vel.length() + 1e-6;
        e.setRotation((float) Math.toDegrees(Math.atan2(-vel.getX(), vel.getZ())), (float) -Math.toDegrees(Math.asin(vel.getY() / len)));
        if (b.airTicks > 1200) endAir(t, b);
    }

    private void bow(Team t, Bot b) {
        LivingEntity e = b.e, tg = b.target;
        Location el = e.getLocation(), tl = tg.getLocation();
        double dx = tl.getX() - el.getX(), dz = tl.getZ() - el.getZ(), dy = tl.getY() - el.getY();
        double hd = Math.sqrt(dx * dx + dz * dz) + 1e-6;
        double d = Math.sqrt(hd * hd + dy * dy);
        double nx = dx / hd, nz = dz / hd;
        double sk = t.skill;
        b.atkCool--;

        if (d > 18) { moveToward(b, tl.getX(), tl.getY(), tl.getZ(), speed(t), 14); trackStuck(b); }
        else if (d < 6) {                                                            // back away
            Vector v = e.getVelocity();
            e.setVelocity(new Vector(-nx * speed(t), v.getY(), -nz * speed(t)));
            face(e, nx, nz);
        } else strafe(t, b, nx, nz, d, dy);

        if (d <= 30 && b.atkCool <= 0 && e.hasLineOfSight(tg)) {
            Location eye = e.getEyeLocation();
            Vector aim = tg.getEyeLocation().toVector().subtract(eye.toVector());
            double dist = aim.length();
            aim.add(tg.getVelocity().multiply(dist / 2.0));
            aim.add(new Vector(0, dist * 0.02, 0));
            double spread = (11 - sk) * 0.02;
            aim.normalize().add(new Vector((rnd.nextDouble() - 0.5) * spread, (rnd.nextDouble() - 0.5) * spread,
                    (rnd.nextDouble() - 0.5) * spread)).normalize().multiply(2.4);
            e.swingMainHand();
            Arrow a = e.launchProjectile(Arrow.class, aim);
            a.setDamage(2.0 * t.damageMult);
            a.setPickupStatus(Arrow.PickupStatus.DISALLOWED);
            b.atkCool = (int) Math.max(8, 32 - sk * 2.2);
        }
    }

    // =====================================================================
    //  Scaffolding: pillar up and bridge gaps
    // =====================================================================
    private void placeScaffold(Team t, Bot b, Block blk) {
        Team.track(t.scaffoldRecord(), blk);
        blk.setType(t.buildMat);
        blk.getWorld().playSound(blk.getLocation().add(0.5, 0.5, 0.5),
                t.buildMat.createBlockData().getSoundGroup().getPlaceSound(), 0.8f, 1f);
        b.e.swingMainHand();
        b.lastBuild = tick;
    }

    private void assist(Bot b, double tx, double ty, double tz) {
        Team t = b.team;
        if (!t.scaffold || t.creative || tick - b.lastBuild < 3) return;
        LivingEntity e = b.e;
        Location l = e.getLocation();
        World w = e.getWorld();
        double dx = tx - l.getX(), dz = tz - l.getZ(), dy = ty - l.getY();
        double hd = Math.sqrt(dx * dx + dz * dz);
        int fx = l.getBlockX(), fy = l.getBlockY(), fz = l.getBlockZ();

        boolean up = (dy > 1.6 && dy < 40 && hd < 4) || b.blockedHigh;
        if (up) {
            if (e.isOnGround()) {
                Vector v = e.getVelocity();
                e.setVelocity(new Vector(v.getX(), 0.42, v.getZ()));
            } else if (e.getVelocity().getY() <= 0.15) {
                Block below = w.getBlockAt(fx, fy - 1, fz);
                if (Project.replaceable(below)) placeScaffold(t, b, below);
            }
            return;
        }
        if (hd > 1.5 && Math.abs(dy) < 1.5 && e.isOnGround()) {
            int sx = (int) Math.round(dx / hd), sz = (int) Math.round(dz / hd);
            if (sx == 0 && sz == 0) return;
            Block ahead = w.getBlockAt(fx + sx, fy, fz + sz);
            Block aheadBelow = ahead.getRelative(0, -1, 0);
            if (Project.replaceable(ahead) && Project.replaceable(aheadBelow)
                    && Project.replaceable(aheadBelow.getRelative(0, -1, 0))) placeScaffold(t, b, aheadBelow);
        }
    }

    // =====================================================================
    //  Digging: mine / gather / goto-allow
    // =====================================================================
    private static double toolSpeed(Material m) {
        String n = m.name();
        return n.startsWith("NETHERITE") ? 9 : n.startsWith("DIAMOND") ? 8 : n.startsWith("IRON") ? 6
                : n.startsWith("STONE") ? 4 : n.startsWith("GOLDEN") ? 12 : n.startsWith("WOODEN") ? 2 : 1;
    }

    private int needTicks(Bot b, Block blk) {
        if (b.team.creative) return 1;
        EntityEquipment eq = b.e.getEquipment();
        ItemStack tool = eq != null ? eq.getItemInMainHand() : new ItemStack(Material.AIR);
        float h = blk.getType().getHardness();
        if (blk.isPreferredTool(tool)) return Math.min(400, Math.max(2, (int) Math.ceil(h * 30 / toolSpeed(tool.getType()))));
        return Math.min(400, Math.max(2, (int) Math.ceil(h * 100)));
    }

    /** One tick of digging a block. Returns true when the block is gone. kind: 0 mine, 1 gather, 2 discard. */
    private boolean digTick(Team t, Bot b, Block blk, Player owner, int kind) {
        LivingEntity e = b.e;
        Location c = blk.getLocation().add(0.5, 0.5, 0.5);
        Location eye = e.getLocation().add(0, 1, 0);
        if (eye.getWorld() != c.getWorld()) return true;
        if (eye.distanceSquared(c) > 19.5) {
            if (t.creative) fly(b, c.getX(), c.getY() + 2, c.getZ(), speed(t), 1.0);
            else {
                moveToward(b, c.getX(), c.getY(), c.getZ(), speed(t), 1.5);
                assist(b, c.getX(), c.getY(), c.getZ());
            }
            trackStuck(b);
            return false;
        }
        brake(b);
        face(e, c.getX() - eye.getX(), c.getZ() - eye.getZ());
        b.mineProgress++;
        if (b.mineProgress % 5 == 0) e.swingMainHand();
        if (b.mineProgress >= b.mineNeed) {
            breakBlock(t, b, blk, owner, kind);
            return true;
        }
        return false;
    }

    private void breakBlock(Team t, Bot b, Block blk, Player owner, int kind) {
        EntityEquipment eq = b.e.getEquipment();
        ItemStack tool = eq != null ? eq.getItemInMainHand() : new ItemStack(Material.AIR);
        Collection<ItemStack> drops = kind == 0 ? blk.getDrops(tool, b.e) : List.of();
        blk.getWorld().playEffect(blk.getLocation(), Effect.STEP_SOUND, blk.getBlockData());
        blk.setType(Material.AIR);
        if (kind == 1) {
            t.gatherAcc += t.gatherRatio;
            int whole = (int) t.gatherAcc;
            t.gatherAcc -= whole;
            if (whole > 0 && t.gatherMat != null) { t.addStock(t.gatherMat, whole); t.gatherLeft -= whole; }
            return;
        }
        for (ItemStack s : drops) {
            Material m = s.getType();
            if (t.mineToStock && m.isBlock()) t.addStock(m, s.getAmount());
            else if (owner != null) {
                for (ItemStack left : owner.getInventory().addItem(s).values())
                    owner.getWorld().dropItemNaturally(owner.getLocation(), left);
            } else blk.getWorld().dropItemNaturally(blk.getLocation(), s);
        }
    }

    private void mineLoop(Team t, Bot b, Player owner, Area area, int kind) {
        if (b.mineBlock == null) {
            if (--b.pickCd > 0) { brake(b); return; }
            b.pickCd = 5;
            Block nb = area.next();
            if (nb == null) {
                brake(b);
                if (area.done && area.claimed.isEmpty()) finishArea(t, owner, kind);
                return;
            }
            b.mineBlock = nb;
            b.mineProgress = 0;
            b.mineNeed = needTicks(b, nb);
            b.stuck = 0;
            b.navCd = 0;
        }
        Block mb = b.mineBlock;
        if (mb.getType().isAir() || mb.getWorld() != b.e.getWorld()) { area.release(mb); b.mineBlock = null; return; }
        if (digTick(t, b, mb, owner, kind)) { area.release(mb); b.mineBlock = null; return; }
        if (b.stuck > 200) {
            if (++b.navCd > 2) { area.skip(mb); b.mineBlock = null; b.navCd = 0; }
            else teleportTo(b, standNear(mb));
            b.stuck = 0;
        }
    }

    private void finishArea(Team t, Player owner, int kind) {
        if (kind == 0) {
            if (t.mode == Team.Mode.MINE) { t.setMode(Team.Mode.FOLLOW); msg(owner, "§aMining finished for '" + t.name + "'."); }
        } else if (t.gatherLeft > 0 && t.gatherMat != null) {
            t.gatherFailMat = t.gatherMat;
            msg(owner, "§cCan't find enough " + Project.pretty(t.gatherMat) + " nearby. Deposit some or move to a new area.");
            boolean wasMode = t.mode == Team.Mode.GATHER;
            t.gather = null;
            if (wasMode) t.setMode(Team.Mode.FOLLOW);
        }
    }

    private void gatherStep(Team t, Bot b, Player owner) {
        if (t.gather == null || t.gatherMat == null || t.gatherLeft <= 0) {
            if (b.gathering) { b.gathering = false; b.mineBlock = null; }
            if (t.mode == Team.Mode.GATHER) {
                if (t.gatherMat != null && t.gatherLeft <= 0) msg(owner, "§aGathering finished: " + Project.pretty(t.gatherMat) + " added to the stock.");
                t.setMode(Team.Mode.FOLLOW);
            }
            brake(b);
            return;
        }
        mineLoop(t, b, owner, t.gather, 1);
    }

    // =====================================================================
    //  Construction with a queue and request sign
    // =====================================================================
    private void standInLine(Team t, Bot b, Player owner) {
        int i = Math.max(0, t.waiting.indexOf(b));
        double bx, by, bz, dx, dz;
        if (t.depot != null && t.depot.getWorld() == b.e.getWorld()) {
            bx = t.depot.getX(); by = t.depot.getY(); bz = t.depot.getZ(); dx = t.depotDx; dz = t.depotDz;
        } else {
            if (owner == null || owner.getWorld() != b.e.getWorld()) return;
            double yaw = Math.toRadians(owner.getLocation().getYaw());
            bx = owner.getLocation().getX(); by = owner.getLocation().getY(); bz = owner.getLocation().getZ();
            dx = Math.sin(yaw); dz = -Math.cos(yaw);
        }
        double px = bx + dx * (i + 1) * 1.1, pz = bz + dz * (i + 1) * 1.1;
        if (moveToward(b, px, by, pz, speed(t), 0.5)) face(b.e, bx - px, bz - pz);
        assist(b, px, by, pz);
        trackStuck(b);
        if (b.stuck > 300) teleportTo(b, new Location(b.e.getWorld(), px, by, pz));
    }

    private String titleCase(Material m) {
        StringBuilder sb = new StringBuilder();
        for (String w : m.name().toLowerCase().split("_")) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return sb.toString();
    }

    /** Place/update the "Can I get <block>?" sign near the depot (or owner). */
    private void updateSign(Team t, Player owner, Project pr) {
        if (!t.signs || owner == null) return;
        Map<Material, Integer> miss = pr.missing(t);
        if (miss.isEmpty()) { t.removeSign(); return; }
        Map.Entry<Material, Integer> first = miss.entrySet().iterator().next();
        Block blk = null;
        if (t.signLoc != null && t.signLoc.getWorld() != null && t.signLoc.getBlock().getState() instanceof Sign) blk = t.signLoc.getBlock();
        else {
            Location base;
            if (t.depot != null && t.depot.getWorld() != null) base = t.depot.clone();
            else {
                double yaw = Math.toRadians(owner.getLocation().getYaw());
                base = owner.getLocation().add(-Math.sin(yaw) * 2, 0, Math.cos(yaw) * 2);
            }
            Block cand = safe(base).getBlock();
            if (!cand.getType().isAir()) return;
            cand.setType(Material.OAK_SIGN);
            BlockData d = cand.getBlockData();
            if (d instanceof Rotatable r) { r.setRotation(owner.getFacing().getOppositeFace()); cand.setBlockData(r); }
            blk = cand;
            t.signLoc = cand.getLocation();
        }
        if (blk.getState() instanceof Sign sg) {
            SignSide side = sg.getSide(Side.FRONT);
            String nm = titleCase(first.getKey());
            side.setLine(0, "Can I get");
            side.setLine(1, nm.length() > 15 ? nm.substring(0, 15) : nm);
            side.setLine(2, "x" + first.getValue());
            side.setLine(3, "please?");
            sg.getPersistentDataContainer().set(plugin.keyReq, PersistentDataType.STRING, t.owner + ":" + t.name);
            sg.setWaxed(true);
            sg.update();
        }
    }

    // =====================================================================
    //  Status board sign (/sbot board)
    // =====================================================================
    private static String trunc(String s, int n) { return s.length() > n ? s.substring(0, n) : s; }

    public void placeBoard(Player p, Team t) {
        t.removeBoard();
        double yaw = Math.toRadians(p.getLocation().getYaw());
        Block cand = safe(p.getLocation().add(-Math.sin(yaw) * 2, 0, Math.cos(yaw) * 2)).getBlock();
        if (!cand.getType().isAir()) { msg(p, "§cNo free spot for the board here."); return; }
        cand.setType(Material.OAK_SIGN);
        BlockData d = cand.getBlockData();
        if (d instanceof Rotatable r) { r.setRotation(p.getFacing().getOppositeFace()); cand.setBlockData(r); }
        if (cand.getState() instanceof Sign sg) {
            sg.getPersistentDataContainer().set(plugin.keyBoard, PersistentDataType.STRING, t.owner + ":" + t.name);
            sg.setWaxed(true);
            sg.update();
        }
        t.boardLoc = cand.getLocation();
        t.lastBoardTick = -1000;
        updateBoard(t);
    }

    private void updateBoard(Team t) {
        if (t.boardLoc == null || t.boardLoc.getWorld() == null || tick - t.lastBoardTick < 100) return;
        t.lastBoardTick = tick;
        Block b = t.boardLoc.getBlock();
        if (!(b.getState() instanceof Sign sg)) { t.boardLoc = null; return; }
        String l2 = "Idle", l3 = "";
        Project pr = t.project;
        if (pr != null) {
            int pct = (int) (100.0 * (pr.total() - pr.remaining) / Math.max(1, pr.total()));
            l2 = "Build " + pct + "%";
            Map<Material, Integer> miss = pr.missing(t);
            l3 = miss.isEmpty() ? "All good" : "Need " + trunc(titleCase(miss.keySet().iterator().next()), 10);
        } else if (t.mode == Team.Mode.GATHER && t.gatherMat != null) l2 = "Gather " + (int) Math.max(0, t.gatherLeft);
        else if (t.mode == Team.Mode.MINE) l2 = "Mining";
        else if (!t.fastQueue.isEmpty()) l2 = "Pasting...";
        SignSide side = sg.getSide(Side.FRONT);
        side.setLine(0, "[SBot] " + trunc(t.name, 8));
        side.setLine(1, t.mode.name().toLowerCase() + " x" + t.bots.size());
        side.setLine(2, l2);
        side.setLine(3, l3);
        sg.update();
    }

    private void construct(Team t, Bot b, Player owner) {
        Project pr = t.project;
        if (pr == null) return;
        LivingEntity e = b.e;

        if (b.cur < 0) {
            boolean waiting = t.waiting.contains(b);
            if (--b.pickCd > 0) { if (waiting) standInLine(t, b, owner); else brake(b); return; }
            b.pickCd = t.creative ? 2 : 10;
            if (waiting && t.waiting.get(0) != b) { standInLine(t, b, owner); return; }

            Project.Pick pick = pr.next(t);
            switch (pick.kind()) {
                case GOT -> { b.cur = pick.index(); t.waiting.remove(b); b.stuck = 0; b.navCd = 0; }
                case NEEDS -> {
                    Map<Material, Integer> miss = pr.missing(t);
                    if (t.autoGather && owner != null && !miss.isEmpty()) {
                        Material need = miss.keySet().iterator().next();
                        if (need != t.gatherFailMat) {
                            if (t.gather == null || t.gatherMat != need || t.gather.done) {
                                String err = Gather.start(owner, t, need, miss.get(need));
                                if (err != null) { t.gatherFailMat = need; msg(owner, "§c" + err); }
                            }
                            if (t.gather != null) { b.gathering = true; t.waiting.remove(b); return; }
                        }
                    }
                    if (!waiting) t.waiting.add(b);
                    if (owner != null && tick - t.lastMissingMsg > 600) {
                        t.lastMissingMsg = tick;
                        msg(owner, "§e'" + t.name + "' needs: " + pr.missingReport(t) + " §7-> /sbot deposit " + t.name + " all");
                    }
                    if (tick - t.lastSignTick > 100) { t.lastSignTick = tick; updateSign(t, owner, pr); }
                    standInLine(t, b, owner);
                    return;
                }
                case BUSY -> { t.waiting.remove(b); brake(b); return; }
                case DONE -> {
                    t.waiting.remove(b);
                    if (t.project == pr && t.mode == Team.Mode.CONSTRUCT) {
                        t.setMode(Team.Mode.FOLLOW);
                        msg(owner, "§aBuild '" + pr.name + "' finished! Undo with /sbot undo " + t.name);
                    }
                    return;
                }
            }
            if (b.cur < 0) return;
            if (tick - t.lastSignTick > 100 && t.signLoc != null) { t.lastSignTick = tick; updateSign(t, owner, pr); }
        }

        int x = pr.px[b.cur], y = pr.py[b.cur], z = pr.pz[b.cur];
        Block blk = pr.block(b.cur);
        BlockData data = pr.data[b.cur];
        boolean carve = data.getMaterial().isAir();
        if (!carve && !Project.replaceable(blk)) {
            pr.release(b.cur, t);
            pr.markDone(b.cur);
            b.cur = -1;
            return;
        }
        if (carve && blk.getType().isAir()) { pr.markDone(b.cur); b.cur = -1; return; }

        Location c = new Location(blk.getWorld(), x + 0.5, y + 0.5, z + 0.5);
        Location eye = e.getLocation().add(0, 1, 0);
        if (eye.getWorld() != c.getWorld()) { pr.release(b.cur, t); b.cur = -1; return; }

        if (t.creative) {
            if (eye.distanceSquared(c) > 30) { fly(b, c.getX(), c.getY() + 3, c.getZ(), speed(t) * 2, 1.0); return; }
            brake(b);
        } else {
            if (eye.distanceSquared(c) > 16) {
                moveToward(b, c.getX(), c.getY(), c.getZ(), speed(t), 1.5);
                assist(b, c.getX(), c.getY(), c.getZ());
                trackStuck(b);
                if (b.stuck > 60) { teleportTo(b, standNear(blk)); b.navCd++; }
                if (b.navCd > 4) { pr.release(b.cur, t); b.cur = -1; b.navCd = 0; }
                return;
            }
            Location bl = e.getLocation();                       // don't stand in the target cell
            if (bl.getBlockX() == x && bl.getBlockZ() == z && (bl.getBlockY() == y || bl.getBlockY() + 1 == y)) {
                Vector v = e.getVelocity();
                e.setVelocity(new Vector(0.2, v.getY(), 0.2));
                return;
            }
            Collection<Entity> ents = blk.getWorld().getNearbyEntities(BoundingBox.of(blk),
                    en -> en instanceof LivingEntity && en != e);
            if (!ents.isEmpty()) {
                if (++b.stuck > 200) { pr.release(b.cur, t); b.cur = -1; b.stuck = 0; }
                return;
            }
            brake(b);
        }
        face(e, c.getX() - eye.getX(), c.getZ() - eye.getZ());
        if (--b.placeCd > 0) return;
        b.placeCd = t.creative ? 1 : 4;

        Team.track(pr.record, blk);
        blk.setBlockData(data, false);
        if (!carve) blk.getWorld().playSound(c, data.getSoundGroup().getPlaceSound(), 0.8f, 1f);
        e.swingMainHand();
        pr.markDone(b.cur);
        b.cur = -1;
    }

    // =====================================================================
    //  Shared actions (commands + horn)
    // =====================================================================
    public void rally(Team t, Player p) {
        List<Bot> list = new ArrayList<>(t.bots);
        for (int i = 0; i < list.size(); i++) {
            Bot b = list.get(i);
            if (b.valid()) teleportTo(b, t.slot(p.getLocation(), p.getLocation().getYaw(), i, list.size()));
        }
    }

    public void hold(Team t, Player p) {
        t.setMode(Team.Mode.FOLLOW);
        t.anchor = p.getLocation().clone();
        t.anchorYaw = p.getLocation().getYaw();
    }

    public void setCreative(Team t, boolean on) {
        t.creative = on;
        for (Bot b : t.bots) if (b.valid() && b.airState == 0) b.e.setGravity(!on);
    }

    public int cleanup(Team t) {
        int n = 0;
        if (t.mode == Team.Mode.CONSTRUCT) t.setMode(Team.Mode.FOLLOW);
        t.fastQueue.clear();
        while (!t.history.isEmpty()) n += t.queueUndo(t.history.poll());
        t.scaffoldRec = null;
        t.placed.clear();
        return n;
    }

    public int undo(Team t) {
        Team.Record r = t.history.poll();
        if (r == null) return -1;
        if (r == t.scaffoldRec) t.scaffoldRec = null;
        if (t.project != null && t.project.record == r) t.setMode(Team.Mode.FOLLOW);
        t.fastQueue.clear();
        return t.queueUndo(r);
    }

    public void runHorn(Team t, Player p, Team.HornCfg cfg) {
        String arg = cfg.arg() == null ? "" : cfg.arg();
        switch (cfg.type()) {
            case FOLLOW -> { t.anchor = null; t.followUuid = null; t.setMode(Team.Mode.FOLLOW); }
            case STAY -> t.setMode(Team.Mode.STAY);
            case HUNT -> t.setMode(Team.Mode.HUNT);
            case GUARD -> t.setMode(Team.Mode.GUARD);
            case HOLD -> hold(t, p);
            case RALLY -> rally(t, p);
            case CIRCLE -> t.formation = Team.Formation.CIRCLE;
            case CYCLE -> t.formation = t.formation.next();
            case INVIS -> { t.invisible = !t.invisible; plugin.factory.applyLookAll(t); }
            case PORTAL -> { if (t.bots.size() < plugin.getConfig().getInt("max-bots-per-team", 300) - 20) plugin.factory.startPortal(p, t, 20, 20); }
            case BUILD -> plugin.builder.buildFromText(p, t, arg);
            case REBUILD -> plugin.builder.rebuild(p, t, arg, -1);
            case CLEANUP -> msg(p, "Cleanup: " + cleanup(t) + " blocks restoring.");
            case UNDO -> { int n = undo(t); msg(p, n < 0 ? "Nothing to undo." : "Undo: " + n + " blocks restoring."); }
            case CREATIVE -> { setCreative(t, !t.creative); msg(p, "Creative " + (t.creative ? "on" : "off")); }
            case RETREAT -> t.setMode(Team.Mode.RETREAT);
            case STYLE -> { try { t.style = Team.PvpStyle.valueOf(arg.toUpperCase()); } catch (IllegalArgumentException ignored) { } }
            default -> { }
        }
    }
}
