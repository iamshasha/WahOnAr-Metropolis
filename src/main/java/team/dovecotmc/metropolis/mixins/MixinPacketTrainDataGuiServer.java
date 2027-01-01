package team.dovecotmc.metropolis.mixins;

import mtr.packet.PacketTrainDataGuiServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import team.dovecotmc.metropolis.network.MetroServerNetwork;

/**
 * Redirects native MTR and MTR-addon ticket machines to Metropolis's Ticket Vendor GUI.
 * Because player.blockPosition() is not a BlockEntityTicketVendor, purchased tickets/IC cards
 * skip the dispense animation and go directly into the player's inventory.
 */
@Mixin(value = PacketTrainDataGuiServer.class, remap = false)
public class MixinPacketTrainDataGuiServer {
    @Inject(method = "openTicketMachineScreenS2C", at = @At("HEAD"), cancellable = true)
    private static void metropolis$redirectMtrTicketMachines(Level world, ServerPlayer player, CallbackInfo ci) {
        MetroServerNetwork.sendFareSync(player);
        MetroServerNetwork.openTicketVendorScreen(player.blockPosition(), player, ItemStack.EMPTY);
        ci.cancel();
    }
}
