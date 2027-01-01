package team.dovecotmc.metropolis.mixins;

import mtr.screen.TicketMachineScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Overrides native EMTR / MTR TicketMachineScreen top-up ratio so 1 emerald = $1
 * (2^index emeralds -> 2^index dollars instead of 2^index * (10 + index)).
 */
@Mixin(value = TicketMachineScreen.class, remap = false)
public class MixinTicketMachineScreen {
    @Inject(method = "getAddAmount(I)I", at = @At("HEAD"), cancellable = true)
    private static void metropolis$emeraldOneToOne(int index, CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue((int) Math.pow(2, index));
    }
}
