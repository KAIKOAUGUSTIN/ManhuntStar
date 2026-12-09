package dev.manhuntstar.bot.perception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.manhuntstar.platform.Dimension;
import dev.manhuntstar.platform.FakeWorld;
import dev.manhuntstar.platform.GamePlayer;
import dev.manhuntstar.platform.GameWorld;
import dev.manhuntstar.util.Pos;
import dev.manhuntstar.util.Vec3;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The players' trips between worlds: through a portal or not, where they left and where they came out. */
class PlayerTravelTest {

    private static final UUID PLAYER = UUID.randomUUID();

    @Test
    void aTripThroughAPortal() {
        FakeWorld overworld = Terrain.flat();
        FakeWorld nether = Terrain.flat();
        overworld.set(new Pos(10, 64, 3), Terrain.NETHER_PORTAL);
        PlayerTravel travel = new PlayerTravel();
        travel.touched(PLAYER, overworld.id(), new Pos(10, 64, 3), 1);
        travel.tookPortal(PLAYER, overworld.id(), 1);
        assertNull(travel.record(PLAYER, overworld, new Vec3(10.4, 64, 3.6), false, 1));
        PlayerTravel.Departure d = travel.record(PLAYER, nether, new Vec3(1.5, 70, 0.5), false, 2);
        assertNotNull(d);
        assertTrue(d.viaPortal());
        assertEquals(new Pos(10, 64, 3), d.portal());
        assertEquals(d, travel.departureFrom(PLAYER, overworld.id()));
        assertEquals(d, travel.arrivalIn(PLAYER, nether.id()));
        assertNull(travel.departureFrom(PLAYER, nether.id()));
    }

    @Test
    void aTripWithoutAPortal() {
        FakeWorld overworld = Terrain.flat();
        FakeWorld nether = Terrain.flat();
        PlayerTravel travel = new PlayerTravel();
        travel.record(PLAYER, nether, new Vec3(0.5, 40, 0.5), false, 1);
        PlayerTravel.Departure d = travel.record(PLAYER, overworld, new Vec3(100.5, 70, 0.5), false, 2);
        assertFalse(d.viaPortal(), "died in the Nether and came back at their bed");
    }

    @Test
    void comingOutInsideThePortalOverThereKeepsTheOneTaken() {
        FakeWorld overworld = Terrain.flat();
        FakeWorld nether = Terrain.flat();
        PlayerTravel travel = new PlayerTravel();
        travel.touched(PLAYER, overworld.id(), new Pos(10, 64, 3), 1);
        travel.tookPortal(PLAYER, overworld.id(), 1);
        travel.record(PLAYER, overworld, new Vec3(10.5, 64, 3.5), false, 1);
        // the game has them inside the Nether's portal before the next sample
        travel.touched(PLAYER, nether.id(), new Pos(1, 70, 0), 2);
        PlayerTravel.Departure d = travel.record(PLAYER, nether, new Vec3(1.5, 70, 0.5), false, 2);
        assertEquals(new Pos(10, 64, 3), d.portal());
    }

    @Test
    void anEndPortalTakesThePlayerAtTheFirstTouch() {
        FakeWorld overworld = Terrain.flat();
        FakeWorld end = Terrain.flat();
        overworld.set(new Pos(10, 63, 0), Terrain.END_PORTAL);
        PlayerTravel travel = new PlayerTravel();
        // the last sample is still beside it: the game's touch says which portal it was
        travel.record(PLAYER, overworld, new Vec3(9.1, 64, 0.5), false, 1);
        travel.record(PLAYER, overworld, new Vec3(9.4, 64, 0.5), false, 2);
        travel.touched(PLAYER, overworld.id(), new Pos(10, 63, 0), 2);
        travel.tookPortal(PLAYER, overworld.id(), 2);
        PlayerTravel.Departure d = travel.record(PLAYER, end, new Vec3(100.5, 49, 0.5), false, 3);
        assertTrue(d.viaPortal());
        assertEquals(new Pos(10, 63, 0), d.portal());
    }

