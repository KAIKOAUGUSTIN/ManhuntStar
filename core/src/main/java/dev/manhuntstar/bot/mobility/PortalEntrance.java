package dev.manhuntstar.bot.mobility;

import dev.manhuntstar.bot.Bot;
import dev.manhuntstar.bot.BotManager;
import dev.manhuntstar.platform.BlockTrait;
import dev.manhuntstar.platform.BlockType;
import dev.manhuntstar.platform.Blocks;
import dev.manhuntstar.platform.Dimension;
import dev.manhuntstar.platform.GameBlock;
import dev.manhuntstar.platform.GamePlayer;
import dev.manhuntstar.platform.GameWorld;
import dev.manhuntstar.platform.Place;
import dev.manhuntstar.platform.Platform;
import dev.manhuntstar.platform.SoundCategory;
import dev.manhuntstar.platform.Sounds;
import dev.manhuntstar.util.ChunkTickets;
import dev.manhuntstar.util.Face;
import dev.manhuntstar.util.Pos;
import dev.manhuntstar.util.Vec3;
import dev.manhuntstar.util.WorldUtil;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Bots with no portal to follow the target to another dimension (the player died and came back in another
 * world, or was teleported): after 30–60 s (a tenth of that in the End), a Nether portal appears near where the
 * player arrived in that world (not where they are now: the bots don't know that) and the bots come out of it
 * one by one. With {@code tactics.portal-entrance} off, they arrive hidden near that point, without a portal.
 */
public final class PortalEntrance {

    private static final int[][] FRAME = {{-1, -1}, {0, -1}, {1, -1}, {2, -1}, {-1, 0}, {-1, 1}, {-1, 2}, {2, 0}, {2, 1}, {2, 2}, {-1, 3}, {0, 3}, {1, 3}, {2, 3}};
    /** How long the entrance waits for the place where the player arrived to load before the bots ask again. */
    private static final int LOAD_WAIT_TICKS = 200;

    private final BotManager manager;
    private final UUID playerId;
    private final UUID worldId;
    /** Where the player arrived in the world the bots go to. */
    private final Vec3 anchor;
    private final List<Bot> bots;
    private int timer;
    private boolean portalSpawned;
    private Pos portalPos;
    private int nextDelay;
    private int index;
    private boolean finished;
    /** The chunks around where the player arrived that the entrance keeps loaded until the bots are over there. */
    private final Set<Long> tickets = new HashSet<>();
    /** Those chunks it asked to load in the background (once each). */
    private final Set<Long> loading = new HashSet<>();
    private GameWorld ticketWorld;
    private int loadWait;

    public PortalEntrance(BotManager manager, GamePlayer player, Vec3 anchor, List<Bot> bots) {
        this.manager = manager;
        this.playerId = player.uuid();
        this.worldId = player.world().id();
        this.anchor = anchor;
        this.bots = new ArrayList<>(bots);
        int min = manager.plugin().settings().minNetherDelay.value() * 20;
        int max = manager.plugin().settings().maxNetherDelay.value() * 20;
        if (player.world().dimension() == Dimension.THE_END) {
            min /= 10;
            max /= 10;
        }
        timer = max > min ? min + ThreadLocalRandom.current().nextInt(max - min + 1) : min;
    }

    public UUID playerId() {
        return playerId;
    }

    public UUID worldId() {
        return worldId;
    }

    public boolean isFinished() {
        return finished;
    }

    public void tick() {
        GamePlayer player = Platform.server().player(playerId);
        if (player == null || !player.world().id().equals(worldId)) {
            abort();
            return;
        }
        if (timer > 0) {
            timer--;
            return;
        }
        if (!portalSpawned) {
            // that place may have unloaded since, with the player gone far from it: the entrance loads it, as a bot
            // standing there would, and reads nothing there until it is loaded
            if (!holdArea(player.world())) {
                if (++loadWait > LOAD_WAIT_TICKS) {
                    abort();
                }
                return;
            }
            portalSpawned = true;
            if (manager.plugin().settings().portalEntrance.on()) {
                spawnPortal(player.world());
            }
            nextDelay = 6 + ThreadLocalRandom.current().nextInt(27);
            return;
        }
        if (index >= bots.size()) {
            finish();
            return;
        }
        if (nextDelay > 0) {
            nextDelay--;
            return;
        }
        arrive(bots.get(index++), player);
        nextDelay = 6 + ThreadLocalRandom.current().nextInt(27);
        if (index >= bots.size()) {
            finish();
        }
    }

    /** The match ended: the bots that hadn't arrived stay where they are. */
    public void cancel() {
        abort();
    }

    private void abort() {
        for (Bot b : bots) {
            b.brain().setTeleporting(false);
        }
        finish();
    }

    private void finish() {
        finished = true;
        // the bots that came over hold their own chunks from now on
        ChunkTickets chunkTickets = manager.plugin().chunkTickets();
        for (long k : tickets) {
            chunkTickets.release(ticketWorld, k);
        }
        tickets.clear();
    }

    /** Keeps the 3x3 chunks around where the player arrived loaded until the entrance ends; true once they all are. */
    private boolean holdArea(GameWorld w) {
        ticketWorld = w;
        return holdArea(w, anchor.toPos(), manager.plugin().chunkTickets(), tickets, loading);
    }

    /**
     * Holds each of the 3x3 chunks around {@code c} with a ticket ({@code held}) once it is loaded; one that isn't is
     * first loaded in the background ({@code loading}): on Paper the ticket would load it on the server thread. True
     * once they are all held.
     */
    static boolean holdArea(GameWorld w, Pos c, ChunkTickets chunkTickets, Set<Long> held, Set<Long> loading) {
        boolean all = true;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int cx = (c.x() >> 4) + dx;
                int cz = (c.z() >> 4) + dz;
                long k = ChunkTickets.key(cx, cz);
                if (held.contains(k)) {
                    continue;
                }
                if (w.isChunkLoaded(cx, cz)) {
                    held.add(k);
                    chunkTickets.acquire(w, k);
                } else {
                    all = false;
                    if (loading.add(k)) {
                        w.loadChunkAsync(cx, cz);
                    }
                }
            }
        }
        return all;
    }

    private void arrive(Bot bot, GamePlayer player) {
        if (!bot.isAlive()) {
            return;
        }
        GameWorld w = player.world();
        Pos spot = portalPos != null ? exitSpot(w, portalPos) : hiddenSpot(w, anchor.toPos());
        if (spot == null) {
            // nowhere safe to come out (by the portal, or near where the player arrived): the bot stays, and asks again
            // for a way over
            bot.brain().setTeleporting(false);
            return;
        }
        Place dest = new Place(w, spot.x() + 0.5, spot.y() + 0.1, spot.z() + 0.5, ThreadLocalRandom.current().nextFloat() * 360f, 0f);
        manager.teleportBot(bot, dest);
        bot.brain().setTeleporting(false);
        w.playSound(dest.pos(), portalPos != null ? Sounds.BLOCK_PORTAL_TRAVEL : Sounds.ENTITY_ENDERMAN_TELEPORT, SoundCategory.PLAYERS, 0.6f, 1f);
    }

    // ------------------------------------------------------------------ portal

    private void spawnPortal(GameWorld w) {
        portalPos = findPortalLocation(w);
        boolean end = w.dimension() == Dimension.THE_END;
        if (portalPos == null) {
            portalPos = anchor.toPos().relative(Face.fromYaw(ThreadLocalRandom.current().nextFloat() * 360f), 15);
        }
        // reading or placing a block of an unloaded chunk would load it (or generate it) on the server thread: with
        // the spot's chunks unloaded no portal appears, and the bots arrive hidden as without the portal entrance
        if (!loadedAround(w, portalPos, 2)) {
            portalPos = null;
            return;
        }
        if (end) {
            if (!WorldUtil.blocksMotion(w, portalPos.below())) {
                for (int x = -1; x <= 1; x++) {
                    for (int z = -1; z <= 1; z++) {
                        GameBlock b = w.block(portalPos.offset(x, -1, z));
                        if (!b.type().is(BlockTrait.SOLID)) {
                            b.setType(Blocks.OBSIDIAN);
                        }
                    }
                }
            }
            return;
        }
        buildNetherPortal(w, portalPos);
        manager.plugin().pathService().invalidate(w, portalPos);
    }

    /** 2x3 portal with an obsidian frame along the X axis, obsidian floor where there is no support. */
    public static void buildNetherPortal(GameWorld w, Pos pos) {
        for (int x = -1; x <= 2; x++) {
            for (int z = -1; z <= 2; z++) {
                GameBlock floor = w.block(pos.offset(x, -1, z));
                if (!floor.type().is(BlockTrait.SOLID) || floor.type() == Blocks.LAVA) {
                    floor.setType(Blocks.OBSIDIAN);
                }
            }
        }
        for (int x = -1; x <= 2; x++) {
            for (int y = 0; y <= 3; y++) {
                w.block(pos.offset(x, y, 0)).setType(Blocks.AIR, false);
            }
        }
        for (int[] f : FRAME) {
            w.block(pos.offset(f[0], f[1], 0)).setType(Blocks.OBSIDIAN, false);
        }
        for (int x = 0; x <= 1; x++) {
            for (int y = 0; y <= 2; y++) {
                w.block(pos.offset(x, y, 0)).setPortalX();
            }
        }
    }

    /** Ground 10–30 blocks from where the player arrived (in loaded chunks). */
    private Pos findPortalLocation(GameWorld w) {
        Vec3 pp = anchor;
        boolean nether = w.dimension() == Dimension.NETHER;
        boolean end = w.dimension() == Dimension.THE_END;
        for (int dist = 30; dist >= 10; dist -= 5) {
            for (int i = 0; i < 12; i++) {
                double angle = Math.toRadians(i * 30);
                int tx = (int) (pp.x() + Math.cos(angle) * dist);
                int tz = (int) (pp.z() + Math.sin(angle) * dist);
                // the whole portal, with its floor, goes where the chunks are loaded
                if (!loadedAround(w, new Pos(tx, 0, tz), 2)) {
                    continue;
                }
                Pos candidate = null;
                if (nether) {
                    int start = Math.max(5, (int) pp.y() - 20);
                    int endY = Math.min(120, (int) pp.y() + 40);
                    for (int y = start; y < endY; y++) {
                        Pos p = new Pos(tx, y, tz);
                        if (WorldUtil.blocksMotion(w, p) && !WorldUtil.isLava(w, p) && WorldUtil.isAir(w, p.above()) && WorldUtil.isAir(w, p.above(2))) {
                            candidate = p.above();
                            break;
                        }
                    }
                } else if (end) {
                    int ty = WorldUtil.surfaceY(w, tx, tz);
                    if (ty > w.minHeight() + 1) {
                        candidate = new Pos(tx, ty, tz);
                    }
                } else {
                    candidate = new Pos(tx, WorldUtil.surfaceYNoLeaves(w, tx, tz), tz);
                }
                if (candidate == null || WorldUtil.isLava(w, candidate.below()) || WorldUtil.isLava(w, candidate)
                        || !WorldUtil.blocksMotion(w, candidate.below())) {
                    continue;
                }
                return candidate;
            }
        }
        return end ? new Pos((int) pp.x() + 5, (int) pp.y(), (int) pp.z() + 5) : null;
    }

    /**
     * A safe spot beside the portal to come out on, or null: all blocked, or in chunks that unloaded since the portal
     * appeared (reading them would load them).
     */
    static Pos exitSpot(GameWorld w, Pos base) {
        Pos[] preferred = {base.offset(0, 0, 1), base.offset(1, 0, 1), base.offset(0, 0, -1), base.offset(1, 0, -1), base.offset(-2, 0, 0), base.offset(3, 0, 0)};
        for (Pos c : preferred) {
            if (isSafeSpot(w, c)) {
                return c;
            }
        }
        for (int r = 1; r <= 4; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    Pos c = base.offset(dx, 0, dz);
                    if (isSafeSpot(w, c)) {
                        return c;
                    }
                }
            }
        }
        return null;
    }

    /**
     * A safe spot out of the player's sight, 15–40 blocks away (entrance without a portal); without one, where the
     * player arrived if it's safe to stand there, or null.
     */
    private static Pos hiddenSpot(GameWorld w, Pos center) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int i = 0; i < 30; i++) {
            int x = center.x() + r.nextInt(50) - 25;
            int z = center.z() + r.nextInt(50) - 25;
            if (!w.isChunkLoaded(x >> 4, z >> 4)) {
                continue;
            }
            if (w.dimension() == Dimension.NETHER) {
                for (int y = Math.min(w.maxHeight() - 3, center.y() + 24); y >= Math.max(w.minHeight() + 2, center.y() - 24); y--) {
                    Pos c = new Pos(x, y, z);
                    if (isSafeSpot(w, c)) {
                        return c;
                    }
                }
            } else {
                Pos c = new Pos(x, WorldUtil.surfaceY(w, x, z), z);
                if (isSafeSpot(w, c)) {
                    return c;
                }
            }
        }
        // the spot may be blocked by now, or in a chunk that isn't loaded (reading it would load it)
        return WorldUtil.isLoaded(w, center) && isSafeSpot(w, center) ? center : null;
    }

    static boolean isSafeSpot(GameWorld w, Pos c) {
        // the blocks around it too: the spot can be at a chunk border
        if (!loadedAround(w, c, 1) || !WorldUtil.isSafeStand(w, c)) {
            return false;
        }
        BlockType feet = w.block(c).type();
        BlockType head = w.block(c.above()).type();
        if (feet == Blocks.NETHER_PORTAL || head == Blocks.NETHER_PORTAL) {
            return false;
        }
        int open = WorldUtil.countOpenSides(w, c);
        return w.dimension() == Dimension.NETHER ? open >= 2 : open >= 1;
    }

    /** Every chunk within {@code r} blocks (on X and Z) of {@code c} is loaded. */
    private static boolean loadedAround(GameWorld w, Pos c, int r) {
        for (int cx = (c.x() - r) >> 4; cx <= (c.x() + r) >> 4; cx++) {
            for (int cz = (c.z() - r) >> 4; cz <= (c.z() + r) >> 4; cz++) {
                if (!w.isChunkLoaded(cx, cz)) {
                    return false;
                }
            }
        }
        return true;
    }
}
