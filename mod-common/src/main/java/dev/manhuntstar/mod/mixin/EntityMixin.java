package dev.manhuntstar.mod.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.manhuntstar.mod.EntityExt;
import dev.manhuntstar.mod.ModEntities;
import dev.manhuntstar.mod.ModHooks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.block.Portal;
import net.minecraft.world.level.portal.TeleportTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityMixin implements EntityExt {

    @Unique
    private Object manhuntstar$wrapper;
    @Unique
    private boolean manhuntstar$fixedPose;
    @Unique
    private boolean manhuntstar$transient;

    @Shadow
    protected abstract void setSharedFlag(int flag, boolean value);

    @Override
    public void manhuntstar$setSharedFlag(int flag, boolean value) {
        setSharedFlag(flag, value);
    }

    @Override
    public Object manhuntstar$wrapper() {
        return manhuntstar$wrapper;
    }

    @Override
    public void manhuntstar$setWrapper(Object wrapper) {
        manhuntstar$wrapper = wrapper;
    }

    @Override
    public boolean manhuntstar$fixedPose() {
        return manhuntstar$fixedPose;
    }

    @Override
    public void manhuntstar$setFixedPose(boolean fixed) {
        manhuntstar$fixedPose = fixed;
    }

    @Override
    public boolean manhuntstar$transient() {
        return manhuntstar$transient;
    }

    @Override
    public void manhuntstar$setTransient(boolean value) {
        manhuntstar$transient = value;
    }

    /** A fixed pose stays until the mod changes it (as Paper's {@code setPose(pose, true)}). */
    @Inject(method = "setPose", at = @At("HEAD"), cancellable = true)
    private void manhuntstar$keepFixedPose(Pose pose, CallbackInfo ci) {
        if (manhuntstar$fixedPose) {
            ci.cancel();
        }
    }

    /** A transient entity is never written to the chunk (as Paper's {@code setPersistent(false)}). */
    @Inject(method = "shouldBeSaved", at = @At("HEAD"), cancellable = true)
    private void manhuntstar$skipTransient(CallbackInfoReturnable<Boolean> cir) {
        if (manhuntstar$transient) {
            cir.setReturnValue(false);
        }
    }

    /** An entity that moves to another dimension is copied; the core object follows it (as on Bukkit). */
    @Inject(method = "restoreFrom", at = @At("HEAD"))
    private void manhuntstar$follow(Entity old, CallbackInfo ci) {
        ModEntities.moved(old, (Entity) (Object) this);
    }

    /** The game teleported the entity (a command, a pearl...); the mod's own teleports and portals don't count. */
    @Inject(method = "teleport(Lnet/minecraft/world/level/portal/TeleportTransition;)Lnet/minecraft/world/entity/Entity;", at = @At("RETURN"))
    private void manhuntstar$teleported(TeleportTransition transition, CallbackInfoReturnable<Entity> cir) {
        if (cir.getReturnValue() != null) {
            ModHooks.teleported(cir.getReturnValue());
        }
    }

    /** The entity is inside a portal block (Bukkit's EntityPortalEnterEvent): for a player, the portal a trip right after took. */
    @Inject(method = "setAsInsidePortal", at = @At("HEAD"))
    private void manhuntstar$insidePortal(Portal portal, BlockPos pos, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player) {
            ModHooks.playerInPortal(player, pos);
        }
    }

    @WrapMethod(method = "handlePortal")
    private void manhuntstar$portal(Operation<Void> original) {
        boolean was = ModHooks.PORTAL.get();
        ModHooks.PORTAL.set(true);
        try {
            original.call();
        } finally {
            ModHooks.PORTAL.set(was);
        }
    }
}