    @Test
    void aTeleportNextToAPortalOrTowardItIsNotATripThroughIt() {
        FakeWorld overworld = Terrain.flat();
        FakeWorld nether = Terrain.flat();
        overworld.set(new Pos(10, 64, 3), Terrain.NETHER_PORTAL);
        PlayerTravel travel = new PlayerTravel();
        travel.record(PLAYER, overworld, new Vec3(11.1, 64, 3.5), false, 1);
        travel.record(PLAYER, overworld, new Vec3(10.8, 64, 3.5), false, 2);
        PlayerTravel.Departure d = travel.record(PLAYER, nether, new Vec3(1.5, 70, 0.5), false, 3);
        assertFalse(d.viaPortal(), "teleported by a command walking into the portal, before the game had them in it");
    }

    @Test
    void aCommandFromInsideAPortalIsNotATripThroughIt() {
        FakeWorld overworld = Terrain.flat();
        FakeWorld nether = Terrain.flat();
        overworld.set(new Pos(10, 64, 3), Terrain.NETHER_PORTAL);
        PlayerTravel travel = new PlayerTravel();
        // inside the portal, but a command takes them before the portal does: the game never says the portal took them
        travel.touched(PLAYER, overworld.id(), new Pos(10, 64, 3), 1);
        travel.record(PLAYER, overworld, new Vec3(10.5, 64, 3.5), false, 1);
        PlayerTravel.Departure d = travel.record(PLAYER, nether, new Vec3(1.5, 70, 0.5), false, 2);
        assertFalse(d.viaPortal(), "teleported by a command from inside the portal");
    }

    @Test
    void aPortalTripLendsNothingToTheNextDepartureFromThatWorld() {
        FakeWorld overworld = Terrain.flat();
        FakeWorld nether = Terrain.flat();
        PlayerTravel travel = new PlayerTravel();
        // through the portal to the Nether...
        travel.touched(PLAYER, overworld.id(), new Pos(10, 64, 3), 1);
        travel.tookPortal(PLAYER, overworld.id(), 1);
        travel.record(PLAYER, overworld, new Vec3(10.5, 64, 3.5), false, 1);
        assertTrue(travel.record(PLAYER, nether, new Vec3(1.5, 70, 0.5), false, 2).viaPortal());
        // ...back by a command, into the portal, and out by a command again, all within the transfer window
        travel.record(PLAYER, overworld, new Vec3(10.5, 64, 3.5), false, 3);
        travel.touched(PLAYER, overworld.id(), new Pos(10, 64, 3), 4);
        travel.record(PLAYER, overworld, new Vec3(10.5, 64, 3.5), false, 4);
        PlayerTravel.Departure d = travel.record(PLAYER, nether, new Vec3(1.5, 70, 0.5), false, 5);
        assertFalse(d.viaPortal(), "the first trip's transfer isn't this one's");
    }

    @Test
    void aMissedTripForgetsTheOldPortalOfThatWorld() {
        FakeWorld overworld = Terrain.flat();
        FakeWorld nether = Terrain.flat();
        PlayerTravel travel = new PlayerTravel();
        travel.touched(PLAYER, overworld.id(), new Pos(10, 64, 3), 1);
        travel.tookPortal(PLAYER, overworld.id(), 1);
        travel.record(PLAYER, overworld, new Vec3(10.5, 64, 3.5), false, 1);
        travel.record(PLAYER, nether, new Vec3(1.5, 70, 0.5), false, 2);
        travel.record(PLAYER, overworld, new Vec3(50.5, 64, 0.5), false, 3);
        assertNotNull(travel.departureFrom(PLAYER, overworld.id()));
        // left the overworld again without the samples seeing it (out of the server, back in the Nether)
        travel.record(PLAYER, nether, new Vec3(1.5, 70, 0.5), false, 10);
        assertNull(travel.departureFrom(PLAYER, overworld.id()), "the old portal isn't how they left this time");
    }

