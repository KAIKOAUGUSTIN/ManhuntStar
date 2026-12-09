package dev.manhuntstar.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class BodySpawnExceptionTest {

    private static StackTraceElement frame(String cls) {
        return new StackTraceElement(cls, "m", "F.java", 1);
    }

    private static RuntimeException error(String... classes) {
        RuntimeException e = new ClassCastException("Mannequin cannot be cast to Player");
        StackTraceElement[] trace = new StackTraceElement[classes.length];
        for (int i = 0; i < classes.length; i++) {
            trace[i] = frame(classes[i]);
        }
        e.setStackTrace(trace);
        return e;
    }

    @Test
    void namesTheFirstForeignPackage() {
        RuntimeException e = error("java.util.Objects",
                "com.tacz.guns.compat.playeranimator.animation.AnimationDataRegisterFactory",
                "com.zigythebird.playeranim.api.PlayerAnimationFactory$FactoryHolder",
                "net.minecraft.world.entity.Avatar",
                "dev.manhuntstar.mod.ModWorld");
        assertEquals("com.tacz.guns", BodySpawnException.culpritOf(e));
    }

    @Test
    void looksIntoTheCauses() {
        RuntimeException cause = error("com.example.mod.Thing");
        RuntimeException wrapper = new RuntimeException(cause);
        wrapper.setStackTrace(new StackTraceElement[]{frame("net.minecraft.server.MinecraftServer")});
        assertEquals("com.example.mod", BodySpawnException.culpritOf(wrapper));
    }

    @Test
    void nullWhenOnlyTheGameAndLoadersFailed() {
        RuntimeException e = error("net.minecraft.world.entity.Avatar", "net.fabricmc.loader.Knot",
                "org.spongepowered.asm.Mixin", "dev.manhuntstar.mod.ModWorld");
        assertNull(BodySpawnException.culpritOf(e));
    }

    @Test
    void keepsTheCulpritOnTheException() {
        BodySpawnException e = new BodySpawnException("com.tacz.guns", new ClassCastException());
        assertEquals("com.tacz.guns", e.culprit());
    }
}
