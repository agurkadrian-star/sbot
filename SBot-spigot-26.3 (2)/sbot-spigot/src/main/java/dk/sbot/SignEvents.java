package dk.sbot;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Two-way communication with bots through signs.
 *  - Control sign:  [sbot] / <team> / <command> / <args>   (you -> bots)
 *  - Request sign:  "Can I get <block>?" placed by bots     (bots -> you, right-click to answer)
 *  - Status board:  /sbot board <team>                       (bots -> you)
 */
public class SignEvents implements Listener {
    private final SBotPlugin plugin;

    public SignEvents(SBotPlugin plugin) { this.plugin = plugin; }

    private static String clean(String s) { return s == null ? "" : s.replaceAll("§.", "").trim(); }

    private void say(Player p, String m) { p.sendMessage("§e[SBot] §f" + m); }

    // ------------------------------------------------------------ placing a control sign
    @EventHandler
    public void onSignChange(SignChangeEvent ev) {
        String l0 = clean(ev.getLine(0));
        if (!l0.equalsIgnoreCase("[sbot]") && !l0.equalsIgnoreCase("[bots]")) return;
        Player p = ev.getPlayer();
        if (!p.hasPermission("sbot.use")) { say(p, "§cYou don't have permission to use SBot signs."); return; }

        String teamName = clean(ev.getLine(1));
        String cmd = clean(ev.getLine(2)).toLowerCase(Locale.ROOT);
        String args = clean(ev.getLine(3));
        Team t = plugin.teams.get(p.getUniqueId(), teamName);
        if (t == null || cmd.isEmpty()) {
            List<String> mine = plugin.teams.namesOf(p.getUniqueId());
            say(p, "Control sign format: line 1 [sbot], line 2 team, line 3 command, line 4 arguments."
                    + (mine.isEmpty() ? " Create a team first: /sbot create <name>" : " Your teams: " + String.join(", ", mine)));
            return;
        }
        String full = cmd + " " + t.name + (args.isEmpty() ? "" : " " + args);
        ev.setLine(0, "§1[SBot]");
        ev.setLine(1, t.name);

        Block b = ev.getBlock();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (b.getState() instanceof Sign sg) {
                sg.getPersistentDataContainer().set(plugin.keyCtl, PersistentDataType.STRING, p.getUniqueId() + ":" + full);
                sg.setWaxed(true);
                sg.update();
            }
            say(p, "Control sign ready: /sbot " + full + "  (right-click it to run again)");
            p.performCommand("sbot " + full);
        });
    }

    // ------------------------------------------------------------ using signs
    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent ev) {
        if (ev.getAction() != Action.RIGHT_CLICK_BLOCK || ev.getHand() != EquipmentSlot.HAND) return;
        Block b = ev.getClickedBlock();
        if (b == null || !(b.getState() instanceof Sign sg)) return;
        PersistentDataContainer pdc = sg.getPersistentDataContainer();
        String ctl = pdc.get(plugin.keyCtl, PersistentDataType.STRING);
        String req = pdc.get(plugin.keyReq, PersistentDataType.STRING);
        String board = pdc.get(plugin.keyBoard, PersistentDataType.STRING);
        if (ctl == null && req == null && board == null) return;

        ev.setCancelled(true);
        Player p = ev.getPlayer();
        if (!p.hasPermission("sbot.use")) return;

        if (ctl != null) {
            String[] parts = ctl.split(":", 2);
            if (!owns(p, parts[0])) { say(p, "This control sign belongs to someone else."); return; }
            p.performCommand("sbot " + parts[1]);
        } else if (board != null) {
            String[] parts = board.split(":", 2);
            if (!owns(p, parts[0])) { say(p, "This board belongs to someone else."); return; }
            p.performCommand("sbot info " + parts[1]);
        } else {
            answerRequest(p, sg, req);
        }
    }

    private boolean owns(Player p, String ownerUuid) {
        return p.getUniqueId().toString().equals(ownerUuid) || p.hasPermission("sbot.admin");
    }

    /** Right-click on a "Can I get <block>?" sign. */
    private void answerRequest(Player p, Sign sg, String req) {
        String[] parts = req.split(":", 2);
        UUID owner;
        try { owner = UUID.fromString(parts[0]); } catch (IllegalArgumentException ex) { return; }
        Team t = parts.length > 1 ? plugin.teams.get(owner, parts[1]) : null;
        if (t == null) { say(p, "The bots that asked for this are gone."); return; }
        if (!owns(p, parts[0])) { say(p, "These bots belong to someone else."); return; }

        ItemStack hand = p.getInventory().getItemInMainHand();
        Material m = hand.getType();
        SignSide side = sg.getSide(Side.FRONT);
        if (!m.isAir() && (m.isBlock() || m == Material.REDSTONE)) {
            p.performCommand("sbot deposit " + t.name + (p.isSneaking() ? " all" : ""));
            side.setLine(0, "Thank you!");
            side.setLine(1, "Getting back");
            side.setLine(2, "to work...");
            side.setLine(3, "");
            sg.update();
        } else if (p.isSneaking()) {
            t.autoGather = true;
            side.setLine(0, "Fine, I'll");
            side.setLine(1, "get it");
            side.setLine(2, "myself!");
            side.setLine(3, "");
            sg.update();
            say(p, "Auto-gather is now ON for '" + t.name + "'. The bots will collect missing blocks themselves.");
        } else {
            Project pr = t.project;
            String miss = pr == null ? "" : pr.missingReport(t);
            say(p, miss.isEmpty() ? "'" + t.name + "' doesn't need anything right now."
                    : "'" + t.name + "' needs: " + miss + ". Right-click with blocks to give them (sneak = all), or sneak + empty hand = 'get it yourself'.");
        }
    }
}
