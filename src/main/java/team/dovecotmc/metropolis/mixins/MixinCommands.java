package team.dovecotmc.metropolis.mixins;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import team.dovecotmc.metropolis.region.MetroPerms;

/**
 * Applies the rank command rules before anything is parsed or run.
 *
 * <p>This is the one place every chat command and every command block goes through, so gating here
 * covers commands from other mods as well as vanilla ones.
 *
 * @author AimedOrpheus
 * @project Metropolis
 */
@Mixin(Commands.class)
public class MixinCommands {
    @Inject(method = "performPrefixedCommand", at = @At("HEAD"), cancellable = true)
    private void metropolis$applyRankRules(CommandSourceStack source, String command, CallbackInfoReturnable<Integer> cir) {
        if (!MetroPerms.mayRunCommand(source, command)) {
            source.sendFailure(MetroPerms.deniedMessage(command));
            cir.setReturnValue(0);
        }
    }
}
