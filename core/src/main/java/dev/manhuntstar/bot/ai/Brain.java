package dev.manhuntstar.bot.ai;

import dev.manhuntstar.bot.Bot;
import dev.manhuntstar.bot.BotGroup;
import dev.manhuntstar.bot.Modes.BotRole;
import dev.manhuntstar.bot.ability.PearlAbility;
import dev.manhuntstar.bot.mobility.BoatRoutine;
import dev.manhuntstar.bot.mobility.ElytraFlight;
import dev.manhuntstar.bot.mobility.HorseRoutine;
import dev.manhuntstar.bot.mobility.MlgClutch;
import dev.manhuntstar.bot.perception.Knowledge;
import dev.manhuntstar.bot.perception.PerceptionTuning;
import dev.manhuntstar.bot.perception.Sighting;
import dev.manhuntstar.bot.perception.Vision;
import dev.manhuntstar.config.Settings;
import dev.manhuntstar.pathfinding.AStar;
import dev.manhuntstar.platform.BlockTrait;
import dev.manhuntstar.platform.BlockType;
import dev.manhuntstar.platform.Blocks;
import dev.manhuntstar.platform.Dimension;
import dev.manhuntstar.platform.EntityKind;
import dev.manhuntstar.platform.EntityTrait;
import dev.manhuntstar.platform.GameBlock;
import dev.manhuntstar.platform.GameEntity;
import dev.manhuntstar.platform.GameLiving;
import dev.manhuntstar.platform.GameMob;
import dev.manhuntstar.platform.GamePlayer;
import dev.manhuntstar.platform.GameWorld;
import dev.manhuntstar.platform.Place;
import dev.manhuntstar.platform.Platform;
import dev.manhuntstar.platform.RayHit;
import dev.manhuntstar.platform.SoundCategory;
import dev.manhuntstar.platform.Sounds;
import dev.manhuntstar.util.Pos;
import dev.manhuntstar.util.Vec3;
import dev.manhuntstar.util.WorldUtil;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The bot's brain (the mod's {@code runAI}): picks the target (player, hostile mob or bot from an enemy
 * group, weighted by {@code combat.target-priority}), decides between fleeing, riding, shooting, digging, building,
 * melee fighting or following the path, and handles pearls, dimensions and redistribution.
 */
public final class Brain {

    private static final double SEPARATION_RADIUS = 3.0;
    /** Only for tests on a server without players: the horse also chases enemy bots. */
    private static final boolean HORSE_ANY_TARGET = Boolean.getBoolean("manhuntstar.teste.cavalo");

    private final Bot bot;
    private final Navigator navigator;
    private final Towering towering;
    private final MlgClutch mlg;
    private final HorseRoutine horse;
    private final BoatRoutine boat;
    private final ElytraFlight elytra;
    private final BuildRange buildRange = new BuildRange();
    private final Search search;
    /** Where the target is known (or believed) to be on this tick, for the 3 blocks that start a build; null when unknown. */
    private Vec3 buildGoal;
    /** The last {@link #chooseTarget} picked the player, whom nobody on the team sees. */
    private boolean pursuePlayer;
    /**
     * The portal the bot is visiting and the server tick it went in: one visit lasts while the bot stays inside a
     * portal, checked on every tick, whatever the AI is doing; null between visits.
     */
    private Vec3 portalOf;
    private int portalSince;
    private int digTicks;
    /** The last {@link #dumbStarMove} held at the edge of the bot's own tower or bridge, waiting for the path. */
    private boolean heldAtEdge;

    private int knockbackTicks;
    private int lavaExposureTicks;
    private int pearlCooldown;
    private Bot cachedEnemyBot;
    private int dimensionStuckTimer;
    private boolean teleporting;
    private int stabilizeTicks;
    private int redistributionCooldown;
    private Vec3 detourPos;
    private int detourTimer;
    private boolean stuckMiningMode;
    private Vec3 lastStuckCheckPos = Vec3.ZERO;
    private long lastStuckCheckTick;
    private int strafeTimer;
    private int strafeDirection;
    private long lastSafetySneakTick;
    private int nonHitBowRollCooldown;

    private boolean sneakyMode;
    private int sneakyIdleTimer;
    private Vec3 sneakyIdleTarget;
    private GameEntity sneakyLookTarget;
    private int sneakyWindowTimer;
    private boolean sneakyChance;
    private int sneakyBehavior = -1;
    private Vec3 lastTargetPos;
    private String state = "none";
    private String stateTarget = "";
    private String stateDetail = "";

    public Brain(Bot bot) {
        this.bot = bot;
        this.navigator = new Navigator(bot);
        this.towering = new Towering(bot);
        this.mlg = new MlgClutch(bot);
        this.horse = new HorseRoutine(bot);
        this.boat = new BoatRoutine(bot);
        this.elytra = new ElytraFlight(bot);
        this.search = new Search(bot);
    }

    /**
     * What the AI decided on the last tick (shown in /manhunt info): the language file's {@code state.<state>}
     * key, with the target ({@code <target>}) and a detail ({@code <detail>}).
     */
    public String state() {
        return state;
    }

    public String stateTarget() {
        return stateTarget;
    }

    public String stateDetail() {
        return stateDetail;
    }

    private void state(String key) {
        state(key, "", "");
    }

    private void state(String key, String target, String detail) {
        state = key;
        stateTarget = target;
        stateDetail = detail;
    }

    public Navigator navigator() {
        return navigator;
    }

    public MlgClutch mlg() {
        return mlg;
    }

    public BoatRoutine boat() {
        return boat;
    }

    public HorseRoutine horse() {
        return horse;
    }

    private Settings settings() {
        return bot.settings();
    }

    /**
     * Tower/bridge and A* blocks: a build starts only within 3 blocks (horizontally) of where the target is known
     * to be, as in the mod, and one already under way toward the target keeps going however far it goes
     * ({@link BuildRange}). Never for a target that is dead or in another world, nor with nothing known about where
     * they are (only the compass).
     */
    public boolean canPlaceToweringBlocksNearTarget() {
        GamePlayer target = bot.target();
        if (target == null || !settings().allowTowering.on()) {
            return false;
        }
        if (bot.horizontalDistanceTo(target) == Double.POSITIVE_INFINITY) {
            // dead or in another world: the build ends, and doesn't resume when they respawn or come back
            buildRange.clear();
            return false;
        }
        if (buildGoal == null) {
            return false;
        }
        double horizontal = Math.hypot(buildGoal.x() - bot.pos().x(), buildGoal.z() - bot.pos().z());
        return buildRange.allows(target.uuid(), horizontal, Platform.server().currentTick());
    }

    /** The bot's target changed: a build toward the old one ends, and doesn't resume if it becomes the target again. */
    public void onTargetChanged() {
        buildRange.clear();
    }

    /**
     * A build ends when its target is dead, in another world or no longer hunted, every tick, before anything that
     * makes the AI stop early (eating, a knockback, an ability): a target that comes back doesn't resume it.
     */
    private void endBuildWithoutTarget() {
        if (bot.horizontalDistanceTo(bot.target()) == Double.POSITIVE_INFINITY) {
            buildRange.clear();
            bot.endPillarBuild();
        }
    }

    /** A block of the tower or bridge toward the target was placed: the build may go on ({@link BuildRange}). */
    public void noteBuildBlockPlaced() {
        GamePlayer target = bot.target();
        if (target != null) {
            buildRange.placed(target.uuid(), Platform.server().currentTick());
        }
    }

    /** A build toward this player (alive and in this world) is under way and keeps going past the 3 blocks that start one. */
    boolean keepsBuildingFor(GamePlayer target) {
        return target != null && settings().allowTowering.on() && bot.horizontalDistanceTo(target) < Double.POSITIVE_INFINITY
                && buildRange.keeps(target.uuid(), Platform.server().currentTick());
    }

    private boolean plannerEnabled() {
        return settings().pathMode.get().usesPlanner();
    }

    // ------------------------------------------------------------------ external events

    /** The bot took knockback: the AI stays idle for 10 ticks (the player has no control in the air either). */
    public void onKnockback() {
        knockbackTicks = 10;
        bot.mining().cancel();
    }

    public boolean isTeleporting() {
        return teleporting;
    }

