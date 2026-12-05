package dk.sbot;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Bukkit;
import org.bukkit.block.data.BlockData;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.function.Consumer;

/** Optional: asks Claude to design a build as a list of primitives. Needs ai-builder.api-key in config.yml. */
public class Planner {
    private static final String SYSTEM = """
            You are a Minecraft architect. Reply with ONLY one JSON object, no prose and no code fences:
            {"name":"short_name","ops":[ ... ]}
            Coordinates are relative to the build origin: x = east, y = up (0 = ground level the build stands on), z = south.
            The main entrance must face NORTH (negative z). Keep the build inside x,z in [-32,32] and y in [-8,60].
            Ops (all blocks are Minecraft block data strings such as "minecraft:stone_bricks" or "minecraft:oak_stairs[facing=east,half=bottom]"):
              {"op":"fill","from":[x,y,z],"to":[x,y,z],"block":"..."}          solid cuboid
              {"op":"hollow","from":[x,y,z],"to":[x,y,z],"block":"..."}        shell of a cuboid (open inside)
              {"op":"set","at":[x,y,z],"block":"..."}                           single block (stairs, doors, lanterns, redstone ...)
              {"op":"cylinder","center":[x,y,z],"r":5,"h":8,"block":"...","hollow":true}
              {"op":"sphere","center":[x,y,z],"r":5,"block":"...","hollow":true}
            Later ops overwrite earlier ones. Use "minecraft:air" to carve doors/windows.
            Doors need two ops (half=lower and half=upper). Make it detailed and unique: varied materials, trims, lighting,
            interior furniture, roofs with stairs and slabs, and redstone only when asked. At most 6000 ops.
            """;

    public static boolean enabled(SBotPlugin plugin) {
        return !plugin.getConfig().getString("ai-builder.api-key", "").isBlank();
    }

    public static void plan(SBotPlugin plugin, String description, Palette pal, Consumer<Blueprint> ok, Consumer<String> fail) {
        String key = plugin.getConfig().getString("ai-builder.api-key", "");
        String model = plugin.getConfig().getString("ai-builder.model", "claude-sonnet-5-5");
        int maxTokens = plugin.getConfig().getInt("ai-builder.max-tokens", 8000);
        int maxBlocks = plugin.getConfig().getInt("max-build-blocks", 60000);

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                JsonObject body = new JsonObject();
                body.addProperty("model", model);
                body.addProperty("max_tokens", maxTokens);
                body.addProperty("system", SYSTEM);
                JsonArray msgs = new JsonArray();
                JsonObject m = new JsonObject();
                m.addProperty("role", "user");
                m.addProperty("content", "Build: " + description + "\nPreferred style/palette: " + pal.name);
                msgs.add(m);
                body.add("messages", msgs);

                HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.anthropic.com/v1/messages"))
                        .header("content-type", "application/json")
                        .header("x-api-key", key)
                        .header("anthropic-version", "2023-06-01")
                        .timeout(Duration.ofSeconds(180))
                        .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                        .build();
                HttpResponse<String> resp = HttpClient.newHttpClient().send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() != 200) throw new IllegalStateException("HTTP " + resp.statusCode() + ": " + resp.body());

                JsonObject j = JsonParser.parseString(resp.body()).getAsJsonObject();
                String text = j.getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString();
                int a = text.indexOf('{'), z = text.lastIndexOf('}');
                if (a < 0 || z < a) throw new IllegalStateException("No JSON in reply");
                Blueprint bp = parse(JsonParser.parseString(text.substring(a, z + 1)).getAsJsonObject(), description, maxBlocks);
                Bukkit.getScheduler().runTask(plugin, () -> ok.accept(bp));
            } catch (Exception ex) {
                Bukkit.getScheduler().runTask(plugin, () -> fail.accept(String.valueOf(ex.getMessage())));
            }
        });
    }

    private static int[] xyz(JsonElement e) {
        JsonArray a = e.getAsJsonArray();
        return new int[] { a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt() };
    }

    private static boolean inBounds(int x, int y, int z) {
        return Math.abs(x) <= 40 && Math.abs(z) <= 40 && y >= -12 && y <= 80;
    }

    static Blueprint parse(JsonObject o, String desc, int maxBlocks) {
        Blueprint bp = new Blueprint();
        bp.desc = desc;
        bp.name = Gen.slug(o.has("name") ? o.get("name").getAsString() : desc);
        for (JsonElement el : o.getAsJsonArray("ops")) {
            if (bp.size() > maxBlocks) break;
            JsonObject op = el.getAsJsonObject();
            String kind = op.get("op").getAsString();
            BlockData d;
            try { d = Bukkit.createBlockData(op.get("block").getAsString()); }
            catch (Exception ex) { continue; }
            switch (kind) {
                case "set" -> { int[] p = xyz(op.get("at")); if (inBounds(p[0], p[1], p[2])) bp.put(p[0], p[1], p[2], d); }
                case "fill", "hollow" -> {
                    int[] a = xyz(op.get("from")), b = xyz(op.get("to"));
                    boolean hollow = kind.equals("hollow");
                    int x1 = Math.min(a[0], b[0]), x2 = Math.max(a[0], b[0]);
                    int y1 = Math.min(a[1], b[1]), y2 = Math.max(a[1], b[1]);
                    int z1 = Math.min(a[2], b[2]), z2 = Math.max(a[2], b[2]);
                    for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) {
                        if (hollow && x != x1 && x != x2 && y != y1 && y != y2 && z != z1 && z != z2) continue;
                        if (inBounds(x, y, z)) bp.put(x, y, z, d);
                    }
                }
                case "cylinder" -> {
                    int[] c = xyz(op.get("center"));
                    int r = op.get("r").getAsInt(), h = op.get("h").getAsInt();
                    boolean hollow = op.has("hollow") && op.get("hollow").getAsBoolean();
                    for (int y = 0; y < h; y++) for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
                        double dd = Math.sqrt(x * x + z * z);
                        if (dd > r + 0.3) continue;
                        if (hollow && dd < r - 0.7 && y != 0 && y != h - 1) continue;
                        if (inBounds(c[0] + x, c[1] + y, c[2] + z)) bp.put(c[0] + x, c[1] + y, c[2] + z, d);
                    }
                }
                case "sphere" -> {
                    int[] c = xyz(op.get("center"));
                    int r = op.get("r").getAsInt();
                    boolean hollow = op.has("hollow") && op.get("hollow").getAsBoolean();
                    for (int x = -r; x <= r; x++) for (int y = -r; y <= r; y++) for (int z = -r; z <= r; z++) {
                        double dd = Math.sqrt(x * x + y * y + z * z);
                        if (dd > r + 0.3 || (hollow && dd < r - 0.8)) continue;
                        if (inBounds(c[0] + x, c[1] + y, c[2] + z)) bp.put(c[0] + x, c[1] + y, c[2] + z, d);
                    }
                }
                default -> { }
            }
        }
        if (bp.size() == 0) throw new IllegalStateException("Empty plan");
        return bp;
    }
}