    @Test
    void anArrivalFromAnEarlierVisitIsNotWhereTheyCameIn() {
        FakeWorld overworld = Terrain.flat();
        FakeWorld nether = Terrain.flat();
        FakeWorld end = Terrain.flat();
        PlayerTravel travel = new PlayerTravel();
        travel.record(PLAYER, overworld, new Vec3(10.5, 64, 3.5), false, 1);
        PlayerTravel.Departure in = travel.record(PLAYER, nether, new Vec3(1.5, 70, 0.5), false, 2);
        assertEquals(in, travel.arrivalIn(PLAYER, nether.id()));
        travel.record(PLAYER, end, new Vec3(100.5, 49, 0.5), false, 3);
        assertNull(travel.arrivalIn(PLAYER, nether.id()), "they left the Nether since");
        // back in the Nether without the samples seeing how (out of the server, joined again there)
        travel.record(PLAYER, nether, new Vec3(80.5, 70, 0.5), false, 10);
        assertNull(travel.arrivalIn(PLAYER, nether.id()), "the first visit's arrival isn't where they came in this time");
    }

    @Test
    void aPortalLeftAWhileAgoIsNotTheWay() {
        FakeWorld overworld = Terrain.flat();
        FakeWorld nether = Terrain.flat();
        PlayerTravel travel = new PlayerTravel();
        travel.touched(PLAYER, overworld.id(), new Pos(10, 64, 3), 1);
        travel.record(PLAYER, overworld, new Vec3(20.5, 64, 3.5), false, 1 + PlayerTravel.TOUCH_TICKS);
        PlayerTravel.Departure d = travel.record(PLAYER, nether, new Vec3(1.5, 70, 0.5), false, 2 + PlayerTravel.TOUCH_TICKS);
        assertFalse(d.viaPortal(), "stepped out of the portal and was teleported later");
    }

    @Test
    void dyingInAPortalIsNoTripThroughIt() {
        FakeWorld overworld = Terrain.flat();
        FakeWorld nether = Terrain.flat();
        nether.set(new Pos(0, 40, 0), Terrain.NETHER_PORTAL);
        PlayerTravel travel = new PlayerTravel();
        travel.touched(PLAYER, nether.id(), new Pos(0, 40, 0), 1);
        travel.record(PLAYER, nether, new Vec3(0.5, 40, 0.5), true, 1);
        PlayerTravel.Departure d = travel.record(PLAYER, overworld, new Vec3(100.5, 70, 0.5), false, 2);
        assertFalse(d.viaPortal(), "died in the portal and came back at their bed");
    }

    @Test
    void aNewHuntStartsWithoutThePositionsOfTheLastOne() {
        FakeWorld overworld = Terrain.flat();
        FakeWorld nether = Terrain.flat();
        overworld.set(new Pos(10, 64, 3), Terrain.NETHER_PORTAL);
        PlayerTravel travel = new PlayerTravel();
        travel.touched(PLAYER, overworld.id(), new Pos(10, 64, 3), 1);
        travel.record(PLAYER, overworld, new Vec3(10.5, 64, 3.5), false, 1);
        travel.clear();
        assertNull(travel.record(PLAYER, nether, new Vec3(1.5, 70, 0.5), false, 2), "sent to the new hunt's world");
    }

    @Test
    void theLookupReadsNoUnloadedChunk() {
        FakeWorld world = new FakeWorld(p -> p.y() <= 63 ? Terrain.STONE : Terrain.AIR) {
            @Override
            public boolean isChunkLoaded(int chunkX, int chunkZ) {
                return chunkX == 0;
            }
        };
        world.set(new Pos(15, 64, 0), Terrain.NETHER_PORTAL);
        assertEquals(new Pos(15, 64, 0), PlayerTravel.findPortal(world, new Vec3(15.5, 64, 0.5)));
        assertNull(PlayerTravel.findPortal(world, new Vec3(15.8, 64, 0.5)), "the body reaches into chunk 1, not loaded");
    }

