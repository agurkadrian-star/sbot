package dk.sbot;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.util.*;

public class TeamManager {
    private final SBotPlugin plugin;
    private final Map<String, Team> teams = new LinkedHashMap<>();
    private final Map<UUID, Map<String, ItemStack[]>> kits = new HashMap<>();
    public final Map<UUID, Bot> byId = new HashMap<>();

    public TeamManager(SBotPlugin plugin) { this.plugin = plugin; }

    private static String key(UUID owner, String name) { return owner + ":" + name.toLowerCase(); }

    public Team get(UUID owner, String name) { return teams.get(key(owner, name)); }

    public Team getOrCreate(UUID owner, String name) {
        return teams.computeIfAbsent(key(owner, name), k -> new Team(owner, name));
    }

    public Team create(UUID owner, String name) {
        if (get(owner, name) != null) return null;
        Team t = getOrCreate(owner, name);
        try { t.type = EntityType.valueOf(plugin.getConfig().getString("default-type", "HUSK").toUpperCase()); }
        catch (IllegalArgumentException ignored) { }
        return t;
    }

    public void delete(Team t) {
        t.removeSign();
        t.removeBoard();
        teams.remove(key(t.owner, t.name));
        for (Team o : teams.values()) if (o.attackTeam == t) o.attackTeam = null;
    }

    public void rename(Team t, String newName) {
        teams.remove(key(t.owner, t.name));
        t.name = newName;
        teams.put(key(t.owner, newName), t);
        for (Bot b : t.bots)
            if (b.valid()) b.e.getPersistentDataContainer().set(plugin.keyTeam, PersistentDataType.STRING, newName);
    }

    public List<Team> all() { return new ArrayList<>(teams.values()); }

    public List<Team> ofOwner(UUID owner) {
        List<Team> l = new ArrayList<>();
        for (Team t : teams.values()) if (t.owner.equals(owner)) l.add(t);
        return l;
    }

    public List<String> namesOf(UUID owner) {
        List<String> l = new ArrayList<>();
        for (Team t : ofOwner(owner)) l.add(t.name);
        return l;
    }

    public Team anyByName(String name) {
        for (Team t : teams.values()) if (t.name.equalsIgnoreCase(name)) return t;
        return null;
    }

    public int totalBots(UUID owner) {
        int n = 0;
        for (Team t : ofOwner(owner)) n += t.bots.size();
        return n;
    }

    // ---------------------------------------------------------- bots
    public Bot registerBot(Team t, LivingEntity e) {
        Bot existing = byId.get(e.getUniqueId());
        if (existing != null) return existing;
        Bot b = new Bot(e, t);
        Integer num = e.getPersistentDataContainer().get(plugin.keyNum, PersistentDataType.INTEGER);
        if (num == null) { num = ++t.counter; e.getPersistentDataContainer().set(plugin.keyNum, PersistentDataType.INTEGER, num); }
        else t.counter = Math.max(t.counter, num);
        b.num = num;
        t.bots.add(b);
        byId.put(b.id, b);
        return b;
    }

    public void unregister(UUID id) {
        Bot b = byId.remove(id);
        if (b != null) { b.team.bots.remove(b); b.team.waiting.remove(b); }
    }

    public void prune(Team t) {
        Iterator<Bot> it = t.bots.iterator();
        while (it.hasNext()) {
            Bot b = it.next();
            if (!b.valid()) { it.remove(); byId.remove(b.id); t.waiting.remove(b); }
        }
    }

    public boolean isBot(Entity e) { return byId.containsKey(e.getUniqueId()); }

    // ---------------------------------------------------------- kits
    public void saveKit(UUID owner, String kit, Team t) {
        ItemStack[] c = new ItemStack[6];
        for (int i = 0; i < 6; i++) c[i] = t.gear[i] == null ? null : t.gear[i].clone();
        kits.computeIfAbsent(owner, k -> new LinkedHashMap<>()).put(kit.toLowerCase(), c);
    }

    public boolean loadKit(UUID owner, String kit, Team t) {
        Map<String, ItemStack[]> m = kits.get(owner);
        if (m == null || !m.containsKey(kit.toLowerCase())) return false;
        ItemStack[] k = m.get(kit.toLowerCase());
        for (int i = 0; i < 6; i++) t.gear[i] = k[i] == null ? null : k[i].clone();
        return true;
    }

    public boolean deleteKit(UUID owner, String kit) {
        Map<String, ItemStack[]> m = kits.get(owner);
        return m != null && m.remove(kit.toLowerCase()) != null;
    }

