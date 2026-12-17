package dev.manhuntstar.fabric;

/**
 * Fabric API's permission API, for Minecraft 26.4 and newer (the other versions have their own copy under
 * fabric/versions/). Up to 26.3 the mod keeps its own checks, with fabric-permissions-api when a server has it.
 */
final class FabricPermissions {

    private FabricPermissions() {
    }

    /** @return false: on this Minecraft version the permissions don't come from Fabric API */
    static boolean install() {
        return false;
    }
}
