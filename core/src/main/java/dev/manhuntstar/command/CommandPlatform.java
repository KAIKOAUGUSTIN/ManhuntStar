package dev.manhuntstar.command;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import dev.manhuntstar.platform.GameItem;
import dev.manhuntstar.platform.GamePlayer;
import dev.manhuntstar.platform.Place;
import java.util.function.Predicate;
import net.kyori.adventure.audience.Audience;

/**
 * What the commands need from the platform's command source {@code S} (who typed it, from where) and the
 * argument types that only the platform has (player selector, position with {@code ~ ~ ~}, item). The plain ones
 * (word, text, number, true/false) are Brigadier's unless the platform has its own, as Minecraft 26.4 does; either
 * way they are read back with Brigadier's getters ({@link StringArgumentType#getString} and the like).
 */
public interface CommandPlatform<S> {

    /** Who gets the replies: the one who typed the command. */
    Audience sender(S source);

    /** The one who typed it, if a player; null for the console and command blocks. */
    GamePlayer playerSender(S source);

    /** The player running it (who {@code execute as} picked, or the sender); null if not a player. */
    GamePlayer playerExecutor(S source);

    /** Where it runs: the executor's place, or the world spawn on the console. */
    Place location(S source);

    /** Where the entity running it is; null when no entity runs it (the console). */
    Place executorLocation(S source);

    boolean hasPermission(S source, String permission);

    /**
     * Who may see and run a command that needs {@code permission}, as the platform takes it in the command tree
     * (Minecraft 26.4 only takes its own kind, which it also sends to the players' game).
     */
    default Predicate<S> requirement(String permission) {
        return source -> hasPermission(source, permission);
    }

    /** One online player, by name or selector. */
    ArgumentType<?> playerArgument();

    GamePlayer player(CommandContext<S> ctx, String name) throws CommandSyntaxException;

    /** A position ({@code x y z}, with {@code ~} relative to where it runs). */
    ArgumentType<?> positionArgument();

    /** The position, in the world where it runs, facing south and level. */
    Place position(CommandContext<S> ctx, String name) throws CommandSyntaxException;

    /** An item, with components ({@code diamond_sword[enchantments={sharpness:5}]}). */
    ArgumentType<?> itemArgument();

    GameItem item(CommandContext<S> ctx, String name);

    /** One word (letters, digits and {@code _-.+}). */
    default ArgumentType<String> wordArgument() {
        return StringArgumentType.word();
    }

    /** One word or a text in quotes. */
    default ArgumentType<String> stringArgument() {
        return StringArgumentType.string();
    }

    /** The rest of the command, spaces included. */
    default ArgumentType<String> greedyStringArgument() {
        return StringArgumentType.greedyString();
    }

    /** A whole number from {@code min} to {@code max}. */
    default ArgumentType<Integer> integerArgument(int min, int max) {
        return IntegerArgumentType.integer(min, max);
    }

    /** {@code true} or {@code false}. */
    default ArgumentType<Boolean> boolArgument() {
        return BoolArgumentType.bool();
    }

    /**
     * Tab suggestions worked out on the server, as the platform takes them (Minecraft 26.4 only takes its own kind).
     * {@code provider} reads the arguments typed so far, never the command source.
     */
    default SuggestionProvider<S> suggestions(SuggestionProvider<S> provider) {
        return provider;
    }
}
