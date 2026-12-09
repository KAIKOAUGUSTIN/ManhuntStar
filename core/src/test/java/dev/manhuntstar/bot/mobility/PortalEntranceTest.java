package dev.manhuntstar.bot.mobility;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.manhuntstar.platform.BlockTrait;
import dev.manhuntstar.platform.BlockType;
import dev.manhuntstar.platform.FakeWorld;
import dev.manhuntstar.platform.GameBlock;
import dev.manhuntstar.util.ChunkTickets;
import dev.manhuntstar.util.Pos;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Where the bots come out when they arrive in the target's world. */
class PortalEntranceTest {

    private static final BlockType AIR = BlockType.register(0, "AIR", 0, BlockTrait.AIR, BlockTrait.REPLACEABLE);
    private static final BlockType STONE = BlockType.register(1, "STONE", 1.5f, BlockTrait.SOLID);

    @Test
    void aSpotReadsNoBlockOfAnUnloadedChunk() {
        // flat ground with only chunk 0, 0 loaded: reading a block of another chunk would load it on the server thread
        FakeWorld w = new FakeWorld(p -> p.y() <= 63 ? STONE : AIR) {
            @Override
            public boolean isChunkLoaded(int chunkX, int chunkZ) {
                return chunkX == 0 && chunkZ == 0;
            }

            @Override
            public BlockType type(int x, int y, int z) {
                assertTrue(isChunkLoaded(x >> 4, z >> 4), "read a block of an unloaded chunk");
                return super.type(x, y, z);
            }

            @Override
            public GameBlock block(int x, int y, int z) {
                assertTrue(isChunkLoaded(x >> 4, z >> 4), "read a block of an unloaded chunk");
                return super.block(x, y, z);
            }
        };
        assertTrue(PortalEntrance.isSafeSpot(w, new Pos(8, 64, 8)));
        assertFalse(PortalEntrance.isSafeSpot(w, new Pos(15, 64, 8)), "its side is in chunk 1, 0, not loaded");
    }

    @Test
    void theEntranceTicketsOnlyLoadedChunksAndLoadsTheOthersInTheBackground() {
        Set<String> loaded = new HashSet<>(Set.of("0,0"));
        FakeWorld w = new FakeWorld(p -> AIR) {
            @Override
            public boolean isChunkLoaded(int chunkX, int chunkZ) {
                return loaded.contains(chunkX + "," + chunkZ);
            }
        };
        ChunkTickets chunkTickets = new ChunkTickets();
        Set<Long> held = new HashSet<>();
        Set<Long> loading = new HashSet<>();
        Pos arrived = new Pos(8, 64, 8);
        assertFalse(PortalEntrance.holdArea(w, arrived, chunkTickets, held, loading));
        // on Paper a ticket on a chunk that isn't loaded would load it on the server thread
        assertEquals(Set.of("0,0"), w.chunkTickets, "only the loaded chunk gets a ticket");
        assertEquals(8, w.chunkLoads.size(), "the other eight load in the background");
        w.chunkLoads.clear();
        assertFalse(PortalEntrance.holdArea(w, arrived, chunkTickets, held, loading));
        assertTrue(w.chunkLoads.isEmpty(), "asked once each");
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                loaded.add(x + "," + z);
            }
        }
        assertTrue(PortalEntrance.holdArea(w, arrived, chunkTickets, held, loading));
        assertEquals(9, w.chunkTickets.size(), "all nine held once loaded");
    }

    @Test
    void aPortalWithNoSafeSpotBesideItGivesNoExit() {
        assertEquals(new Pos(8, 64, 9), PortalEntrance.exitSpot(new FakeWorld(p -> p.y() <= 63 ? STONE : AIR), new Pos(8, 64, 8)));
        assertNull(PortalEntrance.exitSpot(new FakeWorld(p -> STONE), new Pos(8, 64, 8)), "walled in: no room anywhere beside it");
        FakeWorld unloaded = new FakeWorld(p -> p.y() <= 63 ? STONE : AIR) {
            @Override
            public boolean isChunkLoaded(int chunkX, int chunkZ) {
                return false;
            }
        };
        assertNull(PortalEntrance.exitSpot(unloaded, new Pos(8, 64, 8)), "the chunks around the portal unloaded since");
    }
}
