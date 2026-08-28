package team.dovecotmc.metropolis.client.network;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import team.dovecotmc.metropolis.Metropolis;
import team.dovecotmc.metropolis.client.gui.fare_adj.FareAdjData;
import team.dovecotmc.metropolis.client.gui.cloud.CloudScreen;
import team.dovecotmc.metropolis.client.gui.immigration.ImmigrationScreen;
import team.dovecotmc.metropolis.client.gui.immigration.ImmigrationTime;
import team.dovecotmc.metropolis.client.gui.immigration.RegionToolScreen;
import team.dovecotmc.metropolis.region.MetroLang;
import team.dovecotmc.metropolis.client.gui.fare_adj.FareAdjScreenMain;
import team.dovecotmc.metropolis.client.gui.ticket_vendor.TicketVendorData;
import team.dovecotmc.metropolis.client.gui.ticket_vendor.TicketVendorScreen1;
import team.dovecotmc.metropolis.client.gui.ticket_vendor.TicketVendorScreen4;
import net.minecraft.ChatFormatting;
import team.dovecotmc.metropolis.abstractinterface.util.MALocalizationUtil;
import team.dovecotmc.metropolis.network.MetroServerNetwork;

/**
 * @author Arrokoth
 * @project Metropolis
 * @copyright Copyright © 2024 Arrokoth All Rights Reserved.
 */