    public List<String> kitsOf(UUID owner) {
        Map<String, ItemStack[]> m = kits.get(owner);
        return m == null ? List.of() : new ArrayList<>(m.keySet());
    }

    // ---------------------------------------------------------- save / load
    private File file() { return new File(plugin.getDataFolder(), "data.yml"); }

    private static List<ItemStack> toList(ItemStack[] arr) {
        List<ItemStack> l = new ArrayList<>();
        for (ItemStack s : arr) l.add(s == null ? new ItemStack(Material.AIR) : s);
        return l;
    }

    private static void fromList(List<?> l, ItemStack[] arr) {
        for (int i = 0; i < arr.length; i++) {
            Object o = (l != null && i < l.size()) ? l.get(i) : null;
            arr[i] = (o instanceof ItemStack s && !s.getType().isAir()) ? s : null;
        }
    }

    public void save() {
        try {
            YamlConfiguration y = new YamlConfiguration();
            int i = 0;
            for (Team t : teams.values()) {
                String p = "teams.t" + (i++) + ".";
                y.set(p + "owner", t.owner.toString());
                y.set(p + "name", t.name);
                Team.Mode keep = switch (t.mode) {
                    case ATTACK, MINE, CONSTRUCT, GOTO, GATHER -> Team.Mode.FOLLOW;
                    default -> t.mode;
                };
                y.set(p + "mode", keep.name());
                y.set(p + "formation", t.formation.name());
                y.set(p + "rows", t.rows);
                y.set(p + "cols", t.cols);
                y.set(p + "spacing", t.spacing);
                y.set(p + "type", t.type.name());
                y.set(p + "invisible", t.invisible);
                y.set(p + "glow", t.glow);
                y.set(p + "retaliate", t.retaliate);
                y.set(p + "scaffold", t.scaffold);
                y.set(p + "creative", t.creative);
                y.set(p + "fast", t.fast);
                y.set(p + "autoGather", t.autoGather);
                y.set(p + "signs", t.signs);
                y.set(p + "infinite", t.infinite);
                y.set(p + "mineToStock", t.mineToStock);
                y.set(p + "speed", t.speedMult);
                y.set(p + "health", t.maxHealth);
                y.set(p + "damage", t.damageMult);
                y.set(p + "scale", t.scale);
                y.set(p + "style", t.style.name());
                y.set(p + "skill", t.skill);
                y.set(p + "retreatHp", t.retreatHp);
                y.set(p + "counter", t.counter);
                y.set(p + "nameTag", t.nameTag);
                y.set(p + "huntFilter", t.huntFilter);
                y.set(p + "buildMat", t.buildMat.name());
                y.set(p + "palette.name", t.palette.name);
                for (Map.Entry<Palette.Slot, Material> e : t.palette.m.entrySet())
                    y.set(p + "palette.slots." + e.getKey().name(), e.getValue().name());
                if (t.followUuid != null) y.set(p + "follow", t.followUuid.toString());
                if (t.anchor != null) { y.set(p + "anchor", t.anchor); y.set(p + "anchorYaw", (double) t.anchorYaw); }
                if (t.boardLoc != null) y.set(p + "board", t.boardLoc);
                if (t.depot != null) { y.set(p + "depot", t.depot); y.set(p + "depotDx", t.depotDx); y.set(p + "depotDz", t.depotDz); }
                y.set(p + "gear", toList(t.gear));
                List<String> fr = new ArrayList<>();
                for (UUID u : t.friends) fr.add(u.toString());
                y.set(p + "friends", fr);
                for (Map.Entry<String, Team.HornCfg> e : t.horns.entrySet())
                    y.set(p + "horns." + e.getKey(), e.getValue().type().name() + "|" + (e.getValue().arg() == null ? "" : e.getValue().arg()));
                for (Map.Entry<Material, Integer> e : t.stock.entrySet()) y.set(p + "stock." + e.getKey().name(), e.getValue());
            }
            for (Map.Entry<UUID, Map<String, ItemStack[]>> o : kits.entrySet())
                for (Map.Entry<String, ItemStack[]> k : o.getValue().entrySet())
                    y.set("kits." + o.getKey() + "." + k.getKey(), toList(k.getValue()));
            plugin.getDataFolder().mkdirs();
            y.save(file());
        } catch (Exception ex) {
            plugin.getLogger().warning("Could not save data.yml: " + ex.getMessage());
        }
    }

