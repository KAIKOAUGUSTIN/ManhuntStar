package dev.manhuntstar.mod.mixin;

import dev.manhuntstar.mod.ModHooks;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.ParseBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Commands.class)
public abstract class CommandsMixin {

    /** /list, typed by a player or on the console, shows the bots among the players (performCommand is static since 26.4). */
    @Inject(method = "performCommand", at = @At("HEAD"), cancellable = true)
    private static void manhuntstar$command(CommandSourceStack source, ParseBox.Result command, String commandString, CallbackInfo ci) {
        if (ModHooks.command(source, commandString)) {
            ci.cancel();
        }
    }
}
