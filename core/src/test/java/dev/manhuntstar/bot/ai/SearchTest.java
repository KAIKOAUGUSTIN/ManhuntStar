package dev.manhuntstar.bot.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import dev.manhuntstar.bot.ai.Search.Kind;
import dev.manhuntstar.platform.BlockType;
import dev.manhuntstar.platform.Blocks;
import dev.manhuntstar.platform.FakeWorld;
import dev.manhuntstar.util.Pos;
import dev.manhuntstar.util.Vec3;
import org.junit.jupiter.api.Test;

/** Where a bot goes after a target nobody on its team sees, in order. */
class SearchTest {

    @Test
    void inTheTargetsWorld() {
        assertEquals(Kind.CLUE, Search.pick(false, false, false, false, true, true, true, true), "a clue first");
        assertEquals(Kind.TOWER, Search.pick(false, false, false, false, false, true, true, true));
        assertEquals(Kind.DIG, Search.pick(false, false, false, false, false, false, true, true));
        assertEquals(Kind.COMPASS, Search.pick(false, false, false, false, false, false, false, true));
        assertNull(Search.pick(false, false, false, false, false, false, false, false));
    }

    @Test
    void withTheTargetInAnotherWorld() {
        assertEquals(Kind.PORTAL, Search.pick(true, true, true, false, true, false, false, true), "the portal, once known");
        assertEquals(Kind.COMPASS, Search.pick(true, true, false, false, false, false, false, true),
                "not known yet: the compass leads to it");
        assertEquals(Kind.WAY_BACK, Search.pick(true, false, false, true, true, false, false, false), "left without a portal");
        assertNull(Search.pick(true, false, false, false, false, true, true, false), "no tower or digging for someone elsewhere");
    }

    @Test
    void onlyBeingInsideAPortalCounts() {
        FakeWorld w = new FakeWorld(p -> BlockType.of("AIR"));
        // a Nether portal three blocks tall at x = 10, with its roof at y = 67
        for (int y = 64; y <= 66; y++) {
            w.set(new Pos(10, y, 0), Blocks.NETHER_PORTAL);
        }
        w.set(new Pos(10, 67, 0), BlockType.of("OBSIDIAN"));
        assertEquals(Blocks.NETHER_PORTAL, Search.portalTouching(w, new Vec3(10.5, 64, 0.5), 1.8), "inside");
        assertNull(Search.portalTouching(w, new Vec3(10.5, 68, 0.5), 1.8), "on its roof");
        assertNull(Search.portalTouching(w, new Vec3(12.5, 64, 0.5), 1.8), "next to it");
        // an End portal fills only the lower 3/4 of its block
        w.set(new Pos(20, 63, 0), Blocks.END_PORTAL);
        assertEquals(Blocks.END_PORTAL, Search.portalTouching(w, new Vec3(20.5, 63.2, 0.5), 1.8), "falling into it");
        assertNull(Search.portalTouching(w, new Vec3(20.5, 63.8, 0.5), 1.8), "above it");
    }

    @Test
    void aPortalInAnUnloadedChunkIsNotRead() {
        FakeWorld w = new FakeWorld(p -> BlockType.of("AIR")) {
            @Override
            public boolean isChunkLoaded(int chunkX, int chunkZ) {
                return chunkX == 0;
            }
        };
        w.set(new Pos(5, 64, 0), Blocks.NETHER_PORTAL);
        w.set(new Pos(20, 64, 0), Blocks.NETHER_PORTAL);
        assertEquals(Blocks.NETHER_PORTAL, Search.portalAt(w, new Vec3(5.5, 64, 0.5)));
        assertNull(Search.portalAt(w, new Vec3(20.5, 64, 0.5)), "chunk 1 isn't loaded");
    }
}
