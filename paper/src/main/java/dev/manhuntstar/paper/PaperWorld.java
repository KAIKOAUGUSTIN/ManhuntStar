package dev.manhuntstar.paper;

import dev.manhuntstar.platform.BlockSnapshot;
import dev.manhuntstar.platform.BlockType;
import dev.manhuntstar.platform.BodySpec;
import dev.manhuntstar.platform.BotBody;
import dev.manhuntstar.platform.Difficulty;
import dev.manhuntstar.platform.Dimension;
import dev.manhuntstar.platform.Fluid;
import dev.manhuntstar.platform.GameBlock;
import dev.manhuntstar.platform.GameBoat;
import dev.manhuntstar.platform.GameEntity;
import dev.manhuntstar.platform.GameItem;
import dev.manhuntstar.platform.GameItemEntity;
import dev.manhuntstar.platform.GameLiving;
import dev.manhuntstar.platform.GamePlayer;
import dev.manhuntstar.platform.GameProjectile;
import dev.manhuntstar.platform.GameRule;
import dev.manhuntstar.platform.GameSound;
import dev.manhuntstar.platform.GameWorld;
import dev.manhuntstar.platform.Particle;
import dev.manhuntstar.platform.Place;
import dev.manhuntstar.platform.RayHit;
import dev.manhuntstar.platform.SoundCategory;
import dev.manhuntstar.util.Box;
import dev.manhuntstar.util.Locations;
import dev.manhuntstar.util.Vec3;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameRules;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * A Bukkit {@link World} as a core {@link GameWorld}: every call is the Bukkit one. There's one instance
 * per loaded world, so {@code ==} behaves like it does on Bukkit worlds.
 */
public final class PaperWorld implements GameWorld {

    private static final Map<UUID, PaperWorld> CACHE = new ConcurrentHashMap<>();

    private final World world;

    private PaperWorld(World world) {
        this.world = world;
    }

    /** The core world over a Bukkit world; for one that may be missing, {@link #ofNullable}. */
    public static PaperWorld of(World world) {
        PaperWorld cached = CACHE.get(world.getUID());
        if (cached != null && cached.world == world) {
            return cached;
        }
        PaperWorld fresh = new PaperWorld(world);
        CACHE.put(world.getUID(), fresh);
        return fresh;
    }

    /** {@link #of}, for a world that may be missing (a lookup by name or id, a location without a world): null stays null. */
    public static PaperWorld ofNullable(World world) {
        return world == null ? null : of(world);
    }

    /** Forgets an unloaded world, so the cache doesn't keep it in memory. */
    public static void forget(World world) {
        CACHE.computeIfPresent(world.getUID(), (id, cached) -> cached.world == world ? null : cached);
    }

    /** The Bukkit world behind a core world. */
    public static World bukkit(GameWorld world) {
        return world == null ? null : ((PaperWorld) world).world;
    }

    public World bukkit() {
        return world;
    }

    @Override
    public UUID id() {
        return world.getUID();
    }

    @Override
    public String name() {
        return world.getName();
    }

    @Override
    public Dimension dimension() {
        return switch (world.getEnvironment()) {
            case NORMAL -> Dimension.NORMAL;
            case NETHER -> Dimension.NETHER;
            case THE_END -> Dimension.THE_END;
            default -> Dimension.CUSTOM;
        };
    }

    @Override
    public int minHeight() {
        return world.getMinHeight();
    }

    @Override
    public int maxHeight() {
        return world.getMaxHeight();
    }

    @Override
    public int logicalHeight() {
        return world.getLogicalHeight();
    }

    @Override
    public boolean hasCeiling() {
        return world.hasCeiling();
    }

    @Override
    public boolean isDayTime() {
        return world.isDayTime();
    }

    @Override
    public boolean isChunkLoaded(int chunkX, int chunkZ) {
        return world.isChunkLoaded(chunkX, chunkZ);
    }

    @Override
    public BlockSnapshot chunkSnapshot(int chunkX, int chunkZ) {
        return new PaperChunkSnapshot(world.getChunkAt(chunkX, chunkZ).getChunkSnapshot(false, false, false));
    }

    @Override
    public GameBlock block(int x, int y, int z) {
        return new PaperBlock(this, world.getBlockAt(x, y, z));
    }