    /**
     * The target is in another world and the bot has no way there: the compass spins (they left without a portal:
     * they died and came back over there, or were teleported) and it didn't come through a portal it could go back
     * through.
     */
    public boolean strandedFrom(GamePlayer target) {
        GameWorld w = bot.world();
        if (target == null || w == null || target.world().id().equals(w.id())) {
            return false;
        }
        // the same as the search: a portal broken since is no way to follow them or to go back
        var d = bot.manager().travel().departureFrom(target.uuid(), w.id());
        boolean followable = d != null && d.viaPortal() && Search.portalStands(w, Vec3.bottomCenter(d.portal()));
        Bot.WayBack back = bot.wayBack(w);
        return !followable && (back == null || !Search.portalStands(w, back.portal()) || Platform.server().world(back.backWorld()) == null);
    }

    public void setTeleporting(boolean v) {
        teleporting = v;
        if (!v) {
            dimensionStuckTimer = 0;
        }
    }

    public void forceRedistributeWithDelay(int ticks) {
        redistributionCooldown = ticks;
    }

    /**
     * After a teleport the bot stays still for 15 ticks, with no velocity, until the ground "settles". The build it
     * was on stays behind, with the pillar block it was jumping to place: from where it landed a new one starts
     * only close to the target.
     */
    public void startPostTeleportStabilization() {
        buildRange.clear();
        search.reset();
        bot.cancelPendingPillar();
        stabilizeTicks = Math.max(stabilizeTicks, 15);
        bot.motor().stopWalk();
        bot.motor().setSprinting(false);
        bot.motor().setVelocity(Vec3.ZERO);
        clearSwimStateIfDry();
    }

    // ------------------------------------------------------------------ tick

    public void tick() {
        endPortalVisitOutside();
        endBuildWithoutTarget();
        bot.combat().tickTridentPickup();
        bot.combat().tickLavaCleanup();
        if (bot.capacityLocked()) {
            state("ability");
            // the bot keeps looking and telling its team: the ability goes on only while the team sees the player
            bot.perception().tick(bot.target());
            bot.manager().tactics().tickControlled(bot);
            return;
        }
        tickLavaPearl();
        if (pearlCooldown > 0) {
            pearlCooldown--;
        }
        if (nonHitBowRollCooldown > 0) {
            nonHitBowRollCooldown--;
        }
        horse.tickCooldowns();
        horse.tickLance();
        boat.tickCooldowns();
        mlg.tick(navigator);
        if (!bot.isAlive()) {
            return;
        }
        if (knockbackTicks > 0) {
            knockbackTicks--;
            state("knockback");
            return;
        }
        runAI();
    }

    /** Out of the portal it was visiting (it walked out, was knocked out, fought its way out): that visit is over. */
    private void endPortalVisitOutside() {
        GameWorld w = bot.world();
        if (portalOf != null && (w == null || Search.portalTouching(w, bot.pos(), bot.height()) == null)) {
            portalOf = null;
        }
    }

    private void tickLavaPearl() {
        if (bot.isInLava() && deepInLava()) {
            lavaExposureTicks++;
            if (pearlCooldown <= 0 && PearlAbility.canUsePearl(bot)) {
                Pos safe = findSafeNetherSpot();
                if (safe != null) {
                    PearlAbility.throwPearlArc(bot, Vec3.center(safe));
                    pearlCooldown = (int) (1200 * pearlMultiplier()) + ThreadLocalRandom.current().nextInt(201) - 100;
                }
            }
        } else if (lavaExposureTicks > 0) {
            lavaExposureTicks--;
        }
    }

    private boolean deepInLava() {
        GameWorld w = bot.world();
        return w != null && (WorldUtil.isLava(w, bot.blockPos()) || WorldUtil.isLava(w, bot.eyePos().toPos()));
    }

    private double pearlMultiplier() {
        return bot.progression().pearlCooldownMultiplier() * settings().pearlCooldownMult.value();
    }

    private void runAI() {
        GamePlayer playerTarget = bot.manager().resolvePlayerTarget(bot);
        if (playerTarget != null) {
            bot.setTargetPlayer(playerTarget.uuid());
        }
        GamePlayer chosenTarget = playerTarget;
        if (playerTarget == null || playerTarget.isDead()) {
            playerTarget = bot.manager().isTrackingPlayers(bot) ? bot.fallbackTarget() : null;
        }
        // what the bot sees, hears and reads on the compass: from here on the target's position comes only from it
        bot.perception().tick(playerTarget);
        Knowledge know = bot.perception().about(playerTarget);
        buildGoal = playerTarget != null && know.knowsPosition() ? know.pos() : null;
        if (stabilizeTicks > 0) {
            stabilizeTicks--;
            state("stabilizing");
            bot.motor().stopWalk();
            bot.motor().setSprinting(false);
            if (!bot.isInWater() && bot.velocity().y() > 0) {
                bot.motor().setVelocity(bot.velocity().withY(0));
            }
            clearSwimStateIfDry();
            return;
        }
        if (bot.survival().isBusy()) {
            state(bot.survival().isEating() ? "eating" : "extinguishing");
            bot.motor().stopWalk();
            return;
        }
        if (escapeSuffocation()) {
            state("suffocating");
            return;
        }
        IdleBehavior idle = bot.idle();
        if (idle != null && idle.tick()) {
            state(bot.manager().rings().isCounting(bot) ? "countdown" : "waiting-in-ring");
            return;
        }
        BotGroup group = bot.group();
        boolean escaping = group != null && group.role() == BotRole.ESCAPE;
        // in the ring the bot doesn't take off, and an escaper doesn't fly toward the target
        Knowledge flyFor = escaping || chosenTarget == null ? null : bot.perception().about(chosenTarget);
        elytra.tick(flyFor == null ? null : chosenTarget, flyFor == null ? null : flyFor.pos(), bot.perception().bearing());
        GamePlayer seenPlayer = playerTarget != null && know.visible() ? playerTarget : null;
        if (playerTarget != null) {
            if (!playerTarget.world().equals(bot.world())) {
                // the target is in another world: the bot goes to the portal they took (or back the way it came)
                pursueUnseen(playerTarget, know, escaping);
                return;
            }
            dimensionStuckTimer = 0;
            teleporting = false;
            handleAutoRedistribution(playerTarget);
            if (!bot.isAlive()) {
                return;
            }
            if (handleSneakyPlay(know)) {
                state("sneaky");
                // not searching for the target: a dig toward them starts again at its spot, with its whole minute
                digTicks = 0;
                return;
            }
            if (!escaping && know.knowsPosition() && bot.distanceTo(know.pos()) > 75.0 && pearlCooldown <= 0 && PearlAbility.canUsePearl(bot)) {
                handleOffensivePearl(know.pos());
            }
        }

        GameLiving mobTarget = updateMobTarget();
        Bot enemyBot = updateEnemyBot();
        GameLiving enemyBotEntity = enemyBot == null ? null : enemyBot.entity();
        GameLiving active = chooseTarget(playerTarget, know, mobTarget, enemyBotEntity);
        if (active == null && pursuePlayer) {
            // the player is the target, but nobody on the team sees them: the compass, the clues, the call
            pursueUnseen(playerTarget, know, escaping);
            return;
        }
        // not searching for the target (the team sees them, or the bot fights something else): a dig toward them
        // starts again at its spot, with its whole minute
        digTicks = 0;
        if (active == null) {
            horse.handle(null, null);
            state("no-target");
            // without this the bot stood still holding the crossbow "loading" until it found another target
            bot.combat().cancelChargeWithoutTarget();
            if (bot.idle() == null) {
                bot.motor().stopWalk();
            }
            return;
        }
        String who = active instanceof GamePlayer pl ? pl.name() : bot.manager().byEntity(active) != null
                ? bot.manager().byEntity(active).name() : active.kind().name().toLowerCase(java.util.Locale.ROOT);
        if (escaping) {
            state("fleeing", who, "");
            flee(active.position(), plannerEnabled(), active);
            return;
        }
        if (boat.handle()) {
            state(boat.isCrossing() ? "boat-crossing" : "boat");
            return;
        }
        GameLiving horseTarget = seenPlayer;
        if (horseTarget == null && HORSE_ANY_TARGET) {
            horseTarget = enemyBotEntity;
        }
        if (horse.handle(horseTarget, horseTarget == null ? null : horseTarget.position())) {
            state(bot.isRiding() ? "riding" : "getting-horse", who, bot.isRiding() ? horse.detail() : "");
            return;
        }
        double dist = bot.distanceTo(active);
        boolean los = hasFullLineOfSight(active);
        if (active instanceof GamePlayer p && tryTriggerNonHitBowPressure(p, dist)) {
            state("bow-burst");
            return;
        }
        updateStrafe(dist);
        updateStuckCheck(dist, los);
        if (dist < 4.0 || los) {
            stuckMiningMode = false;
        }
        if (bot.combat().handleCrossbowCombat(active, dist) || bot.combat().handleTridentCombat(active, dist)
                || bot.combat().handleLavaBucketCombat(active, dist)) {
            state("shooting", who, "");
            return;
        }
        if (bot.health() <= 6f) {
            state("fleeing-low-health");
            bot.combat().stopBlock();
            flee(active.position(), plannerEnabled(), active);
            return;
        }
        if (active instanceof GamePlayer p && forceTunnelForLineOfSight(p, dist, los)) {
            state("tunneling");
            return;
        }
        if (towering.handleSpeedBridging(canPlaceToweringBlocksNearTarget())) {
            state("speed-bridging");
            return;
        }
        if (seenPlayer != null) {
            bot.combat().handleRiskyHitBoost(seenPlayer);
        }
        // In the water the eyes are at the height of the bank and it blocks the view: digging the bank opens a
        // channel of flowing water that traps the bot. It gets out by swimming and jumping (melee does that).
        boolean inFluid = bot.isInWater() || bot.isInLava();
        if (dist < 4.5 && !los && !inFluid && openPassageTo(active)) {
            state("breaking-through", who, "");
            return;
        }
        if (dist < 4.5 && !buildsOnTo(active)) {
            state("fighting", who, "");
            melee(active, dist);
            return;
        }
        if (bot.combat().isBlocking()) {
            bot.combat().stopBlock();
        }
        if (stuckMiningMode && active instanceof GamePlayer p) {
            state("stuck-digging");
            bot.mining().executeHardcodedMining(p.position());
            if (bot.isInWater()) {
                bot.motor().setShouldBeSwimming(true);
                bot.setSwimmingPose(true);
                Vec3 flat = new Vec3(p.position().x(), bot.pos().y(), p.position().z());
                bot.motor().walk(flat.subtract(bot.pos()).normalize());
                if (p.position().y() > bot.pos().y() + 0.5) {
                    bot.motor().jump();
                }
            }
            return;
        }
        if (active instanceof GamePlayer sky && towering.handle(sky, sky.position(), navigator)) {
            state("towering", who, "");
            return;
        }
        if (bot.isInWater()) {
            if (active instanceof GamePlayer wp && handleWaterBuilding(wp)) {
                return;
            }
            swimIfDeep();
        } else {
            bot.motor().setShouldBeSwimming(false);
            bot.setSwimmingPose(false);
        }
        boolean usePlanner = plannerEnabled();
        if (!usePlanner && active instanceof GamePlayer p0 && navigator.hasIndestructibleBlockInPath(eyes(p0))) {
            usePlanner = true;
            stuckMiningMode = false;
        }
        Vec3 targetLoc = active.position();
        boolean hasPath = false;
        if (usePlanner) {
            if (navigator.isParkouring()) {
                state("parkour");
                navigator.executeParkourTick();
                return;
            }
            Vec3 wp = navigator.waypoint(targetLoc);
            if (wp != null) {
                targetLoc = wp;
                // with no computed path the point is only a direction: walks around obstacles
                hasPath = navigator.onPath();
            }
            Pos crossing = navigator.boatCrossingGoal(false);
            if (crossing != null) {
                // the A* chose to cross the water by boat: boards when it reaches the edge
                boat.requestCrossing(crossing, active, null);
            }
        }
        state(hasPath ? "following-path" : "walking-straight", who, String.format(java.util.Locale.ROOT, "%.0f", dist));
        dumbStarMove(targetLoc, hasPath, active);
        // holding at the edge of its tower or bridge, the push away from the other bots could carry it off the edge
        if (!stuckMiningMode && !heldAtEdge && bot.distanceTo(active) > 6.0) {
            bot.motor().addVelocity(swarmSeparation());
        }
    }

