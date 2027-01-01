package team.dovecotmc.metropolis.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.Material;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import team.dovecotmc.metropolis.block.entity.BlockEntityTicketVendor;
import team.dovecotmc.metropolis.block.entity.MetroBlockEntities;
import team.dovecotmc.metropolis.abstractinterface.util.MALocalizationUtil;
import team.dovecotmc.metropolis.network.MetroServerNetwork;
import team.dovecotmc.metropolis.util.MetroBlockUtil;

/**
 * @author Arrokoth
 * @project Metropolis
 * @copyright Copyright © 2024 Arrokoth All Rights Reserved.
 */
@SuppressWarnings({"deprecation", "unused"})
public class BlockTicketVendor extends HorizontalDirectionalBlock implements EntityBlock {
    public enum VendorMode {
        RAIL(0),
        AIR_FERRY(1),
        CABLE_CAR(2);

        public final int id;

        VendorMode(int id) {
            this.id = id;
        }

        public static VendorMode byId(int id) {
            for (VendorMode m : values()) {
                if (m.id == id) return m;
            }
            return RAIL;
        }
    }

    public final boolean isFunctional;
    public final Block defaultUpper;
    public final VendorMode vendorMode;

    public BlockTicketVendor(boolean isFunctional) {
        this(isFunctional, MetroBlocks.BLOCK_TICKET_VENDOR_UP_1, VendorMode.RAIL);
    }

    public BlockTicketVendor(boolean isFunctional, Block defaultUpper) {
        this(isFunctional, defaultUpper, VendorMode.RAIL);
    }

    public BlockTicketVendor(boolean isFunctional, Block defaultUpper, VendorMode vendorMode) {
        super(Properties.of(Material.METAL).strength(6.0f).noOcclusion().lightLevel(value -> 0));
        this.isFunctional = isFunctional;
        this.defaultUpper = defaultUpper;
        this.vendorMode = vendorMode;
    }

    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return this.defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        Direction facing = state.getValue(FACING);
        return MetroBlockUtil.getVoxelShapeByDirection(0.0, 0.0, 4.0, 16.0, 16.0, 16.0, facing);
    }

    @Override
    public void setPlacedBy(Level world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack itemStack) {
        super.setPlacedBy(world, pos, state, placer, itemStack);
        if (world.getBlockState(pos.above()).isAir()) {
            world.setBlockAndUpdate(pos.above(), defaultUpper.defaultBlockState().setValue(FACING, state.getValue(FACING)));
        }
    }

    @Override
    public void destroy(LevelAccessor world, BlockPos pos, BlockState state) {
        super.destroy(world, pos, state);
        if (world.getBlockState(pos.above()).getBlock() instanceof BlockTicketVendorUp) {
            world.destroyBlock(pos.above(), false);
        }
    }

    public InteractionResult use(BlockState state, Level world, BlockPos pos, Player player, InteractionHand interactionHand, BlockHitResult blockHitResult) {
        if (!this.isFunctional) {
            return InteractionResult.PASS;
        }

        if (!world.isClientSide) {
            BlockEntityTicketVendor blockEntity = world.getBlockEntity(pos, MetroBlockEntities.TICKET_VENDOR_BLOCK_ENTITY).orElse(null);
            ServerPlayer serverPlayer = (ServerPlayer) player;

            if (blockEntity != null && !blockEntity.getItem(0).isEmpty()) {
                if (!hasInventorySpace(serverPlayer.getInventory(), blockEntity.getItem(0))) {
                    serverPlayer.displayClientMessage(MALocalizationUtil.translatableText("info.metropolis.inventory_full"), true);
                    return InteractionResult.SUCCESS;
                }
                world.playSound(null, pos, SoundEvents.WOOL_BREAK, SoundSource.BLOCKS, 1f, 1f);
                serverPlayer.getInventory().add(blockEntity.getItem(0));
                blockEntity.removeItemNoUpdate(0);
                serverPlayer.connection.send(blockEntity.getUpdatePacket());
                MetroServerNetwork.removeInventoryItem(0, pos, serverPlayer);
            } else if (blockEntity != null) {
                blockEntity.removeItemNoUpdate(1);
                MetroServerNetwork.removeInventoryItem(1, pos, serverPlayer);
                MetroServerNetwork.sendFareSync(serverPlayer);
                if (this.vendorMode == VendorMode.RAIL) {
                    MetroServerNetwork.openTicketVendorScreen(pos, serverPlayer, ItemStack.EMPTY);
                } else {
                    MetroServerNetwork.openSpecialTicketVendorScreen(pos, serverPlayer, this.vendorMode);
                }
            }
        }
        return InteractionResult.SUCCESS;
    }

    public void tick(BlockState state, ServerLevel world, BlockPos pos) {
        if (world.getBlockEntity(pos) instanceof Container inventory) {
            ItemStack stack = inventory.getItem(1);
            world.playSound(null, pos, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 1f, 1f);
            if (world.getBlockEntity(pos) instanceof BlockEntityTicketVendor blockEntity) {
                blockEntity.setItem(1, stack);
                CompoundTag nbt = blockEntity.saveWithoutMetadata();
                nbt.putLong(BlockEntityTicketVendor.CARD_ANIMATION_OUT_BEGIN_TIME, world.getGameTime());
                blockEntity.load(nbt);
                for (ServerPlayer serverPlayer : world.players()) {
                    serverPlayer.connection.send(blockEntity.getUpdatePacket());
                }
            }
        }
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return this.isFunctional ? new BlockEntityTicketVendor(pos, state) : null;
    }

    public static boolean hasInventorySpace(net.minecraft.world.entity.player.Inventory inv, ItemStack stack) {
        if (stack.isEmpty()) return true;
        if (inv.getFreeSlot() != -1) return true;
        if (!stack.isStackable()) return false;
        int remaining = stack.getCount();
        for (ItemStack slot : inv.items) {
            if (!slot.isEmpty() && ItemStack.isSameItemSameTags(slot, stack)) {
                int space = Math.min(inv.getMaxStackSize(), slot.getMaxStackSize()) - slot.getCount();
                if (space > 0) {
                    remaining -= space;
                    if (remaining <= 0) return true;
                }
            }
        }
        return false;
    }
}
