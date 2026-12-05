package dk.sbot;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.*;

public class SBotCommand implements TabExecutor {
    private static final String[][] CMDS = {
        // teams
        { "create <name>", "Create a new bot team" },
        { "delete <team>", "Delete a team and remove its bots" },
        { "rename <team> <new name>", "Rename a team" },
        { "list", "List your teams" },
        { "info <team>", "Show everything about a team" },
        { "kill <team>", "Remove all bots of a team (keeps the team)" },
        // setup
        { "gear <team>", "Open the gear GUI (head, chest, legs, feet, hand, offhand)" },
        { "kit save|load|delete <team> <kit>", "Save / load / delete gear presets" },
        { "kit list", "List your kits" },
        { "type <team> <entity>", "Body type: HUSK ZOMBIE DROWNED SKELETON STRAY WITHER_SKELETON ZOMBIFIED_PIGLIN" },
        { "name <team> <pattern|off>", "Name tag pattern. Placeholders: {n} number, {team}, {rand}, {rname} random username" },
        { "namestyle <team> numbered|soldier|tagged|random|off", "Quick name styles for all bots (army_1, Soldier 1, [army] 1, ShadowWolf42)" },
        { "username <team> <base>", "Name every bot <base>_1, <base>_2, ..." },
        { "scale <team> <0.3-3>", "Bot size" },
        { "glow <team> on|off", "Glowing outline" },
        { "invis <team> on|off", "Invisible bots (armor stays visible)" },
        { "speed <team> <0.3-4>", "Walking speed multiplier" },
        { "health <team> <hp>", "Max health" },
        { "heal <team>", "Heal all bots" },
        { "damage <team> <0.1-5>", "Damage multiplier" },
        // spawn
        { "spawn <team> <count>", "Spawn bots at your position" },
        { "portal <team> <count> [perSecond]", "Open a portal in front of you and send bots through" },
        // formation & movement
        { "formation <team> grid <rows> <cols> [spacing]", "Rows and columns marching in step" },
        { "formation <team> circle <rings> [spacing]", "Concentric rings around you" },
        { "formation <team> line|wedge|wall|square [spacing]", "Other formations" },
        { "formation <team> next", "Cycle to the next formation" },
        { "spacing <team> <0.8-6>", "Formation spacing" },
        { "follow <team> [player]", "Follow you (or another player)" },
        { "stay <team>", "Stand still" },
        { "stop <team>", "Cancel everything and follow again" },
        { "retreat <team>", "Stop fighting and run back to you (until follow/hunt/attack)" },
        { "retreat <team> auto <hp%>", "Each bot retreats below that health % and returns at 90%" },
        { "retreat <team> off", "Disable auto-retreat" },
        { "hold <team>", "Hold this exact position in formation" },
        { "goto <team> <player|me> [allow]", "Pathfind to a player. 'allow' lets them dig and place blocks" },
        { "goto <team> <x> <y> <z> [allow]", "Pathfind to coordinates (~ allowed)" },
        { "rally <team>", "Teleport all bots into formation around you" },
        // combat
        { "attack <team> player <name>", "Attack a player" },
        { "attack <team> team <name>", "Attack another team" },
        { "hunt <team> [all|mobs|players|<ENTITY_TYPE>]", "Hunt nearby targets" },
        { "guard <team> [player]", "Protect you (or a player) from monsters" },
        { "friend <team> add|remove <player>", "Players the bots never attack" },
        { "friend <team> list", "List friends" },
        { "retaliate <team> on|off", "Hit back at attackers" },
        { "style <team> auto|sword|axe|mace|elytra|bow", "PvP fighting style" },
        { "skill <team> <1-10>", "PvP skill: aim, reach, strafing, crits, reaction" },
        // building
        { "build <team> <anything>", "Build what you describe, e.g. 'black market', 'fancy house', 'castle'" },
        { "builds", "List every saved build" },
        { "rebuild <team> <build> [rotation 0-3]", "Build a saved build again" },
        { "savebuild <name> <x1 y1 z1 x2 y2 z2>", "Save an area of the world as a build" },
        { "deletebuild <name>", "Delete a saved build" },
        { "buildinfo <name>", "Size of a saved build" },
        { "status <team>", "Build progress and missing materials" },
        { "cancel <team>", "Stop the current build/task" },
        { "undo <team>", "Remove the last build (restores the old blocks)" },
        { "cleanup <team>", "Remove everything the team built" },
        { "scaffold <team> on|off", "Pillar up / bridge gaps while following and fighting" },
        { "blocks <team> <block>", "Block used for scaffolding" },
        { "palette <team> medieval|dark|light|modern|nether|desert", "Style of generated builds" },
        { "material <team> <slot> <block>", "Override a palette slot: wall trim floor roof_stairs roof_slab glass light accent wood fence door awning_a awning_b" },
        { "creative <team> on|off", "Bots fly, have unlimited blocks and build fast" },
        { "worldedit <team> on|off", "Instant builds/cleanups (uses WorldEdit if installed)" },
        // resources
        { "stock <team>", "Show the block stock" },
        { "stock <team> add|take <block> <amount>", "Edit the stock" },
        { "stock <team> clear", "Empty the stock" },
        { "deposit <team> [all]", "Give blocks from your inventory to the team" },
        { "depot <team>", "Where bots line up when they need blocks" },
        { "infinite <team> on|off", "Unlimited blocks" },
        { "gather <team> <block> [amount]", "Bots collect a block themselves (mining nearby)" },
        { "autogather <team> on|off", "Bots gather missing blocks automatically while building" },
        { "signs <team> on|off", "Place a 'Can I get <block>?' sign when blocks are missing" },
        { "mine <team> <x1 y1 z1 x2 y2 z2>", "Mine an area top-down (~ allowed)" },
        { "mine <team> stop", "Stop mining" },
        { "mineto <team> stock|me", "Mined blocks go to the stock or your inventory" },
        // signs
        { "board <team> [off]", "Place a status sign the bots keep updated (mode, progress, missing block)" },
        { "signhelp", "How to control bots with signs" },
        // horn
        { "horn <team> <tone|any> <action> [text]", "Goat horn action. Tones: any ponder sing seek feel admire call yearn dream" },
        { "horn <team> list", "Show horn bindings" },
        // other
        { "<command> @b ...", "Use @b instead of a team name to affect ALL your teams (not for create/delete/spawn/build)" },
        { "commands [filter]", "Show this list" },
        { "reload", "Reload config (admin)" },
        { "save", "Save data now (admin)" },
        { "admin list|killall", "List all teams / remove every bot (admin)" },
    };

