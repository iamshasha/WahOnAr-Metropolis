package team.dovecotmc.metropolis.client.block.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.joml.Matrix4f;
import team.dovecotmc.metropolis.block.entity.BlockEntityPlatformDoor;
import team.dovecotmc.metropolis.block.platform_doors.AbstractBlockPlatformDoor;
import team.dovecotmc.metropolis.mixins.accessor.AccessorBlockRenderDispatcher;

public class PlatformDoorBlockEntityRenderer implements BlockEntityRenderer<BlockEntityPlatformDoor> {
    @Override
    public void render(BlockEntityPlatformDoor entity, float tickDelta, PoseStack matrices, MultiBufferSource vertexConsumers, int light, int overlay) {
        BlockState state = entity.getBlockState();
        if (!(state.getBlock() instanceof AbstractBlockPlatformDoor)) return;
        if (state.getValue(AbstractBlockPlatformDoor.HALF) != DoubleBlockHalf.LOWER) return;

        Minecraft mc = Minecraft.getInstance();
        float openVal = entity.getOpenValue(entity.getLevel(), tickDelta);
        if (!state.getValue(AbstractBlockPlatformDoor.OPEN)) {
            openVal = 1.0f - openVal;
        }
        float offset = openVal * 14.5f / 16.0f;
        if (state.getValue(AbstractBlockPlatformDoor.FLIPPED)) {
            offset = -offset;
        }
        Direction facing = state.getValue(AbstractBlockPlatformDoor.FACING);
        float rad = facing.toYRot() * (float) (Math.PI / 180.0);

        matrices.pushPose();
        matrices.mulPoseMatrix(new Matrix4f().translate(-Mth.cos(rad) * offset, 0.0f, -Mth.sin(rad) * offset));

        BlockRenderDispatcher dispatcher = mc.getBlockRenderer();
        BakedModel model = dispatcher.getBlockModel(state);
        int color = ((AccessorBlockRenderDispatcher) dispatcher).getBlockColors().getColor(state, entity.getLevel(), entity.getBlockPos(), 0);
        float r = (float) (color >> 16 & 255) / 255.0f;
        float g = (float) (color >> 8 & 255) / 255.0f;
        float b = (float) (color & 255) / 255.0f;
        dispatcher.getModelRenderer().renderModel(
                matrices.last(),
                vertexConsumers.getBuffer(ItemBlockRenderTypes.getRenderType(state, false)),
                state,
                model,
                r, g, b,
                light,
                overlay
        );
        matrices.popPose();
    }
}