    @Test
    void aGapInTheTicksIsNoTrip() {
        FakeWorld overworld = Terrain.flat();
        FakeWorld nether = Terrain.flat();
        PlayerTravel travel = new PlayerTravel();
        travel.record(PLAYER, overworld, new Vec3(0.5, 64, 0.5), false, 1);
        assertNull(travel.record(PLAYER, nether, new Vec3(0.5, 64, 0.5), false, 5), "left and joined again elsewhere");
    }

    @Test
    void joiningAgainInAnotherWorldForgetsThePortalOfTheWorldTheyLeft() {
        FakeWorld overworld = Terrain.flat();
        FakeWorld nether = Terrain.flat();
        PlayerTravel travel = new PlayerTravel();
        // through the Nether's portal to the overworld, and back through the overworld's
        travel.touched(PLAYER, nether.id(), new Pos(1, 70, 0), 1);
        travel.tookPortal(PLAYER, nether.id(), 1);
        travel.tick(List.of(online(nether, new Vec3(1.5, 70, 0.5))), 1);
        travel.tick(List.of(online(overworld, new Vec3(10.5, 64, 3.5))), 2);
        travel.touched(PLAYER, overworld.id(), new Pos(10, 64, 3), 3);
        travel.tookPortal(PLAYER, overworld.id(), 3);
        travel.tick(List.of(online(overworld, new Vec3(10.5, 64, 3.5))), 3);
        travel.tick(List.of(online(nether, new Vec3(1.5, 70, 0.5))), 4);
        assertNotNull(travel.departureFrom(PLAYER, nether.id()));
        // out of the server in the Nether, and in again in the overworld
        travel.tick(List.of(), 5);
        travel.tick(List.of(online(overworld, new Vec3(50.5, 64, 0.5))), 20);
        assertNull(travel.departureFrom(PLAYER, nether.id()), "they didn't leave the Nether through its portal this time");
        assertNotNull(travel.departureFrom(PLAYER, overworld.id()), "how they left the overworld before still stands");
    }

    @Test
    void joiningAgainInTheSameWorldKeepsTheWayTheyCame() {
        FakeWorld overworld = Terrain.flat();
        FakeWorld nether = Terrain.flat();
        PlayerTravel travel = new PlayerTravel();
        travel.touched(PLAYER, overworld.id(), new Pos(10, 64, 3), 1);
        travel.tookPortal(PLAYER, overworld.id(), 1);
        travel.tick(List.of(online(overworld, new Vec3(10.5, 64, 3.5))), 1);
        travel.tick(List.of(online(nether, new Vec3(1.5, 70, 0.5))), 2);
        travel.tick(List.of(), 3);
        travel.tick(List.of(online(nether, new Vec3(1.5, 70, 0.5))), 20);
        assertTrue(travel.departureFrom(PLAYER, overworld.id()).viaPortal(), "the bots in the overworld still follow them");
        // a player out of the server doesn't move: it's the same visit to the Nether, and they came in where they did
        assertEquals(travel.departureFrom(PLAYER, overworld.id()), travel.arrivalIn(PLAYER, nether.id()));
    }

    /** The player online in {@code world} at {@code pos}, alive. */
    private static GamePlayer online(GameWorld world, Vec3 pos) {
        return (GamePlayer) Proxy.newProxyInstance(GamePlayer.class.getClassLoader(), new Class<?>[] {GamePlayer.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "uuid" -> PLAYER;
                    case "world" -> world;
                    case "position" -> pos;
                    case "isDead" -> false;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    @Test
    void theFirstTripOfTheMatchStandsInForTheAdvancement() {
        FirstTrips trips = new FirstTrips();
        assertTrue(trips.first(PLAYER, Dimension.NETHER));
        assertFalse(trips.first(PLAYER, Dimension.NETHER), "only the first one");
        assertTrue(trips.first(PLAYER, Dimension.THE_END));
        FirstTrips loaded = new FirstTrips();
        loaded.load(trips.save());
        assertFalse(loaded.first(PLAYER, Dimension.NETHER), "kept across a server restart");
        loaded.clear();
        assertTrue(loaded.first(PLAYER, Dimension.NETHER), "a new match");
    }
}
