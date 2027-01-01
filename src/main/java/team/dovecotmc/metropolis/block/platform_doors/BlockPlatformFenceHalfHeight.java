package team.dovecotmc.metropolis.block.platform_doors;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import team.dovecotmc.metropolis.block.MetroBlocks;
import team.dovecotmc.metropolis.item.MetroItems;
import team.dovecotmc.metropolis.util.MetroBlockUtil;

@SuppressWarnings("deprecation")
public class BlockPlatformFenceHalfHeight extends AbstractBlockPlatformFence {
    public BlockPlatformFenceHalfHeight(Properties settings, DyeColor color) {
        super(settings, color);
    }

    @Override
    public String getDescriptionId() {
        return "block.metropolis.platform_fence_half_height";
    }

    @Override
    public Item asItem() {
        return MetroItems.ITEM_PLATFORM_FENCE_HALF_HEIGHT;
    }

    @Override
    public BlockState getTintedBlockState(BlockState original, DyeColor color) {
        Block target = MetroBlocks.BLOCK_PLATFORM_FENCE_HALF_HEIGHT_MAP.get(color);
        if (target == null) {
            return original;
        }
        return target.defaultBlockState()
                .setValue(FACING, original.getValue(FACING))
                .setValue(HALF, original.getValue(HALF));
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        if (state.getValue(HALF) == DoubleBlockHalf.UPPER) {
            return MetroBlockUtil.getVoxelShapeByDirection(0, -16, 5, 16, 10, 11, state.getValue(FACING));
        }
        return MetroBlockUtil.getVoxelShapeByDirection(0, 0, 5, 16, 26, 11, state.getValue(FACING));
    }
}
