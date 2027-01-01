package team.dovecotmc.metropolis.client.network;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import team.dovecotmc.metropolis.Metropolis;
import team.dovecotmc.metropolis.abstractinterface.util.MALocalizationUtil;
import team.dovecotmc.metropolis.client.gui.CardChargeScreen;
import team.dovecotmc.metropolis.client.gui.fare_adj.FareAdjData;
import team.dovecotmc.metropolis.client.gui.fare_adj.FareAdjScreenMain;
import team.dovecotmc.metropolis.client.gui.ticket_vendor.TicketVendorData;
import team.dovecotmc.metropolis.client.gui.ticket_vendor.TicketVendorScreen1;
import team.dovecotmc.metropolis.client.gui.ticket_vendor.TicketVendorScreen2;
import team.dovecotmc.metropolis.client.gui.ticket_vendor.TicketVendorScreen4;
import team.dovecotmc.metropolis.client.gui.ticket_vendor.TicketVendorScreenBuyIC;
import team.dovecotmc.metropolis.network.MetroServerNetwork;
import team.dovecotmc.metropolis.util.MtrFareUtil;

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
        fareAdjClose(pos, stack, balance, true);
    }

    public static void fareAdjClose(BlockPos pos, ItemStack stack, int balance, boolean useEmerald) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeBlockPos(pos);
        buf.writeItem(stack);
        buf.writeInt(balance);
        buf.writeBoolean(useEmerald);
        ClientPlayNetworking.send(MetroServerNetwork.FARE_ADJ_CLOSE, buf);
    }

    public static void openCardChargeMenu(BlockPos pos, int mode) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeBlockPos(pos);
        buf.writeInt(mode);
        ClientPlayNetworking.send(MetroServerNetwork.OPEN_CARD_CHARGE_MENU, buf);
    }

    public static void confirmCardCharge(int amount) {
        confirmCardCharge(amount, true);
    }

    public static void confirmCardCharge(int amount, boolean useEmerald) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeInt(amount);
        buf.writeBoolean(useEmerald);
        ClientPlayNetworking.send(MetroServerNetwork.CARD_CHARGE_CONFIRM, buf);
    }

    public static void confirmCardRefund(int target) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeInt(target);
        ClientPlayNetworking.send(MetroServerNetwork.CARD_REFUND_CONFIRM, buf);
    }

    public static void confirmBuyIcCard(BlockPos pos) {
        confirmBuyIcCard(pos, false);
    }

    public static void confirmBuyIcCard(BlockPos pos, boolean useEmerald) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeBlockPos(pos);
        buf.writeBoolean(useEmerald);
        ClientPlayNetworking.send(MetroServerNetwork.BUY_IC_CARD_CONFIRM, buf);
    }

    public static void confirmBuySingleTicket(BlockPos pos, long destStationId, String destStationName, int fare, boolean useEmerald) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeBlockPos(pos);
        buf.writeLong(destStationId);
        buf.writeUtf(destStationName, 128);
        buf.writeInt(fare);
        buf.writeBoolean(useEmerald);
        ClientPlayNetworking.send(MetroServerNetwork.BUY_SINGLE_TICKET_CONFIRM, buf);
    }

    public static void confirmBuySpecialTicket(BlockPos pos, int ticketKind, long destStationId, String destStationName, int fare, String gateHint, boolean useEmerald) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeBlockPos(pos);
        buf.writeInt(ticketKind);
        buf.writeLong(destStationId);
        buf.writeUtf(destStationName == null ? "" : destStationName, 128);
        buf.writeInt(fare);
        buf.writeUtf(gateHint == null ? "" : gateHint, 64);
        buf.writeBoolean(useEmerald);
        ClientPlayNetworking.send(MetroServerNetwork.BUY_SPECIAL_TICKET_CONFIRM, buf);
    }

    private static void registerFareSyncReceiver() {
        ClientPlayNetworking.registerGlobalReceiver(MetroServerNetwork.MTR_FARE_SYNC, (client, handler, buf, responseSender) -> {
            MtrFareUtil.readFareSync(buf);
        });
    }

    private static void registerCardChargeResultReceiver() {
        ClientPlayNetworking.registerGlobalReceiver(MetroServerNetwork.CARD_CHARGE_RESULT, (client, handler, buf, responseSender) -> {
            boolean success = buf.readBoolean();
            client.execute(() -> {
                if (client.screen instanceof CardChargeScreen screen) {
                    screen.onChargeResult(success);
                } else if (success) {
                    client.setScreen(null);
                }
            });
        });
    }

    private static void registerVendorTxResultReceiver() {
        ClientPlayNetworking.registerGlobalReceiver(MetroServerNetwork.VENDOR_TX_RESULT, (client, handler, buf, responseSender) -> {
            boolean success = buf.readBoolean();
            client.execute(() -> {
                if (client.screen instanceof TicketVendorScreenBuyIC screen) {
                    screen.onTxResult(success);
                } else if (client.screen instanceof TicketVendorScreen2 screen) {
                    screen.onTxResult(success);
                } else if (success) {
                    client.setScreen(null);
                }
            });
        });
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

    public static void sendTrainStopSignChanges(int index, BlockPos pos) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeInt(index);
        buf.writeLong(pos.asLong());
        ClientPlayNetworking.send(MetroServerNetwork.C2S_TRAIN_STOP_SIGN_CHANGES, buf);
    }

    public static void registerAll() {
        registerTicketVendorGuiReceiver();
        registerTicketVendorChargeGuiReceiver();
        registerRemoveInventoryItem();
        registerGetCurrencyItemReceiver();
        registerFareAdjGuiReceiver();
        registerSpecialTicketVendorGuiReceiver();
        registerGetMaxFareReceiver();
        registerFareSyncReceiver();
        registerCardChargeResultReceiver();
        registerVendorTxResultReceiver();
    }

    private static void registerSpecialTicketVendorGuiReceiver() {
        ClientPlayNetworking.registerGlobalReceiver(MetroServerNetwork.SPECIAL_TICKET_VENDOR_GUI, (client, handler, buf, responseSender) -> {
            BlockPos pos = buf.readBlockPos();
            int modeId = buf.readInt();
            String currencySymbol = buf.readUtf(16);
            int hintCount = buf.readInt();
            java.util.Map<Long, String> hints = new java.util.LinkedHashMap<>();
            for (int i = 0; i < hintCount; i++) {
                long platId = buf.readLong();
                String hint = buf.readUtf(64);
                hints.put(platId, hint);
            }
            team.dovecotmc.metropolis.block.BlockTicketVendor.VendorMode mode =
                    team.dovecotmc.metropolis.block.BlockTicketVendor.VendorMode.byId(modeId);
            client.execute(() -> client.setScreen(new TicketVendorScreen2(pos, null, new TicketVendorData(ItemStack.EMPTY), mode, currencySymbol, hints)));
        });
    }
}
