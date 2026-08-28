package team.dovecotmc.metropolis.util;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * @author Arrokoth
 * @project Metropolis
 * @copyright Copyright © 2024 Arrokoth All Rights Reserved.
 */
public class MetroBlockUtil {
    /**
     * One entry per state: whether each of the six faces is hidden by an identical neighbour.
     *
     * <p>Chunk rebuilds ask this for every face of every block, so the shape maths runs once per
     * state and the answer is reused. Bounded by the mod's own state count.
     */
    private static final Map<BlockState, boolean[]> SELF_CULL_CACHE = new ConcurrentHashMap<>();

    public static VoxelShape getVoxelShapeByDirection(double x1, double y1, double z1, double x2, double y2, double z2, Direction facing) {
        return switch (facing) {
            case NORTH -> Block.box(x1, y1, z1, x2, y2, z2);
            case EAST -> Block.box(16 - z2, y1, x1, 16 - z1, y2, x2);
            case SOUTH -> Block.box(16 - x2, y1, 16 - z2, 16 - x1, y2, 16 - z1);
            case WEST -> Block.box(z1, y1, 16 - x2, z2, y2, 16 - x1);
            default -> Shapes.block();
        };
    }

    /**
     * Whether a face may be dropped because the identical block next to it covers the whole of it.
     *
     * <p>These blocks are all {@code noOcclusion}, which stops vanilla from culling anything against
     * them: a wall of platform or ceiling pieces draws every hidden inner face. This is the same
     * coverage test vanilla runs for solid blocks, applied to a neighbour of the exact same state,
     * so a face is only dropped when nothing of it could have been seen.
     *
     * <p>Restricted to an identical state on purpose. Two different states may have shapes that only
     * partly overlap, and culling on a partial overlap is what tears holes in a model.
     */
    public static boolean isHiddenByIdenticalNeighbour(BlockState state, BlockState neighbour, Direction direction) {
        if (state != neighbour) {
            return false;
        }
        return SELF_CULL_CACHE.computeIfAbsent(state, MetroBlockUtil::selfCulledFaces)[direction.ordinal()];
    }

    private static boolean[] selfCulledFaces(BlockState state) {
        boolean[] culled = new boolean[Direction.values().length];
        // Position independent: every block this is used on shapes itself from its state alone.
        VoxelShape shape = state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);

        for (Direction direction : Direction.values()) {
            VoxelShape face = Shapes.getFaceShape(shape, direction);
            VoxelShape against = Shapes.getFaceShape(shape, direction.getOpposite());
            // Nothing of our face sticking out past theirs means the whole of it is covered.
            culled[direction.ordinal()] = !face.isEmpty()
                    && !Shapes.joinIsNotEmpty(face, against, BooleanOp.ONLY_FIRST);
        }
        return culled;
    }
}
