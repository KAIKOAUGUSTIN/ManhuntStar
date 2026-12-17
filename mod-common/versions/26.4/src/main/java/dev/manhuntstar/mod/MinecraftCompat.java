package dev.manhuntstar.mod;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import dev.manhuntstar.platform.GameSound;
import dev.manhuntstar.platform.SoundGroup;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.BooleanArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.commands.arguments.item.ItemInput;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.status.ServerStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.IceBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

/**
 * What the mods' code uses from Minecraft that changed between the supported versions, for Minecraft 26.4
 * (the other versions have their own copy under mod-common/versions/). Each method does what Paper does on
 * that version.
 */
final class MinecraftCompat {

    static final Class<? extends Mob> ENDERMAN = Enderman.class;

    private MinecraftCompat() {
    }

    /** Sends the entity's new velocity to the players (after Bukkit's setVelocity). */
    static void syncVelocity(Entity entity) {
        entity.syncVelocity = true;
    }

    /** Bukkit's setInvulnerable: no damage at all, except from what kills through it (the void, /kill). */
    static void setInvulnerable(Entity entity, boolean invulnerable) {
        entity.setPermanentlyInvulnerable(invulnerable);
    }

    /**
     * Whether it was made invulnerable with {@link #setInvulnerable}. Since 26.3 isInvulnerable() is also true
     * for a moment after the entity is hurt, which isn't what was set.
     */
    static boolean isInvulnerable(Entity entity) {
        return entity.isPermanentlyInvulnerable();
    }

    /** The ticks left before the entity can be hurt again (Bukkit's noDamageTicks). */
    static int damageCooldown(LivingEntity entity) {
        return entity.damageCooldownTime;
    }

    /** Swings the main hand with the held item's animation, seen by the entity itself too. */
    static void swingMainHand(LivingEntity entity) {
        SwingAnimation animation = entity.getItemInHand(InteractionHand.MAIN_HAND).get(DataComponents.ATTACK_ANIMATION);
        entity.swing(InteractionHand.MAIN_HAND, animation != null ? animation : SwingAnimation.DEFAULT, true);
    }

    /** Whether the block stops movement (Bukkit's Material.isSolid). */
    static boolean blocksMotion(BlockState state) {
        return state.is(BlockTags.BLOCKS_MOTION);
    }

    /** Whether ice broken on top of this block turns into water (liquids too, which the caller checks). */
    static boolean meltsIceAbove(BlockState state) {
        return state.is(BlockTags.ICE_MELTS_WHEN_DESTROYED_ABOVE);
    }

    /** Whether the fluid is water, still or flowing (one fluid since 26.4). */
    static boolean isWater(Fluid fluid) {
        return fluid == Fluids.WATER;
    }

    /** Whether the fluid is lava, still or flowing (one fluid since 26.4). */
    static boolean isLava(Fluid fluid) {
        return fluid == Fluids.LAVA;
    }

    /** What a broken block leaves besides its drops (a silverfish, a spawner's experience...); no one broke it. */
    static void spawnAfterBreak(BlockState state, ServerLevel level, BlockPos pos, ItemStack tool) {
        state.spawnAfterBreak(level, pos, tool, false, null);
    }

    /** The block that broken ice turns into. */
    static BlockState meltedIce(IceBlock ice) {
        return ice.meltsInto();
    }

    /** The block's sounds (Bukkit's getBlockSoundGroup), from its sound set; one the set doesn't have plays nothing. */
    static SoundGroup sounds(BlockState state, ServerLevel level) {
        BlockSoundSet set = state.getSounds(level);
        return new SoundGroup(sound(set.breakSound()), sound(set.hitSound()), sound(set.placeSound()), set.volume(), set.pitch());
    }

    private static GameSound sound(Optional<Holder<SoundEvent>> sound) {
        return sound.map(h -> ModRegistry.of(h.value())).orElse(ModRegistry.NO_SOUND);
    }

    /** The commands' item argument (since 26.4 it doesn't need {@code context}). */
    static ArgumentType<ItemInput> itemArgument(CommandBuildContext context) {
        return ItemArgument.item();
    }

    /** The same server list status with other players. */
    static ServerStatus withPlayers(ServerStatus status, ServerStatus.Players players) {
        return new ServerStatus(status.description(), Optional.of(players), status.version(), status.favicon(), status.enforcesSecureChat(),
                status.contact());
    }

    /**
     * The commands' plain argument types (a word, a text, a number, true/false): since 26.4 the game only takes its
     * own wrappers around Brigadier's, which give the same values.
     */
    static ArgumentType<String> wordArgument() {
        return StringArgument.word();
    }

    static ArgumentType<String> stringArgument() {
        return StringArgument.string();
    }

    static ArgumentType<String> greedyStringArgument() {
        return StringArgument.greedyString();
    }

    static ArgumentType<Integer> integerArgument(int min, int max) {
        return IntegerArgument.integer(min, max);
    }

    static ArgumentType<Boolean> boolArgument() {
        return BooleanArgument.bool();
    }

    /**
     * The commands' Tab suggestions: since 26.4 the game only takes its own kind, here one the client asks the
     * server for. The suggestion context is the command source's on the server; core's providers only read the
     * arguments from it.
     */
    @SuppressWarnings("unchecked")
    static SuggestionProvider<CommandSourceStack> suggestions(SuggestionProvider<CommandSourceStack> provider) {
        return SuggestionProviders.serverOnly((server, ctx, builder) ->
                provider.getSuggestions((CommandContext<CommandSourceStack>) (CommandContext<?>) ctx, builder));
    }

    /**
     * Who may see and run a command that needs {@code permission}: since 26.4 the game only takes a check it can send
     * to the players' game, so this is the operators' ("gamemaster") level that {@link ModPermissions} defaults to.
     * A loader with a permission API of its own puts that in place ({@link ModPermissions#useRequirement}).
     */
    static Predicate<CommandSourceStack> permissionRequirement(String permission) {
        return Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER));
    }
}
