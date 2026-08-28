package team.dovecotmc.metropolis.cloud;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The cloud storage window: six rows of stored slots over the player's own inventory.
 *
 * <p>Vanilla drives every click, shift click and drag, so item movement needs no code of its own.
 * The slots are bound to a {@link TabView}, not straight to a saved tab, so switching tab only swaps
 * what that view points at. The menu instance survives, which means the client keeps the same screen
 * and the same window id: no close packet, no screen teardown, and no cursor jump.
 *
 * @author AimedOrpheus
 * @project Metropolis
 */
public class CloudMenu extends AbstractContainerMenu {
    public static final int ROWS = 6;
    public static final int COLUMNS = 9;
    public static final int STORAGE_SLOTS = ROWS * COLUMNS;

    private final TabView storage;
    /** Whose storage this is; not always the player looking at it. */
    public final UUID owner;
    public final String ownerName;
    public final boolean ownStorage;

    /** These follow the open tab, so they change without the menu being rebuilt. */
    public int tabIndex;
    public List<String> tabNames;
    public boolean autoSort;

    /** Server side: binds to the live saved container. */
    public CloudMenu(int syncId, Inventory inventory, UUID owner, String ownerName, int tabIndex,
                     List<String> tabNames, boolean autoSort, Container storage) {
        super(MetroMenus.CLOUD_MENU, syncId);
        this.owner = owner;
        this.ownerName = ownerName;
        this.tabIndex = tabIndex;
        this.tabNames = tabNames;
        this.autoSort = autoSort;
        this.storage = new TabView(storage);
        this.ownStorage = owner.equals(inventory.player.getUUID());
        layout(inventory);
    }

    /** Client side: the same shape, backed by a throwaway container the server keeps in sync. */
    public CloudMenu(int syncId, Inventory inventory, FriendlyByteBuf buf) {
        super(MetroMenus.CLOUD_MENU, syncId);
        this.owner = buf.readUUID();
        this.ownerName = buf.readUtf(32);
        this.tabIndex = buf.readVarInt();
        int count = buf.readVarInt();
        this.tabNames = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            this.tabNames.add(buf.readUtf(MetroCloudData.MAX_TAB_NAME_LENGTH));
        }
        this.autoSort = buf.readBoolean();
        this.ownStorage = this.owner.equals(inventory.player.getUUID());
        this.storage = new TabView(new SimpleContainer(STORAGE_SLOTS));
        layout(inventory);
    }

    public static void write(FriendlyByteBuf buf, UUID owner, String ownerName, int tabIndex,
                             List<String> tabNames, boolean autoSort) {
        buf.writeUUID(owner);
        buf.writeUtf(ownerName, 32);
        buf.writeVarInt(tabIndex);
        buf.writeVarInt(tabNames.size());
        tabNames.forEach(name -> buf.writeUtf(name, MetroCloudData.MAX_TAB_NAME_LENGTH));
        buf.writeBoolean(autoSort);
    }

    /**
     * Points the storage slots at another tab. The caller broadcasts afterwards, so the client sees
     * the new contents in the window it already has open.
     */
    public void setTab(Container container, int index, List<String> names, boolean autoSort) {
        this.storage.delegate = container;
        this.tabIndex = index;
        this.tabNames = names;
        this.autoSort = autoSort;
    }

    private void layout(Inventory inventory) {
        for (int row = 0; row < ROWS; row++) {
            for (int column = 0; column < COLUMNS; column++) {
                addSlot(new Slot(storage, column + row * COLUMNS, 8 + column * 18, 18 + row * 18));
            }
        }

        int inventoryTop = 18 + ROWS * 18 + 13;
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new Slot(inventory, column + row * 9 + 9, 8 + column * 18, inventoryTop + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(inventory, column, 8 + column * 18, inventoryTop + 58));
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }

        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        boolean fromStorage = index < STORAGE_SLOTS;

        // Shift clicking moves a stack between the storage and the player, never within one of them.
        if (!moveItemStackTo(stack, fromStorage ? STORAGE_SLOTS : 0,
                fromStorage ? this.slots.size() : STORAGE_SLOTS, fromStorage)) {
            return ItemStack.EMPTY;
        }

        if (stack.isEmpty()) {
            slot.set(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return original;
    }

    @Override
    public boolean stillValid(Player player) {
        // Storage has no position in the world, so only access rights matter.
        return !(player instanceof ServerPlayer serverPlayer)
                || MetroCloudData.get(serverPlayer.server).mayAccess(owner, serverPlayer.getUUID());
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (player instanceof ServerPlayer serverPlayer) {
            MetroCloud.onClosed(serverPlayer, owner);
        }
    }

    /**
     * The open tab, behind a reference the menu can repoint.
     *
     * <p>{@link Slot} keeps its container for life, so a tab switch has to happen behind the slot
     * rather than by building new ones.
     */
    private static final class TabView implements Container {
        private Container delegate;

        private TabView(Container delegate) {
            this.delegate = delegate;
        }

        @Override
        public int getContainerSize() {
            return delegate.getContainerSize();
        }

        @Override
        public boolean isEmpty() {
            return delegate.isEmpty();
        }

        @Override
        public ItemStack getItem(int slot) {
            return delegate.getItem(slot);
        }

        @Override
        public ItemStack removeItem(int slot, int amount) {
            return delegate.removeItem(slot, amount);
        }

        @Override
        public ItemStack removeItemNoUpdate(int slot) {
            return delegate.removeItemNoUpdate(slot);
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
            delegate.setItem(slot, stack);
        }

        @Override
        public void setChanged() {
            delegate.setChanged();
        }

        @Override
        public boolean stillValid(Player player) {
            // The menu's own stillValid is the access check; the container has no extra rule.
            return true;
        }

        @Override
        public void clearContent() {
            delegate.clearContent();
        }
    }
}
