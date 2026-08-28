package team.dovecotmc.metropolis.cloud;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * How cloud storage writes item stacks to disk.
 *
 * <p>Its own format rather than the vanilla container layout, so the file stays readable and stable:
 * items are named by registry id, only occupied slots are written, and every record carries the slot
 * it belongs in. A {@link #VERSION} rides along so a later change can migrate instead of guessing.
 *
 * <pre>
 * items: [ { s: 0, id: "minecraft:stone", n: 64, tag: {...} }, ... ]
 * </pre>
 *
 * <p>The {@code tag} field is the stack's own NBT, copied whole, so enchantments, custom names and
 * block entity data survive a round trip.
 *
 * @author AimedOrpheus
 * @project Metropolis
 */
public final class CloudFormat {
    /** Its own logger, so reading a save file never has to initialise the whole mod. */
    private static final Logger LOGGER = LogManager.getLogger("Metropolis/CloudFormat");

    public static final int VERSION = 1;

    static final String KEY_VERSION = "format";
    static final String KEY_ITEMS = "items";

    private static final String SLOT = "s";
    private static final String ID = "id";
    private static final String COUNT = "n";
    private static final String TAG = "tag";

    /** Vanilla's own keys, used to recognise a container written before this format existed. */
    private static final String LEGACY_SLOT = "Slot";
    private static final String LEGACY_COUNT = "Count";

    private CloudFormat() {
    }

    public static ListTag save(Container container) {
        ListTag list = new ListTag();
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (stack.isEmpty()) {
                continue;
            }

            CompoundTag entry = new CompoundTag();
            entry.putInt(SLOT, slot);
            entry.putString(ID, BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
            entry.putInt(COUNT, stack.getCount());
            if (stack.getTag() != null) {
                entry.put(TAG, stack.getTag().copy());
            }
            list.add(entry);
        }
        return list;
    }

    /** Fills the container from a saved list. Anything unreadable is skipped, never guessed at. */
    public static void load(ListTag list, Container container) {
        container.clearContent();
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            ItemStack stack = entry.contains(LEGACY_COUNT) ? readLegacy(entry) : read(entry);
            if (stack.isEmpty()) {
                continue;
            }

            int slot = entry.contains(LEGACY_SLOT) ? entry.getByte(LEGACY_SLOT) & 255 : entry.getInt(SLOT);
            if (slot >= 0 && slot < container.getContainerSize()) {
                container.setItem(slot, stack);
            }
        }
        container.setChanged();
    }

    private static ItemStack read(CompoundTag entry) {
        ResourceLocation id = ResourceLocation.tryParse(entry.getString(ID));
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) {
            // A mod was removed since this was stored. Dropping the record is the only safe choice:
            // inventing a substitute item would quietly change what the player owns.
            LOGGER.warn("Cloud storage: dropping unknown item {}", entry.getString(ID));
            return ItemStack.EMPTY;
        }

        Item item = BuiltInRegistries.ITEM.get(id);
        int count = Math.max(1, entry.getInt(COUNT));
        ItemStack stack = new ItemStack(item, count);
        if (entry.contains(TAG, Tag.TAG_COMPOUND)) {
            stack.setTag(entry.getCompound(TAG).copy());
        }
        return stack;
    }

    /** Reads a stack written by the vanilla container layout, for saves made before this format. */
    private static ItemStack readLegacy(CompoundTag entry) {
        return ItemStack.of(entry);
    }
}