    private static final List<String> HORN_ACTIONS = List.of("off", "follow", "stay", "hold", "hunt", "guard", "rally", "circle",
            "cycle", "invis", "portal", "build", "rebuild", "cleanup", "undo", "creative", "style", "retreat");
    private static final List<String> TONES = List.of("any", "ponder", "sing", "seek", "feel", "admire", "call", "yearn", "dream");
    private static final List<String> TYPES = List.of("HUSK", "ZOMBIE", "DROWNED", "SKELETON", "STRAY", "WITHER_SKELETON", "ZOMBIFIED_PIGLIN");

    private static final Set<String> NO_ALL = Set.of("create", "delete", "rename", "spawn", "portal", "build", "rebuild",
            "savebuild", "deletebuild", "kit", "reload", "save", "admin", "commands", "help", "builds", "buildinfo");

    private static class CmdError extends RuntimeException {
        CmdError(String m) { super(m); }
    }

    private final SBotPlugin plugin;

    public SBotCommand(SBotPlugin plugin) { this.plugin = plugin; }

    // =====================================================================
    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (!s.hasPermission("sbot.use")) { s.sendMessage("§cYou don't have permission (sbot.use)."); return true; }
        if (a.length == 0) { listCommands(s, ""); return true; }
        int at = -1;
        for (int i = 1; i < a.length; i++) if (a[i].equalsIgnoreCase("@b")) { at = i; break; }
        if (at > 0) {
            String sub = a[0].toLowerCase(Locale.ROOT);
            if (!(s instanceof Player pl)) { s.sendMessage("§c@b can only be used in-game."); return true; }
            if (NO_ALL.contains(sub)) { s.sendMessage("§c@b can't be used with /sbot " + sub + ". Name the team instead."); return true; }
            List<Team> all = plugin.teams.ofOwner(pl.getUniqueId());
            if (all.isEmpty()) { s.sendMessage("§cYou have no teams yet. /sbot create <name>"); return true; }
            for (Team t : all) {
                String[] b = a.clone();
                b[at] = t.name;
                try { handle(s, sub, b); }
                catch (CmdError e) { s.sendMessage("§c[" + t.name + "] " + e.getMessage()); }
                catch (NumberFormatException e) { s.sendMessage("§c[" + t.name + "] That should be a number."); }
            }
            return true;
        }
        try {
            handle(s, a[0].toLowerCase(Locale.ROOT), a);
        } catch (CmdError e) {
            s.sendMessage("§c" + e.getMessage());
        } catch (NumberFormatException e) {
            s.sendMessage("§cThat should be a number.");
        }
        return true;
    }

    // ---------------------------------------------------------- helpers
    private static void say(CommandSender s, String m) { s.sendMessage("§e[SBot] §f" + m); }

    private Player player(CommandSender s) {
        if (s instanceof Player p) return p;
        throw new CmdError("This command can only be used in-game.");
    }

    private String usage(String sub) {
        for (String[] c : CMDS) if (c[0].startsWith(sub + " ") || c[0].equals(sub)) return "/sbot " + c[0];
        return "/sbot commands";
    }

    private void need(String[] a, int n) {
        if (a.length < n) throw new CmdError("Usage: " + usage(a[0].toLowerCase(Locale.ROOT)));
    }

    private Team team(CommandSender s, String[] a, int idx) {
        Player p = player(s);
        need(a, idx + 1);
        Team t = plugin.teams.get(p.getUniqueId(), a[idx]);
        if (t == null) {
            List<String> mine = plugin.teams.namesOf(p.getUniqueId());
            throw new CmdError("Unknown team '" + a[idx] + "'. " + (mine.isEmpty() ? "Create one with /sbot create <name>." : "Your teams: " + String.join(", ", mine)));
        }
        return t;
    }

    private static boolean flag(String s) {
        return switch (s.toLowerCase(Locale.ROOT)) {
            case "on", "true", "yes", "1", "enable" -> true;
            case "off", "false", "no", "0", "disable" -> false;
            default -> throw new CmdError("Use 'on' or 'off'.");
        };
    }

    private static int intArg(String s, int min, int max) {
        int v = Integer.parseInt(s);
        if (v < min || v > max) throw new CmdError("Value must be between " + min + " and " + max + ".");
        return v;
    }

    private static double dblArg(String s, double min, double max) {
        double v = Double.parseDouble(s);
        if (v < min || v > max) throw new CmdError("Value must be between " + min + " and " + max + ".");
        return v;
    }

    private static String join(String[] a, int from) { return String.join(" ", Arrays.copyOfRange(a, from, a.length)); }

    private static double coord(String s, double base) {
        if (s.startsWith("~")) return base + (s.length() > 1 ? Double.parseDouble(s.substring(1)) : 0);
        return Double.parseDouble(s);
    }

    private Material material(String s) {
        Material m = Material.matchMaterial(s);
        if (m == null) throw new CmdError("Unknown block/item '" + s + "'.");
        return m;
    }

    private void limit(Player p, Team t, int add) {
        if (p.hasPermission("sbot.unlimited")) return;
        if (t.bots.size() + add > plugin.getConfig().getInt("max-bots-per-team", 300))
            throw new CmdError("Max " + plugin.getConfig().getInt("max-bots-per-team", 300) + " bots per team.");
        if (plugin.teams.totalBots(p.getUniqueId()) + add > plugin.getConfig().getInt("max-bots-per-player", 600))
            throw new CmdError("Max " + plugin.getConfig().getInt("max-bots-per-player", 600) + " bots per player.");
    }

    private void listCommands(CommandSender s, String filter) {
        s.sendMessage("§6§lSBot commands §7(all start with /sbot)");
        for (String[] c : CMDS) {
            if (!filter.isEmpty() && !(c[0] + " " + c[1]).toLowerCase(Locale.ROOT).contains(filter.toLowerCase(Locale.ROOT))) continue;
            s.sendMessage("§e/sbot " + c[0] + " §7- " + c[1]);
        }
    }

    // =====================================================================
    private void handle(CommandSender s, String sub, String[] a) {
        switch (sub) {
            case "commands", "help" -> listCommands(s, a.length > 1 ? join(a, 1) : "");
            case "version" -> say(s, "SBot " + plugin.getDescription().getVersion() + " for Spigot 26.3");
            case "reload" -> { admin(s); plugin.reloadConfig(); say(s, "Config reloaded."); }
            case "save" -> { admin(s); plugin.teams.save(); say(s, "Saved."); }
            case "admin" -> admin(s, a);

            case "create" -> {
                Player p = player(s); need(a, 2);
                String name = a[a.length - 1];
                if (!name.matches("[A-Za-z0-9_]{1,16}")) throw new CmdError("Team names: 1-16 letters, numbers or underscore.");
                if (plugin.teams.create(p.getUniqueId(), name) == null) throw new CmdError("You already have a team with that name.");
                say(s, "Team '" + name + "' created. Next: /sbot gear " + name + "  then  /sbot portal " + name + " 50");
            }
            case "delete" -> {
                Team t = team(s, a, 1);
                plugin.factory.kill(t);
                plugin.teams.delete(t);
                say(s, "Team '" + t.name + "' deleted.");
            }
            case "rename" -> {
                Team t = team(s, a, 1); need(a, 3);
                if (!a[2].matches("[A-Za-z0-9_]{1,16}")) throw new CmdError("Team names: 1-16 letters, numbers or underscore.");
                if (plugin.teams.get(t.owner, a[2]) != null) throw new CmdError("That name is taken.");
                plugin.teams.rename(t, a[2]);
                say(s, "Renamed to '" + a[2] + "'.");
            }
            case "list" -> {
                Player p = player(s);
                List<Team> ts = plugin.teams.ofOwner(p.getUniqueId());
                if (ts.isEmpty()) { say(s, "No teams yet. /sbot create <name>"); return; }
                for (Team t : ts) say(s, t.name + ": " + t.bots.size() + " bots | " + t.mode + " | " + t.formation + " | style " + t.style
                        + " | skill " + t.skill + (t.creative ? " | creative" : ""));
            }
            case "info" -> info(s, team(s, a, 1));
            case "kill" -> { Team t = team(s, a, 1); int n = t.bots.size(); plugin.factory.kill(t); say(s, n + " bots removed."); }

            case "gear" -> gear(player(s), team(s, a, 1));
            case "kit" -> kit(s, a);
            case "type" -> {
                Team t = team(s, a, 1); need(a, 3);
                String ty = a[2].toUpperCase(Locale.ROOT);
                if (!TYPES.contains(ty)) throw new CmdError("Pick one of: " + String.join(", ", TYPES));
                t.type = EntityType.valueOf(ty);
                say(s, "New bots will be " + ty + ". (Existing bots keep their body: /sbot kill " + t.name + " and respawn.)");
            }
            case "name" -> {
                Team t = team(s, a, 1); need(a, 3);
                t.nameTag = a[2].equalsIgnoreCase("off") ? null : join(a, 2);
                plugin.factory.applyLookAll(t);
                say(s, t.nameTag == null ? "Name tags hidden." : "Name pattern: " + t.nameTag + "  (e.g. " + Names.format(t, 1, new UUID(1, 1)) + ")");
            }
            case "namestyle" -> {
                Team t = team(s, a, 1); need(a, 3);
                t.nameTag = switch (a[2].toLowerCase(Locale.ROOT)) {
                    case "numbered" -> "{team}_{n}";
                    case "soldier" -> "Soldier {n}";
                    case "tagged" -> "[{team}] {n}";
                    case "random" -> "{rname}";
                    case "off" -> null;
                    default -> throw new CmdError("Styles: numbered, soldier, tagged, random, off");
                };
                plugin.factory.applyLookAll(t);
                say(s, t.nameTag == null ? "Name tags hidden." : "Name style set, e.g. " + Names.format(t, 1, new UUID(1, 1)) + ", " + Names.format(t, 2, new UUID(2, 2)));
            }
            case "username" -> {
                Team t = team(s, a, 1); need(a, 3);
                if (!a[2].matches("[A-Za-z0-9_]{1,14}")) throw new CmdError("Base name: 1-14 letters, numbers or underscore.");
                t.nameTag = a[2] + "_{n}";
                plugin.factory.applyLookAll(t);
                say(s, "Bots are now called " + a[2] + "_1, " + a[2] + "_2, ... (name tags - bots are mobs, not real players).");
            }
            case "retreat" -> {
                Team t = team(s, a, 1);
                if (a.length == 2) {
                    t.setMode(Team.Mode.RETREAT);
                    say(s, "'" + t.name + "' is retreating to you. Use /sbot follow, hunt or attack to send them back.");
                } else if (a[2].equalsIgnoreCase("auto")) {
                    need(a, 4);
                    t.retreatHp = intArg(a[3], 5, 95);
                    say(s, "Bots retreat below " + t.retreatHp + "% health and return at 90% (use /sbot heal).");
                } else if (a[2].equalsIgnoreCase("off")) {
                    t.retreatHp = 0;
                    for (Bot b : t.bots) b.retreating = false;
                    say(s, "Auto-retreat off.");
                } else throw new CmdError("Usage: " + usage("retreat"));
            }
            case "scale" -> { Team t = team(s, a, 1); need(a, 3); t.scale = dblArg(a[2], 0.3, 3); plugin.factory.applyLookAll(t); say(s, "Scale " + t.scale); }
            case "glow" -> { Team t = team(s, a, 1); need(a, 3); t.glow = flag(a[2]); plugin.factory.applyLookAll(t); say(s, "Glow " + t.glow); }
            case "invis" -> { Team t = team(s, a, 1); need(a, 3); t.invisible = flag(a[2]); plugin.factory.applyLookAll(t); say(s, "Invisible " + t.invisible); }
            case "speed" -> { Team t = team(s, a, 1); need(a, 3); t.speedMult = dblArg(a[2], 0.3, 4); say(s, "Speed x" + t.speedMult); }
            case "health" -> { Team t = team(s, a, 1); need(a, 3); t.maxHealth = intArg(a[2], 1, 1024); plugin.factory.applyStatsAll(t); say(s, "Max health " + (int) t.maxHealth); }
            case "heal" -> {
                Team t = team(s, a, 1);
                for (Bot b : new ArrayList<>(t.bots)) if (b.valid()) b.e.setHealth(Math.min(b.e.getMaxHealth(), t.maxHealth));
                say(s, "All bots healed.");
            }
            case "damage" -> { Team t = team(s, a, 1); need(a, 3); t.damageMult = dblArg(a[2], 0.1, 5); say(s, "Damage x" + t.damageMult); }

            case "spawn" -> {
                Player p = player(s); Team t = team(s, a, 1); need(a, 3);
                int n = intArg(a[2], 1, 300);
                limit(p, t, n);
                int ok = 0;
                for (int i = 0; i < n; i++) if (plugin.factory.spawn(t, p.getLocation()) != null) ok++;
                say(s, ok + " bots spawned in '" + t.name + "'.");
            }
            case "portal" -> {
                Player p = player(s); Team t = team(s, a, 1); need(a, 3);
                int n = intArg(a[2], 1, 300);
                limit(p, t, n);
                plugin.factory.startPortal(p, t, n, a.length > 3 ? intArg(a[3], 1, 100) : 20);
                say(s, "Portal opened! " + n + " bots coming through.");
            }

            case "formation" -> formation(s, a);
            case "spacing" -> { Team t = team(s, a, 1); need(a, 3); t.spacing = dblArg(a[2], 0.8, 6); say(s, "Spacing " + t.spacing); }
            case "follow" -> {
                Team t = team(s, a, 1);
                t.setMode(Team.Mode.FOLLOW);
                t.anchor = null;
                t.followUuid = null;
                if (a.length > 2) {
                    Player f = Bukkit.getPlayerExact(a[2]);
                    if (f == null) throw new CmdError("Player '" + a[2] + "' is not online.");
                    t.followUuid = f.getUniqueId();
                }
                say(s, "'" + t.name + "' follows " + (t.followUuid == null ? "you" : a[2]) + ".");
            }
            case "stay" -> { Team t = team(s, a, 1); t.setMode(Team.Mode.STAY); say(s, "'" + t.name + "' is staying."); }
            case "stop" -> { Team t = team(s, a, 1); t.anchor = null; t.setMode(Team.Mode.FOLLOW); t.fastQueue.clear(); say(s, "'" + t.name + "' follows you again."); }
            case "hold" -> { Player p = player(s); Team t = team(s, a, 1); plugin.ai.hold(t, p); say(s, "Holding this position."); }
            case "goto" -> gotoCmd(s, a);
            case "rally" -> { Player p = player(s); Team t = team(s, a, 1); plugin.ai.rally(t, p); say(s, "Bots teleported to you."); }

            case "attack" -> attack(s, a);
            case "hunt" -> {
                Team t = team(s, a, 1);
                String f = a.length > 2 ? a[2].toLowerCase(Locale.ROOT) : "all";
                if (!f.equals("all") && !f.equals("mobs") && !f.equals("players")) {
                    try { EntityType.valueOf(f.toUpperCase(Locale.ROOT)); }
                    catch (IllegalArgumentException ex) { throw new CmdError("Filter: all, mobs, players or an entity type like CREEPER."); }
                }
                t.setMode(Team.Mode.HUNT);
                t.huntFilter = f;
                say(s, "'" + t.name + "' is hunting (" + f + ").");
            }
            case "guard" -> {
                Team t = team(s, a, 1);
                t.setMode(Team.Mode.GUARD);
                t.followUuid = null;
                if (a.length > 2) {
                    Player f = Bukkit.getPlayerExact(a[2]);
                    if (f == null) throw new CmdError("Player '" + a[2] + "' is not online.");
                    t.followUuid = f.getUniqueId();
                }
                say(s, "'" + t.name + "' is guarding " + (t.followUuid == null ? "you" : a[2]) + ".");
            }
            case "friend" -> friend(s, a);
            case "retaliate" -> { Team t = team(s, a, 1); need(a, 3); t.retaliate = flag(a[2]); say(s, "Retaliate " + t.retaliate); }
            case "style" -> {
                Team t = team(s, a, 1); need(a, 3);
                try { t.style = Team.PvpStyle.valueOf(a[2].toUpperCase(Locale.ROOT)); }
                catch (IllegalArgumentException ex) { throw new CmdError("Styles: auto, sword, axe, mace, elytra, bow"); }
                say(s, "PvP style: " + t.style.name().toLowerCase() + (t.style == Team.PvpStyle.ELYTRA ? " (give them elytra in the chest slot)" : "")
                        + (t.style == Team.PvpStyle.MACE ? " (give them a mace in hand)" : "") + (t.style == Team.PvpStyle.BOW ? " (give them a bow in hand)" : ""));
            }
            case "skill" -> { Team t = team(s, a, 1); need(a, 3); t.skill = intArg(a[2], 1, 10); say(s, "PvP skill " + t.skill + "/10"); }

            case "build" -> build(s, a);
            case "builds" -> {
                List<String> l = plugin.builds.list();
                say(s, l.isEmpty() ? "No saved builds yet. Use /sbot build <team> <anything>." : l.size() + " builds: " + String.join(", ", l));
            }
            case "rebuild" -> {
                Player p = player(s); Team t = team(s, a, 1); need(a, 3);
                plugin.builder.rebuild(p, t, a[2], a.length > 3 ? intArg(a[3], 0, 3) : -1);
            }
            case "savebuild" -> {
                Player p = player(s); need(a, 8);
                Location l = p.getLocation();
                int[] v = new int[6];
                for (int i = 0; i < 6; i++) v[i] = (int) Math.floor(coord(a[2 + i], i % 3 == 0 ? l.getX() : i % 3 == 1 ? l.getY() : l.getZ()));
                long vol = Area.volume(v[0], v[1], v[2], v[3], v[4], v[5]);
                if (vol > 200000) throw new CmdError("Area too big (" + vol + " blocks, max 200000).");
                Blueprint bp = Blueprint.capture(p.getWorld(), v[0], v[1], v[2], v[3], v[4], v[5], a[1]);
                String name = plugin.builds.save(bp, false);
                say(s, "Saved '" + name + "' (" + bp.size() + " blocks). Rebuild it with /sbot rebuild <team> " + name);
            }
            case "deletebuild" -> { need(a, 2); say(s, plugin.builds.delete(a[1]) ? "Deleted." : "No such build."); }
            case "buildinfo" -> {
                need(a, 2);
                Blueprint bp = plugin.builds.load(a[1]);
                if (bp == null) throw new CmdError("No such build.");
                int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
                for (Blueprint.Entry e : bp.map.values()) {
                    minX = Math.min(minX, e.x()); maxX = Math.max(maxX, e.x()); minY = Math.min(minY, e.y()); maxY = Math.max(maxY, e.y());
                    minZ = Math.min(minZ, e.z()); maxZ = Math.max(maxZ, e.z());
                }
                say(s, bp.name + ": " + bp.size() + " blocks, " + (maxX - minX + 1) + "x" + (maxY - minY + 1) + "x" + (maxZ - minZ + 1)
                        + (bp.desc.isEmpty() ? "" : " | \"" + bp.desc + "\""));
            }
            case "status" -> {
                Team t = team(s, a, 1);
                Project pr = t.project;
                if (pr == null) { say(s, "No active build. Mode: " + t.mode + (t.fastQueue.isEmpty() ? "" : " | " + t.fastQueue.size() + " instant blocks queued")); return; }
                say(s, pr.name + ": " + (pr.total() - pr.remaining) + "/" + pr.total() + " blocks, " + t.waiting.size() + " bots waiting in line");
                String m = pr.missingReport(t);
                if (!m.isEmpty()) say(s, "Missing: " + m);
            }
            case "cancel" -> { Team t = team(s, a, 1); t.fastQueue.clear(); t.setMode(Team.Mode.FOLLOW); say(s, "Task cancelled."); }
            case "undo" -> {
                Team t = team(s, a, 1);
                int n = plugin.ai.undo(t);
                say(s, n < 0 ? "Nothing to undo." : "Undoing the last build (" + n + " blocks).");
            }
            case "cleanup" -> { Team t = team(s, a, 1); say(s, "Removing everything '" + t.name + "' built (" + plugin.ai.cleanup(t) + " blocks)."); }
            case "scaffold" -> { Team t = team(s, a, 1); need(a, 3); t.scaffold = flag(a[2]); say(s, "Scaffolding " + t.scaffold); }
            case "blocks" -> {
                Team t = team(s, a, 1); need(a, 3);
                Material m = material(a[2]);
                if (!m.isBlock() || m.isAir()) throw new CmdError("That is not a block.");
                t.buildMat = m;
                say(s, "Scaffold block: " + Project.pretty(m));
            }
            case "palette" -> {
                Team t = team(s, a, 1); need(a, 3);
                if (!Palette.PRESETS.contains(a[2].toLowerCase(Locale.ROOT))) throw new CmdError("Presets: " + String.join(", ", Palette.PRESETS));
                t.palette = Palette.preset(a[2]);
                say(s, "Palette: " + t.palette.name);
            }
            case "material" -> {
                Team t = team(s, a, 1); need(a, 4);
                Palette.Slot sl;
                try { sl = Palette.Slot.valueOf(a[2].toUpperCase(Locale.ROOT)); }
                catch (IllegalArgumentException ex) { throw new CmdError("Slots: " + String.join(", ", Arrays.stream(Palette.Slot.values()).map(x -> x.name().toLowerCase()).toList())); }
                Material m = material(a[3]);
                t.palette.m.put(sl, m);
                say(s, sl.name().toLowerCase() + " = " + Project.pretty(m));
            }
            case "creative" -> {
                Team t = team(s, a, 1); need(a, 3);
                plugin.ai.setCreative(t, flag(a[2]));
                say(s, t.creative ? "Creative on: bots fly, have every block and build fast." : "Creative off.");
            }
            case "worldedit" -> {
                Team t = team(s, a, 1); need(a, 3);
                t.fast = flag(a[2]);
                say(s, "Instant mode " + (t.fast ? "on" : "off") + (t.fast ? (FastBuild.worldEditPresent() ? " (WorldEdit found)" : " (WorldEdit not installed - using built-in fast placement)") : ""));
            }

            case "stock" -> stock(s, a);
            case "deposit" -> deposit(s, a);
            case "depot" -> {
                Player p = player(s); Team t = team(s, a, 1);
                double yaw = Math.toRadians(p.getLocation().getYaw());
                t.depot = p.getLocation().clone();
                t.depotDx = Math.sin(yaw);
                t.depotDz = -Math.cos(yaw);
                say(s, "Depot set. Bots missing blocks line up behind you here.");
            }
            case "infinite" -> { Team t = team(s, a, 1); need(a, 3); t.infinite = flag(a[2]); say(s, "Unlimited blocks " + t.infinite); }
            case "gather" -> {
                Player p = player(s); Team t = team(s, a, 1); need(a, 3);
                Material m = material(a[2]);
                int amount = a.length > 3 ? intArg(a[3], 1, 100000) : 64;
                t.setMode(Team.Mode.GATHER);
                String err = Gather.start(p, t, m, amount);
                if (err != null) { t.setMode(Team.Mode.FOLLOW); throw new CmdError(err); }
                say(s, "'" + t.name + "' gathers " + amount + " " + Project.pretty(m) + " within 24 blocks of you.");
            }
            case "autogather" -> { Team t = team(s, a, 1); need(a, 3); t.autoGather = flag(a[2]); say(s, "Auto-gather " + t.autoGather); }
            case "signs" -> { Team t = team(s, a, 1); need(a, 3); t.signs = flag(a[2]); if (!t.signs) t.removeSign(); say(s, "Request signs " + t.signs); }
            case "mine" -> mine(s, a);
            case "mineto" -> {
                Team t = team(s, a, 1); need(a, 3);
                t.mineToStock = a[2].equalsIgnoreCase("stock");
                say(s, "Mined blocks go to " + (t.mineToStock ? "the team stock." : "your inventory."));
            }
            case "board" -> {
                Player p = player(s); Team t = team(s, a, 1);
                if (a.length > 2 && a[2].equalsIgnoreCase("off")) { t.removeBoard(); say(s, "Board removed."); }
                else { plugin.ai.placeBoard(p, t); say(s, "Status board placed. Right-click it for full info."); }
            }
            case "signhelp" -> {
                say(s, "§6Talking to bots with signs");
                say(s, "§eControl sign §7(you -> bots): place a sign with:");
                say(s, "  line 1: [sbot]   line 2: <team>   line 3: <command>   line 4: <arguments>");
                say(s, "  e.g. [sbot] / army / build / black market   or   [sbot] / army / formation / circle 3");
                say(s, "  It runs when placed, and again every time you right-click it.");
                say(s, "§eRequest sign §7(bots -> you): when bots need a block they place 'Can I get <block>?'.");
                say(s, "  Right-click it holding blocks to give them (sneak = give all blocks).");
                say(s, "  Sneak + right-click with an empty hand = 'get it yourself' (turns on autogather).");
                say(s, "§eStatus board: §f/sbot board <team>");
            }
            case "horn" -> horn(s, a);
            default -> throw new CmdError("Unknown command. Type /sbot commands");
        }
    }

    private void admin(CommandSender s) { if (!s.hasPermission("sbot.admin")) throw new CmdError("Admin only (sbot.admin)."); }

    private void admin(CommandSender s, String[] a) {
        admin(s); need(a, 2);
        switch (a[1].toLowerCase(Locale.ROOT)) {
            case "list" -> {
                for (Team t : plugin.teams.all()) {
                    OfflinePlayer o = Bukkit.getOfflinePlayer(t.owner);
                    say(s, (o.getName() == null ? t.owner.toString() : o.getName()) + " / " + t.name + ": " + t.bots.size() + " bots");
                }
            }
            case "killall" -> { int n = 0; for (Team t : plugin.teams.all()) { n += t.bots.size(); plugin.factory.kill(t); } say(s, n + " bots removed."); }
            default -> throw new CmdError("Usage: /sbot admin list|killall");
        }
    }

    // ---------------------------------------------------------- command groups
    private void info(CommandSender s, Team t) {
        say(s, "§6" + t.name + "§f: " + t.bots.size() + " bots (" + t.type + "), mode " + t.mode + ", formation " + t.formation);
        say(s, "PvP: style " + t.style + ", skill " + t.skill + "/10, damage x" + t.damageMult + ", health " + (int) t.maxHealth + ", speed x" + t.speedMult);
        say(s, "Build: palette " + t.palette.name + ", creative " + t.creative + ", instant " + t.fast + ", scaffold " + t.scaffold
                + ", autogather " + t.autoGather + ", unlimited " + t.infinite + ", last build " + (t.lastBuildName == null ? "-" : t.lastBuildName));
        int stock = 0;
        for (int v : t.stock.values()) stock += v;
        say(s, "Stock: " + stock + " blocks of " + t.stock.size() + " types, friends: " + t.friends.size() + ", horn bindings: " + t.horns.size());
    }

    private void gear(Player p, Team t) {
        Events.GearHolder holder = new Events.GearHolder(t);
        Inventory inv = Bukkit.createInventory(holder, 9, "Gear: " + t.name + " [head|chest|legs|feet|hand|off]");
        holder.inv = inv;
        for (int i = 0; i < 6; i++) if (t.gear[i] != null) inv.setItem(i, t.gear[i].clone());
        ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        var meta = pane.getItemMeta();
        if (meta != null) { meta.setDisplayName(" "); pane.setItemMeta(meta); }
        for (int i = 6; i < 9; i++) inv.setItem(i, pane);
        p.openInventory(inv);
    }

    private void kit(CommandSender s, String[] a) {
        Player p = player(s); need(a, 2);
        switch (a[1].toLowerCase(Locale.ROOT)) {
            case "list" -> say(s, "Kits: " + String.join(", ", plugin.teams.kitsOf(p.getUniqueId())));
            case "save" -> { Team t = team(s, a, 2); need(a, 4); plugin.teams.saveKit(p.getUniqueId(), a[3], t); say(s, "Kit '" + a[3] + "' saved."); }
            case "load" -> {
                Team t = team(s, a, 2); need(a, 4);
                if (!plugin.teams.loadKit(p.getUniqueId(), a[3], t)) throw new CmdError("No such kit.");
                plugin.factory.applyGearAll(t);
                say(s, "Kit '" + a[3] + "' applied.");
            }
            case "delete" -> { need(a, 3); say(s, plugin.teams.deleteKit(p.getUniqueId(), a[2]) ? "Deleted." : "No such kit."); }
            default -> throw new CmdError("Usage: " + usage("kit"));
        }
    }

    private void formation(CommandSender s, String[] a) {
        Team t = team(s, a, 1); need(a, 3);
        String f = a[2].toLowerCase(Locale.ROOT);
        int i = 3;
        switch (f) {
            case "next" -> t.formation = t.formation.next();
            case "grid" -> { need(a, 5); t.formation = Team.Formation.GRID; t.rows = intArg(a[3], 1, 50); t.cols = intArg(a[4], 1, 50); i = 5; }
            case "circle" -> { need(a, 4); t.formation = Team.Formation.CIRCLE; t.rows = intArg(a[3], 1, 20); i = 4; }
            case "line" -> t.formation = Team.Formation.LINE;
            case "wedge" -> t.formation = Team.Formation.WEDGE;
            case "wall" -> t.formation = Team.Formation.WALL;
            case "square" -> t.formation = Team.Formation.SQUARE;
            default -> throw new CmdError("Usage: " + usage("formation"));
        }
        if (a.length > i) t.spacing = dblArg(a[i], 0.8, 6);
        say(s, "Formation: " + t.formation + (t.formation == Team.Formation.GRID ? " " + t.rows + "x" + t.cols : t.formation == Team.Formation.CIRCLE ? " " + t.rows + " rings" : "")
                + ", spacing " + t.spacing);
    }

    private void gotoCmd(CommandSender s, String[] a) {
        Player p = player(s); Team t = team(s, a, 1); need(a, 3);
        boolean allow = a[a.length - 1].equalsIgnoreCase("allow");
        int end = allow ? a.length - 1 : a.length;
        Player target = a[2].equalsIgnoreCase("me") ? p : Bukkit.getPlayerExact(a[2]);
        if (target != null || end == 3) {
            if (target == null) throw new CmdError("Player '" + a[2] + "' is not online.");
            t.setMode(Team.Mode.GOTO);
            t.gotoPlayer = target.getUniqueId();
            t.gotoAllow = allow;
            say(s, "'" + t.name + "' is walking to " + target.getName() + (allow ? " (may dig and place blocks)." : " (will not touch any blocks)."));
        } else {
            if (end < 5) throw new CmdError("Usage: " + usage("goto"));
            Location l = p.getLocation();
            Location dest = new Location(p.getWorld(), coord(a[2], l.getX()), coord(a[3], l.getY()), coord(a[4], l.getZ()));
            t.setMode(Team.Mode.GOTO);
            t.gotoFixed = dest;
            t.gotoAllow = allow;
            say(s, "'" + t.name + "' is walking to " + dest.getBlockX() + " " + dest.getBlockY() + " " + dest.getBlockZ() + (allow ? " (may dig and place blocks)." : "."));
        }
    }

    private void attack(CommandSender s, String[] a) {
        Team t = team(s, a, 1); need(a, 4);
        switch (a[2].toLowerCase(Locale.ROOT)) {
            case "player" -> {
                Player target = Bukkit.getPlayerExact(a[3]);
                if (target == null) throw new CmdError("Player '" + a[3] + "' is not online.");
                if (target.getUniqueId().equals(t.owner)) throw new CmdError("You can't send them after yourself.");
                t.setMode(Team.Mode.ATTACK);
                t.attackPlayer = target.getUniqueId();
                say(s, "'" + t.name + "' attacks " + target.getName() + "!");
            }
            case "team" -> {
                Team e = plugin.teams.anyByName(a[3]);
                if (e == null || e == t) throw new CmdError("That enemy team doesn't exist (or is your own).");
                t.setMode(Team.Mode.ATTACK);
                t.attackTeam = e;
                say(s, "'" + t.name + "' attacks team '" + e.name + "'!");
            }
            default -> throw new CmdError("Usage: " + usage("attack"));
        }
    }

    private void friend(CommandSender s, String[] a) {
        Team t = team(s, a, 1); need(a, 3);
        switch (a[2].toLowerCase(Locale.ROOT)) {
            case "list" -> {
                List<String> names = new ArrayList<>();
                for (UUID u : t.friends) { OfflinePlayer o = Bukkit.getOfflinePlayer(u); names.add(o.getName() == null ? u.toString() : o.getName()); }
                say(s, "Friends: " + (names.isEmpty() ? "none" : String.join(", ", names)));
            }
            case "add", "remove" -> {
                need(a, 4);
                @SuppressWarnings("deprecation") OfflinePlayer o = Bukkit.getOfflinePlayer(a[3]);
                if (a[2].equalsIgnoreCase("add")) t.friends.add(o.getUniqueId()); else t.friends.remove(o.getUniqueId());
                say(s, a[3] + (a[2].equalsIgnoreCase("add") ? " is now a friend." : " removed from friends."));
            }
            default -> throw new CmdError("Usage: " + usage("friend"));
        }
    }

    private void build(CommandSender s, String[] a) {
        Player p = player(s); need(a, 2);
        Team t = plugin.teams.get(p.getUniqueId(), a[1]);
        String desc;
        if (t != null) {
            if (a.length < 3) throw new CmdError("Describe what to build, e.g. /sbot build " + t.name + " black market");
            desc = join(a, 2);
        } else {
            List<Team> mine = plugin.teams.ofOwner(p.getUniqueId());
            if (mine.size() != 1) throw new CmdError("Specify a team: /sbot build <team> <anything>");
            t = mine.get(0);
            desc = join(a, 1);
        }
        plugin.builder.buildFromText(p, t, desc);
    }

    private void stock(CommandSender s, String[] a) {
        Team t = team(s, a, 1);
        if (a.length == 2) {
            say(s, "Stock for '" + t.name + "'" + (t.freeBlocks() ? " (unlimited/creative: stock not used)" : "") + ":");
            if (t.stock.isEmpty()) say(s, "  (empty)");
            t.stock.forEach((m, n) -> say(s, "  " + Project.pretty(m) + ": " + n));
            return;
        }
        switch (a[2].toLowerCase(Locale.ROOT)) {
            case "clear" -> { t.stock.clear(); say(s, "Stock cleared."); }
            case "add" -> { need(a, 5); Material m = Team.keyFor(material(a[3])); int n = intArg(a[4], 1, 1000000); t.addStock(m, n); say(s, "+" + n + " " + Project.pretty(m)); }
            case "take" -> {
                Player p = player(s); need(a, 5);
                Material m = Team.keyFor(material(a[3]));
                int n = Math.min(intArg(a[4], 1, 1000000), t.stockOf(m));
                if (n <= 0) throw new CmdError("The stock has none of that.");
                t.stock.put(m, t.stockOf(m) - n);
                for (ItemStack left : p.getInventory().addItem(new ItemStack(m, n)).values()) p.getWorld().dropItemNaturally(p.getLocation(), left);
                say(s, "Took " + n + " " + Project.pretty(m) + ".");
            }
            default -> throw new CmdError("Usage: " + usage("stock"));
        }
    }

    private void deposit(CommandSender s, String[] a) {
        Player p = player(s); Team t = team(s, a, 1);
        PlayerInventory inv = p.getInventory();
        int n = 0;
        if (a.length > 2 && a[2].equalsIgnoreCase("all")) {
            for (int i = 0; i < 36; i++) {
                ItemStack it = inv.getItem(i);
                if (it == null || it.getType().isAir()) continue;
                Material m = it.getType();
                if (!(m.isBlock() || m == Material.REDSTONE)) continue;
                n += it.getAmount();
                t.addStock(Team.keyFor(m), it.getAmount());
                if (!p.getGameMode().name().equals("CREATIVE")) inv.setItem(i, null);
            }
        } else {
            ItemStack it = inv.getItemInMainHand();
            if (!it.getType().isAir()) {
                n = it.getAmount();
                t.addStock(Team.keyFor(it.getType()), n);
                if (!p.getGameMode().name().equals("CREATIVE")) inv.setItemInMainHand(null);
            }
        }
        if (n == 0) throw new CmdError("Nothing to deposit (hold a block, or use 'all').");
        say(s, n + " blocks deposited into '" + t.name + "'.");
    }

    private void mine(CommandSender s, String[] a) {
        Player p = player(s); Team t = team(s, a, 1); need(a, 3);
        if (a[2].equalsIgnoreCase("stop")) { t.setMode(Team.Mode.FOLLOW); say(s, "Mining stopped."); return; }
        need(a, 8);
        Location l = p.getLocation();
        int[] v = new int[6];
        for (int i = 0; i < 6; i++) v[i] = (int) Math.floor(coord(a[2 + i], i % 3 == 0 ? l.getX() : i % 3 == 1 ? l.getY() : l.getZ()));
        long vol = Area.volume(v[0], v[1], v[2], v[3], v[4], v[5]);
        if (vol > 250000) throw new CmdError("Area too big (" + vol + " blocks, max 250000).");
        t.setMode(Team.Mode.MINE);
        t.mine = new Area(p.getWorld(), v[0], v[1], v[2], v[3], v[4], v[5], null);
        say(s, "'" + t.name + "' mines " + vol + " blocks. Give them a pickaxe with /sbot gear " + t.name + ".");
    }

    private void horn(CommandSender s, String[] a) {
        Team t = team(s, a, 1); need(a, 3);
        if (a[2].equalsIgnoreCase("list")) {
            if (t.horns.isEmpty()) say(s, "No horn bindings. Try /sbot horn " + t.name + " any build black market");
            t.horns.forEach((tone, cfg) -> say(s, tone + " -> " + cfg.type().name().toLowerCase() + (cfg.arg().isEmpty() ? "" : " " + cfg.arg())));
            return;
        }
        need(a, 4);
        String tone = a[2].toLowerCase(Locale.ROOT);
        if (!TONES.contains(tone)) throw new CmdError("Tone: " + String.join(", ", TONES));
        Team.Horn h;
        try { h = Team.Horn.valueOf(a[3].toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException ex) { throw new CmdError("Actions: " + String.join(", ", HORN_ACTIONS)); }
        String arg = a.length > 4 ? join(a, 4) : "";
        if ((h == Team.Horn.BUILD || h == Team.Horn.REBUILD || h == Team.Horn.STYLE) && arg.isEmpty())
            throw new CmdError("'" + a[3] + "' needs a text, e.g. /sbot horn " + t.name + " " + tone + " build black market");
        if (h == Team.Horn.OFF) t.horns.remove(tone); else t.horns.put(tone, new Team.HornCfg(h, arg));
        say(s, "Horn (" + tone + ") -> " + h.name().toLowerCase() + (arg.isEmpty() ? "" : " " + arg));
    }

    // =====================================================================
    //  Tab completion
    // =====================================================================
    private static List<String> filter(Collection<String> opts, String prefix) {
        List<String> out = new ArrayList<>();
        for (String o : opts) if (o.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT))) out.add(o);
        return out;
    }

    private static final Set<String> TEAM_FIRST = Set.of("delete", "rename", "info", "kill", "gear", "type", "name", "scale", "glow", "invis",
            "speed", "health", "heal", "damage", "spawn", "portal", "formation", "spacing", "follow", "stay", "stop", "hold", "goto", "rally",
            "attack", "hunt", "guard", "friend", "retaliate", "style", "skill", "build", "rebuild", "status", "cancel", "undo", "cleanup",
            "scaffold", "blocks", "palette", "material", "creative", "worldedit", "stock", "deposit", "depot", "infinite", "gather",
            "autogather", "signs", "mine", "mineto", "horn", "board", "retreat", "namestyle", "username");

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String label, String[] a) {
        if (a.length == 1) {
            Set<String> subs = new LinkedHashSet<>();
            for (String[] cmd : CMDS) subs.add(cmd[0].split(" ")[0]);
            subs.add("help");
            subs.add("version");
            return filter(subs, a[0]);
        }
        String sub = a[0].toLowerCase(Locale.ROOT);
        List<String> teams = new ArrayList<>(s instanceof Player p ? plugin.teams.namesOf(p.getUniqueId()) : List.of());
        teams.add("@b");
        List<String> online = Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
        String last = a[a.length - 1];

        if (a.length == 2) {
            if (TEAM_FIRST.contains(sub)) return filter(teams, last);
            if (sub.equals("kit")) return filter(List.of("save", "load", "delete", "list"), last);
            if (sub.equals("admin")) return filter(List.of("list", "killall"), last);
            if (sub.equals("rebuild") || sub.equals("buildinfo") || sub.equals("deletebuild")) return filter(plugin.builds.list(), last);
            return List.of();
        }
        if (a.length == 3) {
            switch (sub) {
                case "formation": return filter(List.of("grid", "circle", "line", "wedge", "wall", "square", "next"), last);
                case "horn": { List<String> l = new ArrayList<>(TONES); l.add("list"); return filter(l, last); }
                case "follow": case "guard": return filter(online, last);
                case "goto": { List<String> l = new ArrayList<>(online); l.add("me"); return filter(l, last); }
                case "attack": return filter(List.of("player", "team"), last);
                case "friend": return filter(List.of("add", "remove", "list"), last);
                case "style": return filter(List.of("auto", "sword", "axe", "mace", "elytra", "bow"), last);
                case "palette": return filter(Palette.PRESETS, last);
                case "material": return filter(Arrays.stream(Palette.Slot.values()).map(x -> x.name().toLowerCase()).toList(), last);
                case "type": return filter(TYPES, last);
                case "hunt": return filter(List.of("all", "mobs", "players", "CREEPER", "ZOMBIE", "SKELETON"), last);
                case "invis": case "glow": case "scaffold": case "creative": case "worldedit": case "infinite":
                case "autogather": case "signs": case "retaliate": return filter(List.of("on", "off"), last);
                case "mineto": return filter(List.of("stock", "me"), last);
                case "retreat": return filter(List.of("auto", "off"), last);
                case "namestyle": return filter(List.of("numbered", "soldier", "tagged", "random", "off"), last);
                case "stock": return filter(List.of("add", "take", "clear"), last);
                case "deposit": return filter(List.of("all"), last);
                case "mine": return filter(List.of("stop", "~"), last);
                case "kit": return filter(teams, last);
                case "rebuild": return filter(plugin.builds.list(), last);
                case "gather": case "blocks": return blockNames(last);
                default: return List.of();
            }
        }
        if (a.length == 4) {
            switch (sub) {
                case "attack": return a[2].equalsIgnoreCase("player") ? filter(online, last) : filter(teams, last);
                case "friend": return filter(online, last);
                case "horn": return filter(HORN_ACTIONS, last);
                case "stock": return blockNames(last);
                case "material": return blockNames(last);
                case "goto": return filter(List.of("allow"), last);
                case "kit": return filter(plugin.teams.kitsOf(s instanceof Player p ? p.getUniqueId() : new UUID(0, 0)), last);
                default: return List.of();
            }
        }
        return List.of();
    }

    private List<String> blockNames(String prefix) {
        List<String> out = new ArrayList<>();
        String p = prefix.toLowerCase(Locale.ROOT);
        if (p.length() < 2) return out;
        for (Material m : Material.values()) {
            if (!m.isItem() || m.name().startsWith("LEGACY_")) continue;
            String n = m.name().toLowerCase(Locale.ROOT);
            if (n.startsWith(p)) { out.add(n); if (out.size() >= 40) break; }
        }
        return out;
    }
}
