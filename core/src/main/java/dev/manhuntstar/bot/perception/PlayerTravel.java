package dev.manhuntstar.bot.perception;

import dev.manhuntstar.platform.BlockType;
import dev.manhuntstar.platform.Blocks;
import dev.manhuntstar.platform.GamePlayer;
import dev.manhuntstar.platform.GameWorld;
import dev.manhuntstar.util.Pos;
import dev.manhuntstar.util.Vec3;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The players' trips between worlds, recorded once per tick for all the bots: where each one left a world (and the
 * portal there, if they went through one) and where they showed up in the other. The bots' compass points at that
 * portal, and a bot that goes through it comes out where the player did.
 *
 * <p>A trip went through a portal only if the game said a portal took the player out of that world
 * ({@link #tookPortal}) and had them inside a portal block of it ({@link #touched}, which says which one) just
 * before, and they weren't dead: dying sends them to their spawn, and a teleport by command, even from inside a
 * portal, isn't a trip through it. A Nether portal holds the player inside it for 4 s; an End portal takes them at
 * the first touch.
 */
public final class PlayerTravel {

    /** Half the width of a player's body. */
    private static final double HALF_WIDTH = 0.3;
    /** Ticks from the last time the player was inside a portal to their showing up in another world. */
    static final long TOUCH_TICKS = 3;
    /** Ticks from the game's word that a portal took the player to their showing up in another world. */
    static final long TRANSFER_TICKS = 20;

    /** The portal block a player was last inside, in one world, on {@code tick}. */
    private record Touch(Pos portal, long tick) {
    }

    /** A player left {@code from} (at {@code fromPos}, through {@code portal} or null) and showed up in {@code to} at {@code toPos}. */
    public record Departure(UUID player, GameWorld from, Vec3 fromPos, Pos portal, GameWorld to, Vec3 toPos, long tick) {

        public boolean viaPortal() {
            return portal != null;
        }
    }

    private static final class Last {
        GameWorld world;
        Vec3 pos;
        boolean dead;
        long tick = Long.MIN_VALUE;
    }

    private final Map<UUID, Last> last = new HashMap<>();
    /**
     * Per player, the portal they were last inside in each world (by its id): coming out inside the portal on the
     * other side doesn't hide the one they took.
     */
    private final Map<UUID, Map<UUID, Touch>> touches = new HashMap<>();
    /** Per player, the last tick a portal took them out of each world (by its id). */
    private final Map<UUID, Map<UUID, Long>> transfers = new HashMap<>();
    /** Per player, the last departure from each world (by its id). */
    private final Map<UUID, Map<UUID, Departure>> departures = new HashMap<>();
    /**
     * Per player, the trip that brought them into the world they're in now, while the samples have followed them since:
     * none after they showed up somewhere the samples didn't see them go to (or joined the server again).
     */
    private final Map<UUID, Departure> arrivals = new HashMap<>();

    /** Records where every online player is on this tick; returns the trips between worlds that happened on it. */
    public List<Departure> tick(Collection<? extends GamePlayer> players, long now) {
        List<Departure> out = new ArrayList<>(0);
        Set<UUID> online = new HashSet<>();
        for (GamePlayer p : players) {
            online.add(p.uuid());
            Departure d = record(p.uuid(), p.world(), p.position(), p.isDead(), now);
            if (d != null) {
                out.add(d);
            }
        }
        // the last sample of a player out of the server stays: joining again in another world is a trip the samples
        // missed, which forgets their old departure from the world they were in
        touches.keySet().retainAll(online);
        transfers.keySet().retainAll(online);
        return out;
    }

    /** The game has the player inside the portal block {@code portal} of world {@code world} on tick {@code now}. */
    public void touched(UUID player, UUID world, Pos portal, long now) {
        touches.computeIfAbsent(player, k -> new HashMap<>()).put(world, new Touch(portal, now));
    }

    /** The game says a portal is taking the player out of world {@code from} on tick {@code now} (not a command). */
    public void tookPortal(UUID player, UUID from, long now) {
        transfers.computeIfAbsent(player, k -> new HashMap<>()).put(from, now);
    }

    /** Records one player's position (and whether they're dead); a change of world from the tick before is a trip. */
    Departure record(UUID player, GameWorld world, Vec3 pos, boolean dead, long now) {
        Last l = last.computeIfAbsent(player, k -> new Last());
        if (l.world == null) {
            // the player's first sample (they joined the server again): how they got where they are isn't known
            arrivals.remove(player);
        }
        Departure d = null;
        if (l.world != null && !l.world.id().equals(world.id())) {
            if (l.tick == now - 1) {
                Pos portal = l.dead ? null : portalTaken(player, l.world, now);
                d = new Departure(player, l.world, l.pos, portal, world, pos, now);
                departures.computeIfAbsent(player, k -> new HashMap<>()).put(l.world.id(), d);
                arrivals.put(player, d);
            } else {
                // a trip the samples missed (left and joined again elsewhere): how they left that world isn't known
                Map<UUID, Departure> m = departures.get(player);
                if (m != null) {
                    m.remove(l.world.id());
                }
                // nor how they got to this one: an older arrival here was an earlier visit
                arrivals.remove(player);
            }
            // this departure used up what said how the player left that world: a later one needs its own
            forgetEvidence(player, l.world.id());
        }
        l.world = world;
        l.pos = pos;
        l.dead = dead;
        l.tick = now;
        return d;
    }

    /** The portal block of {@code from} the player was inside just before showing up elsewhere on {@code now}, or null. */
    private Pos portalTaken(UUID player, GameWorld from, long now) {
        Map<UUID, Long> left = transfers.get(player);
        Long transfer = left == null ? null : left.get(from.id());
        if (transfer == null || now - transfer > TRANSFER_TICKS) {
            return null;
        }
        Map<UUID, Touch> m = touches.get(player);
        Touch t = m == null ? null : m.get(from.id());
        return t != null && now - t.tick() <= TOUCH_TICKS ? t.portal() : null;
    }

    private void forgetEvidence(UUID player, UUID world) {
        Map<UUID, Long> left = transfers.get(player);
        if (left != null) {
            left.remove(world);
        }
        Map<UUID, Touch> m = touches.get(player);
        if (m != null) {
            m.remove(world);
        }
    }

    /** The player's last departure from this world, or null. */
    public Departure departureFrom(UUID player, UUID world) {
        Map<UUID, Departure> m = departures.get(player);
        return m == null ? null : m.get(world);
    }

    /**
     * The trip that brought the player into this world on their visit there now, or null: they aren't there, or they
     * showed up there in a way the samples didn't see (an arrival from an earlier visit isn't where they came in).
     */
    public Departure arrivalIn(UUID player, UUID world) {
        Departure d = arrivals.get(player);
        return d != null && d.to().id().equals(world) ? d : null;
    }

    /**
     * A new hunt: the old trips don't count, and the positions of the last one aren't where a player was the tick
     * before (the first sample of the hunt is where a trip can start from).
     */
    public void clear() {
        departures.clear();
        arrivals.clear();
        last.clear();
        touches.clear();
        transfers.clear();
    }

    /**
     * The Nether or End portal block a body at {@code at} is standing in (or falling into), or null: one in the columns
     * the body is in, not one next to it. It finds the portal a player or a bot came out of on arriving.
     */
    public static Pos findPortal(GameWorld w, Vec3 at) {
        Pos c = at.toPos();
        int minX = (int) Math.floor(at.x() - HALF_WIDTH);
        int maxX = (int) Math.floor(at.x() + HALF_WIDTH);
        int minZ = (int) Math.floor(at.z() - HALF_WIDTH);
        int maxZ = (int) Math.floor(at.z() + HALF_WIDTH);
        // the body can span a chunk border: reading a block of an unloaded chunk would load it on the server thread
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                if (!w.isChunkLoaded(x >> 4, z >> 4)) {
                    return null;
                }
            }
        }
        Pos best = null;
        double bestDist = Double.MAX_VALUE;
        for (int dy = -2; dy <= 2; dy++) {
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    Pos p = new Pos(x, c.y() + dy, z);
                    BlockType t = w.type(p.x(), p.y(), p.z());
                    if (t != Blocks.NETHER_PORTAL && t != Blocks.END_PORTAL) {
                        continue;
                    }
                    double d = Vec3.center(p).distanceToSqr(at);
                    if (d < bestDist) {
                        bestDist = d;
                        best = p;
                    }
                }
            }
        }
        return best;
    }
}