    private void swimIfDeep() {
        GameWorld here = bot.world();
        boolean deep = here != null && WorldUtil.isWater(here, bot.blockPos().above());
        bot.motor().setShouldBeSwimming(deep);
        if (deep) {
            bot.motor().setSprinting(true);
        }
        bot.setSwimmingPose(deep);
    }

    // ------------------------------------------------------------------ the target nobody sees

    /**
     * The target is out of sight of the whole team: the bot goes where {@link Search} says (the portal they took,
     * the last clue, the tower, the spot to dig, the compass), with the same moves as when it sees them but no fight.
     */
    private void pursueUnseen(GamePlayer target, Knowledge know, boolean escaping) {
        Search.Goal goal = search.choose(target, know);
        if (goal == null || escaping || goal.kind() != Search.Kind.DIG) {
            // not digging on this tick (nowhere to go, fleeing, another goal): a later dig starts again at its spot
            digTicks = 0;
        }
        boolean elsewhere = !target.world().equals(bot.world());
        if (goal == null) {
            bot.motor().stopWalk();
            if (elsewhere) {
                // no portal to follow and no way back: after a while the bots come out of a portal over there
                state("target-in-other-dimension");
                dimensionStuckTimer++;
                if (dimensionStuckTimer > 20 && !teleporting) {
                    // the bots it takes are marked as teleporting; one it doesn't take asks again in a second
                    dimensionStuckTimer = 0;
                    bot.manager().requestDimensionChange(target, bot.world());
                }
            } else {
                state("no-target");
            }
            return;
        }
        dimensionStuckTimer = 0;
        String who = target.name();
        if (escaping) {
            state("fleeing", who, "");
            flee(goal.pos(), plannerEnabled(), null);
            return;
        }
        bot.combat().cancelChargeWithoutTarget();
        if (bot.combat().isBlocking()) {
            bot.combat().stopBlock();
        }
        if (goal.kind() != Search.Kind.PORTAL && goal.kind() != Search.Kind.WAY_BACK) {
            portalOf = null;
        }
        switch (goal.kind()) {
            case PORTAL, WAY_BACK -> {
                if (goThroughPortal(goal)) {
                    return;
                }
            }
            case CLUE -> {
                if (clueReached(goal.pos()) && know.sighting() != null) {
                    if (know.state() == Knowledge.State.LAST) {
                        // the target wasn't there: the team forgets this clue, and the bot goes on with what's left
                        bot.perception().dismiss(target, know.sighting());
                        bot.motor().stopWalk();
                        return;
                    }
                    Vec3 aim = goal.pos().add(0, 1.0, 0);
                    if (WorldUtil.clearLine(bot.world(), bot.eyePos(), aim)) {
                        // nothing in the way: right there but not seen (the particles of an invisible player): it
                        // swings where it noticed them (the hit only lands if they really are in reach)
                        state("fighting", who, "");
                        bot.lookAt(aim);
                        bot.motor().stopWalk();
                        if (Platform.server().currentTick() - bot.combat().lastAttackTime() > 10) {
                            bot.combat().attack(target);
                        }
                        return;
                    }
                    // heard or glimpsed right here just now and not seen: behind the blocks, the bot digs to them
                    state("tunneling");
                    bot.mining().executeHardcodedMining(goal.pos());
                    return;
                }
            }
            case TOWER -> {
                // up there is where the target is believed to be: the build next to the tower may start
                buildGoal = goal.pos();
                if (pearlUpTower(goal.pos())) {
                    state("tower", who, "");
                    return;
                }
            }
            case DIG -> {
                // once it started digging it goes on down the staircase, even as it moves off the spot
                if (digTicks > 0 || bot.pos().horizontalDistance(goal.pos()) <= 2.0) {
                    digDown(target);
                    return;
                }
            }
            default -> {
                // compass: just walk
            }
        }
        if (boat.handle()) {
            state(boat.isCrossing() ? "boat-crossing" : "boat");
            return;
        }
        if (horse.handle(null, goal.pos())) {
            state(bot.isRiding() ? "riding" : "getting-horse", who, bot.isRiding() ? horse.detail() : "");
            return;
        }
        double dist = bot.distanceTo(goal.pos());
        updateStuckCheck(dist, false);
        if (dist < 4.0) {
            stuckMiningMode = false;
        }
        if (stuckMiningMode) {
            state("stuck-digging");
            bot.mining().executeHardcodedMining(goal.pos());
            return;
        }
        boolean upThere = goal.kind() == Search.Kind.TOWER || goal.kind() == Search.Kind.CLUE;
        if (upThere && towering.handle(target, goal.pos(), navigator)) {
            state("towering", who, "");
            return;
        }
        if (bot.isInWater()) {
            swimIfDeep();
        } else {
            bot.motor().setShouldBeSwimming(false);
            bot.setSwimmingPose(false);
        }
        Vec3 targetLoc = goal.pos();
        boolean hasPath = false;
        if (plannerEnabled()) {
            if (navigator.isParkouring()) {
                state("parkour");
                navigator.executeParkourTick();
                return;
            }
            Vec3 wp = navigator.waypoint(targetLoc);
            if (wp != null) {
                targetLoc = wp;
                hasPath = navigator.onPath();
            }
            Pos crossing = navigator.boatCrossingGoal(false);
            if (crossing != null) {
                boat.requestCrossing(crossing, null, goal.pos());
            }
        }
        searchState(goal, who, know);
        dumbStarMove(targetLoc, hasPath, null);
        if (!stuckMiningMode && !heldAtEdge) {
            bot.motor().addVelocity(swarmSeparation());
        }
    }

