package dev.manhuntstar.listener;

import com.destroystokyo.paper.event.server.PaperServerListPingEvent;
import dev.manhuntstar.ManhuntStarPlugin;
import dev.manhuntstar.bot.Bot;
import dev.manhuntstar.paper.PaperBlocks;
import dev.manhuntstar.paper.PaperEntities;
import dev.manhuntstar.paper.PaperWorld;
import dev.manhuntstar.util.Locations;
import dev.manhuntstar.util.Vec3;
import java.util.List;
import org.bukkit.GameEvent;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPortalEnterEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.server.ServerCommandEvent;
import org.bukkit.event.world.GenericGameEvent;
import org.bukkit.event.world.WorldUnloadEvent;

/**
 * World and player events: blocks placed by players (towers/skybases), block changes
 * for pathfinding, broken ambush bed, crafting table, TAB and the hunt rule for players who
 * join, count in the server list and in /list, redistribution when the player respawns far
 * from the bots, the players' vibrations the bots hear and the advancements they're told of.
 */
public final class WorldPlayerListener implements Listener {

    private final ManhuntStarPlugin plugin;

    public WorldPlayerListener(ManhuntStarPlugin plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------ blocks

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        Block b = event.getBlockPlaced();
        plugin.core().gameEvents().playerPlacedBlock(PaperWorld.of(b.getWorld()), Locations.pos(b));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block b = event.getBlock();
        plugin.core().gameEvents().playerBrokeBlock(PaperWorld.of(b.getWorld()), Locations.pos(b), PaperBlocks.of(b.getType()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        for (Block b : event.blockList()) {
            plugin.core().gameEvents().blockChanged(PaperWorld.of(b.getWorld()), b.getX(), b.getZ());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        for (Block b : event.blockList()) {
            plugin.core().gameEvents().blockChanged(PaperWorld.of(b.getWorld()), b.getX(), b.getZ());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFlow(BlockFromToEvent event) {
        Block to = event.getToBlock();
        plugin.core().gameEvents().blockChanged(PaperWorld.of(to.getWorld()), to.getX(), to.getZ());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent event) {
        Block b = event.getBlock();
        plugin.core().gameEvents().blockChanged(PaperWorld.of(b.getWorld()), b.getX(), b.getZ());
    }

    /** An unloaded world (a ManHunt round's world deleted, for example) leaves the world cache. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWorldUnload(WorldUnloadEvent event) {
        PaperWorld.forget(event.getWorld());
    }

    // ------------------------------------------------------------------ crafting table

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null
                && event.getClickedBlock().getType() == Material.CRAFTING_TABLE) {
            plugin.core().gameEvents().playerUsedCraftingTable(PaperEntities.of(event.getPlayer()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        if (event.getInventory().getType() == InventoryType.WORKBENCH && event.getPlayer() instanceof Player p) {
            plugin.core().gameEvents().playerUsedCraftingTable(PaperEntities.of(p));
        }
    }

    // ------------------------------------------------------------------ players

    /**
     * A vibration made by a player, as a sculk sensor would pick it up: only the game's vibrations, and not the
     * ones it ignores from a sneaking player (steps, landing...).
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGameEvent(GenericGameEvent event) {
        if (!(event.getEntity() instanceof Player p)) {
            return;
        }
        GameEvent ge = event.getEvent();
        if (!Tag.GAME_EVENT_VIBRATIONS.isTagged(ge) || (p.isSneaking() && Tag.GAME_EVENT_IGNORE_VIBRATIONS_SNEAKING.isTagged(ge))) {
            return;
        }
        Location at = event.getLocation();
        plugin.core().gameEvents().playerVibration(PaperEntities.of(p), new Vec3(at.getX(), at.getY(), at.getZ()));
    }

    /** The player is inside a portal block (on every tick they are): a trip to another world right after went through it. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPortalEnter(EntityPortalEnterEvent event) {
        if (event.getEntity() instanceof Player p) {
            plugin.core().gameEvents().playerInPortal(PaperEntities.of(p), Locations.pos(event.getLocation()));
        }
    }

    /** A portal takes the player to another world (a command teleport doesn't fire it): what made the trip. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPortal(PlayerPortalEvent event) {
        World from = event.getFrom().getWorld();
        if (from != null) {
            plugin.core().gameEvents().playerTookPortal(PaperEntities.of(event.getPlayer()), PaperWorld.of(from));
        }
    }

    /** Entering the Nether or the End is announced: the bots learn of it too. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onAdvancement(PlayerAdvancementDoneEvent event) {
        plugin.core().gameEvents().playerAdvancement(PaperEntities.of(event.getPlayer()), event.getAdvancement().getKey().toString());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        plugin.core().gameEvents().playerJoined(PaperEntities.of(event.getPlayer()));
    }

    /** The player respawned far away: bots more than 150 blocks away reappear near them after a while. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        plugin.core().gameEvents().playerRespawned(PaperEntities.of(event.getPlayer()));
    }

    /** Bots count as online players in the server list (number and names). */
    @EventHandler(priority = EventPriority.HIGH)
    public void onPing(PaperServerListPingEvent event) {
        List<Bot> bots = plugin.core().gameEvents().botsForServerList();
        if (bots.isEmpty()) {
            return;
        }
        event.setNumPlayers(event.getNumPlayers() + bots.size());
        var listed = event.getListedPlayers();
        for (Bot b : bots) {
            if (listed.size() >= 12) {
                break;
            }
            listed.add(new PaperServerListPingEvent.ListedPlayerInfo(b.profileName(), b.id()));
        }
    }

    // ------------------------------------------------------------------ /list with the bots

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPlayerCommand(PlayerCommandPreprocessEvent event) {
        if (isListCommand(event.getMessage().substring(1)) && event.getPlayer().hasPermission("minecraft.command.list")) {
            event.setCancelled(true);
            sendList(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onConsoleCommand(ServerCommandEvent event) {
        if (isListCommand(event.getCommand())) {
            event.setCancelled(true);
            sendList(event.getSender());
        }
    }

    private boolean isListCommand(String raw) {
        return plugin.core().gameEvents().replacesListCommand(raw);
    }

    /** Same text as the game's /list (translated by the client), with the bots among the players. */
    private void sendList(CommandSender to) {
        to.sendMessage(plugin.core().gameEvents().listText());
    }
}
