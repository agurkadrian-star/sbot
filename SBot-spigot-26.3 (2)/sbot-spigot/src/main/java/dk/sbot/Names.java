package dk.sbot;

import java.util.Random;
import java.util.UUID;

/** Name patterns for bots. Placeholders: {n} bot number, {team}, {rand} 4 digits, {rname} random username. */
public class Names {
    private static final String[] A = { "Shadow", "Dark", "Iron", "Silent", "Crimson", "Frost", "Storm", "Night",
            "Wild", "Swift", "Grim", "Ghost", "Ash", "Void", "Rogue", "Steel" };
    private static final String[] B = { "Wolf", "Raven", "Blade", "Viper", "Fox", "Knight", "Hawk", "Reaper",
            "Ranger", "Falcon", "Golem", "Shade", "Fang", "Warden", "Lynx", "Cobra" };

    /** Returns the display name for a bot or null if the team has no name pattern. Stable for the same bot. */
    public static String format(Team t, int num, UUID id) {
        String p = t.nameTag;
        if (p == null) return null;
        Random r = new Random(id.getMostSignificantBits() ^ (num * 31L));
        String rname = A[r.nextInt(A.length)] + B[r.nextInt(B.length)] + (10 + r.nextInt(90));
        String out = p.replace("{n}", String.valueOf(num)).replace("{team}", t.name)
                .replace("{rand}", String.valueOf(1000 + r.nextInt(9000))).replace("{rname}", rname);
        return out.length() > 40 ? out.substring(0, 40) : out;
    }
}
