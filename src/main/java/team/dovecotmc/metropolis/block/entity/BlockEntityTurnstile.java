package team.dovecotmc.metropolis.block.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * @author Arrokoth
 * @project Metropolis
 * @copyright Copyright © 2024 Arrokoth All Rights Reserved.
 */
public class BlockEntityTurnstile extends BlockEntity implements BlockTurnstileInventory {
    public static final String TICKET_ANIMATION_START = "ticket_animation_start_time";
    /** Which region lies beyond this gate; set with the region tool, empty until then. */
    public static final String REGION = "metro_region";
    public static final String EXIT_ANIM_TICKET_KIND = "exit_anim_ticket_kind";
    public long ticketAnimationStartTime;
    public String region = "";
    /** Visual-only flag for EXIT insert animation (0=none, 1=single-trip, 2=exit-ticket); never stored as real item. */
    public int exitAnimTicketKind = 0;
    /** Client-side monotonic timestamp (ms) when a new EXIT insert animation was received. */
    public transient long clientExitAnimStartMs = 0L;

    private final NonNullList<ItemStack> items = NonNullList.withSize(1, ItemStack.EMPTY);

    public BlockEntityTurnstile(BlockPos pos, BlockState state) {
        super(MetroBlockEntities.TURNSTILE_BLOCK_ENTITY, pos, state);
        this.ticketAnimationStartTime = 0;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Override
    public void load(CompoundTag nbt) {
        super.load(nbt);
        long prevStart = this.ticketAnimationStartTime;
        this.ticketAnimationStartTime = nbt.getLong(TICKET_ANIMATION_START);
        this.region = nbt.getString(REGION);
        this.exitAnimTicketKind = nbt.getInt(EXIT_ANIM_TICKET_KIND);
        // Only trigger exit insert animation on live client updates (not initial chunk load / old saves)
        if (this.exitAnimTicketKind != 0 && this.ticketAnimationStartTime != prevStart
                && this.level != null && this.level.isClientSide()
                && Math.abs(this.level.getGameTime() - this.ticketAnimationStartTime) < 40L) {
            this.clientExitAnimStartMs = System.currentTimeMillis();
        }
        ContainerHelper.loadAllItems(nbt, items);
    }

    @Override
    protected void saveAdditional(CompoundTag nbt) {
        super.saveAdditional(nbt);
        nbt.putLong(TICKET_ANIMATION_START, this.ticketAnimationStartTime);
        nbt.putString(REGION, this.region);
        nbt.putInt(EXIT_ANIM_TICKET_KIND, this.exitAnimTicketKind);
        ContainerHelper.saveAllItems(nbt, items);
    }

    @Override
    public NonNullList<ItemStack> getItems() {
        return items;
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        BlockTurnstileInventory.super.setItem(slot, stack);
    }

    public enum EnumTurnstileType {
        ENTER(0),
        EXIT(1),
        DIRECT_DEBIT(2),
        TRANSFER(3);

        public final int index;

        EnumTurnstileType(int index) {
            this.index = index;
        }

        public static EnumTurnstileType get(int index) {
            return switch (index) {
                case 0 -> ENTER;
                case 1 -> EXIT;
                case 2 -> DIRECT_DEBIT;
                case 3 -> TRANSFER;
                default -> null;
            };
        }
    }
}