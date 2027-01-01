package team.dovecotmc.metropolis.block;

import mtr.data.Station;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.Material;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import team.dovecotmc.metropolis.abstractinterface.util.MALocalizationUtil;
import team.dovecotmc.metropolis.block.entity.BlockEntityTurnstile;
import team.dovecotmc.metropolis.item.IItemOpenGate;
import team.dovecotmc.metropolis.item.ItemCard;
import team.dovecotmc.metropolis.item.ItemTicket;
import team.dovecotmc.metropolis.item.MetroItems;
import team.dovecotmc.metropolis.network.MetroServerNetwork;
import team.dovecotmc.metropolis.util.MetroBlockUtil;
import team.dovecotmc.metropolis.util.MtrCommonUtil;
import team.dovecotmc.metropolis.util.MtrFareUtil;
import team.dovecotmc.metropolis.util.MtrSoundUtil;
import team.dovecotmc.metropolis.util.MtrStationUtil;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Metropolis Turnstiles (normally-open doors; does not affect cross-border BlockIDTurnstile):
 * - Doors stay OPEN by default.
 * - Closes temporarily and warns "未取回單程票" if a ticket is left uncollected in slot 0.
 * - Closes temporarily and warns "未有智能卡/單程票" if walking through without any IC card or ticket in inventory.
 * - Transfer turnstile uses the exact same right-click single-trip ticket insert/pop-up animation as Enter turnstile.
 */
@SuppressWarnings("deprecation")
public class BlockTurnstile extends HorizontalDirectionalBlock implements EntityBlock, IBlockStationOverlayShouldRender {
    public static final int REOPEN_DELAY = 60;
    public static final BooleanProperty OPEN = BooleanProperty.create("open");
    public static final IntegerProperty TYPE = IntegerProperty.create("type", 0, 3);
    public static final BooleanProperty CONNECTED = BooleanProperty.create("connected");
    public final boolean icOnly;

    private static final int PASS_WINDOW_TICKS = 80;
    private static final Map<UUID, Long> LAST_DENY_TICK = new ConcurrentHashMap<>();
    private static final Map<BlockPos, PassGrant> AUTHORIZED_PASS = new ConcurrentHashMap<>();

    private record PassGrant(UUID playerId, long expireTick) {}

    private static boolean isOnRedCrossSide(BlockState state, BlockPos pos, Player player) {
        Direction facing = state.getValue(FACING);
        double dx = player.getX() - (pos.getX() + 0.5);
        double dz = player.getZ() - (pos.getZ() + 0.5);
        return (dx * facing.getStepX() + dz * facing.getStepZ()) < -0.15;
    }

    private static void grantPass(Level world, BlockPos pos, Player player) {
        AUTHORIZED_PASS.put(pos.immutable(), new PassGrant(player.getUUID(), world.getGameTime() + PASS_WINDOW_TICKS));
    }

    private static boolean hasValidPass(Level world, BlockPos pos, Player player) {
        PassGrant grant = AUTHORIZED_PASS.get(pos);
        if (grant == null) return false;
        if (world.getGameTime() > grant.expireTick()) {
            AUTHORIZED_PASS.remove(pos);
            return false;
        }
        return grant.playerId().equals(player.getUUID());
    }

    public BlockTurnstile(boolean icOnly) {
        super(Properties.of(Material.METAL).strength(4.0f).noOcclusion());
        this.icOnly = icOnly;
    }

    private void closeTemporarily(Level world, BlockPos pos, BlockState state, Player player, String langKey) {
        if (state.getValue(OPEN)) {
            world.setBlockAndUpdate(pos, state.setValue(OPEN, false));
        }
        world.scheduleTick(pos, this, REOPEN_DELAY);
        long now = world.getGameTime();
        Long prev = LAST_DENY_TICK.get(player.getUUID());
        if (prev == null || now - prev >= 20L) {
            LAST_DENY_TICK.put(player.getUUID(), now);
            world.playSound(null, pos, MtrSoundUtil.TICKET_BARRIER, SoundSource.BLOCKS, 1f, 1f);
            player.displayClientMessage(MALocalizationUtil.translatableText(langKey), true);
        }
    }

