package dev.manhuntstar.fabric;

import dev.manhuntstar.mod.ModPermissions;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.resources.Identifier;
import net.minecraft.server.permissions.PermissionLevel;

/**
 * Fabric API's permission API, for Minecraft 26.4 (the other versions have their own copy under fabric/versions/).
 * Since 26.4 the game only takes command checks it can send to the players' game, and Fabric API's are such checks.
 * Permission mods answer them (LuckPerms: {@code manhuntstar:admin} is {@code manhuntstar.admin}); without an answer,
 * operators (the "gamemaster" level) have the permission.
 */
final class FabricPermissions {

    private FabricPermissions() {
    }

    /** @return true: the commands and the other checks go through Fabric API */
    static boolean install() {
        ModPermissions.useRequirement(permission -> PermissionPredicates.require(id(permission), PermissionLevel.GAMEMASTERS));
        ModPermissions.use((source, permission) -> source.checkPermission(id(permission), PermissionLevel.GAMEMASTERS));
        return true;
    }

    /** {@code manhuntstar.admin} as Fabric API's identifier: {@code manhuntstar:admin}. */
    private static Identifier id(String permission) {
        int dot = permission.indexOf('.');
        return Identifier.fromNamespaceAndPath(permission.substring(0, dot), permission.substring(dot + 1).replace('.', '/'));
    }
}
