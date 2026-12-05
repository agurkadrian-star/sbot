package dk.sbot;

import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.Random;

/** Turns text / saved blueprints into projects placed in front of the player. */
public class Builder {
    private final SBotPlugin plugin;

    public Builder(SBotPlugin plugin) { this.plugin = plugin; }

    private void msg(Player p, String s) { if (p != null && p.isOnline()) p.sendMessage("§e[SBot] §f" + s); }

    public void buildFromText(Player p, Team t, String text) {
        String desc = text.trim();
        if (Planner.enabled(plugin)) {
            msg(p, "Designing \"" + desc + "\" with the AI builder... (this can take up to a minute)");
            Planner.plan(plugin, desc, t.palette,
                    bp -> { if (p.isOnline()) startBuild(p, t, bp, true, -1); },
                    err -> {
                        msg(p, "§cAI builder failed (" + err + "). Using the built-in generator instead.");
                        if (p.isOnline()) startBuild(p, t, Gen.generate(desc, t.palette, new Random()), true, -1);
                    });
        } else {
            startBuild(p, t, Gen.generate(desc, t.palette, new Random()), true, -1);
        }
    }

    public void rebuild(Player p, Team t, String name, int rot) {
        Blueprint bp = plugin.builds.load(name);
        if (bp == null) { msg(p, "§cNo saved build called '" + name + "'. See /sbot builds"); return; }
        startBuild(p, t, bp, false, rot);
    }

    /** rotOverride: -1 = turn the entrance toward the player, 0..3 = fixed quarter turns. */
    public void startBuild(Player p, Team t, Blueprint bp, boolean save, int rotOverride) {
        int max = plugin.getConfig().getInt("max-build-blocks", 60000);
        if (bp.size() > max) { msg(p, "§cThat build is too big (" + bp.size() + " blocks, max " + max + ")."); return; }
        String name = save ? plugin.builds.save(bp, false) : bp.name;

        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (Blueprint.Entry e : bp.map.values()) {
            minX = Math.min(minX, e.x()); maxX = Math.max(maxX, e.x());
            minZ = Math.min(minZ, e.z()); maxZ = Math.max(maxZ, e.z());
        }
        int half = Math.max(maxX - minX, maxZ - minZ) / 2;
        Location l = p.getLocation();
        double yaw = Math.toRadians(l.getYaw());
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);
        double dist = half + 5;
        int ox = (int) Math.floor(l.getX() + fx * dist), oz = (int) Math.floor(l.getZ() + fz * dist), oy = l.getBlockY();
        int rot = rotOverride >= 0 ? rotOverride % 4 : (Math.abs(fz) >= Math.abs(fx) ? (fz > 0 ? 0 : 2) : (fx > 0 ? 3 : 1));

        Team.Record rec = new Team.Record(name);
        t.history.push(rec);
        Project pr = new Project(name, p.getWorld(), bp, rot, ox, oy, oz, rec);
        t.lastBuildName = name;
        t.gatherFailMat = null;

        if (t.fast) {
            t.setMode(Team.Mode.FOLLOW);
            t.fastWorld = p.getWorld();
            for (int i = 0; i < pr.total(); i++) {
                var blk = pr.block(i);
                if (pr.data[i].getMaterial().isAir() && blk.getType().isAir()) continue;
                Team.track(rec, blk);
                t.fastQueue.add(new Team.Placement(pr.px[i], pr.py[i], pr.pz[i], pr.data[i]));
            }
            msg(p, "§aInstant build '" + name + "' started (" + t.fastQueue.size() + " blocks"
                    + (FastBuild.worldEditPresent() ? ", via WorldEdit" : "") + "). Undo with /sbot undo " + t.name);
            return;
        }

        t.setMode(Team.Mode.CONSTRUCT);
        t.project = pr;
        msg(p, "§aBuilding '" + name + "' (" + pr.total() + " blocks) in front of you"
                + (t.creative ? " in creative mode." : "."));
        String missing = pr.missingReport(t);
        if (!missing.isEmpty()) {
            msg(p, "Materials needed: " + missing);
            msg(p, "Give them with /sbot deposit " + t.name + " all, /sbot gather " + t.name + " <block>, /sbot autogather "
                    + t.name + " on, or /sbot creative " + t.name + " on");
        }
    }
}
