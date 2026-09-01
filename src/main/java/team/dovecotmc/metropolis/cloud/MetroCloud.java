package team.dovecotmc.metropolis.cloud;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import team.dovecotmc.metropolis.Metropolis;
import team.dovecotmc.metropolis.abstractinterface.util.MALocalizationUtil;
import team.dovecotmc.metropolis.network.MetroServerNetwork;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Cloud storage: opening the window, sorting, sharing and the commands behind them.
 *
 * @author AimedOrpheus
 * @project Metropolis
 */
public final class MetroCloud {
    private MetroCloud() {
    }

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                registerCommands(dispatcher));

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            // Keeps the name readable in the share list and the web panel after they log off.
            MetroCloudData data = MetroCloudData.get(server);
            MetroCloudData.Account account = data.account(handler.player.getUUID());
            String name = handler.player.getGameProfile().getName();
            if (!name.equals(account.ownerName)) {
                account.ownerName = name;
                data.setDirty();
            }
        });
    }

    // region Opening

    public static void open(ServerPlayer viewer, UUID owner, int tabIndex) {
        MetroCloudData data = MetroCloudData.get(viewer.server);
        if (!data.mayAccess(owner, viewer.getUUID())) {
            viewer.sendSystemMessage(MALocalizationUtil.translatableText("command.metropolis.cloud.not_shared")
                    .withStyle(ChatFormatting.RED));
            return;
        }

        MetroCloudData.Account account = data.account(owner);
        int index = Math.max(0, Math.min(tabIndex, account.tabs.size() - 1));
        MetroCloudData.Tab tab = account.tab(index);
        List<String> names = new ArrayList<>();
        account.tabs.forEach(t -> names.add(t.name));
        String ownerName = account.ownerName.isEmpty() ? owner.toString().substring(0, 8) : account.ownerName;

        viewer.openMenu(new ExtendedScreenHandlerFactory() {
            @Override
            public void writeScreenOpeningData(ServerPlayer player, FriendlyByteBuf buf) {
                CloudMenu.write(buf, owner, ownerName, index, names, account.autoSort);
            }

            @Override
            public Component getDisplayName() {
                return owner.equals(viewer.getUUID())
                        ? MALocalizationUtil.translatableText("gui.metropolis.cloud.title")
                        : MALocalizationUtil.translatableText("gui.metropolis.cloud.title_of", ownerName);
            }

            @Nullable
            @Override
            public AbstractContainerMenu createMenu(int syncId, Inventory inventory, Player player) {
                return new CloudMenu(syncId, inventory, owner, ownerName, index, names,
                        account.autoSort, tab.container);
            }
        });

        // The share panel lives in the same window, so its lists ride along with the open.
        MetroServerNetwork.sendCloudUpdate(viewer, snapshot(data, owner, index, viewer.getUUID()));
    }

    /** Auto sort runs on close, so it never reshuffles slots out from under a click. */
    public static void onClosed(ServerPlayer player, UUID owner) {
        MetroCloudData data = MetroCloudData.get(player.server);
        MetroCloudData.Account account = data.account(owner);
        if (account.autoSort) {
            account.tabs.forEach(tab -> sort(tab.container));
        }
        data.setDirty();
    }

    // endregion

    // region Sorting

    /**
     * Merges equal stacks and lays them out in a stable order.
     *
     * <p>Items group by namespace first, so everything from one mod ends up together, then by item
     * id, then by the stack's own NBT so two differently enchanted swords keep separate slots.
     */
    public static void sort(Container container) {
        List<ItemStack> stacks = new ArrayList<>();
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (!stack.isEmpty()) {
                stacks.add(stack.copy());
            }
        }

        List<ItemStack> merged = new ArrayList<>();
        for (ItemStack stack : stacks) {
            boolean absorbed = false;
            for (ItemStack target : merged) {
                // Same item and same NBT, so merging cannot silently change what the player owns.
                if (ItemStack.isSameItemSameTags(target, stack) && target.getCount() < target.getMaxStackSize()) {
                    int room = target.getMaxStackSize() - target.getCount();
                    int moved = Math.min(room, stack.getCount());
                    target.grow(moved);
                    stack.shrink(moved);
                    if (stack.isEmpty()) {
                        absorbed = true;
                        break;
                    }
                }
            }
            if (!absorbed && !stack.isEmpty()) {
                merged.add(stack);
            }
        }

        merged.sort(Comparator
                .comparing((ItemStack stack) -> BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace())
                .thenComparing(stack -> BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath())
                .thenComparing(stack -> stack.hasTag() ? String.valueOf(stack.getTag()) : "")
                .thenComparing(Comparator.comparingInt(ItemStack::getCount).reversed()));

        container.clearContent();
        for (int slot = 0; slot < merged.size() && slot < container.getContainerSize(); slot++) {
            container.setItem(slot, merged.get(slot));
        }
        container.setChanged();
    }

    // endregion

    // region Screen actions

    /** One action from the cloud window. Access is checked here, never on the client. */
    public static void handleAction(ServerPlayer player, CompoundTag payload) {
        MetroCloudData data = MetroCloudData.get(player.server);
        String action = payload.getString("action");
        UUID owner = payload.hasUUID("owner") ? payload.getUUID("owner") : player.getUUID();

        if (!data.mayAccess(owner, player.getUUID())) {
            player.sendSystemMessage(MALocalizationUtil.translatableText("command.metropolis.cloud.not_shared")
                    .withStyle(ChatFormatting.RED));
            return;
        }

        MetroCloudData.Account account = data.account(owner);
        int tabIndex = payload.getInt("tab");

        switch (action) {
            // Sharing is always about the viewer's own storage, whoever's window they are looking at.
            case "share", "unshare" -> {
                changeShare(player, data, payload.getString("name"), action.equals("share"));
                tabIndex = currentTab(player, tabIndex);
            }
            case "open_owner" -> {
                UUID target = findOwner(player.server, payload.getString("name"));
                if (target == null) {
                    player.sendSystemMessage(MALocalizationUtil.translatableText(
                            "command.metropolis.cloud.no_such_owner").withStyle(ChatFormatting.RED));
                    return;
                }
                open(player, target, 0);
                return;
            }
            case "open_tab" -> {
                // Nothing to change: the tab index alone is what moved.
            }
            case "sort" -> sort(account.tab(tabIndex).container);
            case "sort_all" -> account.tabs.forEach(tab -> sort(tab.container));
            case "auto_sort" -> {
                account.autoSort = !account.autoSort;
                if (account.autoSort) {
                    account.tabs.forEach(tab -> sort(tab.container));
                }
            }
            case "add_tab" -> {
                if (account.addTab() == null) {
                    player.sendSystemMessage(MALocalizationUtil.translatableText(
                            "command.metropolis.cloud.tabs_full", MetroCloudData.MAX_TABS).withStyle(ChatFormatting.RED));
                }
            }
            case "remove_tab" -> {
                if (!account.removeTab(tabIndex)) {
                    player.sendSystemMessage(MALocalizationUtil.translatableText(
                            "command.metropolis.cloud.tab_not_empty").withStyle(ChatFormatting.RED));
                }
                tabIndex = 0;
            }
            case "rename_tab" -> {
                String name = trimTabName(payload.getString("name"));
                if (!name.isEmpty()) {
                    account.tab(tabIndex).name = name;
                }
            }
            default -> {
                Metropolis.LOGGER.warn("Unknown cloud action from {}: {}", player.getGameProfile().getName(), action);
                return;
            }
        }

        data.setDirty();
        // Every action changes something the window shows, so the open window is refreshed in place.
        refresh(player, owner, tabIndex);
    }

    /**
     * Pushes the new state into the window the player already has open.
     *
     * <p>Reopening the menu would make the server send a close packet first, and the client answers
     * a closed screen by grabbing the mouse again, which warps the cursor to the middle of the
     * screen. Repointing the live menu avoids the whole round trip.
     */
    public static void refresh(ServerPlayer player, UUID owner, int tabIndex) {
        MetroCloudData data = MetroCloudData.get(player.server);
        MetroCloudData.Account account = data.account(owner);
        int index = Math.max(0, Math.min(tabIndex, account.tabs.size() - 1));

        if (!(player.containerMenu instanceof CloudMenu menu) || !menu.owner.equals(owner)) {
            open(player, owner, index);
            return;
        }

        List<String> names = new ArrayList<>();
        account.tabs.forEach(tab -> names.add(tab.name));
        menu.setTab(account.tab(index).container, index, names, account.autoSort);
        menu.broadcastFullState();
        MetroServerNetwork.sendCloudUpdate(player, snapshot(data, owner, index, player.getUUID()));
    }

    /** Everything the cloud window and the share panel draw, other than the item slots. */
    public static CompoundTag snapshot(MetroCloudData data, UUID owner, int tabIndex, UUID viewer) {
        MetroCloudData.Account account = data.account(owner);
        CompoundTag tag = new CompoundTag();
        tag.putUUID("owner", owner);
        tag.putInt("tab", tabIndex);
        tag.putBoolean("auto_sort", account.autoSort);

        ListTag names = new ListTag();
        account.tabs.forEach(tab -> names.add(StringTag.valueOf(tab.name)));
        tag.put("names", names);

        // The share lists are the viewer's own, whoever's storage they happen to be looking at.
        ListTag shares = new ListTag();
        data.account(viewer).sharedWith.forEach(uuid -> shares.add(StringTag.valueOf(nameOf(data, uuid))));
        tag.put("shares", shares);

        ListTag toMe = new ListTag();
        data.sharedWithMe(viewer).forEach(uuid -> toMe.add(StringTag.valueOf(nameOf(data, uuid))));
        tag.put("shared_to_me", toMe);
        return tag;
    }

    /** The tab the player's own window is on, so a share action does not move it. */
    private static int currentTab(ServerPlayer player, int fallback) {
        return player.containerMenu instanceof CloudMenu menu ? menu.tabIndex : fallback;
    }

    /** Share or unshare with one player, looked up by name so an offline player still works. */
    private static void changeShare(ServerPlayer player, MetroCloudData data, String name, boolean share) {
        UUID target = findOwner(player.server, name);
        if (target == null || target.equals(player.getUUID())) {
            player.sendSystemMessage(MALocalizationUtil.translatableText(
                    "command.metropolis.cloud.no_such_player", name).withStyle(ChatFormatting.RED));
            return;
        }

        MetroCloudData.Account account = data.account(player.getUUID());
        if (share && account.sharedWith.size() >= MetroCloudData.MAX_SHARES) {
            player.sendSystemMessage(MALocalizationUtil.translatableText(
                    "command.metropolis.cloud.shares_full", MetroCloudData.MAX_SHARES).withStyle(ChatFormatting.RED));
            return;
        }

        if (!(share ? account.sharedWith.add(target) : account.sharedWith.remove(target))) {
            return;
        }

        ServerPlayer online = player.server.getPlayerList().getPlayer(target);
        if (online != null) {
            online.sendSystemMessage(MALocalizationUtil.translatableText(
                            share ? "command.metropolis.cloud.shared_with_you" : "command.metropolis.cloud.unshared_with_you",
                            player.getGameProfile().getName())
                    .withStyle(ChatFormatting.AQUA));
        }
    }

    public static String trimTabName(String name) {
        String text = name.trim();
        return text.length() <= MetroCloudData.MAX_TAB_NAME_LENGTH
                ? text : text.substring(0, MetroCloudData.MAX_TAB_NAME_LENGTH);
    }

    // endregion

    // region Commands

    private static void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("cloud")
                .executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    open(player, player.getUUID(), 0);
                    return 1;
                })
                .then(Commands.literal("tab")
                        .then(Commands.argument("index", IntegerArgumentType.integer(1, MetroCloudData.MAX_TABS))
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    open(player, player.getUUID(), IntegerArgumentType.getInteger(ctx, "index") - 1);
                                    return 1;
                                })))
                .then(Commands.literal("sort")
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            MetroCloudData data = MetroCloudData.get(player.server);
                            data.account(player.getUUID()).tabs.forEach(tab -> sort(tab.container));
                            data.setDirty();
                            ctx.getSource().sendSuccess(() -> 
                                    MALocalizationUtil.translatableText("command.metropolis.cloud.sorted"), false);
                            return 1;
                        }))
                .then(Commands.literal("share")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(ctx -> changeShare(ctx.getSource(),
                                        EntityArgument.getPlayers(ctx, "targets"), true))))
                .then(Commands.literal("unshare")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(ctx -> changeShare(ctx.getSource(),
                                        EntityArgument.getPlayers(ctx, "targets"), false))))
                .then(Commands.literal("shares")
                        .executes(ctx -> listShares(ctx.getSource())))
                .then(Commands.literal("open")
                        .then(Commands.argument("owner", StringArgumentType.word())
                                .suggests((ctx, builder) -> {
                                    ServerPlayer player = ctx.getSource().getPlayer();
                                    if (player == null) {
                                        return builder.buildFuture();
                                    }
                                    MetroCloudData data = MetroCloudData.get(ctx.getSource().getServer());
                                    List<String> names = new ArrayList<>();
                                    data.sharedWithMe(player.getUUID()).forEach(uuid ->
                                            names.add(data.account(uuid).ownerName));
                                    return SharedSuggestionProvider.suggest(names, builder);
                                })
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    UUID owner = findOwner(ctx.getSource().getServer(),
                                            StringArgumentType.getString(ctx, "owner"));
                                    if (owner == null) {
                                        ctx.getSource().sendFailure(MALocalizationUtil.translatableText(
                                                "command.metropolis.cloud.no_such_owner"));
                                        return 0;
                                    }
                                    open(player, owner, 0);
                                    return 1;
                                }))));
    }

    private static int changeShare(CommandSourceStack source, java.util.Collection<ServerPlayer> targets, boolean share)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer owner = source.getPlayerOrException();
        MetroCloudData data = MetroCloudData.get(source.getServer());
        MetroCloudData.Account account = data.account(owner.getUUID());

        int changed = 0;
        for (ServerPlayer target : targets) {
            if (target.getUUID().equals(owner.getUUID())) {
                continue;
            }
            boolean ok;
            if (share) {
                if (account.sharedWith.size() >= MetroCloudData.MAX_SHARES) {
                    source.sendFailure(MALocalizationUtil.translatableText(
                            "command.metropolis.cloud.shares_full", MetroCloudData.MAX_SHARES));
                    break;
                }
                ok = account.sharedWith.add(target.getUUID());
            } else {
                ok = account.sharedWith.remove(target.getUUID());
            }
            if (ok) {
                changed++;
                target.sendSystemMessage(MALocalizationUtil.translatableText(
                                share ? "command.metropolis.cloud.shared_with_you" : "command.metropolis.cloud.unshared_with_you",
                                owner.getGameProfile().getName())
                        .withStyle(ChatFormatting.AQUA));
            }
        }

        data.setDirty();
        int finalChanged = changed;
        source.sendSuccess(() -> MALocalizationUtil.translatableText(
                share ? "command.metropolis.cloud.share_success" : "command.metropolis.cloud.unshare_success",
                finalChanged), false);
        return changed;
    }

    private static int listShares(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        MetroCloudData data = MetroCloudData.get(source.getServer());
        MetroCloudData.Account account = data.account(player.getUUID());

        source.sendSuccess(() -> MALocalizationUtil.translatableText("command.metropolis.cloud.shares_header",
                account.sharedWith.size()).withStyle(ChatFormatting.GOLD), false);
        account.sharedWith.forEach(uuid -> source.sendSuccess(() -> MALocalizationUtil.translatableText(
                "command.metropolis.cloud.shares_line", nameOf(data, uuid)), false));

        List<UUID> owners = data.sharedWithMe(player.getUUID());
        source.sendSuccess(() -> MALocalizationUtil.translatableText("command.metropolis.cloud.shared_to_me_header",
                owners.size()).withStyle(ChatFormatting.GOLD), false);
        owners.forEach(uuid -> source.sendSuccess(() -> MALocalizationUtil.translatableText(
                "command.metropolis.cloud.shares_line", nameOf(data, uuid)), false));
        return account.sharedWith.size();
    }

    private static String nameOf(MetroCloudData data, UUID uuid) {
        String name = data.account(uuid).ownerName;
        return name.isEmpty() ? uuid.toString() : name;
    }

    /** Matches a share by the remembered name, so an offline owner can still be opened. */
    @Nullable
    public static UUID findOwner(MinecraftServer server, String name) {
        ServerPlayer online = server.getPlayerList().getPlayerByName(name);
        if (online != null) {
            return online.getUUID();
        }
        MetroCloudData data = MetroCloudData.get(server);
        for (java.util.Map.Entry<UUID, MetroCloudData.Account> entry : data.allAccounts().entrySet()) {
            if (entry.getValue().ownerName.equalsIgnoreCase(name)) {
                return entry.getKey();
            }
        }
        return null;
    }

    // endregion

    /** A plain text listing of one account, for the web panel's download button. */
    public static String export(MetroCloudData data, UUID owner) {
        MetroCloudData.Account account = data.account(owner);
        StringBuilder text = new StringBuilder();
        text.append("# Metropolis cloud storage\n");
        text.append("# owner: ").append(nameOf(data, owner)).append(" (").append(owner).append(")\n");

        for (MetroCloudData.Tab tab : account.tabs) {
            text.append("\n[").append(tab.name).append("]\n");
            for (int slot = 0; slot < tab.container.getContainerSize(); slot++) {
                ItemStack stack = tab.container.getItem(slot);
                if (stack.isEmpty()) {
                    continue;
                }
                text.append(String.format(Locale.ROOT, "%2d  %4d x %s", slot, stack.getCount(),
                        BuiltInRegistries.ITEM.getKey(stack.getItem())));
                if (stack.hasTag()) {
                    // The full NBT goes out too, so the file is a real record and not just a count.
                    text.append("  ").append(stack.getTag());
                }
                text.append('\n');
            }
        }
        return text.toString();
    }
}
