package team.dovecotmc.metropolis.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import team.dovecotmc.metropolis.util.MetroBlockUtil;

import java.util.function.BiConsumer;

@SuppressWarnings("deprecation")
public class BlockTrainStopSign extends AbstractBlockTracksideSignBase {
    public static final IntegerProperty INDEX = IntegerProperty.create("index", 0, 32);
    public static BiConsumer<Integer, BlockPos> clientScreenOpener = null;

    public BlockTrainStopSign(Properties settings) {
        super(settings);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (player.getItemInHand(InteractionHand.MAIN_HAND).getItem().equals(Items.INK_SAC)) {
            if (level.isClientSide() && clientScreenOpener != null) {
                clientScreenOpener.accept(state.getValue(INDEX), pos);
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        Direction facing = state.getValue(FACING);
        return Shapes.or(
                MetroBlockUtil.getVoxelShapeByDirection(6, 0, 6, 10, 16, 10, facing),
                MetroBlockUtil.getVoxelShapeByDirection(3, 3, 5.5, 13, 13, 8, facing)
        );
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState base = super.getStateForPlacement(ctx);
        return base != null ? base.setValue(INDEX, 0) : null;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(INDEX);
    }
}