public class MetroClientNetwork {
    public static void ticketVendorClose(BlockPos pos, ItemStack stack, int balance) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeBlockPos(pos);
        buf.writeItem(stack);
        buf.writeInt(balance);
        ClientPlayNetworking.send(MetroServerNetwork.TICKET_VENDOR_CLOSE, buf);
    }

    public static void ticketVendorResult(BlockPos pos, ItemStack stack, int balance) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeBlockPos(pos);
        buf.writeItem(stack);
        buf.writeInt(balance);
        ClientPlayNetworking.send(MetroServerNetwork.TICKET_VENDOR_RESULT, buf);
    }

    public static void fareAdjClose(BlockPos pos, ItemStack stack, int balance) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeBlockPos(pos);
        buf.writeItem(stack);
        buf.writeInt(balance);
        ClientPlayNetworking.send(MetroServerNetwork.FARE_ADJ_CLOSE, buf);
    }

    private static void registerTicketVendorGuiReceiver() {
        ClientPlayNetworking.registerGlobalReceiver(MetroServerNetwork.TICKET_VENDOR_GUI, (client, handler, buf, responseSender) -> {
            BlockPos pos = buf.readBlockPos();
            ItemStack itemStack = buf.readItem();
            client.execute(() -> client.setScreen(new TicketVendorScreen1(pos, new TicketVendorData(itemStack))));
        });
    }

    private static void registerTicketVendorChargeGuiReceiver() {
        ClientPlayNetworking.registerGlobalReceiver(MetroServerNetwork.TICKET_VENDOR_CHARGE_GUI, (client, handler, buf, responseSender) -> {
            BlockPos pos = buf.readBlockPos();
            ItemStack itemStack = buf.readItem();
            client.execute(() -> client.setScreen(new TicketVendorScreen4(pos, null, new TicketVendorData(itemStack))));
        });
    }

    private static void registerRemoveInventoryItem() {
        ClientPlayNetworking.registerGlobalReceiver(MetroServerNetwork.REMOVE_INVENTORY_ITEM, (client, handler, buf, responseSender) -> {
            BlockPos pos = buf.readBlockPos();
            int slot = buf.readInt();
            client.execute(() -> {
                if (client.level != null) {
                    if (client.level.getBlockEntity(pos) instanceof Container inventory) {
                        inventory.removeItemNoUpdate(slot);
                    }
                }
            });
        });
    }

    private static void registerFareAdjGuiReceiver() {
        ClientPlayNetworking.registerGlobalReceiver(MetroServerNetwork.FARE_ADJ_GUI, (client, handler, buf, responseSender) -> {
            BlockPos pos = buf.readBlockPos();
            ItemStack stack = buf.readItem();
            client.execute(() -> client.setScreen(new FareAdjScreenMain(pos, new FareAdjData(stack))));
        });
    }

    public static Item currencyItem = Items.EMERALD;

    public static void updateCurrencyItem() {
        ClientPlayNetworking.send(MetroServerNetwork.GET_CURRENCY_ITEM, PacketByteBufs.create());
    }

    public static void registerGetCurrencyItemReceiver() {
        ClientPlayNetworking.registerGlobalReceiver(MetroServerNetwork.GET_CURRENCY_ITEM_RECEIVER, (client, handler, buf, responseSender) -> {
            currencyItem = buf.readItem().getItem();
        });
    }


    public static int maxFare = Metropolis.config.maxFare;

    public static void updateMaxFare() {
        ClientPlayNetworking.send(MetroServerNetwork.GET_MAX_FARE, PacketByteBufs.create());
    }

    public static void registerGetMaxFareReceiver() {
        ClientPlayNetworking.registerGlobalReceiver(MetroServerNetwork.GET_MAX_FARE_RECEIVER, (client, handler, buf, responseSender) -> {
            maxFare = buf.readInt();
        });
    }

    public static void sendImmigrationAction(CompoundTag payload) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeNbt(payload);
        ClientPlayNetworking.send(MetroServerNetwork.IMMIGRATION_ACTION, buf);
    }

    private static void registerImmigrationGuiReceiver() {
        ClientPlayNetworking.registerGlobalReceiver(MetroServerNetwork.IMMIGRATION_GUI, (client, handler, buf, responseSender) -> {
            CompoundTag snapshot = buf.readNbt();
            if (snapshot == null) {
                return;
            }
            client.execute(() -> {
                // Re-opening after an action would reset the tab, so refresh the screen in place.
                if (client.screen instanceof ImmigrationScreen screen) {
                    screen.update(snapshot);
                } else {
                    client.setScreen(new ImmigrationScreen(snapshot));
                }
            });
        });
    }

    private static void registerBanNoticeReceiver() {
        ClientPlayNetworking.registerGlobalReceiver(MetroServerNetwork.REGION_BAN_NOTICE, (client, handler, buf, responseSender) -> {
            String region = buf.readUtf();
            String reason = buf.readUtf();
            long start = buf.readLong();
            long expiry = buf.readLong();
            boolean asTitle = buf.readBoolean();

            client.execute(() -> {
                if (client.gui == null) {
                    return;
                }
                // Dates are built here, so they read in the player's own time zone.
                var regionName = ImmigrationTime.regionName(region);
                var reasonText = ImmigrationTime.reason(reason);
                var period = ImmigrationTime.period(start, expiry);

                if (asTitle) {
                    client.gui.setTimes(5, 80, 10);
                    client.gui.setTitle(MALocalizationUtil.translatableText("title.metropolis.region_ban")
                            .withStyle(ChatFormatting.RED));
                    client.gui.setSubtitle(MALocalizationUtil.translatableText("subtitle.metropolis.region_ban",
                            regionName, reasonText, period));
                } else {
                    client.gui.getChat().addMessage(MALocalizationUtil.translatableText(
                            "command.metropolis.region_ban.notify", regionName, reasonText, period)
                            .withStyle(ChatFormatting.RED));
                }
            });
        });
    }

    /** Asks the server to open this player's own cloud storage. */
    public static void requestCloud() {
        ClientPlayNetworking.send(MetroServerNetwork.CLOUD_OPEN, PacketByteBufs.create());
    }

    public static void sendCloudAction(CompoundTag payload) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeNbt(payload);
        ClientPlayNetworking.send(MetroServerNetwork.CLOUD_ACTION, buf);
    }

    private static void registerCloudUpdateReceiver() {
        ClientPlayNetworking.registerGlobalReceiver(MetroServerNetwork.CLOUD_UPDATE, (client, handler, buf, responseSender) -> {
            CompoundTag snapshot = buf.readNbt();
            if (snapshot == null) {
                return;
            }
            // Applied to the open window instead of opening a new one, so the cursor stays put.
            client.execute(() -> {
                if (client.screen instanceof CloudScreen screen) {
                    screen.applyUpdate(snapshot);
                }
            });
        });
    }

    /** Asks the server to write this region onto the region tool in the player's main hand. */
    public static void sendRegionToolRegion(String region) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeUtf(region, 32);
        ClientPlayNetworking.send(MetroServerNetwork.REGION_TOOL_SET, buf);
    }

    private static void registerRegionToolReceiver() {
        ClientPlayNetworking.registerGlobalReceiver(MetroServerNetwork.REGION_TOOL_GUI, (client, handler, buf, responseSender) -> {
            String current = buf.readUtf(32);
            int count = buf.readVarInt();
            java.util.List<String> regions = new java.util.ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                regions.add(buf.readUtf(32));
            }
            client.execute(() -> client.setScreen(new RegionToolScreen(current, regions)));
        });
    }

    private static void registerLangReceiver() {
        ClientPlayNetworking.registerGlobalReceiver(MetroServerNetwork.LANG_SYNC, (client, handler, buf, responseSender) -> {
            CompoundTag tag = buf.readNbt();
            if (tag == null) {
                return;
            }
            // Applied on the client thread so nothing reads the map halfway through a swap.
            client.execute(() -> MetroLang.fromTag(tag));
        });
    }

    public static void registerAll() {
        registerImmigrationGuiReceiver();
        registerCloudUpdateReceiver();
        registerBanNoticeReceiver();
        registerRegionToolReceiver();
        registerLangReceiver();
        registerTicketVendorGuiReceiver();
        registerTicketVendorChargeGuiReceiver();
        registerRemoveInventoryItem();
        registerGetCurrencyItemReceiver();
        registerFareAdjGuiReceiver();
        registerGetMaxFareReceiver();
    }
}
