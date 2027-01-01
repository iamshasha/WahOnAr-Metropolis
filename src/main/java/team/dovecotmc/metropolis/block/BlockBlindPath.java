package team.dovecotmc.metropolis.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import team.dovecotmc.metropolis.util.MetroBlockUtil;

@SuppressWarnings("deprecation")
public class BlockBlindPath extends BlockHorizontalAxis {
    public static final EnumProperty<Shape> SHAPE = EnumProperty.create("shape", Shape.class);

    public BlockBlindPath(Properties settings) {
        super(settings.noOcclusion().noCollission());
        this.registerDefaultState(this.stateDefinition.any().setValue(AXIS, Direction.Axis.X).setValue(SHAPE, Shape.JUNCTION));
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        if (state.getValue(SHAPE) == Shape.STRAIGHT) {
            return MetroBlockUtil.getVoxelShapeByDirection(
                    2, 0, 0, 14, 0.5, 16,
                    Direction.fromAxisAndDirection(state.getValue(AXIS), Direction.AxisDirection.POSITIVE)
            );
        }
        return MetroBlockUtil.getVoxelShapeByDirection(0, 0, 0, 16, 0.5, 16, Direction.NORTH);
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).getMaterial().isSolid();
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return getUpdatedState(ctx.getLevel(), ctx.getClickedPos(), super.getStateForPlacement(ctx));
    }

    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block sourceBlock, BlockPos sourcePos, boolean notify) {
        super.neighborChanged(state, level, pos, sourceBlock, sourcePos, notify);
        BlockState updated = getUpdatedState(level, pos, state);
        if (updated == null) {
            level.destroyBlock(pos, true);
        } else if (!updated.equals(state)) {
            level.setBlockAndUpdate(pos, updated);
        }
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AXIS, SHAPE);
    }

    public static BlockState getUpdatedState(Level level, BlockPos pos, BlockState state) {
        if (state == null) return null;
        if (!level.getBlockState(pos.below()).getMaterial().isSolid()) {
            return null;
        }
        BlockState north = level.getBlockState(pos.north());
        BlockState south = level.getBlockState(pos.south());
        BlockState west = level.getBlockState(pos.west());
        BlockState east = level.getBlockState(pos.east());

        int count = 0;
        if (isBlindPath(north)) count++;
        if (isBlindPath(south)) count++;
        if (isBlindPath(west)) count++;
        if (isBlindPath(east)) count++;

        if (count == 2) {
            if (isBlindPath(north) && isBlindPath(south)) {
                return state.setValue(AXIS, Direction.Axis.Z).setValue(SHAPE, Shape.STRAIGHT);
            } else if (isBlindPath(west) && isBlindPath(east)) {
                return state.setValue(AXIS, Direction.Axis.X).setValue(SHAPE, Shape.STRAIGHT);
            }
        }
        return state.setValue(AXIS, Direction.Axis.X).setValue(SHAPE, Shape.JUNCTION);
    }

    public static boolean isBlindPath(BlockState state) {
        return state.getBlock() instanceof BlockBlindPath;
    }

    public enum Shape implements StringRepresentable {
        JUNCTION("junction"),
        STRAIGHT("straight");

        private final String name;

        Shape(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return this.name;
        }
    }
}