    private void searchState(Search.Goal goal, String who, Knowledge know) {
        switch (goal.kind()) {
            case PORTAL, WAY_BACK -> state("to-portal", who, "");
            case CLUE -> state("investigating", who, String.valueOf(Math.max(0, know.age() / 20)));
            case TOWER -> state("tower", who, "");
            case DIG -> state("digging-down", who, "");
            default -> state("compass", who, "");
        }
    }

    /** The bot is at the clue: close enough to have seen the target if they were still there. */
    private boolean clueReached(Vec3 clue) {
        return bot.pos().distanceTo(clue) <= PerceptionTuning.CLUE_REACHED;
    }

    /**
     * At the portal: a Nether portal takes the bot after it stands in it for 4 s, like a player; an End portal
     * right away. It comes out where the player (or itself, going back) came out. A portal broken in the meantime
     * takes it nowhere: the search picks another way on the next tick. Only being inside the portal counts: next to
     * it at its height the bot steps in, and above or below it (on its roof) the path takes it there.
     *
     * @return true while it took control of the bot
     */
    private boolean goThroughPortal(Search.Goal goal) {
        Vec3 portal = goal.pos();
        Vec3 p = bot.pos();
        boolean atPortal = Math.hypot(portal.x() - p.x(), portal.z() - p.z()) <= 1.2 && Math.abs(portal.y() - p.y()) <= 2.0;
        GameWorld w = bot.world();
        BlockType portalBlock = atPortal && w != null ? Search.portalAt(w, portal) : null;
        if (portalBlock == null) {
            portalOf = null;
            return false;
        }
        BlockType inside = Search.portalTouching(w, p, bot.height());
        if (inside == null && Math.abs(portal.y() - p.y()) > 1.0) {
            portalOf = null;
            return false;
        }
        bot.motor().setSprinting(false);
        Vec3 toCenter = portal.subtract(p).horizontal();
        if (toCenter.lengthSqr() > 0.04) {
            bot.motor().walk(toCenter.normalize().scale(0.3));
        } else {
            bot.motor().stopWalk();
        }
        if (inside == null) {
            portalOf = null;
            return true;
        }
        boolean endPortal = inside == Blocks.END_PORTAL;
        state("in-portal");
        // the wait is the time of one visit to this portal: one cut short (out of it, or another portal) starts over
        int now = Platform.server().currentTick();
        if (!portal.equals(portalOf)) {
            portalOf = portal;
            portalSince = now;
        }
        if (!endPortal && now - portalSince < PerceptionTuning.NETHER_PORTAL_TICKS) {
            return true;
        }
        portalOf = null;
        search.reset();
        bot.manager().sendThroughPortal(bot, goal.destWorld(), goal.destPos(), portal);
        return true;
    }

    /**
     * The compass turned around here: the target is underground below the bot. It digs down a staircase, toward the
     * compass, until it sees or hears them (or gives up after a minute with nothing).
     */
    private void digDown(GamePlayer target) {
        state("digging-down", target.name(), "");
        if (++digTicks > 1200) {
            digTicks = 0;
            bot.perception().forgetPassedOver();
            return;
        }
        Vec3 bearing = bot.perception().bearing();
        Vec3 ahead = bearing == null ? Vec3.ZERO : bearing.scale(3);
        bot.mining().executeHardcodedMining(bot.pos().add(ahead).add(0, -12, 0));
    }

    /**
     * At the foot of the tower the target is on: a pearl to the top when it can be thrown there; otherwise the path
     * up (if there is one) or a pillar next to it does the climbing.
     *
     * @return true if it threw the pearl
     */
    private boolean pearlUpTower(Vec3 top) {
        if (bot.pos().horizontalDistance(top) > BuildRange.START + 1 || top.y() - bot.pos().y() < 4.0 || pearlCooldown > 0
                || !PearlAbility.canUsePearl(bot) || bot.eyePos().distanceTo(top) > 40.0
                || !WorldUtil.clearLine(bot.world(), bot.eyePos(), top.add(0, 0.5, 0))) {
            return false;
        }
        PearlAbility.throwPearlArc(bot, top.add(0, 0.5, 0));
        setOffensivePearlCooldown();
        bot.perception().forgetTower();
        return true;
    }

    /**
     * Mid-build, the target is close but out of reach from where the bot stands (higher up on its tower, across
     * the gap to its bridge): the bot builds on to it instead of fighting from there, where it waited at the edge
     * with no hit and no block, or walked off a low tower. Without the A* only the climb goes on: walking straight
     * there is no bridge, and it fell off the edge.
     */
    private boolean buildsOnTo(GameLiving active) {
        return active instanceof GamePlayer player && !bot.combat().reachesFromHere(player)
                && (towering.keepsClimbingFor(player, player.position()) || (plannerEnabled() && keepsBuildingFor(player)));
    }

    /** Target close but behind a block: digs the block in the line of sight (as a player would). */
    private boolean openPassageTo(GameLiving target) {
        if (bot.mining().isMining()) {
            return true;
        }
        GameWorld w = bot.world();
        if (w == null) {
            return false;
        }
        RayHit hit = WorldUtil.rayBlocks(w, bot.eyePos(), eyes(target), false);
        if (hit == null) {
            hit = WorldUtil.rayBlocks(w, bot.eyePos(), target.position().add(0, 0.5, 0), false);
        }
        if (hit == null || w.block(hit.block()).type().hardness() < 0) {
            return false;
        }
        bot.motor().stopWalk();
        bot.lookAtBlock(hit.block());
        return bot.mining().startNoStop(hit.block());
    }

