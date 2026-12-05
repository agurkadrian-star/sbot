package dk.sbot;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Spawns bots, applies gear/stats/looks and runs portal jobs. */
public class BotFactory {
    private final SBotPlugin plugin;

    private static class Job {
        World w;
        double cx, cy, cz, rx, rz, yaw;
        Team team;
        int left, age;
        double perTick, acc;
    }

    private final List<Job> jobs = new ArrayList<>();

    public BotFactory(SBotPlugin plugin) { this.plugin = plugin; }

    public Bot spawn(Team t, Location loc) {
        try {
            Entity ent = loc.getWorld().spawnEntity(loc, t.type);
            if (!(ent instanceof LivingEntity le)) { ent.remove(); return null; }
            PersistentDataContainer pdc = le.getPersistentDataContainer();
            pdc.set(plugin.keyOwner, PersistentDataType.STRING, t.owner.toString());
            pdc.set(plugin.keyTeam, PersistentDataType.STRING, t.name);
            le.addScoreboardTag("sbot");
            Bot b = plugin.teams.registerBot(t, le);
            configure(b);
            applyStats(b);
            applyGear(b);
            applyLook(b);
            return b;
        } catch (Exception ex) {
            plugin.getLogger().warning("Could not spawn bot: " + ex.getMessage());
            return null;
        }
    }

    public void configure(Bot b) {
        LivingEntity e = b.e;
        e.setAI(false);
        e.setCollidable(false);
        e.setSilent(plugin.getConfig().getBoolean("silent-bots", true));
        e.setPersistent(true);
        e.setRemoveWhenFarAway(false);
        e.setCanPickupItems(false);
        if (e instanceof Zombie z) z.setBaby(false);
    }

    public void applyStats(Bot b) {
        AttributeInstance hp = b.e.getAttribute(Attribute.MAX_HEALTH);
        if (hp != null) {
            hp.setBaseValue(Math.max(1, Math.min(1024, b.team.maxHealth)));
            b.e.setHealth(hp.getValue());
        }
    }

    private static ItemStack c(ItemStack s) { return s == null ? null : s.clone(); }

    public void applyGear(Bot b) {
        EntityEquipment eq = b.e.getEquipment();
        if (eq == null) return;
        Team t = b.team;
        eq.setHelmet(c(t.gear[0]));
        eq.setChestplate(c(t.gear[1]));
        eq.setLeggings(c(t.gear[2]));
        eq.setBoots(c(t.gear[3]));
        eq.setItemInMainHand(c(t.gear[4]));
        eq.setItemInOffHand(c(t.gear[5]));
        eq.setHelmetDropChance(0f);
        eq.setChestplateDropChance(0f);
        eq.setLeggingsDropChance(0f);
        eq.setBootsDropChance(0f);
        eq.setItemInMainHandDropChance(0f);
        eq.setItemInOffHandDropChance(0f);
    }

    public void applyLook(Bot b) {
        Team t = b.team;
        LivingEntity e = b.e;
        e.setInvisible(t.invisible);
        e.setGlowing(t.glow);
        e.setGravity(!t.creative);
        AttributeInstance sc = e.getAttribute(Attribute.SCALE);
        if (sc != null) sc.setBaseValue(Math.max(0.1, Math.min(16, t.scale)));
        String nm = Names.format(t, b.num, b.id);
        if (nm != null) { e.setCustomName(nm); e.setCustomNameVisible(true); }
        else { e.setCustomName(null); e.setCustomNameVisible(false); }
    }

    public void applyAll(Team t) {
        for (Bot b : new ArrayList<>(t.bots)) {
            if (!b.valid()) continue;
            applyStats(b);
            applyGear(b);
            applyLook(b);
        }
    }

    public void applyGearAll(Team t) { for (Bot b : new ArrayList<>(t.bots)) if (b.valid()) applyGear(b); }
    public void applyLookAll(Team t) { for (Bot b : new ArrayList<>(t.bots)) if (b.valid()) applyLook(b); }
    public void applyStatsAll(Team t) { for (Bot b : new ArrayList<>(t.bots)) if (b.valid()) applyStats(b); }

    public void kill(Team t) {
        for (Bot b : new ArrayList<>(t.bots)) {
            if (b.valid()) b.e.remove();
            plugin.teams.byId.remove(b.id);
        }
        t.bots.clear();
        t.waiting.clear();
    }

    // ---------------------------------------------------------- portal
    public void startPortal(Player p, Team t, int count, int perSecond) {
        Job j = new Job();
        double yaw = Math.toRadians(p.getLocation().getYaw());
        j.w = p.getWorld();
        j.cx = p.getLocation().getX() + (-Math.sin(yaw)) * 5;
        j.cz = p.getLocation().getZ() + Math.cos(yaw) * 5;
        j.cy = p.getLocation().getY();
        j.rx = -Math.cos(yaw);
        j.rz = -Math.sin(yaw);
        j.yaw = p.getLocation().getYaw() + 180;
        j.team = t;
        j.left = count;
        j.perTick = Math.max(1, perSecond) / 20.0;
        jobs.add(j);
    }

    public void tickPortals() {
        Iterator<Job> it = jobs.iterator();
        while (it.hasNext()) {
            Job j = it.next();
            j.age++;
            for (int k = 0; k < 24; k++) {
                double a = 2 * Math.PI * k / 24 + j.age * 0.15;
                double hx = Math.cos(a) * 1.7;
                double vy = 2.0 + Math.sin(a) * 2.1;
                j.w.spawnParticle(Particle.PORTAL, j.cx + j.rx * hx, j.cy + vy, j.cz + j.rz * hx, 1, 0, 0, 0, 0);
            }
            if (j.age % 6 == 0)
                j.w.playSound(new Location(j.w, j.cx, j.cy + 1, j.cz), Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 0.6f);
            j.acc += j.perTick;
            while (j.acc >= 1 && j.left > 0) {
                j.acc -= 1;
                j.left--;
                double off = (Math.random() - 0.5) * 2.4;
                spawn(j.team, new Location(j.w, j.cx + j.rx * off, j.cy, j.cz + j.rz * off, (float) j.yaw, 0));
            }
            if (j.left <= 0) it.remove();
        }
    }
}
