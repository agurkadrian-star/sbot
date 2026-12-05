package dk.sbot;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Saved blueprints live in plugins/SBot/builds/<name>.json so every build can be rebuilt later. */
public class Builds {
    private final SBotPlugin plugin;

    public Builds(SBotPlugin plugin) { this.plugin = plugin; }

    private File dir() {
        File d = new File(plugin.getDataFolder(), "builds");
        d.mkdirs();
        return d;
    }

    private File file(String name) { return new File(dir(), Gen.slug(name) + ".json"); }

    public boolean exists(String name) { return file(name).exists(); }

    /** Saves under a unique name (name, name_2, ...) unless overwrite is true. Returns the final name. */
    public String save(Blueprint bp, boolean overwrite) {
        String base = Gen.slug(bp.name);
        String name = base;
        int i = 2;
        while (!overwrite && exists(name)) name = base + "_" + (i++);
        bp.name = name;
        try {
            Files.writeString(file(name).toPath(), bp.toJson().toString(), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            plugin.getLogger().warning("Could not save build " + name + ": " + ex.getMessage());
        }
        return name;
    }

    public Blueprint load(String name) {
        File f = file(name);
        if (!f.exists()) return null;
        try {
            JsonObject o = JsonParser.parseString(Files.readString(f.toPath(), StandardCharsets.UTF_8)).getAsJsonObject();
            return Blueprint.fromJson(o);
        } catch (Exception ex) {
            plugin.getLogger().warning("Could not load build " + name + ": " + ex.getMessage());
            return null;
        }
    }

    public boolean delete(String name) { return file(name).delete(); }

    public List<String> list() {
        List<String> l = new ArrayList<>();
        File[] fs = dir().listFiles((d, n) -> n.endsWith(".json"));
        if (fs != null) for (File f : fs) l.add(f.getName().substring(0, f.getName().length() - 5));
        l.sort(String::compareTo);
        return l;
    }
}