    @Override
    public BlockType type(int x, int y, int z) {
        return PaperBlocks.of(world.getType(x, y, z));
    }

    @Override
    public Fluid fluid(int x, int y, int z) {
        org.bukkit.Fluid f = world.getFluidData(x, y, z).getFluidType();
        if (f == org.bukkit.Fluid.WATER) {
            return Fluid.WATER;
        }
        if (f == org.bukkit.Fluid.FLOWING_WATER) {
            return Fluid.FLOWING_WATER;
        }
        if (f == org.bukkit.Fluid.LAVA) {
            return Fluid.LAVA;
        }
        if (f == org.bukkit.Fluid.FLOWING_LAVA) {
            return Fluid.FLOWING_LAVA;
        }
        return Fluid.EMPTY;
    }

    @Override
    public int highestY(int x, int z, boolean noLeaves) {
        return world.getHighestBlockYAt(x, z, noLeaves ? HeightMap.MOTION_BLOCKING_NO_LEAVES : HeightMap.MOTION_BLOCKING);
    }

    @Override
    public RayHit rayTraceBlocks(Vec3 from, Vec3 direction, double maxDistance, boolean fluids, boolean ignorePassable) {
        RayTraceResult r = world.rayTraceBlocks(new Location(world, from.x(), from.y(), from.z()),
                new Vector(direction.x(), direction.y(), direction.z()), maxDistance,
                fluids ? FluidCollisionMode.ALWAYS : FluidCollisionMode.NEVER, ignorePassable);
        if (r == null || r.getHitBlock() == null) {
            return null;
        }
        Block b = r.getHitBlock();
        Vector p = r.getHitPosition();
        return new RayHit(new dev.manhuntstar.util.Pos(b.getX(), b.getY(), b.getZ()),
                r.getHitBlockFace() == null ? null : PaperBlocks.face(r.getHitBlockFace()), new Vec3(p.getX(), p.getY(), p.getZ()));
    }

    @Override
    public void playSound(Vec3 at, GameSound sound, SoundCategory category, float volume, float pitch) {
        world.playSound(new Location(world, at.x(), at.y(), at.z()), PaperSounds.sound(sound), PaperSounds.category(category), volume, pitch);
    }

    @Override
    public void spawnParticle(Particle particle, Vec3 at, int count, double offsetX, double offsetY, double offsetZ, double extra) {
        world.spawnParticle(PaperParticles.of(particle), at.x(), at.y(), at.z(), count, offsetX, offsetY, offsetZ, extra);
    }

    @Override
    public void spawnBlockParticle(Vec3 at, int count, double offsetX, double offsetY, double offsetZ, double extra, GameBlock block) {
        world.spawnParticle(org.bukkit.Particle.BLOCK, at.x(), at.y(), at.z(), count, offsetX, offsetY, offsetZ, extra,
                ((PaperBlock) block).bukkit().getBlockData());
    }

    @Override
    public void spawnItemParticle(Vec3 at, int count, double offsetX, double offsetY, double offsetZ, double extra, GameItem item) {
        world.spawnParticle(org.bukkit.Particle.ITEM, at.x(), at.y(), at.z(), count, offsetX, offsetY, offsetZ, extra, PaperItems.stack(item));
    }

    @Override
    public Boolean gameRule(GameRule rule) {
        return world.getGameRuleValue(switch (rule) {
            case PVP -> GameRules.PVP;
            case NATURAL_HEALTH_REGENERATION -> GameRules.NATURAL_HEALTH_REGENERATION;
            case SHOW_DEATH_MESSAGES -> GameRules.SHOW_DEATH_MESSAGES;
        });
    }

    @Override
    public Difficulty difficulty() {
        return Difficulty.values()[world.getDifficulty().ordinal()];
    }

    @Override
    public List<? extends GamePlayer> players() {
        List<GamePlayer> out = new ArrayList<>();
        for (Player p : world.getPlayers()) {
            out.add(PaperEntities.of(p));
        }
        return out;
    }

    @Override
    public List<GameEntity> entities() {
        List<GameEntity> out = new ArrayList<>();
        for (Entity e : world.getEntities()) {
            out.add(PaperEntities.of(e));
        }
        return out;
    }

