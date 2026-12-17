package dev.manhuntstar.mod;

import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.permissions.Permissions;

/**
 * Who may do what. By default a permission is for operators (the game's "gamemaster" level, which runs
 * commands like /gamemode), as the plugin's permissions default to ops; a loader can plug in a permission
 * mod instead with {@link #use}, and the check the commands carry with {@link #useRequirement}.
 */
public final class ModPermissions {

    private static volatile BiPredicate<CommandSourceStack, String> check =
            (source, permission) -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);

    private ModPermissions() {
    }

    private static volatile Function<String, Predicate<CommandSourceStack>> requirement = MinecraftCompat::permissionRequirement;

    public static void use(BiPredicate<CommandSourceStack, String> checker) {
        check = checker;
    }

    /**
     * The check the command tree carries for a permission, in place of the game version's own
     * ({@link MinecraftCompat#permissionRequirement}). Since Minecraft 26.4 it has to be one the game takes there.
     */
    public static void useRequirement(Function<String, Predicate<CommandSourceStack>> requirement) {
        ModPermissions.requirement = requirement;
    }

    /** Who may see and run a command that needs {@code permission}. */
    static Predicate<CommandSourceStack> requirement(String permission) {
        return requirement.apply(permission);
    }

    public static boolean has(CommandSourceStack source, String permission) {
        return check.test(source, permission);
    }
}
