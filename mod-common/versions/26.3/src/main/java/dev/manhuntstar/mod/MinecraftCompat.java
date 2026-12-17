package dev.manhuntstar.mod;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import dev.manhuntstar.platform.SoundGroup;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.commands.arguments.item.ItemInput;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.status.ServerStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.IceBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

/**
 * What the mods' code uses from Minecraft that changed between the supported versions, for Minecraft 26.3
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
     * Whether it was made invulnerable with {@link #setInvulnerable}. On 26.3 isInvulnerable() is also true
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

    /** Whether the fluid is water, still or flowing (two fluids up to 26.3). */
    static boolean isWater(Fluid fluid) {
        return fluid.isSame(Fluids.WATER);
    }

    /** Whether the fluid is lava, still or flowing (two fluids up to 26.3). */
    static boolean isLava(Fluid fluid) {
        return fluid.isSame(Fluids.LAVA);
    }

    /** What a broken block leaves besides its drops (a silverfish, a spawner's experience...). */
    static void spawnAfterBreak(BlockState state, ServerLevel level, BlockPos pos, ItemStack tool) {
        state.spawnAfterBreak(level, pos, tool, false);
    }

    /** The block that broken ice turns into. */
    static BlockState meltedIce(IceBlock ice) {
        return IceBlock.meltsInto();
    }

    /** The block's sounds (Bukkit's getBlockSoundGroup). */
    // getSoundType() is deprecated only on NeoForge, in favor of its own version, which Fabric doesn't have;
    // this code is the same for both
    @SuppressWarnings("deprecation")
    static SoundGroup sounds(BlockState state, ServerLevel level) {
        SoundType t = state.getSoundType();
        return new SoundGroup(ModRegistry.of(t.getBreakSound()), ModRegistry.of(t.getHitSound()), ModRegistry.of(t.getPlaceSound()),
                t.getVolume(), t.getPitch());
    }

    /** The commands' item argument, which reads the game's registries from {@code context}. */
    static ArgumentType<ItemInput> itemArgument(CommandBuildContext context) {
        return ItemArgument.item(context);
    }

    /**
     * The same server list status with other players. This constructor is deprecated only on NeoForge, whose own
     * one also takes its "modded" flag, which Fabric doesn't have; this code is the same for both.
     */
    @SuppressWarnings("deprecation")
    static ServerStatus withPlayers(ServerStatus status, ServerStatus.Players players) {
        return new ServerStatus(status.description(), Optional.of(players), status.version(), status.favicon(), status.enforcesSecureChat());
    }

    /** The commands' plain argument types (a word, a text, a number, true/false): Brigadier's own up to 26.3. */
    static ArgumentType<String> wordArgument() {
        return StringArgumentType.word();
    }

    static ArgumentType<String> stringArgument() {
        return StringArgumentType.string();
    }

    static ArgumentType<String> greedyStringArgument() {
        return StringArgumentType.greedyString();
    }

    static ArgumentType<Integer> integerArgument(int min, int max) {
        return IntegerArgumentType.integer(min, max);
    }

    static ArgumentType<Boolean> boolArgument() {
        return BoolArgumentType.bool();
    }

    /** The commands' Tab suggestions: any Brigadier provider up to 26.3. */
    static SuggestionProvider<CommandSourceStack> suggestions(SuggestionProvider<CommandSourceStack> provider) {
        return provider;
    }

    /** Who may see and run a command that needs {@code permission}: any check up to 26.3 ({@link ModPermissions}). */
    static Predicate<CommandSourceStack> permissionRequirement(String permission) {
        return source -> ModPermissions.has(source, permission);
    }
}
