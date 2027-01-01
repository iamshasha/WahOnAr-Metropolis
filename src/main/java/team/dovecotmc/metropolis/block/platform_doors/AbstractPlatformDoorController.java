package team.dovecotmc.metropolis.block.platform_doors;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;
import team.dovecotmc.metropolis.block.entity.BlockEntityPlatformDoorController;
import mtr.block.BlockPlatform;
import team.dovecotmc.metropolis.block.interfaces.IBlockPlatform;

import java.util.HashSet;
import java.util.LinkedList;
import java.util.Queue;
import java.util.Set;

@SuppressWarnings("deprecation")
public abstract class AbstractPlatformDoorController extends HorizontalDirectionalBlock implements EntityBlock {
    public static final int MAX_DETECTION_RADIUS = 512;
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    public static final BooleanProperty ATTACHED_ON_WALL = BooleanProperty.create("attached");

    public AbstractPlatformDoorController(Properties settings) {
        super(settings);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof BlockEntityPlatformDoorController ctrl) {
            if (level.getGameTime() - ctrl.lastToggleTime <= 20L) {
                return InteractionResult.SUCCESS;
            }
            ctrl.openState = !ctrl.openState;
            ctrl.lastToggleTime = level.getGameTime();
            scanPlatformDoors(level, pos, state, ctrl.openState, ctrl.lastToggleTime);
            ctrl.setChanged();
            level.blockEntityChanged(pos);
        }
        return InteractionResult.SUCCESS;
    }

    private static boolean isPlatformBlock(Block block) {
        return block instanceof IBlockPlatform || block instanceof BlockPlatform;
    }

    private void scanPlatformDoors(Level level, BlockPos pos, BlockState state, boolean open, long toggleTime) {
        BlockPos start = null;
        if (isPlatformBlock(level.getBlockState(pos.below()).getBlock())) {
            start = pos.below();
        } else if (isPlatformBlock(level.getBlockState(pos.below(2)).getBlock())) {
            start = pos.below(2);
        } else {
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                if (isPlatformBlock(level.getBlockState(pos.relative(dir).below(2)).getBlock())) {
                    start = pos.relative(dir).below(2);
                    break;
                }
                if (isPlatformBlock(level.getBlockState(pos.relative(dir).below()).getBlock())) {
                    start = pos.relative(dir).below();
                    break;
                }
            }
        }
        if (start == null) {
            return;
        }

        Set<BlockPos> visited = new HashSet<>();
        Queue<BlockPos> queue = new LinkedList<>();
        visited.add(start);
        queue.add(start);

        Direction[] horizontals = new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
        while (!queue.isEmpty()) {
            BlockPos current = queue.poll();
            BlockPos above = current.above();
            BlockState aboveState = level.getBlockState(above);
            if (aboveState.getBlock() instanceof AbstractBlockPlatformDoor door) {
                door.setOpenState(level, above, open);
            }
            for (Direction dir : horizontals) {
                BlockPos next = current.relative(dir);
                if (visited.contains(next)) continue;
                int dist = Math.abs(next.getX() - start.getX()) + Math.abs(next.getZ() - start.getZ());
                if (dist > MAX_DETECTION_RADIUS) continue;
                if (!level.isLoaded(next)) continue;
                if (!isPlatformBlock(level.getBlockState(next).getBlock())) continue;
                visited.add(next);
                queue.add(next);
            }
        }
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return this.defaultBlockState()
                .setValue(FACING, ctx.getHorizontalDirection().getOpposite())
                .setValue(POWERED, false)
                .setValue(ATTACHED_ON_WALL, false);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, POWERED, ATTACHED_ON_WALL);
    }

    private boolean isRedstonePowered(Level level, BlockPos pos) {
        for (int i = 0; i <= 3; i++) {
            BlockPos p = pos.below(i);
            if (level.hasSignal(p, Direction.DOWN) || level.hasSignal(p, Direction.UP)) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide()) return null;
        return (lvl, pos, st, be) -> {
            if (!(be instanceof BlockEntityPlatformDoorController ctrl)) return;
            boolean hasSignal = isRedstonePowered(lvl, pos);
            boolean wasPowered = st.getValue(POWERED);
            if (hasSignal != wasPowered && lvl.getGameTime() - ctrl.lastToggleTime > 20L) {
                lvl.setBlockAndUpdate(pos, st.setValue(POWERED, hasSignal));
                ctrl.openState = hasSignal;
                ctrl.lastToggleTime = lvl.getGameTime();
                scanPlatformDoors(lvl, pos, st, hasSignal, ctrl.lastToggleTime);
                ctrl.setChanged();
            }
        };
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BlockEntityPlatformDoorController(pos, state);
    }

    @Override
    public PushReaction getPistonPushReaction(BlockState state) {
        return PushReaction.BLOCK;
    }
}
