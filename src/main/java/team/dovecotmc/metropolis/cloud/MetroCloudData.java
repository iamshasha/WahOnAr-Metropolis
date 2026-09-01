package team.dovecotmc.metropolis.cloud;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Cloud storage: item stacks kept outside the world, per player.
 *
 * <p>Stored in its own save file rather than on the player, so {@code /clear}, death and inventory
 * wipes never touch it. Stacks are written with {@link SimpleContainer#createTag()}, which keeps the
 * full item NBT, so enchantments, custom names and block entity data all survive a round trip.
 *
 * @author AimedOrpheus
 * @project Metropolis
 */
public class MetroCloudData extends SavedData {
    public static final String NAME = "metropolis_cloud";

    /** Slots per tab: the same six rows a large chest shows. */
    public static final int TAB_SIZE = 54;
    /** Tabs per account, one per number key. */
    public static final int MAX_TABS = 9;
    public static final int MAX_TAB_NAME_LENGTH = 24;
    /** Nobody needs to share with the whole server, and the list rides in a packet. */
    public static final int MAX_SHARES = 64;

    private final Map<UUID, Account> accounts = new HashMap<>();

    public static MetroCloudData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(MetroCloudData::load, MetroCloudData::new, NAME);
    }

    public static MetroCloudData load(CompoundTag tag) {
        MetroCloudData data = new MetroCloudData();
        CompoundTag accountsTag = tag.getCompound("accounts");
        for (String key : accountsTag.getAllKeys()) {
            try {
                data.accounts.put(UUID.fromString(key), Account.load(accountsTag.getCompound(key)));
            } catch (IllegalArgumentException e) {
                // A key that is not a UUID cannot belong to anyone; dropping it is the only option.
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        CompoundTag accountsTag = new CompoundTag();
        accounts.forEach((uuid, account) -> accountsTag.put(uuid.toString(), account.save()));
        tag.put("accounts", accountsTag);
        return tag;
    }

    public Account account(UUID uuid) {
        return accounts.computeIfAbsent(uuid, u -> new Account());
    }

    public Map<UUID, Account> allAccounts() {
        return Collections.unmodifiableMap(accounts);
    }

    /** True when the viewer may open the owner's storage: it is theirs, or the owner shared it. */
    public boolean mayAccess(UUID owner, UUID viewer) {
        return owner.equals(viewer) || account(owner).sharedWith.contains(viewer);
    }

    /** Everyone who has shared their storage with this player. */
    public List<UUID> sharedWithMe(UUID viewer) {
        List<UUID> owners = new ArrayList<>();
        accounts.forEach((uuid, account) -> {
            if (!uuid.equals(viewer) && account.sharedWith.contains(viewer)) {
                owners.add(uuid);
            }
        });
        return owners;
    }

    public static class Account {
        public String ownerName = "";
        public boolean autoSort = false;
        public final List<Tab> tabs = new ArrayList<>();
        public final Set<UUID> sharedWith = new LinkedHashSet<>();

        public Account() {
            tabs.add(new Tab("1"));
        }

        /** Always in range: an account keeps at least one tab. */
        public Tab tab(int index) {
            if (tabs.isEmpty()) {
                tabs.add(new Tab("1"));
            }
            return tabs.get(Math.max(0, Math.min(index, tabs.size() - 1)));
        }

        /** @return the new tab, or null when the account is already full. */
        public Tab addTab() {
            if (tabs.size() >= MAX_TABS) {
                return null;
            }
            Tab tab = new Tab(String.valueOf(tabs.size() + 1));
            tabs.add(tab);
            return tab;
        }

        /** @return false when the tab does not exist, still holds items, or is the last one. */
        public boolean removeTab(int index) {
            if (tabs.size() <= 1 || index < 0 || index >= tabs.size()) {
                return false;
            }
            // Deleting a full tab would destroy the items in it, so empty it first.
            if (!tabs.get(index).container.isEmpty()) {
                return false;
            }
            tabs.remove(index);
            return true;
        }

        public static Account load(CompoundTag tag) {
            Account account = new Account();
            account.ownerName = tag.getString("owner_name");
            account.autoSort = tag.getBoolean("auto_sort");

            ListTag tabsTag = tag.getList("tabs", Tag.TAG_COMPOUND);
            if (!tabsTag.isEmpty()) {
                account.tabs.clear();
                for (int i = 0; i < tabsTag.size() && i < MAX_TABS; i++) {
                    account.tabs.add(Tab.load(tabsTag.getCompound(i)));
                }
            }
            if (account.tabs.isEmpty()) {
                account.tabs.add(new Tab("1"));
            }

            ListTag sharesTag = tag.getList("shared_with", Tag.TAG_STRING);
            for (int i = 0; i < sharesTag.size(); i++) {
                try {
                    account.sharedWith.add(UUID.fromString(sharesTag.getString(i)));
                } catch (IllegalArgumentException e) {
                    // Same as above: an unparseable id names nobody.
                }
            }
            return account;
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("owner_name", ownerName);
            tag.putBoolean("auto_sort", autoSort);

            ListTag tabsTag = new ListTag();
            tabs.forEach(tab -> tabsTag.add(tab.save()));
            tag.put("tabs", tabsTag);

            ListTag sharesTag = new ListTag();
            sharedWith.forEach(uuid -> sharesTag.add(StringTag.valueOf(uuid.toString())));
            tag.put("shared_with", sharesTag);
            return tag;
        }
    }

    /** One page of storage. The container is live, so the menu can bind straight to it. */
    public static class Tab {
        public String name;
        public final SimpleContainer container = new SimpleContainer(TAB_SIZE);

        public Tab(String name) {
            this.name = name;
        }

        public static Tab load(CompoundTag tag) {
            Tab tab = new Tab(tag.getString("name"));
            CloudFormat.load(tag.getList(CloudFormat.KEY_ITEMS, Tag.TAG_COMPOUND), tab.container);
            return tab;
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("name", name);
            tag.putInt(CloudFormat.KEY_VERSION, CloudFormat.VERSION);
            tag.put(CloudFormat.KEY_ITEMS, CloudFormat.save(container));
            return tag;
        }
    }
}