    /**
     * The game pushes a player out of a block they got stuck in; it doesn't do that for the Mannequin. If the
     * head or the feet are inside a solid block, the bot digs its way out (as the player would).
     */
    private boolean escapeSuffocation() {
        GameWorld w = bot.world();
        if (w == null) {
            return false;
        }
        Pos feet = bot.blockPos();
        Pos head = bot.eyePos().toPos();
        for (Pos p : new Pos[]{head, feet}) {
            if (!WorldUtil.collides(w, p)) {
                continue;
            }
            GameBlock b = w.block(p);
            if (b.type().hardness() < 0 || !b.boundingBox().overlaps(bot.boundingBox().expand(-0.05))) {
                continue;
            }
            bot.motor().stopWalk();
            if (!bot.mining().isMining() || !p.equals(bot.mining().miningPos())) {
                bot.mining().startNoStop(p);
            }
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ target choice

    private GameLiving updateMobTarget() {
        GameLiving m = bot.combat().mobAttacker();
        double priority = settings().targetPriority.value();
        GameWorld w = bot.world();
        Place loc = bot.location();
        if (priority < 5.0 && w != null && loc != null && (m == null || m.isDead() || !m.isValid()) && bot.tickDelay(10)) {
            GameLiving closest = null;
            double closestDist = Double.MAX_VALUE;
            boolean end = w.dimension() == Dimension.THE_END;
            BotGroup group = bot.group();
            Set<EntityKind> allowed = group == null ? null : group.allowedMobTargets();
            for (GameEntity nearby : w.nearbyEntities(loc.pos(), 30.0, 30.0, 30.0)) {
                if (!(nearby instanceof GameMob mob)) {
                    continue;
                }
                if (!mob.is(EntityTrait.ENEMY) || mob.isDead() || mob.is(EntityTrait.ENDER_DRAGON)) {
                    continue;
                }
                if (end && mob.is(EntityTrait.ENDERMAN)) {
                    continue;
                }
                if (allowed != null && !allowed.contains(mob.kind())) {
                    continue;
                }
                if (!bot.canSee(eyes(mob))) {
                    continue;
                }
                double d = bot.pos().distanceToSqr(mob.position());
                if (d < closestDist) {
                    closestDist = d;
                    closest = mob;
                }
            }
            if (closest != null) {
                bot.combat().setMobAttacker(closest);
                m = closest;
            }
        }
        if ((m != null && m.is(EntityTrait.ENDER_DRAGON)) || (m != null && (m.isDead() || !m.isValid() || !m.world().equals(bot.world())))) {
            m = null;
            bot.combat().setMobAttacker(null);
        }
        return m;
    }

    private Bot updateEnemyBot() {
        if (bot.tickDelay(10)) {
            Bot enemy = bot.manager().nearestEnemyBot(bot);
            cachedEnemyBot = enemy != null && bot.distanceTo(enemy.pos()) < 60.0 ? enemy : null;
        }
        if (cachedEnemyBot != null && !cachedEnemyBot.isAlive()) {
            cachedEnemyBot = null;
        }
        return cachedEnemyBot;
    }

    /**
     * The mod's weights: player and enemy bot weigh (5 - priority), mob weighs (5 + priority); lowest score wins. The
     * player counts at the distance the bot knows (with only the compass, farther than anything in sight). When the
     * player wins but nobody on the team sees them, returns null with {@link #pursuePlayer} set.
     */
    private GameLiving chooseTarget(GamePlayer player, Knowledge know, GameLiving mob, GameLiving enemyBot) {
        pursuePlayer = false;
        boolean seen = player != null && know.visible();
        double priority = settings().targetPriority.value();
        GameLiving active;
        if (priority >= 5.0) {
            active = player;
        } else if (priority <= -5.0) {
            active = mob;
        } else {
            double wPlayer = 5.0 + priority;
            double wMob = 5.0 - priority;
            GameLiving best = null;
            double bestScore = Double.MAX_VALUE;
            if (player != null) {
                double known = seen ? bot.distanceTo(player) : know.knowsPosition() ? bot.distanceTo(know.pos()) : 1.0E9;
                double s = known * wMob;
                if (s < bestScore) {
                    bestScore = s;
                    best = player;
                }
            }
            if (enemyBot != null) {
                double s = bot.distanceTo(enemyBot) * wMob;
                if (s < bestScore) {
                    bestScore = s;
                    best = enemyBot;
                }
            }
            if (mob != null) {
                double s = bot.distanceTo(mob) * wPlayer;
                if (s < bestScore) {
                    best = mob;
                }
            }
            active = best;
        }
        if (active == null && enemyBot != null) {
            active = enemyBot;
        }
        if (active != null && active.is(EntityTrait.ENDER_DRAGON)) {
            active = player;
        }
        if (active != null && active == player && !seen) {
            pursuePlayer = true;
            return null;
        }
        return active;
    }

    // ------------------------------------------------------------------ fleeing

    /** Runs from the threat at {@code threatPos} ({@code threat} is the one seen, or null for a guess). */
    private void flee(Vec3 threatPos, boolean usePlanner, GameLiving threat) {
        if (usePlanner) {
            if (navigator.isParkouring()) {
                navigator.executeParkourTick();
                return;
            }
            Vec3 wp = navigator.escapeWaypoint(threatPos);
            if (wp != null) {
                dumbStarMove(wp, navigator.onPath(), threat);
                return;
            }
        }
        Vec3 away = bot.pos().subtract(threatPos).horizontal().normalize();
        if (bot.health() <= 6f) {
            away = away.rotateY((ThreadLocalRandom.current().nextDouble() - 0.5) * 1.5).normalize();
        }
        bot.lookAt(bot.eyePos().add(away));
        bot.motor().setSprinting(true);
        bot.motor().walk(away);
        if (bot.onGround()) {
            bot.motor().jump();
        }
        if (bot.motor().shouldHandleGapAhead()) {
            bot.motor().handleGaps();
        } else {
            bot.motor().handleObstacles();
        }
    }

    // ------------------------------------------------------------------ melee

    private void updateStrafe(double dist) {
        if (dist < 8.0) {
            if (--strafeTimer <= 0) {
                ThreadLocalRandom r = ThreadLocalRandom.current();
                strafeTimer = 10 + r.nextInt(10);
                strafeDirection = r.nextInt(3) - 1;
            }
        } else {
            strafeDirection = 0;
            strafeTimer = 10;
        }
    }

    private void updateStuckCheck(double dist, boolean los) {
        long now = Platform.server().currentTick();
        if (now - lastStuckCheckTick > 40) {
            if (lastStuckCheckPos.distanceTo(bot.pos()) < 2.0 && dist > 5.0 && !los) {
                stuckMiningMode = true;
            }
            lastStuckCheckPos = bot.pos();
            lastStuckCheckTick = now;
        }
    }

    private void melee(GameLiving target, double dist) {
        stuckMiningMode = false;
        bot.lookAt(target.position().add(0, target.eyeHeight() * 0.7, 0));
        boolean aggressive = bot.health() > 14f;
        bot.inventory().restorePreferredMainHand();
        long now = Platform.server().currentTick();
        Vec3 forward = target.position().subtract(bot.pos()).horizontal().normalize();
        Vec3 left = new Vec3(-forward.z(), 0, forward.x()).normalize();
        Vec3 strafe = left.scale(strafeDirection * 0.25);
        // In the water walking doesn't climb the bank: swims to the target and jumps to get out (without this it got stuck at the edge).
        boolean inFluid = bot.isInWater() || bot.isInLava();
        // Target knocked off the ledge: the bot walked after it and fell too.
        boolean ledge = !inFluid && dropAhead(forward);
        if (!inFluid && dropAhead(strafe)) {
            strafe = Vec3.ZERO;
        }
        if (aggressive) {
            if (bot.combat().isBlocking()) {
                bot.combat().stopBlock();
            }
            if (inFluid) {
                bot.motor().setSprinting(true);
                swimToward(target.position(), target);
            } else if (dist > 2.5 && !ledge) {
                bot.motor().walk(forward.add(strafe));
                bot.motor().setSprinting(true);
            } else {
                if (ledge) {
                    holdAtLedge(strafe);
                } else {
                    bot.motor().walk(strafe);
                }
                bot.motor().setSprinting(false);
            }
            if (!ledge) {
                jumpForCritIfNeeded(target, dist);
            }
            boolean falling = bot.velocity().y() < 0 && !bot.onGround();
            if (falling || now - bot.combat().lastAttackTime() > 12) {
                bot.combat().attack(target);
            }
            return;
        }
        // with the shield taken down by an axe the bot fights without it until it can raise it again
        boolean canShield = bot.progression().canUseShield() && !bot.shouldHoldTotemInOffhand() && !bot.combat().isShieldDisabled();
        if (canShield) {
            if (inFluid) {
                swimToward(target.position(), target);
            } else {
                bot.motor().stopWalk();
            }
            if (!bot.combat().hasUsableShield()) {
                bot.combat().setShield(true);
            }
            long cycle = now % 20;
            if (cycle < 12) {
                if (!bot.combat().isBlocking() && bot.combat().hasUsableShield()) {
                    bot.combat().startBlock();
                }
            } else if (cycle < 15) {
                if (bot.combat().isBlocking()) {
                    bot.combat().stopBlock();
                }
            } else {
                if (bot.combat().isBlocking()) {
                    bot.combat().stopBlock();
                }
                if (now - bot.combat().lastAttackTime() > 10) {
                    bot.combat().attack(target);
                }
            }
            return;
        }
        bot.motor().setSprinting(!ledge);
        if (inFluid) {
            swimToward(target.position(), target);
        } else if (ledge) {
            holdAtLedge(strafe);
        } else {
            bot.motor().walk(forward.add(strafe));
        }
        if (!ledge) {
            jumpForCritIfNeeded(target, dist);
        }
        if (now - bot.combat().lastAttackTime() > 10) {
            bot.combat().attack(target);
        }
    }

    /** On the ledge: kills the momentum ({@code walk} only adds acceleration to the current velocity) and at most walks sideways. */
    private void holdAtLedge(Vec3 strafe) {
        bot.motor().stopWalk();
        if (strafe.horizontal().lengthSqr() >= 1.0E-4) {
            bot.motor().walk(strafe);
        }
    }

    /**
     * Walking in this direction leads to a ledge with a fall bigger than the path accepts
     * ({@link AStar#MAX_DIG_FALL}), or into lava. Also applies in the air: the bot reached the ledge jumping and
     * the jump's momentum carried it over.
     */
    private boolean dropAhead(Vec3 dir) {
        if (dir.horizontal().lengthSqr() < 1.0E-4) {
            return false;
        }
        GameWorld w = bot.world();
        if (w == null) {
            return false;
        }
        // already in the air over the gap (jumping a hole), stopping would only make it fall in
        if (!bot.onGround() && isDrop(w, bot.blockPos())) {
            return false;
        }
        return isDrop(w, bot.pos().add(dir.horizontal().normalize().scale(0.8)).toPos());
    }

    private static boolean isDrop(GameWorld w, Pos feet) {
        if (WorldUtil.collides(w, feet)) {
            return false;
        }
        for (int i = 1; i <= AStar.MAX_DIG_FALL + 1; i++) {
            Pos p = feet.below(i);
            if (WorldUtil.hasFluid(w, p)) {
                return WorldUtil.isLava(w, p);
            }
            if (WorldUtil.collides(w, p)) {
                return false;
            }
        }
        return true;
    }

    private void jumpForCritIfNeeded(GameLiving target, double dist) {
        if (bot.onGround() && (bot.horizontalCollision() || target.position().y() > bot.pos().y() + 0.5 || dist < 3.0)) {
            bot.motor().jump();
        }
    }

    // ------------------------------------------------------------------ bow pressure and tunnel

    private boolean tryTriggerNonHitBowPressure(GamePlayer target, double dist) {
        if (!settings().bowPressure.on() || target.isDead()) {
            return false;
        }
        long now = Platform.server().currentTick();
        if (now - bot.combat().lastSuccessfulPlayerHitTick() < 600) {
            return false;
        }
        boolean toweringOrSkybase = isLikelyToweringOrSkybase(target, dist);
        if (!toweringOrSkybase && dist < 16.0) {
            return false;
        }
        if (nonHitBowRollCooldown > 0) {
            return false;
        }
        nonHitBowRollCooldown = 40;
        if (!toweringOrSkybase && ThreadLocalRandom.current().nextDouble() >= 0.5) {
            return false;
        }
        if (bot.manager().tactics().tryStartBowBurst(bot, target, now)) {
            nonHitBowRollCooldown = 80;
            return true;
        }
        return false;
    }

    private boolean isLikelyToweringOrSkybase(GamePlayer target, double dist) {
        if (dist > 40.0) {
            return false;
        }
        double yDiff = target.position().y() - bot.pos().y();
        if (yDiff < 3.0) {
            return false;
        }
        Pos feet = target.blockPos();
        boolean playerSupport = bot.manager().blockTracker().isPlayerPlaced(target.world(), feet.below());
        boolean rising = target.velocity().y() > 0.08;
        int surface = WorldUtil.surfaceYNoLeaves(target.world(), feet.x(), feet.z());
        boolean high = target.position().y() - surface >= 6.0;
        return playerSupport || rising || high;
    }

    /** This bot's own line of sight to the target's feet, chest and eyes (the same rule as {@link Vision}). */
    private boolean hasFullLineOfSight(GameLiving target) {
        if (target == null || target.isDead() || bot.world() == null) {
            return false;
        }
        Vec3 feet = target.position();
        Vec3 chest = feet.add(0, Math.max(0.7, target.height() * 0.5), 0);
        return Vision.seesBody(bot.world(), bot.eyePos(), feet, chest, eyes(target));
    }

    private boolean forceTunnelForLineOfSight(GamePlayer target, double dist, boolean los) {
        if (los || bot.isRiding() || bot.isInWater() || bot.isInLava()) {
            return false;
        }
        double horizontal = Math.hypot(target.position().x() - bot.pos().x(), target.position().z() - bot.pos().z());
        double yDiff = target.position().y() - bot.pos().y();
        if (dist > 12.0 || (yDiff > 1.5 && horizontal > 5.0)) {
            stuckMiningMode = false;
            return false;
        }
        if (dist <= 2.75) {
            return false;
        }
        stuckMiningMode = true;
        bot.mining().executeHardcodedMining(target.position());
        return true;
    }

    // ------------------------------------------------------------------ water

    private boolean handleWaterBuilding(GamePlayer target) {
        if (target.position().y() <= bot.pos().y() + 1.0) {
            return false;
        }
        Pos current = bot.blockPos();
        GameWorld w = bot.world();
        if (w == null) {
            return false;
        }
        if (WorldUtil.hasFluid(w, current.above())) {
            bot.motor().addVelocity(new Vec3(0, 0.05, 0));
            return false;
        }
        if (!bot.canPlaceLeafAt(current)) {
            return false;
        }
        bot.lookAt(Vec3.center(current));
        bot.motor().setVelocity(new Vec3(0, 0.3, 0));
        bot.placeBlock(current, Blocks.OAK_LEAVES);
        bot.motor().setShouldBeSwimming(true);
        bot.setSwimmingPose(true);
        return true;
    }

    private void clearSwimStateIfDry() {
        if (!bot.isInWater() && !bot.isInLava() && !bot.isRiding()) {
            bot.motor().setShouldBeSwimming(false);
            bot.setSwimmingPose(false);
        }
    }

    private boolean isTargetOutOfWater(GameLiving target) {
        GameWorld w = target.world();
        Pos feet = target.blockPos();
        return !WorldUtil.isWater(w, feet) && !WorldUtil.isWater(w, feet.below()) && !target.isInWater();
    }

    /** Swims to the point; with the target out of the water, aims above the bank and jumps to climb it. */
    private void swimToward(Vec3 finalTarget, GameLiving lookTarget) {
        Vec3 swimTarget = finalTarget;
        if (bot.isInWater() && lookTarget != null && isTargetOutOfWater(lookTarget)) {
            swimTarget = new Vec3(finalTarget.x(), Math.max(finalTarget.y() + 1.0, bot.pos().y() + 0.35), finalTarget.z());
            if (bot.horizontalCollision() || hasShorelineExitAhead()) {
                bot.motor().jump();
            }
        }
        bot.motor().swimTowardNode(swimTarget);
        bot.motor().tickWaterBuoyancy();
    }

    private boolean hasShorelineExitAhead() {
        GameWorld w = bot.world();
        if (w == null) {
            return false;
        }
        Pos ahead = bot.blockPos().relative(bot.facing());
        Pos below = ahead.below();
        boolean clearFeet = !WorldUtil.hasCollision(w, ahead) && !WorldUtil.hasFluid(w, ahead);
        boolean clearHead = !WorldUtil.hasCollision(w, ahead.above()) && !WorldUtil.hasFluid(w, ahead.above());
        GameBlock b = w.block(below);
        boolean solidBelow = !b.type().is(BlockTrait.AIR) && !WorldUtil.hasFluid(w, below) && (b.type().is(BlockTrait.SOLID) || WorldUtil.isSturdyTop(w, below));
        return clearFeet && clearHead && solidBelow;
    }

    // ------------------------------------------------------------------ "Dumb*" movement

    /** Walks to the point avoiding obstacles, opening doors, jumping steps and swimming. */
    public void dumbStarMove(Vec3 finalTarget, boolean plannerActive, GameLiving lookTarget) {
        heldAtEdge = false;
        if (plannerActive) {
            // a detour from when there was no path no longer applies
            detourPos = null;
        } else if (detourPos != null) {
            if (bot.pos().distanceTo(detourPos) < 2.0 || --detourTimer <= 0) {
                detourPos = null;
            } else {
                finalTarget = detourPos;
            }
        }
        GameWorld w = bot.world();
        if (w == null) {
            return;
        }
        double distToFinal = bot.pos().distanceTo(finalTarget);
        if (bot.horizontalCollision()) {
            Pos front = bot.blockPos().relative(bot.facing());
            if (bot.tryOpen(front) || bot.tryOpen(bot.blockPos())) {
                return;
            }
        }
        if (!plannerActive && detourPos == null && bot.onGround()) {
            Vec3 dir = finalTarget.subtract(bot.pos()).normalize();
            boolean blocked = false;
            double scan = Math.min(distToFinal, 6.0);
            for (double d = 1.0; d <= scan; d += 1.0) {
                Pos check = bot.pos().add(dir.scale(d)).toPos();
                if (isPathBlocked(check)) {
                    blocked = true;
                    bot.tryOpen(check);
                    break;
                }
            }
            if (blocked) {
                findDetour(dir);
                if (detourPos != null) {
                    finalTarget = detourPos;
                }
            }
        }
        Vec3 toTarget = finalTarget.subtract(bot.pos()).horizontal();
        Vec3 moveDir = toTarget.normalize();
        // On a computed path it only checks up to the next node: the A* already avoided the lava, and looking past it
        // made the bot back away forever from a safe way down next to a lava lake.
        Vec3 lookAhead = moveDir.scale(plannerActive ? Math.min(1.5, toTarget.length()) : 1.5);
        Pos lookAheadBlock = bot.pos().add(lookAhead).toPos();
        boolean cliff = !WorldUtil.blocksMotion(w, lookAheadBlock.below());
        if (w.dimension() == Dimension.NETHER && cliff
                && (isLavaBelow(bot.pos().add(lookAhead)) || isLavaBelow(bot.eyePos().add(lookAhead)))) {
            lastSafetySneakTick = Platform.server().currentTick();
            bot.setSneaking(true);
            bot.motor().stopWalk();
            bot.motor().walk(moveDir.scale(-0.2));
            return;
        }
        // On top of its own tower or bridge with no path yet (the path that places the bridge is on its way): walking
        // straight ahead fell off the edge, and the bot started again from the ground under the player.
        if (cliff && !plannerActive && plannerEnabled() && bot.onGround() && keepsBuildingFor(bot.target())) {
            heldAtEdge = true;
            bot.motor().stopWalk();
            bot.motor().setSprinting(false);
            if (lookTarget != null) {
                bot.lookAt(eyes(lookTarget));
            }
            return;
        }
        bot.motor().setSprinting(true);
        bot.setSneaking(false);
        boolean inFluid = bot.isInWater() || bot.isInLava();
        if (lookTarget != null && ThreadLocalRandom.current().nextDouble() < 0.02) {
            bot.lookAt(eyes(lookTarget));
        } else {
            bot.lookAt(finalTarget.add(0, inFluid ? 0.5 : 1.5, 0));
        }
        if (inFluid) {
            swimToward(finalTarget, lookTarget);
            return;
        }
        bot.motor().walk(moveDir);
        if (!bot.onGround()) {
            return;
        }
        Pos pos = bot.blockPos();
        Pos ahead = pos.relative(bot.facing());
        double horizontalToFinal = Math.hypot(finalTarget.x() - bot.pos().x(), finalTarget.z() - bot.pos().z());
        boolean targetAbove = finalTarget.y() > bot.pos().y() + 0.5;
        boolean farVertical = targetAbove && horizontalToFinal > 6.0;
        boolean ceiling = WorldUtil.collides(w, pos.above(2));
        if (targetAbove && !farVertical) {
            if (!ceiling) {
                bot.motor().jump();
            }
        } else if ((bot.horizontalCollision() || WorldUtil.blocksMotion(w, ahead)) && !WorldUtil.blocksMotion(w, ahead.above())) {
            if (!ceiling) {
                bot.motor().jump();
            }
        } else if (plannerActive && navigator.shouldSprintJump()) {
            bot.motor().jump();
        } else if (!plannerActive && Platform.server().currentTick() - lastSafetySneakTick > 5 && !ceiling && !farVertical) {
            bot.motor().jump();
        }
    }

    private void findDetour(Vec3 dir) {
        int[] angles = {45, -45, 65, -65, 90, -90, 145, -145};
        double[] radii = {5.5, 8.5};
        GameWorld w = bot.world();
        if (w == null) {
            return;
        }
        for (double radius : radii) {
            for (int angle : angles) {
                Vec3 trial = dir.horizontal().rotateY(Math.toRadians(angle)).normalize().scale(radius);
                Vec3 candidate = bot.pos().add(trial);
                Pos tp = candidate.toPos();
                if (isPathBlocked(tp) || WorldUtil.isLava(w, tp.below())) {
                    continue;
                }
                detourPos = candidate;
                detourTimer = 40;
                return;
            }
        }
    }

    private boolean isPathBlocked(Pos pos) {
        GameWorld w = bot.world();
        if (w == null || !WorldUtil.isLoaded(w, pos)) {
            return true;
        }
        BlockType legs = w.block(pos).type();
        BlockType head = w.block(pos.above()).type();
        BlockType ground = w.block(pos.below()).type();
        if (legs == Blocks.LAVA || ground == Blocks.LAVA || legs == Blocks.FIRE || ground == Blocks.FIRE
                || legs == Blocks.POWDER_SNOW || ground == Blocks.POWDER_SNOW || legs == Blocks.SWEET_BERRY_BUSH) {
            return true;
        }
        if (!legs.is(BlockTrait.SOLID) && !head.is(BlockTrait.SOLID)) {
            return false;
        }
        if (w.block(pos).isPassable()) {
            // feet free but the head bumps (leaves, slab): the bot is almost 2 blocks tall and doesn't fit
            return head.is(BlockTrait.SOLID) && !w.block(pos.above()).isPassable();
        }
        if (legs.is(BlockTrait.DOOR) || legs.is(BlockTrait.FENCE_GATE)) {
            return false;
        }
        if (legs.is(BlockTrait.SOLID) && !head.is(BlockTrait.SOLID)) {
            return w.block(bot.blockPos().above(2)).type().is(BlockTrait.SOLID);
        }
        return legs.is(BlockTrait.SOLID) && head.is(BlockTrait.SOLID);
    }

    private boolean isLavaBelow(Vec3 from) {
        GameWorld w = bot.world();
        if (w == null) {
            return false;
        }
        RayHit r = w.rayTraceBlocks(from, new Vec3(0, -1, 0), 100, true, true);
        return r != null && w.block(r.block()).type() == Blocks.LAVA;
    }

    private Vec3 swarmSeparation() {
        Vec3 sep = Vec3.ZERO;
        Vec3 me = bot.pos();
        for (Bot other : bot.manager().aliveBots()) {
            if (other == bot || other.world() != bot.world()) {
                continue;
            }
            double d2 = other.pos().distanceToSqr(me);
            if (d2 >= SEPARATION_RADIUS * SEPARATION_RADIUS || d2 < 1.0E-6) {
                continue;
            }
            double strength = 1.0 - Math.sqrt(d2) / SEPARATION_RADIUS;
            sep = sep.add(me.subtract(other.pos()).normalize().scale(strength * 0.15));
        }
        return sep.horizontal();
    }

    // ------------------------------------------------------------------ sneaky play

    /** With the player coming its way unseen (only their name or their steps give them away), the bot may sneak. */
    private boolean handleSneakyPlay(Knowledge know) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        if (--sneakyWindowTimer <= 0) {
            sneakyWindowTimer = 600;
            sneakyChance = r.nextBoolean();
        }
        // only a clue gone stale (no name, steps or particles for a while): nobody coming to sneak from, and the
        // search goes to the clue instead of waiting here for it to move
        if (!know.knowsPosition() || know.state() == Knowledge.State.LAST) {
            lastTargetPos = null;
            if (sneakyMode) {
                sneakyMode = false;
                sneakyBehavior = -1;
                bot.setSneaking(false);
            }
            return false;
        }
        Vec3 playerPos = know.pos();
        Vec3 playerVel = lastTargetPos == null ? Vec3.ZERO : playerPos.subtract(lastTargetPos);
        lastTargetPos = playerPos;
        if (!sneakyChance) {
            if (sneakyMode) {
                sneakyMode = false;
                bot.setSneaking(false);
            }
            return false;
        }
        boolean canSeePlayer = know.visible();
        Vec3 toBot = bot.pos().subtract(playerPos).normalize();
        boolean movingTowards = playerVel.dot(toBot) > 0.01;
        double dist = bot.distanceTo(playerPos);
        if (movingTowards && !canSeePlayer && dist < 35.0) {
            if (!sneakyMode) {
                if (r.nextDouble() < 0.5) {
                    sneakyMode = true;
                    bot.setSneaking(true);
                    double roll = r.nextDouble();
                    sneakyBehavior = roll < 0.5 ? 0 : roll < 0.75 ? 1 : 2;
                } else {
                    sneakyChance = false;
                }
            }
        } else if (canSeePlayer || dist > 45.0) {
            if (sneakyMode) {
                sneakyMode = false;
                sneakyBehavior = -1;
                bot.setSneaking(false);
            }
            return false;
        }
        if (!sneakyMode) {
            return false;
        }
        switch (sneakyBehavior) {
            case 0 -> bot.motor().walk(playerPos.subtract(bot.pos()).normalize().scale(0.5));
            case 1 -> {
                if (sneakyIdleTarget == null || bot.pos().distanceTo(sneakyIdleTarget) < 1.5) {
                    sneakyIdleTarget = bot.pos().add((r.nextDouble() - 0.5) * 10, 0, (r.nextDouble() - 0.5) * 10);
                }
                bot.motor().walk(sneakyIdleTarget.subtract(bot.pos()).normalize().scale(0.5));
            }
            default -> bot.motor().stopWalk();
        }
        if (--sneakyIdleTimer <= 0) {
            sneakyIdleTimer = 50 + r.nextInt(70);
            if (r.nextDouble() < 0.4) {
                List<GameEntity> near = bot.entity().nearbyEntities(12, 12, 12);
                if (!near.isEmpty()) {
                    sneakyLookTarget = near.get(r.nextInt(near.size()));
                }
            } else {
                sneakyIdleTarget = bot.pos().add((r.nextDouble() - 0.5) * 15, (r.nextDouble() - 0.5) * 5, (r.nextDouble() - 0.5) * 15);
                sneakyLookTarget = null;
            }
        }
        if (sneakyLookTarget != null && sneakyLookTarget.isValid()) {
            bot.lookAt(sneakyLookTarget instanceof GameLiving le ? eyes(le) : sneakyLookTarget.position());
        } else if (sneakyIdleTarget != null) {
            bot.lookAt(sneakyIdleTarget);
        }
        return true;
    }

    // ------------------------------------------------------------------ redistribution and pearls

    /**
     * A bot too far (> redistribution distance) from where its team last knew the target to be reappears hidden
     * 50–100 blocks from that point. With nothing known it keeps looking on its own.
     */
    private void handleAutoRedistribution(GamePlayer target) {
        if (!settings().allowRedistribution.on()) {
            return;
        }
        Sighting known = bot.manager().anchor(bot, target);
        if (known == null || !known.world().equals(bot.world().id())) {
            return;
        }
        Vec3 around = known.pos();
        double horizontal = Math.hypot(bot.pos().x() - around.x(), bot.pos().z() - around.z());
        if (horizontal <= settings().redistDistance.value()) {
            return;
        }
        if (redistributionCooldown > 0) {
            redistributionCooldown--;
            return;
        }
        GameWorld gw = target.world();
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int i = 0; i < 15; i++) {
            double distance = 50 + r.nextDouble() * 50;
            double angle = r.nextDouble() * Math.PI * 2;
            int x = (int) (around.x() + Math.cos(angle) * distance);
            int z = (int) (around.z() + Math.sin(angle) * distance);
            if (!gw.isChunkLoaded(x >> 4, z >> 4)) {
                continue;
            }
            Pos spawn = null;
            if (gw.dimension() == Dimension.NETHER) {
                for (int y = 5; y < 120; y++) {
                    Pos c = new Pos(x, y, z);
                    if (WorldUtil.isAir(gw, c) && WorldUtil.isAir(gw, c.above()) && WorldUtil.blocksMotion(gw, c.below()) && !WorldUtil.isLava(gw, c.below())) {
                        spawn = c;
                        break;
                    }
                }
            } else {
                Pos c = new Pos(x, WorldUtil.surfaceYNoLeaves(gw, x, z), z);
                if (!WorldUtil.isLava(gw, c.below())) {
                    spawn = c;
                }
            }
            if (spawn == null) {
                continue;
            }
            Vec3 spawnVec = Vec3.center(spawn);
            // the player mustn't see the bot appear: their real eyes, only for that
            Vec3 eye = eyes(target);
            Vec3 look = target.direction();
            double dot = look.dot(spawnVec.subtract(eye).normalize());
            boolean obscured = !WorldUtil.clearLine(gw, eye, spawnVec);
            boolean behind = dot < -0.5;
            if (!obscured && !behind) {
                continue;
            }
            redistributionCooldown = 1200;
            Place dest = new Place(gw, spawn.x() + 0.5, spawn.y() + 0.1, spawn.z() + 0.5, bot.yaw(), bot.pitch());
            bot.manager().teleportBot(bot, dest);
            bot.mining().cancel();
            stuckMiningMode = false;
            bot.lookAt(around);
            search.reset();
            gw.playSound(dest.pos(), Sounds.ENTITY_ENDERMAN_TELEPORT, SoundCategory.PLAYERS, 1f, 1f);
            return;
        }
    }

