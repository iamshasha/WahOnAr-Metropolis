package team.dovecotmc.metropolis.block.platform_doors;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.jetbrains.annotations.Nullable;
import team.dovecotmc.metropolis.block.entity.BlockEntityPlatformDoor;
import team.dovecotmc.metropolis.block.interfaces.IBlockPlatformDoor;

@SuppressWarnings("deprecation")
public abstract class AbstractBlockPlatformDoor extends AbstractBlockPlatformFence implements EntityBlock, IBlockPlatformDoor {
    public static final BooleanProperty OPEN = BooleanProperty.create("open");
    public static final BooleanProperty FLIPPED = BooleanProperty.create("flipped");

    public AbstractBlockPlatformDoor(Properties settings, DyeColor color) {
        super(settings, color);
    }

    /**
     * Controller-driven or direct open/close toggle (expects lower half pos, safely normalizes if upper).
     */
    public void setOpenState(Level level, BlockPos pos, boolean open) {
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof AbstractBlockPlatformDoor)) {
            return;
        }
        if (state.getValue(HALF) == DoubleBlockHalf.UPPER) {
            pos = pos.below();
            state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof AbstractBlockPlatformDoor)) {
                return;
            }
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (state.getValue(OPEN) != open && be instanceof BlockEntityPlatformDoor doorBe) {
            doorBe.setBindingBlock(pos);
            doorBe.setLastToggleTime(level.getGameTime());
            doorBe.setChanged();
            level.blockEntityChanged(pos);
            BlockState newLower = state.setValue(OPEN, open);
            level.setBlockAndUpdate(pos, newLower);
            level.sendBlockUpdated(pos, state, newLower, Block.UPDATE_ALL);

            BlockPos upperPos = pos.above();
            BlockState upperState = level.getBlockState(upperPos);
            if (upperState.getBlock() instanceof AbstractBlockPlatformDoor) {
                level.setBlockAndUpdate(upperPos, upperState.setValue(OPEN, open));
            }
        }
    }

    /**
     * EMTR 3.3.1 TrainServer door sync hook (via IBlockPlatformDoor + MixinTrainServer).
     */
    @Override
    public void setOpenState(boolean open, float openValue, Level world, BlockPos pos, BlockState state) {
        if (world.isClientSide()) return;
        boolean shouldOpen = open && openValue > 0.0f;
        setOpenState(world, pos, shouldOpen);
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(OPEN)) {
            setOpenState(level, pos, false);
        }
        super.tick(state, level, pos, random);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState base = super.getStateForPlacement(ctx);
        if (base == null) {
            return null;
        }
        Direction facing = base.getValue(FACING);
        Block left = ctx.getLevel().getBlockState(ctx.getClickedPos().relative(facing.getClockWise())).getBlock();
        Block right = ctx.getLevel().getBlockState(ctx.getClickedPos().relative(facing.getCounterClockWise())).getBlock();
        boolean flipped = true;
        if (!(left instanceof AbstractBlockPlatformDoor) && left instanceof AbstractBlockPlatformFence) {
            flipped = false;
        } else if (right instanceof AbstractBlockPlatformDoor) {
            flipped = false;
        }
        return base.setValue(OPEN, false).setValue(FLIPPED, flipped);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(OPEN, FLIPPED);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        if (state.getValue(HALF) == DoubleBlockHalf.LOWER) {
            return new BlockEntityPlatformDoor(pos, state);
        }
        return null;
    }
}
