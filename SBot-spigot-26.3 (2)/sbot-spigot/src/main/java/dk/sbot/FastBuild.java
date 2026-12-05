package dk.sbot;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;

import java.lang.reflect.Method;
import java.util.List;

/** Instant block placement. Uses WorldEdit (via reflection) when installed, else plain Bukkit batches. */
public class FastBuild {
    private static boolean weBroken = false;

    public static boolean worldEditPresent() {
        return !weBroken && Bukkit.getPluginManager().getPlugin("WorldEdit") != null;
    }

    public static void apply(World w, List<Team.Placement> list, boolean preferWE) {
        if (list.isEmpty()) return;
        if (preferWE && worldEditPresent() && viaWE(w, list)) return;
        for (Team.Placement p : list) w.getBlockAt(p.x(), p.y(), p.z()).setBlockData(p.data(), false);
    }

    private static boolean viaWE(World w, List<Team.Placement> list) {
        try {
            Class<?> weC = Class.forName("com.sk89q.worldedit.WorldEdit");
            Object we = weC.getMethod("getInstance").invoke(null);
            Class<?> adapterC = Class.forName("com.sk89q.worldedit.bukkit.BukkitAdapter");
            Object weWorld = adapterC.getMethod("adapt", World.class).invoke(null, w);
            Class<?> weWorldC = Class.forName("com.sk89q.worldedit.world.World");
            Object session = we.getClass().getMethod("newEditSession", weWorldC).invoke(we, weWorld);
            Class<?> bv3 = Class.forName("com.sk89q.worldedit.math.BlockVector3");
            Method at = bv3.getMethod("at", int.class, int.class, int.class);
            Method adaptData = adapterC.getMethod("adapt", BlockData.class);
            Method setBlock = null;
            for (Method m : session.getClass().getMethods()) {
                if (m.getName().equals("setBlock") && m.getParameterCount() == 2 && m.getParameterTypes()[0] == bv3
                        && m.getParameterTypes()[1].getName().equals("com.sk89q.worldedit.world.block.BlockStateHolder")) {
                    setBlock = m;
                    break;
                }
            }
            if (setBlock == null) throw new NoSuchMethodException("EditSession#setBlock");
            for (Team.Placement p : list) {
                Object vec = at.invoke(null, p.x(), p.y(), p.z());
                setBlock.invoke(session, vec, adaptData.invoke(null, p.data()));
            }
            session.getClass().getMethod("close").invoke(session);
            return true;
        } catch (Throwable t) {
            weBroken = true;
            Bukkit.getLogger().warning("[SBot] WorldEdit hook failed (" + t + "); using built-in fast placement.");
            return false;
        }
    }
}