    private Pos findSafeNetherSpot() {
        GameWorld w = bot.world();
        if (w == null) {
            return null;
        }
        Pos base = bot.blockPos();
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int i = 0; i < 50; i++) {
            int x = base.x() + r.nextInt(60) - 30;
            int z = base.z() + r.nextInt(60) - 30;
            if (!w.isChunkLoaded(x >> 4, z >> 4)) {
                continue;
            }
            for (int dy = -10; dy < 20; dy++) {
                Pos c = new Pos(x, base.y() + dy, z);
                if (WorldUtil.isAir(w, c) && WorldUtil.isAir(w, c.above()) && WorldUtil.blocksMotion(w, c.below()) && !WorldUtil.isLava(w, c.below())) {
                    return c;
                }
            }
        }
        return null;
    }

    /** Throws a pearl to land 15–30 blocks from where the target is known to be (only if that's closer than it is now). */
    private void handleOffensivePearl(Vec3 target) {
        GameWorld w = bot.world();
        if (w == null) {
            return;
        }
        ThreadLocalRandom r = ThreadLocalRandom.current();
        double currentDist = bot.distanceTo(target);
        double angle = r.nextDouble() * Math.PI * 2;
        double fromPlayer = 15 + r.nextDouble() * 15;
        double tx = target.x() + Math.cos(angle) * fromPlayer;
        double tz = target.z() + Math.sin(angle) * fromPlayer;
        double ty = target.y();
        Vec3 landing = new Vec3(tx, ty, tz);
        if (landing.distanceTo(target) >= currentDist) {
            return;
        }
        Pos base = new Pos((int) Math.floor(tx), (int) Math.floor(ty), (int) Math.floor(tz));
        if (!w.isChunkLoaded(base.x() >> 4, base.z() >> 4)) {
            return;
        }
        if (WorldUtil.blocksMotion(w, base)) {
            boolean found = false;
            for (int i = 1; i <= 5; i++) {
                if (WorldUtil.isAir(w, base.above(i))) {
                    ty += i;
                    found = true;
                    break;
                }
            }
            if (!found) {
                return;
            }
        }
        landing = new Vec3(tx, ty, tz);
        if (WorldUtil.clearLine(w, bot.eyePos(), landing)) {
            PearlAbility.throwPearlArc(bot, landing);
            setOffensivePearlCooldown();
            return;
        }
        Vec3 high = landing.add(0, 10, 0);
        if (WorldUtil.clearLine(w, bot.eyePos(), high)) {
            PearlAbility.throwPearlArc(bot, high);
            setOffensivePearlCooldown();
        }
    }

    private void setOffensivePearlCooldown() {
        pearlCooldown = (int) (300 * pearlMultiplier()) + ThreadLocalRandom.current().nextInt(201) - 100;
    }

    // ------------------------------------------------------------------ util

    static Vec3 eyes(GameLiving e) {
        return e.eyePosition();
    }
}