    private static boolean hasCardOrTicketInInventory(Player player, boolean allowExitTicket) {
        Inventory inv = player.getInventory();
        for (ItemStack s : inv.items) {
            if (s.isEmpty()) continue;
            if (s.getItem() instanceof ItemCard || s.getItem() instanceof ItemTicket) return true;
            if (allowExitTicket && s.getItem() instanceof IItemOpenGate) return true;
        }
        for (ItemStack s : inv.offhand) {
            if (s.isEmpty()) continue;
            if (s.getItem() instanceof ItemCard || s.getItem() instanceof ItemTicket) return true;
            if (allowExitTicket && s.getItem() instanceof IItemOpenGate) return true;
        }
        return false;
    }

    @Override
    public void entityInside(BlockState state, Level world, BlockPos pos, Entity entity) {
        super.entityInside(state, world, pos, entity);
        if (world.isClientSide() || !(entity instanceof Player player)) {
            return;
        }
        if (!(world.getBlockEntity(pos) instanceof BlockEntityTurnstile blockEntity)) {
            return;
        }
        BlockEntityTurnstile.EnumTurnstileType type = BlockEntityTurnstile.EnumTurnstileType.get(state.getValue(TYPE));

        // 1. Check for uncollected single-trip ticket waiting in slot 0 (Enter / Transfer)
        if ((type == BlockEntityTurnstile.EnumTurnstileType.ENTER || type == BlockEntityTurnstile.EnumTurnstileType.TRANSFER)
                && !blockEntity.getItem(0).isEmpty()) {
            closeTemporarily(world, pos, state, player, "info.metropolis.uncollected_ticket");
            return;
        }

        // 2. If player has not tapped an IC card or inserted a ticket/exit-ticket at this gate, close gate
        if (!hasValidPass(world, pos, player)) {
            boolean allowExitTicket = (type == BlockEntityTurnstile.EnumTurnstileType.EXIT);
            if (!hasCardOrTicketInInventory(player, allowExitTicket)) {
                closeTemporarily(world, pos, state, player, "info.metropolis.no_card_or_ticket");
            } else {
                closeTemporarily(world, pos, state, player, "info.metropolis.please_tap_or_insert");
            }
        }
    }

