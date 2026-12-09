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
        // a portal two blocks wide and three tall at z = 0, in an obsidian frame from x = 9 to 12 and y = 63 to 67
        for (int x = 9; x <= 12; x++) {
            for (int y = 63; y <= 67; y++) {
                boolean inside = x >= 10 && x <= 11 && y >= 64 && y <= 66;
                w.set(new Pos(x, y, 0), inside ? Blocks.NETHER_PORTAL : Blocks.OBSIDIAN);
            }
        }
        assertTrue(Mining.holdsPortal(w, new Pos(9, 65, 0)), "the side of the frame");
        assertTrue(Mining.holdsPortal(w, new Pos(10, 63, 0)), "under the portal");
        assertTrue(Mining.holdsPortal(w, new Pos(11, 67, 0)), "over the portal");
        assertFalse(Mining.holdsPortal(w, new Pos(9, 63, 0)), "the corner touches no portal block");
        w.set(new Pos(10, 65, 1), BlockType.of("STONE"));
        assertFalse(Mining.holdsPortal(w, new Pos(10, 65, 1)), "stone in front of the portal");
        w.set(new Pos(11, 65, -1), Blocks.OBSIDIAN);
        assertFalse(Mining.holdsPortal(w, new Pos(11, 65, -1)), "obsidian behind the portal isn't its frame");
    }
}
