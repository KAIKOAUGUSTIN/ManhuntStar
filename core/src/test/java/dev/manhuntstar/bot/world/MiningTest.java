package dev.manhuntstar.bot.world;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.manhuntstar.platform.BlockType;
import dev.manhuntstar.platform.Blocks;
import dev.manhuntstar.platform.FakeWorld;
import dev.manhuntstar.util.Pos;
import org.junit.jupiter.api.Test;

/** What the bots won't dig. */
class MiningTest {

    @Test
    void theFrameOfANetherPortalIsLeftAlone() {
        FakeWorld w = new FakeWorld(p -> BlockType.of("AIR"));
        // a portal two blocks wide at z = 0, its frame at x = 9 and x = 12
        for (int x = 10; x <= 11; x++) {
            for (int y = 64; y <= 66; y++) {
                w.set(new Pos(x, y, 0), Blocks.NETHER_PORTAL);
            }
        }
        assertTrue(Mining.holdsPortal(w, new Pos(9, 65, 0)), "the side of the frame");
        assertTrue(Mining.holdsPortal(w, new Pos(10, 63, 0)), "under the portal");
        assertFalse(Mining.holdsPortal(w, new Pos(8, 65, 0)), "a block behind the frame");
        assertFalse(Mining.holdsPortal(w, new Pos(9, 63, 0)), "the corner touches no portal block");
    }
}