    @Override
    public InteractionResult use(BlockState state, Level world, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        if (world.isClientSide()) {
            return InteractionResult.SUCCESS;
        }

        if (world.getBlockEntity(pos) instanceof BlockEntityTurnstile blockEntity) {
            Station station = MtrStationUtil.getStationByPos(pos, world);
            if (station == null) {
                player.displayClientMessage(MALocalizationUtil.translatableText("info.metropolis.turnstile_error"), true);
                return InteractionResult.SUCCESS;
            }

            ItemStack stack = player.getItemInHand(InteractionHand.MAIN_HAND);
            if (team.dovecotmc.metropolis.api.BorderApiRegistry.isInternationalTicket(stack)) {
                closeTemporarily(world, pos, state, player, "info.metropolis.use_international_turnstile");
                return InteractionResult.SUCCESS;
            }
            CompoundTag nbt = blockEntity.saveWithoutMetadata();

            BlockEntityTurnstile.EnumTurnstileType type = BlockEntityTurnstile.EnumTurnstileType.get(state.getValue(TYPE));
            if (stack.getItem() == MtrCommonUtil.getBrushItem()) {
                world.playSound(null, pos, SoundEvents.COPPER_BREAK, SoundSource.BLOCKS, 1f, 1f);
                int nextTypeIndex;
                if (type == BlockEntityTurnstile.EnumTurnstileType.ENTER) {
                    nextTypeIndex = BlockEntityTurnstile.EnumTurnstileType.EXIT.index;
                } else if (type == BlockEntityTurnstile.EnumTurnstileType.EXIT) {
                    nextTypeIndex = BlockEntityTurnstile.EnumTurnstileType.TRANSFER.index;
                } else {
                    nextTypeIndex = BlockEntityTurnstile.EnumTurnstileType.ENTER.index;
                }
                world.setBlockAndUpdate(pos, state.setValue(TYPE, nextTypeIndex).setValue(OPEN, true));
                Component typeName = MALocalizationUtil.translatableText("misc.metropolis.turnstile_mode." + BlockEntityTurnstile.EnumTurnstileType.get(nextTypeIndex).name().toLowerCase());
                player.displayClientMessage(MALocalizationUtil.translatableText("info.metropolis.turnstile_type", typeName), true);
                blockEntity.load(nbt);
                blockEntity.clearContent();
                ((ServerPlayer) player).connection.send(blockEntity.getUpdatePacket());
                for (int i = 0; i < blockEntity.getContainerSize(); i++) {
                    MetroServerNetwork.removeInventoryItem(i, pos, (ServerPlayer) player);
                }
                return InteractionResult.SUCCESS;
            }

            // Enforce tapping from the Green Arrow side only (allow retrieving popped-out ticket in Slot 0 from any side)
            boolean pickingUpPoppedTicket = (type == BlockEntityTurnstile.EnumTurnstileType.ENTER || type == BlockEntityTurnstile.EnumTurnstileType.TRANSFER)
                    && !blockEntity.getItem(0).isEmpty();
            if (!pickingUpPoppedTicket && isOnRedCrossSide(state, pos, player)) {
                closeTemporarily(world, pos, state, player, "info.metropolis.turnstile.wrong_side");
                return InteractionResult.SUCCESS;
            }

            // Optional DLC tap hook (e.g. Border Phone local flight/ferry/high-speed e-tickets)
            if (player instanceof ServerPlayer sp) {
                int hookRes = team.dovecotmc.metropolis.api.BorderApiRegistry.handleTurnstileTap(world, pos, sp, stack, station, type.index);
                if (hookRes == 1) {
                    world.playSound(null, pos, MtrSoundUtil.TICKET_BARRIER_CONCESSIONARY, SoundSource.BLOCKS, 1f, 1f);
                    grantPass(world, pos, player);
                    world.setBlockAndUpdate(pos, state.setValue(OPEN, true));
                    return InteractionResult.SUCCESS;
                } else if (hookRes == -1) {
                    if (state.getValue(OPEN)) {
                        world.setBlockAndUpdate(pos, state.setValue(OPEN, false));
                    }
                    world.scheduleTick(pos, this, REOPEN_DELAY);
                    world.playSound(null, pos, MtrSoundUtil.TICKET_BARRIER, SoundSource.BLOCKS, 1f, 1f);
                    return InteractionResult.SUCCESS;
                }
            }

            // Creative / infinite balance card opens immediately
            if (stack.getItem() instanceof ItemCard card && card.infiniteBalance && player.isCreative()) {
                if (!blockEntity.getItem(0).isEmpty() && world.getGameTime() - nbt.getLong(BlockEntityTurnstile.TICKET_ANIMATION_START) >= 7) {
                    if (!hasInventorySpace(player.getInventory(), blockEntity.getItem(0))) {
                        player.displayClientMessage(MALocalizationUtil.translatableText("info.metropolis.inventory_full"), true);
                        return InteractionResult.SUCCESS;
                    }
                    player.addItem(blockEntity.getItem(0));
                    blockEntity.removeItemNoUpdate(0);
                    ((ServerPlayer) player).connection.send(blockEntity.getUpdatePacket());
                    MetroServerNetwork.removeInventoryItem(0, pos, (ServerPlayer) player);
                }
                world.playSound(null, pos, MtrSoundUtil.TICKET_BARRIER_CONCESSIONARY, SoundSource.BLOCKS, 1f, 1f);
                grantPass(world, pos, player);
                    world.setBlockAndUpdate(pos, state.setValue(OPEN, true));
                return InteractionResult.SUCCESS;
            }

            if (type == BlockEntityTurnstile.EnumTurnstileType.ENTER) {
                // Pick up ticket popped out in slot 0
                if (!blockEntity.getItem(0).isEmpty()) {
                    if (world.getGameTime() - nbt.getLong(BlockEntityTurnstile.TICKET_ANIMATION_START) >= 7) {
                        if (!hasInventorySpace(player.getInventory(), blockEntity.getItem(0))) {
                            player.displayClientMessage(MALocalizationUtil.translatableText("info.metropolis.inventory_full"), true);
                            return InteractionResult.SUCCESS;
                        }
                        world.playSound(null, pos, MtrSoundUtil.TICKET_BARRIER_CONCESSIONARY, SoundSource.BLOCKS, 1f, 1f);
                        world.playSound(null, pos, SoundEvents.WOOL_BREAK, SoundSource.BLOCKS, 1f, 1f);
                        player.addItem(blockEntity.getItem(0));
                        blockEntity.removeItemNoUpdate(0);

                        ((ServerPlayer) player).connection.send(blockEntity.getUpdatePacket());
                        MetroServerNetwork.removeInventoryItem(0, pos, (ServerPlayer) player);
                        grantPass(world, pos, player);
                    world.setBlockAndUpdate(pos, state.setValue(OPEN, true));
                        return InteractionResult.SUCCESS;
                    }
                    return InteractionResult.SUCCESS;
                }

                // Enter with Single-Trip Ticket
                if (stack.getItem() instanceof ItemTicket) {
                    if (icOnly) {
                        closeTemporarily(world, pos, state, player, "info.metropolis.use_other_turnstile");
                        return InteractionResult.SUCCESS;
                    }
                    if (MtrFareUtil.hasEntryInfo(stack)) {
                        closeTemporarily(world, pos, state, player, "info.metropolis.to_service_center");
                        return InteractionResult.SUCCESS;
                    }

                    world.playSound(null, pos, SoundEvents.WOOL_BREAK, SoundSource.BLOCKS, 1f, 1f);
                    CompoundTag stackNbt = stack.getOrCreateTag();
                    MtrFareUtil.writeEntryInfo(stackNbt, station);

                    ItemStack newStack = new ItemStack(((ItemTicket) stack.getItem()).getUsedVariant());
                    newStack.setTag(stackNbt);
                    blockEntity.setItem(0, newStack);
                    player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);

                    nbt = blockEntity.saveWithoutMetadata();
                    nbt.putLong(BlockEntityTurnstile.TICKET_ANIMATION_START, world.getGameTime());
                    blockEntity.load(nbt);
                } else if (stack.getItem() instanceof ItemCard) {
                    MtrFareUtil.migrateLegacyCardBalance(world, player, stack);
                    if (MtrFareUtil.hasEntryInfo(stack)) {
                        closeTemporarily(world, pos, state, player, "info.metropolis.to_service_center");
                        return InteractionResult.SUCCESS;
                    }
                    CompoundTag stackNbt = stack.getOrCreateTag();
                    MtrFareUtil.writeEntryInfo(stackNbt, station);
                    world.playSound(null, pos, MtrSoundUtil.TICKET_BARRIER_CONCESSIONARY, SoundSource.BLOCKS, 1f, 1f);
                    grantPass(world, pos, player);
                    world.setBlockAndUpdate(pos, state.setValue(OPEN, true));
                }
            } else if (type == BlockEntityTurnstile.EnumTurnstileType.EXIT) {
                if (!(stack.getItem() instanceof ItemTicket || stack.getItem() instanceof ItemCard || stack.getItem() instanceof IItemOpenGate)) {
                    return InteractionResult.PASS;
                }
                CompoundTag stackNbt = stack.getOrCreateTag();
                if (!(stack.getItem() instanceof IItemOpenGate) && !(stack.getItem() instanceof ItemCard c && c.infiniteBalance) && !MtrFareUtil.hasEntryInfo(stack)) {
                    closeTemporarily(world, pos, state, player, "info.metropolis.to_service_center");
                    return InteractionResult.SUCCESS;
                }

                if (stack.getItem() instanceof ItemTicket || stack.getItem() instanceof IItemOpenGate) {
                    if (icOnly) {
                        closeTemporarily(world, pos, state, player, "info.metropolis.use_other_turnstile");
                        return InteractionResult.SUCCESS;
                    }
                    boolean isOpenGate = stack.getItem() instanceof IItemOpenGate;
                    boolean isDayPass = !isOpenGate && stackNbt.getBoolean(ItemTicket.DAY_PASS);
                    int remainingRides = isOpenGate ? 1 : MtrFareUtil.getRemainingRides(stackNbt);
                    int cost = (isOpenGate || isDayPass) ? 0 : MtrFareUtil.calculateFareServer(world, stackNbt, station);
                    int balance = stackNbt.getInt(ItemTicket.BALANCE);

                    if (isDayPass && !MtrFareUtil.isDayPassValid(world, stackNbt)) {
                        closeTemporarily(world, pos, state, player, "tooltip.metropolis.ticket.day_pass_expired");
                        return InteractionResult.SUCCESS;
                    }
                    if (!isOpenGate && !isDayPass && balance < cost) {
                        closeTemporarily(world, pos, state, player, "info.metropolis.no_enough_balance");
                        return InteractionResult.SUCCESS;
                    }

                    world.playSound(null, pos, MtrSoundUtil.TICKET_BARRIER_CONCESSIONARY, SoundSource.BLOCKS, 1f, 1f);
                    world.playSound(null, pos, SoundEvents.WOOL_BREAK, SoundSource.BLOCKS, 1f, 1f);

                    int animKind = isOpenGate ? 2 : 1;
                    boolean consumed = false;
                    if (isDayPass) {
                        MtrFareUtil.clearEntryInfo(stackNbt);
                    } else if (remainingRides > 1) {
                        stackNbt.putInt(ItemTicket.REMAINING_RIDES, remainingRides - 1);
                        stackNbt.putInt(ItemTicket.BALANCE, Math.max(0, balance - cost));
                        MtrFareUtil.clearEntryInfo(stackNbt);
                    } else {
                        stack.shrink(1);
                        consumed = true;
                    }
                    if (consumed) {
                        blockEntity.removeItemNoUpdate(0);
                        blockEntity.exitAnimTicketKind = animKind;
                        blockEntity.ticketAnimationStartTime = world.getGameTime();
                        blockEntity.setChanged();
                        world.sendBlockUpdated(pos, state, state, 3);
                    }
                    grantPass(world, pos, player);
                    world.setBlockAndUpdate(pos, state.setValue(OPEN, true));
                } else if (stack.getItem() instanceof ItemCard card) {
                    MtrFareUtil.migrateLegacyCardBalance(world, player, stack);
                    int cost = MtrFareUtil.calculateFareServer(world, stackNbt, station);
                    int balance = card.infiniteBalance ? Integer.MAX_VALUE : MtrFareUtil.getPlayerMtrBalance(world, player);

                    if (balance < cost) {
                        closeTemporarily(world, pos, state, player, "info.metropolis.no_enough_balance");
                        return InteractionResult.SUCCESS;
                    }

                    if (!card.infiniteBalance) {
                        MtrFareUtil.addPlayerMtrBalance(world, player, -cost);
                        MetroServerNetwork.sendFareSync((ServerPlayer) player);
                    }

                    MtrFareUtil.clearEntryInfo(stackNbt);
                    world.playSound(null, pos, MtrSoundUtil.TICKET_BARRIER_CONCESSIONARY, SoundSource.BLOCKS, 1f, 1f);
                    grantPass(world, pos, player);
                    world.setBlockAndUpdate(pos, state.setValue(OPEN, true));
                }
            } else if (type == BlockEntityTurnstile.EnumTurnstileType.TRANSFER) {
                // Same right-click retrieve flow as ENTER for popped-out single-trip ticket
                if (!blockEntity.getItem(0).isEmpty()) {
                    if (world.getGameTime() - nbt.getLong(BlockEntityTurnstile.TICKET_ANIMATION_START) >= 7) {
                        if (!hasInventorySpace(player.getInventory(), blockEntity.getItem(0))) {
                            player.displayClientMessage(MALocalizationUtil.translatableText("info.metropolis.inventory_full"), true);
                            return InteractionResult.SUCCESS;
                        }
                        world.playSound(null, pos, MtrSoundUtil.TICKET_BARRIER_CONCESSIONARY, SoundSource.BLOCKS, 1f, 1f);
                        world.playSound(null, pos, SoundEvents.WOOL_BREAK, SoundSource.BLOCKS, 1f, 1f);
                        player.addItem(blockEntity.getItem(0));
                        blockEntity.removeItemNoUpdate(0);

                        ((ServerPlayer) player).connection.send(blockEntity.getUpdatePacket());
                        MetroServerNetwork.removeInventoryItem(0, pos, (ServerPlayer) player);
                        grantPass(world, pos, player);
                    world.setBlockAndUpdate(pos, state.setValue(OPEN, true));
                        return InteractionResult.SUCCESS;
                    }
                    return InteractionResult.SUCCESS;
                }

                // Transfer with Single-Trip Ticket: same insert/pop-up animation as ENTER, no swallow, no deduction
                if (stack.getItem() instanceof ItemTicket) {
                    if (!MtrFareUtil.hasEntryInfo(stack)) {
                        closeTemporarily(world, pos, state, player, "info.metropolis.to_service_center");
                        return InteractionResult.SUCCESS;
                    }

                    world.playSound(null, pos, SoundEvents.WOOL_BREAK, SoundSource.BLOCKS, 1f, 1f);
                    int count = MtrFareUtil.recordTransfer(stack, station.name);
                    String cleanStation = station.name.split("\\|")[0];
                    Component msg = count <= 1
                            ? MALocalizationUtil.translatableText("tooltip.metropolis.ticket.transferred_at", cleanStation)
                            : MALocalizationUtil.translatableText("tooltip.metropolis.ticket.transferred_at_count", cleanStation, count);
                    player.displayClientMessage(msg, true);

                    ItemStack inserted = stack.copy();
                    blockEntity.setItem(0, inserted);
                    player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);

                    nbt = blockEntity.saveWithoutMetadata();
                    nbt.putLong(BlockEntityTurnstile.TICKET_ANIMATION_START, world.getGameTime());
                    blockEntity.load(nbt);
                } else if (stack.getItem() instanceof ItemCard card) {
                    if (!card.infiniteBalance && !MtrFareUtil.hasEntryInfo(stack)) {
                        closeTemporarily(world, pos, state, player, "info.metropolis.to_service_center");
                        return InteractionResult.SUCCESS;
                    }

                    int count = MtrFareUtil.recordTransfer(stack, station.name);
                    String cleanStation = station.name.split("\\|")[0];
                    Component msg = count <= 1
                            ? MALocalizationUtil.translatableText("tooltip.metropolis.ticket.transferred_at", cleanStation)
                            : MALocalizationUtil.translatableText("tooltip.metropolis.ticket.transferred_at_count", cleanStation, count);
                    player.displayClientMessage(msg, true);

                    world.playSound(null, pos, MtrSoundUtil.TICKET_BARRIER_CONCESSIONARY, SoundSource.BLOCKS, 1f, 1f);
                    grantPass(world, pos, player);
                    world.setBlockAndUpdate(pos, state.setValue(OPEN, true));
                }
            }

