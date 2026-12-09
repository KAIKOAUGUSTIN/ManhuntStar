package dev.manhuntstar.platform;

/**
 * The game could not create a bot's body (see {@link GameWorld#spawnBotBody}), usually because another mod
 * breaks when the body's entity is built. {@link #culprit()} names that mod's package, when the stack shows one.
 */
public final class BodySpawnException extends RuntimeException {

    private static final String[] OWN = {"java.", "javax.", "jdk.", "sun.", "net.minecraft.", "com.mojang.",
            "org.spongepowered.", "net.fabricmc.", "net.neoforged.", "dev.manhuntstar."};

    private final String culprit;

    public BodySpawnException(String culprit, Throwable cause) {
        super(culprit == null ? "could not create a bot's body" : "could not create a bot's body: " + culprit + " failed", cause);
        this.culprit = culprit;
    }

    /** Package of the mod that failed (e.g. {@code com.tacz.guns}), or null when the stack doesn't show one. */
    public String culprit() {
        return culprit;
    }

    /**
     * First package in the error's stack (causes included) that belongs neither to Java, the game, its loaders
     * nor ManhuntStar, cut to its first three parts; null when there is none.
     */
    public static String culpritOf(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause() == t ? null : t.getCause()) {
            for (StackTraceElement frame : t.getStackTrace()) {
                String cls = frame.getClassName();
                if (!isOwn(cls)) {
                    return packageOf(cls);
                }
            }
        }
        return null;
    }

    private static boolean isOwn(String cls) {
        for (String p : OWN) {
            if (cls.startsWith(p)) {
                return true;
            }
        }
        return false;
    }

    private static String packageOf(String cls) {
        String[] parts = cls.split("\\.");
        int n = Math.min(3, parts.length - 1);
        if (n <= 0) {
            return cls;
        }
        return String.join(".", java.util.Arrays.copyOfRange(parts, 0, n));
    }
}
