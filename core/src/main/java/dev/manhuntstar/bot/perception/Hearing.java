package dev.manhuntstar.bot.perception;

import static dev.manhuntstar.bot.perception.PerceptionTuning.SOUND_RANGE;
import static dev.manhuntstar.bot.perception.PerceptionTuning.SOUND_RANGE_SPRINTING;

import dev.manhuntstar.platform.BlockTrait;
import dev.manhuntstar.platform.GameWorld;
import dev.manhuntstar.util.Pos;
import dev.manhuntstar.util.Vec3;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * What the bots hear: the vibrations a sculk sensor would pick up from a player (the platform reports them already
 * filtered by the game's rules, e.g. no steps while sneaking). Short range, longer with the player sprinting, and
 * wool between the source and the bot stops them, as it does for the sculk.
 */
public final class Hearing {

    private Hearing() {
    }

    /** At most one sound per player every {@link PerceptionTuning#SOUND_INTERVAL_TICKS} ticks (each step is a vibration). */
    public static final class Throttle {

        private final Map<UUID, Long> last = new HashMap<>();

        /** The player's vibration on {@code now} is heard (and the next ones only after the interval). */
        public boolean allow(UUID player, long now) {
            Long t = last.get(player);
            if (t != null && now >= t && now - t < PerceptionTuning.SOUND_INTERVAL_TICKS) {
                return false;
            }
            last.put(player, now);
            return true;
        }

        public void clear() {
            last.clear();
        }
    }

    /** A bot with its ears at {@code ear} hears a vibration at {@code source}. */
    public static boolean hears(GameWorld w, Vec3 ear, Vec3 source, boolean sprinting) {
        double range = sprinting ? SOUND_RANGE_SPRINTING : SOUND_RANGE;
        return ear.distanceToSqr(source) <= range * range && !occluded(w, source, ear);
    }

    /**
     * A block that stops vibrations (wool) on the way between the two points (their own blocks don't count). The line
     * is followed block by block, through every face it crosses, so it can't skip a block it only clips at a corner.
     */
    static boolean occluded(GameWorld w, Vec3 from, Vec3 to) {
        Pos b = to.toPos();
        Pos p = from.toPos();
        int x = p.x();
        int y = p.y();
        int z = p.z();
        Vec3 d = to.subtract(from);
        int stepX = (int) Math.signum(d.x());
        int stepY = (int) Math.signum(d.y());
        int stepZ = (int) Math.signum(d.z());
        // how far along the line (0 at from, 1 at to) the next face on each axis is, and the distance between two faces
        double deltaX = stepX == 0 ? Double.POSITIVE_INFINITY : 1.0 / Math.abs(d.x());
        double deltaY = stepY == 0 ? Double.POSITIVE_INFINITY : 1.0 / Math.abs(d.y());
        double deltaZ = stepZ == 0 ? Double.POSITIVE_INFINITY : 1.0 / Math.abs(d.z());
        double nextX = stepX == 0 ? Double.POSITIVE_INFINITY : (stepX > 0 ? x + 1 - from.x() : from.x() - x) * deltaX;
        double nextY = stepY == 0 ? Double.POSITIVE_INFINITY : (stepY > 0 ? y + 1 - from.y() : from.y() - y) * deltaY;
        double nextZ = stepZ == 0 ? Double.POSITIVE_INFINITY : (stepZ > 0 ? z + 1 - from.z() : from.z() - z) * deltaZ;
        // one face per step, as many as there are blocks between the two (the line ends in the listener's block)
        int faces = Math.abs(b.x() - x) + Math.abs(b.y() - y) + Math.abs(b.z() - z);
        for (int i = 0; i < faces; i++) {
            if (nextX < nextY && nextX < nextZ) {
                x += stepX;
                nextX += deltaX;
            } else if (nextY < nextZ) {
                y += stepY;
                nextY += deltaY;
            } else {
                z += stepZ;
                nextZ += deltaZ;
            }
            boolean listener = x == b.x() && y == b.y() && z == b.z();
            if (!listener && w.type(x, y, z).is(BlockTrait.OCCLUDES_VIBRATIONS)) {
                return true;
            }
        }
        return false;
    }
}