            ((ServerPlayer) player).connection.send(blockEntity.getUpdatePacket());
        }

        return InteractionResult.SUCCESS;
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighborState, LevelAccessor world, BlockPos pos, BlockPos neighborPos) {
        return state.setValue(CONNECTED, false);
    }

    @Override
    public void setPlacedBy(Level world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack itemStack) {
        world.setBlockAndUpdate(pos, state.setValue(CONNECTED, false));
    }

    @Override
    public void tick(BlockState state, ServerLevel world, BlockPos pos, RandomSource random) {
        // Re-open normally-open doors after temporary denial close
        if (!state.getValue(OPEN)) {
            world.setBlockAndUpdate(pos, state.setValue(OPEN, true));
        }
    }

    @Override
    public VoxelShape getBlockSupportShape(BlockState state, BlockGetter world, BlockPos pos) {
        Direction facing = state.getValue(FACING);
        return Shapes.or(
                MetroBlockUtil.getVoxelShapeByDirection(0, 0, 0, 3, 16, 16, facing),
                MetroBlockUtil.getVoxelShapeByDirection(15, 0, 0, 16, 16, 16, facing)
        );
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        Direction facing = state.getValue(FACING);
        return MetroBlockUtil.getVoxelShapeByDirection(0, 0, -4, 3, 17, 20, facing);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        Direction facing = state.getValue(FACING);
        VoxelShape shape = Shapes.or(
                MetroBlockUtil.getVoxelShapeByDirection(0, 0, -4, 2, 24, 20, facing),
                MetroBlockUtil.getVoxelShapeByDirection(15, 0, -4, 16, 24, 20, facing)
        );
        return state.getValue(OPEN) ? shape : Shapes.or(shape, MetroBlockUtil.getVoxelShapeByDirection(0, 0, 9, 16, 24, 11, facing));
    }

    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        // Normally-open doors on placement
        return this.defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite()).setValue(OPEN, true).setValue(TYPE, 0).setValue(CONNECTED, false);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING).add(OPEN).add(TYPE).add(CONNECTED);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BlockEntityTurnstile(pos, state);
    }

    @Override
    public ItemStack getCloneItemStack(BlockGetter world, BlockPos pos, BlockState state) {
        BlockEntityTurnstile.EnumTurnstileType type = BlockEntityTurnstile.EnumTurnstileType.get(state.getValue(TYPE));
        if (type != null) {
            switch (type) {
                case ENTER -> {
                    return new ItemStack(this.icOnly ? MetroItems.ITEM_TURNSTILE_IC_ONLY_ENTER : MetroItems.ITEM_TURNSTILE_ENTER);
                }
                case EXIT -> {
                    return new ItemStack(this.icOnly ? MetroItems.ITEM_TURNSTILE_IC_ONLY_EXIT : MetroItems.ITEM_TURNSTILE_EXIT);
                }
                case TRANSFER -> {
                    return new ItemStack(MetroItems.ITEM_TURNSTILE_TRANSFER);
                }
            }
        }
        return new ItemStack(MetroItems.ITEM_TURNSTILE_ENTER);
    }

    @Override
    public boolean shouldRenderName() {
        return false;
    }

    private static boolean hasInventorySpace(net.minecraft.world.entity.player.Inventory inv, ItemStack stack) {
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
