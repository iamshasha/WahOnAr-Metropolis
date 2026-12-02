package team.dovecotmc.metropolis.mixins;

import mtr.data.TrainServer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import team.dovecotmc.metropolis.block.interfaces.IBlockPlatformDoor;

/**
 * @author Arrokoth
 * @project Metropolis
 * @copyright Copyright © 2024 Arrokoth All Rights Reserved.
 */

// EMTR's scanDoors already passes Metropolis platforms to openDoors and handles MTR's own screen doors there,
// so this only adds Metropolis's doors and leaves EMTR's result alone.
@Mixin(TrainServer.class)
public abstract class MixinTrainServer {
    @Inject(method = "openDoors(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/block/Block;Lnet/minecraft/core/BlockPos;I)Z", at = @At("RETURN"))
    private void openDoorsHead(Level world, Block block, BlockPos checkPos, int dwellTicks, CallbackInfoReturnable<Boolean> cir) {
        if (block instanceof IBlockPlatformDoor door) {
            float doorOpenValue = ((MixinTrainAccessor) this).getDoorValue();
            if (doorOpenValue > 0.0f) {
                door.setOpenState(true, doorOpenValue, world, checkPos, world.getBlockState(checkPos));
                world.scheduleTick(checkPos, block, dwellTicks);
            } else {
                door.setOpenState(false, doorOpenValue, world, checkPos, world.getBlockState(checkPos));
            }
        }
    }
}