    @Override
    public List<GameEntity> nearbyEntities(Box box) {
        List<GameEntity> out = new ArrayList<>();
        for (Entity e : world.getNearbyEntities(Locations.boundingBox(box))) {
            out.add(PaperEntities.of(e));
        }
        return out;
    }

    @Override
    public List<GameEntity> nearbyEntities(Vec3 center, double x, double y, double z) {
        List<GameEntity> out = new ArrayList<>();
        for (Entity e : world.getNearbyEntities(new Location(world, center.x(), center.y(), center.z()), x, y, z)) {
            out.add(PaperEntities.of(e));
        }
        return out;
    }

    @Override
    public BotBody spawnBotBody(Place at, BodySpec spec) {
        Location loc = new Location(world, at.x(), at.y(), at.z(), at.yaw(), at.pitch());
        Mannequin spawned = world.spawn(loc, Mannequin.class, m -> {
            m.setPersistent(false);
            m.setDescription(null);
            m.setProfile(PaperBotBody.profile(spec.profile()));
            m.customName(spec.name());
            m.setCustomNameVisible(spec.nameVisible());
            m.setCanPickupItems(false);
            m.setImmovable(false);
            AttributeInstance hp = m.getAttribute(Attribute.MAX_HEALTH);
            if (hp != null) {
                hp.setBaseValue(spec.health());
            }
            m.setHealth(spec.health());
            m.getPersistentDataContainer().set(PaperEntity.markKey(spec.markKey()), PersistentDataType.STRING, spec.markValue());
        });
        return PaperEntities.of(spawned);
    }

    @Override
    public GameBoat spawnBoat(Place at) {
        Location loc = new Location(world, at.x(), at.y(), at.z(), at.yaw(), at.pitch());
        return PaperEntities.of(world.spawnEntity(loc, EntityType.OAK_BOAT)) instanceof GameBoat boat ? boat : null;
    }

    @Override
    public GameEntity spawnTnt(Vec3 at, int fuseTicks, GameEntity source) {
        return PaperEntities.of(world.spawn(new Location(world, at.x(), at.y(), at.z()), TNTPrimed.class, t -> {
            t.setFuseTicks(fuseTicks);
            t.setSource(PaperEntities.bukkit(source));
        }));
    }

    @Override
    public GameProjectile spawnFirework(Vec3 at, GameItem rocket, GameLiving shooter, Vec3 velocity) {
        Vector vel = new Vector(velocity.x(), velocity.y(), velocity.z());
        Firework spawned = world.spawn(new Location(world, at.x(), at.y(), at.z()), Firework.class, fw -> {
            // Paper rolls the lifetime from the flight duration, like the game
            fw.setFireworkMeta((FireworkMeta) PaperItems.stack(rocket).getItemMeta());
            fw.setShooter(PaperEntities.bukkit(shooter));
            fw.setShotAtAngle(true);
            fw.setVelocity(vel);
        });
        return (GameProjectile) PaperEntities.of(spawned);
    }

    @Override
    public void addChunkTicket(int chunkX, int chunkZ) {
        world.addPluginChunkTicket(chunkX, chunkZ, PaperServer.plugin());
    }

    @Override
    public void removeChunkTicket(int chunkX, int chunkZ) {
        world.removePluginChunkTicket(chunkX, chunkZ, PaperServer.plugin());
    }

    @Override
    public void loadChunkAsync(int chunkX, int chunkZ) {
        world.getChunkAtAsync(chunkX, chunkZ);
    }

    @Override
    public void removeAllChunkTickets() {
        world.removePluginChunkTickets(PaperServer.plugin());
    }

    @Override
    public String chunkLoadLevel(int chunkX, int chunkZ) {
        return String.valueOf(world.getChunkAt(chunkX, chunkZ).getLoadLevel());
    }

    @Override
    public Vec3 spawnPosition() {
        Location l = world.getSpawnLocation();
        return new Vec3(l.getX(), l.getY(), l.getZ());
    }

    @Override
    public GameItemEntity dropItemNaturally(Vec3 at, GameItem item) {
        return PaperEntities.of(world.dropItemNaturally(new Location(world, at.x(), at.y(), at.z()), PaperItems.stack(item)));
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof PaperWorld other && other.world.equals(world);
    }

    @Override
    public int hashCode() {
        return world.hashCode();
    }

    @Override
    public String toString() {
        return world.getName();
    }
}
