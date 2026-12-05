package dk.sbot;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;

public class SBotPlugin extends JavaPlugin {
    public NamespacedKey keyOwner, keyTeam, keyReq, keyCtl, keyBoard, keyNum;
    public TeamManager teams;
    public BotFactory factory;
    public Builds builds;
    public Builder builder;
    public AI ai;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        keyOwner = new NamespacedKey(this, "owner");
        keyTeam = new NamespacedKey(this, "team");
        keyNum = new NamespacedKey(this, "num");
        keyReq = new NamespacedKey(this, "request_sign");
        keyCtl = new NamespacedKey(this, "control_sign");
        keyBoard = new NamespacedKey(this, "board_sign");
        teams = new TeamManager(this);
        teams.load();
        factory = new BotFactory(this);
        builds = new Builds(this);
        builder = new Builder(this);
        ai = new AI(this);

        Bukkit.getPluginManager().registerEvents(new Events(this), this);
        Bukkit.getPluginManager().registerEvents(new SignEvents(this), this);
        PluginCommand cmd = getCommand("sbot");
        if (cmd != null) {
            SBotCommand handler = new SBotCommand(this);
            cmd.setExecutor(handler);
            cmd.setTabCompleter(handler);
        }

        Bukkit.getWorlds().forEach(w -> { for (Entity en : w.getEntities()) registerIfBot(en); });

        Bukkit.getScheduler().runTaskTimer(this, ai::tick, 1L, 1L);
        long every = Math.max(1, getConfig().getInt("autosave-minutes", 5)) * 20L * 60L;
        Bukkit.getScheduler().runTaskTimer(this, teams::save, every, every);
        getLogger().info("SBot ready. Type /sbot commands.");
    }

    @Override
    public void onDisable() {
        if (teams != null) {
            for (Team t : teams.all()) t.removeSign();
            teams.save();
        }
    }

    public void registerIfBot(Entity en) {
        if (!(en instanceof LivingEntity le)) return;
        String o = le.getPersistentDataContainer().get(keyOwner, PersistentDataType.STRING);
        String tn = le.getPersistentDataContainer().get(keyTeam, PersistentDataType.STRING);
        if (o == null || tn == null || teams.byId.containsKey(le.getUniqueId())) return;
        try {
            Team t = teams.getOrCreate(UUID.fromString(o), tn);
            teams.registerBot(t, le);
        } catch (IllegalArgumentException ignored) { }
    }
}
