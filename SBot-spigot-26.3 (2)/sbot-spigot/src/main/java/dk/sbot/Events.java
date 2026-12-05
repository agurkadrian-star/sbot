package dk.sbot;

import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.MusicInstrumentMeta;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class Events implements Listener {
    /** Holder for the gear GUI. */
    public static class GearHolder implements InventoryHolder {
        public final Team team;
        public Inventory inv;
        public GearHolder(Team t) { this.team = t; }
        @Override public Inventory getInventory() { return inv; }
    }

    private final SBotPlugin plugin;
    private final Map<UUID, Integer> hornLast = new HashMap<>();

    public Events(SBotPlugin plugin) { this.plugin = plugin; }

    // ---------------------------------------------------------- chunks
    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent ev) {
        for (Entity en : ev.getEntities()) plugin.registerIfBot(en);
    }

    @EventHandler
    public void onEntitiesUnload(EntitiesUnloadEvent ev) {
        for (Entity en : ev.getEntities()) plugin.teams.unregister(en.getUniqueId());
    }

    // ---------------------------------------------------------- bots
    @EventHandler
    public void onDeath(EntityDeathEvent ev) {
        Bot b = plugin.teams.byId.get(ev.getEntity().getUniqueId());
        if (b == null) return;
        plugin.teams.unregister(b.id);
        if (!plugin.getConfig().getBoolean("bots-drop-items", false)) {
            ev.getDrops().clear();
            ev.setDroppedExp(0);
        }
    }

    @EventHandler
    public void onCombust(EntityCombustEvent ev) {
        if (plugin.teams.isBot(ev.getEntity())) ev.setCancelled(true);
    }

    @EventHandler
    public void onTransform(EntityTransformEvent ev) {
        if (plugin.teams.isBot(ev.getEntity())) ev.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent ev) {
        Entity victim = ev.getEntity();
        Entity dmg = ev.getDamager();
        if (dmg instanceof Projectile pr && pr.getShooter() instanceof Entity sh) dmg = sh;

        Bot vb = plugin.teams.byId.get(victim.getUniqueId());
        Bot db = plugin.teams.byId.get(dmg.getUniqueId());

        if (db != null) {                                   // a bot hits something
            Team t = db.team;
            UUID vid = victim.getUniqueId();
            if (vid.equals(t.owner) || t.friends.contains(vid) || (vb != null && vb.team == t)) {
                ev.setCancelled(true);
                return;
            }
        }
        if (vb != null) {                                   // a bot gets hit
            Team t = vb.team;
            UUID did = dmg.getUniqueId();
            if (dmg instanceof Player && (did.equals(t.owner) || t.friends.contains(did))
                    && !plugin.getConfig().getBoolean("owner-can-hurt-bots", false)) {
                ev.setCancelled(true);
                return;
            }
            if (dmg instanceof LivingEntity att && att != victim && !(db != null && db.team == t)
                    && !did.equals(t.owner) && !t.friends.contains(did)) {
                vb.retaliateTarget = att;
                vb.retaliateUntil = plugin.ai.tick + 200;
            }
        }
    }

    // ---------------------------------------------------------- gear GUI
    @EventHandler
    public void onClick(InventoryClickEvent ev) {
        Inventory top = ev.getView().getTopInventory();
        if (!(top.getHolder() instanceof GearHolder)) return;
        int raw = ev.getRawSlot();
        if (raw >= 6 && raw < 9) ev.setCancelled(true);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent ev) {
        Inventory top = ev.getView().getTopInventory();
        if (!(top.getHolder() instanceof GearHolder)) return;
        for (int s : ev.getRawSlots()) if (s >= 6 && s < 9) { ev.setCancelled(true); return; }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent ev) {
        Inventory inv = ev.getInventory();
        if (!(inv.getHolder() instanceof GearHolder gh)) return;
        Team t = gh.team;
        for (int i = 0; i < 6; i++) {
            ItemStack it = inv.getItem(i);
            t.gear[i] = (it == null || it.getType().isAir()) ? null : it.clone();
        }
        plugin.factory.applyGearAll(t);
        plugin.teams.save();
        ev.getPlayer().sendMessage("§e[SBot] §fGear saved for '" + t.name + "' (" + t.bots.size() + " bots updated).");
    }

    // ---------------------------------------------------------- goat horn
    @EventHandler
    public void onInteract(PlayerInteractEvent ev) {
        if (ev.getHand() != EquipmentSlot.HAND) return;
        Action a = ev.getAction();
        if (a != Action.RIGHT_CLICK_AIR && a != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack it = ev.getItem();
        if (it == null || it.getType() != Material.GOAT_HORN) return;
        Player p = ev.getPlayer();
        if (!p.hasPermission("sbot.use")) return;
        List<Team> teams = plugin.teams.ofOwner(p.getUniqueId());
        if (teams.isEmpty()) return;

        int now = plugin.ai.tick;
        Integer last = hornLast.get(p.getUniqueId());
        if (last != null && now - last < plugin.getConfig().getInt("horn-cooldown-ticks", 40)) return;
        hornLast.put(p.getUniqueId(), now);

        String tone = "any";
        try {
            if (it.getItemMeta() instanceof MusicInstrumentMeta mim && mim.getInstrument() != null)
                tone = mim.getInstrument().getKey().getKey().replace("_goat_horn", "");
        } catch (Throwable ignored) { }

        for (Team t : teams) {
            Team.HornCfg cfg = t.horns.getOrDefault(tone, t.horns.get("any"));
            if (cfg == null || cfg.type() == Team.Horn.OFF) continue;
            plugin.ai.runHorn(t, p, cfg);
            p.sendMessage("§7Horn (" + tone + ") -> " + t.name + ": " + cfg.type().name().toLowerCase()
                    + (cfg.arg() == null || cfg.arg().isEmpty() ? "" : " " + cfg.arg()));
        }
    }
}
