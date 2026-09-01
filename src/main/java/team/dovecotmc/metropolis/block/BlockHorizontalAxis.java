package team.dovecotmc.metropolis.block;

import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import team.dovecotmc.metropolis.util.MetroBlockUtil;

/**
 * @project Metropolis
 * @author Arrokoth
 * @copyright Copyright © 2024 Arrokoth All Rights Reserved.
 */
public class BlockHorizontalAxis extends Block {
    public static final EnumProperty<Direction.Axis> AXIS;

    public BlockHorizontalAxis(Properties settings) {
        super(settings);
    }

    public BlockState rotate(BlockState state, Rotation rotation) {
        return changeRotation(state, rotation);
    }

    public static BlockState changeRotation(BlockState state, Rotation rotation) {
        return switch (rotation) {
            case COUNTERCLOCKWISE_90, CLOCKWISE_90 -> switch (state.getValue(AXIS)) {
                case X -> state.setValue(AXIS, Direction.Axis.Z);
                case Z -> state.setValue(AXIS, Direction.Axis.X);
                default -> state;
            };
            default -> state;
        };
    }

    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AXIS);
    }

    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return this.defaultBlockState().setValue(AXIS, ctx.getHorizontalDirection().getAxis());
    }

    static {
        // HORIZONTAL_AXIS, not AXIS: every subclass here is placed along a horizontal axis and only
        // ships x/z models. The three-value property left an axis=y state that no model covered, so
        // the game logged a missing model for it on every resource reload. The property is still
        // named "axis", so the blockstate files need no change.
        AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    }

    /**
     * Drops the faces an identical neighbour hides. These blocks are {@code noOcclusion}, so vanilla
     * culls nothing against them and a long run of them draws every buried inner face.
     */
    @SuppressWarnings("deprecation")
    @Override
    public boolean skipRendering(BlockState state, BlockState adjacentState, Direction direction) {
        return MetroBlockUtil.isHiddenByIdenticalNeighbour(state, adjacentState, direction)
                || super.skipRendering(state, adjacentState, direction);
    }
}
