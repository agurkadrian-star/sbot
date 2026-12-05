package dk.sbot;

import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;

import java.util.List;
import java.util.UUID;

/** Runtime state of one bot (the mob itself is stored by the server). */
public class Bot {
    public final UUID id;
    public LivingEntity e;
    public final Team team;
    public int index;
    public int num;                 // stable bot number inside the team (used by name patterns)
    public boolean retreating;      // auto-retreat when hurt

    // combat
    public LivingEntity target;
    public LivingEntity retaliateTarget;
    public int retaliateUntil;
    public int atkCool, strafeTicks, strafeDir = 1;
    public int airState, airTicks;          // 0 ground, 1 rising/climbing, 2 diving
    public double apexY;

    // movement
    public int stuck;
    public double lastX, lastZ;
    public boolean blockedHigh;
    public int lastBuild = -100;

    // digging (mine / gather / goto-allow)
    public Block mineBlock;
    public int mineProgress, mineNeed, pickCd, navCd;
    public boolean gathering;

    // construction
    public int cur = -1, curVersion = -1, placeCd;

    // pathfinding (goto)
    public List<Pathfinder.Step> path;
    public int pathIdx, pathAge, pathFails;
    public int[] pathGoal;

    public Bot(LivingEntity e, Team team) {
        this.e = e;
        this.id = e.getUniqueId();
        this.team = team;
    }

    public boolean valid() { return e != null && e.isValid(); }
}