    public void load() {
        File f = file();
        if (!f.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        ConfigurationSection ts = y.getConfigurationSection("teams");
        if (ts != null) {
            for (String id : ts.getKeys(false)) {
                try {
                    ConfigurationSection c = ts.getConfigurationSection(id);
                    if (c == null) continue;
                    Team t = getOrCreate(UUID.fromString(c.getString("owner")), c.getString("name"));
                    t.mode = Team.Mode.valueOf(c.getString("mode", "FOLLOW"));
                    t.formation = Team.Formation.valueOf(c.getString("formation", "GRID"));
                    t.rows = c.getInt("rows", 5);
                    t.cols = c.getInt("cols", 10);
                    t.spacing = c.getDouble("spacing", 1.6);
                    t.type = EntityType.valueOf(c.getString("type", "HUSK"));
                    t.invisible = c.getBoolean("invisible");
                    t.glow = c.getBoolean("glow");
                    t.retaliate = c.getBoolean("retaliate", true);
                    t.scaffold = c.getBoolean("scaffold", true);
                    t.creative = c.getBoolean("creative");
                    t.fast = c.getBoolean("fast");
                    t.autoGather = c.getBoolean("autoGather");
                    t.signs = c.getBoolean("signs", true);
                    t.infinite = c.getBoolean("infinite");
                    t.mineToStock = c.getBoolean("mineToStock");
                    t.speedMult = c.getDouble("speed", 1.0);
                    t.maxHealth = c.getDouble("health", 40);
                    t.damageMult = c.getDouble("damage", 1.0);
                    t.scale = c.getDouble("scale", 1.0);
                    t.style = Team.PvpStyle.valueOf(c.getString("style", "AUTO"));
                    t.skill = c.getInt("skill", 6);
                    t.retreatHp = c.getInt("retreatHp", 0);
                    t.counter = c.getInt("counter", 0);
                    t.nameTag = c.getString("nameTag");
                    t.huntFilter = c.getString("huntFilter", "all");
                    Material bm = Material.matchMaterial(c.getString("buildMat", "COBBLESTONE"));
                    if (bm != null) t.buildMat = bm;
                    Palette pal = Palette.preset(c.getString("palette.name", "medieval"));
                    ConfigurationSection ps = c.getConfigurationSection("palette.slots");
                    if (ps != null) for (String k : ps.getKeys(false)) {
                        Material m = Material.matchMaterial(ps.getString(k, ""));
                        if (m != null) pal.m.put(Palette.Slot.valueOf(k), m);
                    }
                    t.palette = pal;
                    String fu = c.getString("follow");
                    if (fu != null) t.followUuid = UUID.fromString(fu);
                    try {
                        if (c.contains("anchor")) { t.anchor = c.getLocation("anchor"); t.anchorYaw = (float) c.getDouble("anchorYaw"); }
                        if (c.contains("board")) t.boardLoc = c.getLocation("board");
                        if (c.contains("depot")) { t.depot = c.getLocation("depot"); t.depotDx = c.getDouble("depotDx"); t.depotDz = c.getDouble("depotDz"); }
                    } catch (Exception ignored) { }
                    fromList(c.getList("gear"), t.gear);
                    for (String u : c.getStringList("friends")) t.friends.add(UUID.fromString(u));
                    ConfigurationSection hs = c.getConfigurationSection("horns");
                    if (hs != null) for (String k : hs.getKeys(false)) {
                        String[] parts = hs.getString(k, "OFF|").split("\\|", 2);
                        t.horns.put(k, new Team.HornCfg(Team.Horn.valueOf(parts[0]), parts.length > 1 ? parts[1] : ""));
                    }
                    ConfigurationSection ss = c.getConfigurationSection("stock");
                    if (ss != null) for (String k : ss.getKeys(false)) {
                        Material m = Material.matchMaterial(k);
                        if (m != null) t.stock.put(m, ss.getInt(k));
                    }
                } catch (Exception ex) {
                    plugin.getLogger().warning("Error loading team " + id + ": " + ex.getMessage());
                }
            }
        }
        ConfigurationSection ks = y.getConfigurationSection("kits");
        if (ks != null) {
            for (String owner : ks.getKeys(false)) {
                ConfigurationSection os = ks.getConfigurationSection(owner);
                if (os == null) continue;
                try {
                    UUID u = UUID.fromString(owner);
                    for (String kit : os.getKeys(false)) {
                        ItemStack[] arr = new ItemStack[6];
                        fromList(os.getList(kit), arr);
                        kits.computeIfAbsent(u, x -> new LinkedHashMap<>()).put(kit, arr);
                    }
                } catch (Exception ignored) { }
            }
        }
    }
}
