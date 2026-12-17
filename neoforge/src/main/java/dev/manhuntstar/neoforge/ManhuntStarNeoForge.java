package dev.manhuntstar.neoforge;

import dev.faststats.neoforge.FastStatsNeoForge;
import dev.manhuntstar.mod.ModHooks;
import dev.manhuntstar.mod.ModLogging;
import dev.manhuntstar.mod.ModPermissions;
import dev.manhuntstar.mod.ModPlatform;
import dev.manhuntstar.mod.ModStatistics;
import java.util.logging.Logger;
import net.minecraft.server.permissions.Permissions;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.server.permission.PermissionAPI;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;

/**
 * The NeoForge mod's entry point: NeoForge's server events and commands for {@link ModPlatform}, and the damage
 * an entity is about to take. The rest (the game's events) comes through mod-common's mixins, the same as on Fabric.
 */
@Mod("manhuntstar")
public final class ManhuntStarNeoForge {

    /** The admin permission as a NeoForge permission node (operators by default; permission mods can change it). */
    private static final PermissionNode<Boolean> ADMIN = new PermissionNode<>("manhuntstar", "admin", PermissionTypes.BOOLEAN,
            (player, uuid, context) -> player != null && player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER));

    public ManhuntStarNeoForge(IEventBus modBus, ModContainer container) {
        Logger logger = ModLogging.logger("Manhunt*", false);
        String version = container.getModInfo().getVersion().toString();
        String neoforge = ModList.get().getModContainerById("neoforge").map(c -> "NeoForge " + c.getModInfo().getVersion()).orElse("NeoForge");
        ModPlatform platform = new ModPlatform(logger, FMLPaths.CONFIGDIR.get().resolve("manhuntstar").toFile(), version, neoforge);

        ModPermissions.use((source, permission) -> {
            if (source.getPlayer() != null && permission.equals(ADMIN.getNodeName())) {
                return PermissionAPI.getPermission(source.getPlayer(), ADMIN);
            }
            return source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
        });

        NeoForge.EVENT_BUS.addListener((PermissionGatherEvent.Nodes event) -> event.addNodes(ADMIN));
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> ModPlatform.registerCommands(event.getDispatcher(), event.getBuildContext()));
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent event) -> platform.serverStarted(event.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent event) -> platform.serverStopping());
        ModHooks.useLoaderDamageEvent();
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingIncomingDamageEvent.class, ManhuntStarNeoForge::incomingDamage);
        startStatistics(platform);
    }

    /**
     * The damage an entity is about to take, as the other mods left it (core's word is the last, as it was from the
     * mixin in hurtServer). Core cancels a hit by cancelling the event, so NeoForge puts its damage container away.
     */
    private static void incomingDamage(LivingIncomingDamageEvent event) {
        float damage = ModHooks.hurt(event.getEntity(), event.getSource(), event.getAmount());
        if (damage < 0) {
            event.setCanceled(true);
        } else {
            event.setAmount(damage);
        }
    }

    /**
     * FastStats ({@link ModStatistics}): anonymous statistics and error reports, on a dedicated server and on
     * the client (singleplayer and LAN). Made now, when the mod loads: on a dedicated server the SDK makes it
     * ready when the server has started and shuts it down when it stops; on the client it is ready right
     * away.
     */
    private static void startStatistics(ModPlatform platform) {
        ModStatistics.start(() -> FastStatsNeoForge.builder("manhuntstar"), platform);
    }
}
