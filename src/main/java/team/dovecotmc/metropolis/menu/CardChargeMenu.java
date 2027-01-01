package team.dovecotmc.metropolis.menu;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import team.dovecotmc.metropolis.block.entity.BlockEntityFareAdj;
import team.dovecotmc.metropolis.block.entity.BlockEntityTicketVendor;
import team.dovecotmc.metropolis.item.ItemCard;
import team.dovecotmc.metropolis.item.ItemTicket;

/**
 * 1-slot container menu for Ticket Vendor top-up, Fare Adjustment Machine, and Refund.
 * On close (ESC or completed transaction), any card/ticket left in slot 0 is dispensed
 * via the Metropolis Ticket Vendor / Fare Adj pop-out animation (or returned to inventory
 * if opened from a non-Metropolis machine or if output slot 0 is busy).
 */
public class CardChargeMenu extends AbstractContainerMenu {
    public static final int MODE_VENDOR_CHARGE = 0;
    public static final int MODE_FARE_ADJ_IC = 1;
    public static final int MODE_FARE_ADJ_TICKET = 2;
    public static final int MODE_VENDOR_REFUND = 3;

    public static final int CARD_SLOT_X = 52;
    public static final int CARD_SLOT_Y = 54;
    public static final int INV_START_X = 48;
    public static final int INV_START_Y = 140;

    public final BlockPos machinePos;
    public final int mode;
    private final SimpleContainer cardContainer = new SimpleContainer(1);

    public CardChargeMenu(int syncId, Inventory playerInventory, BlockPos machinePos, int mode) {
        super(MetroMenus.CARD_CHARGE_MENU, syncId);
        this.machinePos = machinePos;
        this.mode = mode;
        layoutSlots(playerInventory);
    }

    public CardChargeMenu(int syncId, Inventory playerInventory, FriendlyByteBuf buf) {
        this(syncId, playerInventory, buf.readBlockPos(), buf.readInt());
    }

    private void layoutSlots(Inventory playerInventory) {
        this.addSlot(new Slot(this.cardContainer, 0, CARD_SLOT_X, CARD_SLOT_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return !this.hasItem() && isAcceptedItem(stack, mode);
            }

            @Override
            public boolean mayPickup(Player player) {
                // Once inserted, the card/ticket is locked in the machine until closed with ESC
                return false;
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });

        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInventory, col + row * 9 + 9, INV_START_X + col * 18, INV_START_Y + row * 18));
            }
        }

        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInventory, col, INV_START_X + col * 18, INV_START_Y + 58));
        }
    }

    public static boolean isAcceptedItem(ItemStack stack, int mode) {
        if (stack.isEmpty() || team.dovecotmc.metropolis.api.BorderApiRegistry.isInternationalTicket(stack)) {
            return false;
        }
        if (mode == MODE_FARE_ADJ_IC) {
            return stack.getItem() instanceof ItemCard card && !card.infiniteBalance;
        }
        if (mode == MODE_FARE_ADJ_TICKET) {
            return stack.getItem() instanceof ItemTicket;
        }
        return (stack.getItem() instanceof ItemCard card && !card.infiniteBalance)
                || stack.getItem() instanceof ItemTicket;
    }

    public boolean isFareAdjustmentMode() {
        return mode == MODE_FARE_ADJ_IC || mode == MODE_FARE_ADJ_TICKET;
    }

    public boolean isRefundMode() {
        return mode == MODE_VENDOR_REFUND;
    }

    public ItemStack getInsertedStack() {
        return this.cardContainer.getItem(0);
    }

    public void setInsertedStack(ItemStack stack) {
        this.cardContainer.setItem(0, stack);
        this.broadcastChanges();
    }

    public Container getCardContainer() {
        return this.cardContainer;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();

        if (index == 0) {
            // Locked slot: cannot shift-click out; must close with ESC to eject via animation
            return ItemStack.EMPTY;
        } else {
            if (!isAcceptedItem(stack, this.mode)) {
                return ItemStack.EMPTY;
            }
            if (!this.moveItemStackTo(stack, 0, 1, false)) {
                return ItemStack.EMPTY;
            }
        }

        if (stack.isEmpty()) {
            slot.set(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        return player.distanceToSqr(
                machinePos.getX() + 0.5,
                machinePos.getY() + 0.5,
                machinePos.getZ() + 0.5
        ) <= 64.0;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (!player.level.isClientSide()) {
            ItemStack leftover = this.cardContainer.removeItemNoUpdate(0);
            if (!leftover.isEmpty()) {
                Level world = player.level;
                BlockEntity be = world.getBlockEntity(machinePos);
                if (be instanceof BlockEntityTicketVendor vendor && vendor.getItem(0).isEmpty()) {
                    vendor.setItem(0, leftover);
                    CompoundTag nbt = vendor.saveWithoutMetadata();
                    nbt.putLong(BlockEntityTicketVendor.TICKET_ANIMATION_BEGIN_TIME, world.getGameTime());
                    vendor.load(nbt);
                    vendor.setChanged();
                    world.sendBlockUpdated(machinePos, vendor.getBlockState(), vendor.getBlockState(), 3);
                    world.playSound(null, machinePos, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 1f, 1f);
                    if (player instanceof ServerPlayer sp) {
                        sp.connection.send(vendor.getUpdatePacket());
                    }
                } else if (be instanceof BlockEntityFareAdj fareAdj && fareAdj.getItem(0).isEmpty()) {
                    fareAdj.setItem(0, leftover);
                    CompoundTag nbt = fareAdj.saveWithoutMetadata();
                    nbt.putLong(BlockEntityTicketVendor.TICKET_ANIMATION_BEGIN_TIME, world.getGameTime());
                    fareAdj.load(nbt);
                    fareAdj.setChanged();
                    world.sendBlockUpdated(machinePos, fareAdj.getBlockState(), fareAdj.getBlockState(), 3);
                    world.playSound(null, machinePos, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 1f, 1f);
                    if (player instanceof ServerPlayer sp) {
                        sp.connection.send(fareAdj.getUpdatePacket());
                    }
                } else {
                    player.getInventory().placeItemBackInInventory(leftover);
                }
            }
        }
    }
}
