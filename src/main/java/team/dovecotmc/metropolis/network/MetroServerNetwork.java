package team.dovecotmc.metropolis.network;

import mtr.data.RailwayData;
import mtr.data.Station;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import team.dovecotmc.metropolis.Metropolis;
import team.dovecotmc.metropolis.abstractinterface.util.MALocalizationUtil;
import team.dovecotmc.metropolis.block.entity.BlockEntityFareAdj;
import team.dovecotmc.metropolis.block.entity.BlockEntityTicketVendor;
import team.dovecotmc.metropolis.item.ItemCard;
import team.dovecotmc.metropolis.item.ItemTicket;
import team.dovecotmc.metropolis.item.MetroItems;
import team.dovecotmc.metropolis.menu.CardChargeMenu;
import team.dovecotmc.metropolis.util.MtrFareUtil;
import team.dovecotmc.metropolis.util.MtrStationUtil;

/**
 * @author Arrokoth
 * @project Metropolis
 * @copyright Copyright © 2024 Arrokoth All Rights Reserved.
 */
public class MetroServerNetwork {
    public static final ResourceLocation TICKET_VENDOR_GUI = new ResourceLocation(Metropolis.MOD_ID, "ticket_vendor_gui");
    public static void openTicketVendorScreen(BlockPos pos, ServerPlayer player, ItemStack ticketStack) {
        FriendlyByteBuf packet = PacketByteBufs.create();
        packet.writeBlockPos(pos);
        packet.writeItem(ticketStack);
        ServerPlayNetworking.send(player, TICKET_VENDOR_GUI, packet);
    }

    public static final ResourceLocation TICKET_VENDOR_CHARGE_GUI = new ResourceLocation(Metropolis.MOD_ID, "ticket_vendor_charge_gui");
    public static void openTicketVendorChargeScreen(BlockPos pos, ServerPlayer player, ItemStack ticketStack) {
        FriendlyByteBuf packet = PacketByteBufs.create();
        packet.writeBlockPos(pos);
        packet.writeItem(ticketStack);
        ServerPlayNetworking.send(player, TICKET_VENDOR_CHARGE_GUI, packet);
    }

    public static final ResourceLocation REMOVE_INVENTORY_ITEM = new ResourceLocation(Metropolis.MOD_ID, "remove_item_in_inventory");
    public static void removeInventoryItem(int slot, BlockPos pos, ServerPlayer player) {
        FriendlyByteBuf packet = PacketByteBufs.create();
        packet.writeBlockPos(pos);
        packet.writeInt(slot);
        ServerPlayNetworking.send(player, REMOVE_INVENTORY_ITEM, packet);
    }

    public static final ResourceLocation FARE_ADJ_GUI = new ResourceLocation(Metropolis.MOD_ID, "fare_adj_gui");
    public static void openFareAdjustmentScreen(BlockPos pos, ServerPlayer player) {
        FriendlyByteBuf packet = PacketByteBufs.create();
        packet.writeBlockPos(pos);
        packet.writeItem(ItemStack.EMPTY);
        ServerPlayNetworking.send(player, FARE_ADJ_GUI, packet);
    }

    public static final ResourceLocation MTR_FARE_SYNC = new ResourceLocation(Metropolis.MOD_ID, "mtr_fare_sync");
    public static void sendFareSync(ServerPlayer player) {
        FriendlyByteBuf packet = PacketByteBufs.create();
        MtrFareUtil.writeFareSync(packet, player.getLevel(), player);
        ServerPlayNetworking.send(player, MTR_FARE_SYNC, packet);
    }

    public static final ResourceLocation OPEN_CARD_CHARGE_MENU = new ResourceLocation(Metropolis.MOD_ID, "open_card_charge_menu");
    private static void registerOpenCardChargeMenuReceiver() {
        ServerPlayNetworking.registerGlobalReceiver(OPEN_CARD_CHARGE_MENU, (server, player, handler, buf, responseSender) -> {
            BlockPos pos = buf.readBlockPos();
            int mode = buf.readInt();
            server.execute(() -> {
                sendFareSync(player);
                player.openMenu(new ExtendedScreenHandlerFactory() {
                    @Override
                    public void writeScreenOpeningData(ServerPlayer sp, FriendlyByteBuf out) {
                        out.writeBlockPos(pos);
                        out.writeInt(mode);
                    }

                    @Override
                    public Component getDisplayName() {
                        if (mode == CardChargeMenu.MODE_VENDOR_REFUND) {
                            return MALocalizationUtil.translatableText("gui.metropolis.card_refund.title");
                        } else if (mode == CardChargeMenu.MODE_FARE_ADJ_TICKET) {
                            return MALocalizationUtil.translatableText("gui.metropolis.card_charge.title.fare_adj_ticket");
                        } else if (mode == CardChargeMenu.MODE_FARE_ADJ_IC) {
                            return MALocalizationUtil.translatableText("gui.metropolis.card_charge.title.fare_adj_ic");
                        }
                        return MALocalizationUtil.translatableText("gui.metropolis.card_charge.title.vendor");
                    }

                    @Nullable
                    @Override
                    public AbstractContainerMenu createMenu(int syncId, Inventory inv, Player p) {
                        return new CardChargeMenu(syncId, inv, pos, mode);
                    }
                });
            });
        });
    }

    public static final ResourceLocation CARD_CHARGE_CONFIRM = new ResourceLocation(Metropolis.MOD_ID, "card_charge_confirm");
    public static final ResourceLocation CARD_REFUND_CONFIRM = new ResourceLocation(Metropolis.MOD_ID, "card_refund_confirm");
    public static final ResourceLocation CARD_CHARGE_RESULT = new ResourceLocation(Metropolis.MOD_ID, "card_charge_result");
    private static void registerCardChargeConfirmReceiver() {
        ServerPlayNetworking.registerGlobalReceiver(CARD_CHARGE_CONFIRM, (server, player, handler, buf, responseSender) -> {
            int amount = buf.readInt();
            boolean useEmerald = buf.readableBytes() > 0 && buf.readBoolean();
            server.execute(() -> {
                boolean success = false;
                if (amount > 0 && player.containerMenu instanceof CardChargeMenu menu) {
                    ItemStack stack = menu.getInsertedStack();
                    if (!stack.isEmpty() && CardChargeMenu.isAcceptedItem(stack, menu.mode)) {
                        boolean allowed = !menu.isFareAdjustmentMode() || MtrFareUtil.hasEntryInfo(stack);
                        Level world = player.getLevel();
                        if (allowed && menu.isFareAdjustmentMode() && stack.getItem() instanceof ItemTicket
                                && MtrFareUtil.isCrossCountryFareAdj(world, menu.machinePos, stack.getTag())) {
                            player.displayClientMessage(MALocalizationUtil.translatableText("info.metropolis.cross_border_fare_adj_denied"), true);
                            allowed = false;
                        }
                        boolean paid = false;
                        if (allowed) {
                            if (stack.getItem() instanceof ItemCard) {
                                MtrFareUtil.migrateLegacyCardBalance(world, player, stack);
                                // IC Card top-up MUST use emeralds (1:1) and credit player's MTR balance
                                if (MtrFareUtil.deductEmeralds(player, amount)) {
                                    MtrFareUtil.addPlayerMtrBalance(world, player, amount);
                                    paid = true;
                                }
                            } else if (stack.getItem() instanceof ItemTicket) {
                                // Single-trip ticket adjustment: without Smart Card -> Emeralds only; with Smart Card -> player choice
                                paid = MtrFareUtil.chargeTicketPayment(world, player, amount, useEmerald);
                                if (paid) {
                                    CompoundTag nbt = stack.getOrCreateTag();
                                    nbt.putInt(ItemTicket.BALANCE, nbt.getInt(ItemTicket.BALANCE) + amount);
                                }
                            }
                        }
                        if (paid) {
                            // Leave updated item in slot 0 so CardChargeMenu.removed() dispenses it via pop-out animation when GUI closes
                            menu.broadcastChanges();
                            world.playSound(null, menu.machinePos, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 1f, 1f);
                            sendFareSync(player);
                            success = true;
                        }
                    }
                }
                FriendlyByteBuf out = PacketByteBufs.create();
                out.writeBoolean(success);
                ServerPlayNetworking.send(player, CARD_CHARGE_RESULT, out);
            });
        });
    }

    private static void registerCardRefundConfirmReceiver() {
        ServerPlayNetworking.registerGlobalReceiver(CARD_REFUND_CONFIRM, (server, player, handler, buf, responseSender) -> {
            int target = buf.readInt(); // 0 = MTR balance, 1 = Emeralds
            server.execute(() -> {
                boolean success = false;
                if (player.containerMenu instanceof CardChargeMenu menu && menu.isRefundMode()) {
                    ItemStack stack = menu.getInsertedStack();
                    if (!stack.isEmpty() && !MtrFareUtil.hasEntryInfo(stack)) {
                        int refundAmount = 0;
                        if (stack.getItem() instanceof ItemTicket) {
                            refundAmount = stack.getOrCreateTag().getInt(ItemTicket.BALANCE);
                        } else if (stack.getItem() instanceof ItemCard card && !card.infiniteBalance) {
                            refundAmount = MtrFareUtil.IC_CARD_PRICE;
                        }
                        if (refundAmount > 0) {
                            menu.getCardContainer().removeItemNoUpdate(0);
                            menu.broadcastChanges();
                            Level world = player.getLevel();
                            if (target == 0) {
                                MtrFareUtil.addPlayerMtrBalance(world, player, refundAmount);
                            } else {
                                MtrFareUtil.giveEmeralds(player, refundAmount);
                            }
                            world.playSound(null, menu.machinePos, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 1f, 1f);
                            sendFareSync(player);
                            success = true;
                        }
                    }
                }
                FriendlyByteBuf out = PacketByteBufs.create();
                out.writeBoolean(success);
                ServerPlayNetworking.send(player, CARD_CHARGE_RESULT, out);
            });
        });
    }

    public static final ResourceLocation BUY_IC_CARD_CONFIRM = new ResourceLocation(Metropolis.MOD_ID, "buy_ic_card_confirm");
    public static final ResourceLocation BUY_SINGLE_TICKET_CONFIRM = new ResourceLocation(Metropolis.MOD_ID, "buy_single_ticket_confirm");
    public static final ResourceLocation VENDOR_TX_RESULT = new ResourceLocation(Metropolis.MOD_ID, "vendor_tx_result");

    private static void registerBuyIcCardReceiver() {
        ServerPlayNetworking.registerGlobalReceiver(BUY_IC_CARD_CONFIRM, (server, player, handler, buf, responseSender) -> {
            BlockPos pos = buf.readBlockPos();
            boolean useEmerald = buf.readableBytes() > 0 && buf.readBoolean();
            server.execute(() -> {
                Level world = player.getLevel();
                int price = MtrFareUtil.IC_CARD_PRICE;
                boolean paid = MtrFareUtil.chargeTicketPayment(world, player, price, useEmerald);

                if (paid) {
                    ItemStack card = new ItemStack(MetroItems.ITEM_CARD);
                    world.playSound(null, pos, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 1f, 1f);
                    if (world.getBlockEntity(pos) instanceof BlockEntityTicketVendor blockEntity) {
                        blockEntity.setItem(0, card);
                        CompoundTag beNbt = blockEntity.saveWithoutMetadata();
                        beNbt.putLong(BlockEntityTicketVendor.TICKET_ANIMATION_BEGIN_TIME, world.getGameTime());
                        blockEntity.load(beNbt);
                        blockEntity.setChanged();
                        world.sendBlockUpdated(pos, blockEntity.getBlockState(), blockEntity.getBlockState(), 3);
                        player.connection.send(blockEntity.getUpdatePacket());
                    } else {
                        player.getInventory().placeItemBackInInventory(card);
                    }
                    sendFareSync(player);
                }

                FriendlyByteBuf out = PacketByteBufs.create();
                out.writeBoolean(paid);
                ServerPlayNetworking.send(player, VENDOR_TX_RESULT, out);
            });
        });
    }

    private static void registerBuySingleTicketReceiver() {
        ServerPlayNetworking.registerGlobalReceiver(BUY_SINGLE_TICKET_CONFIRM, (server, player, handler, buf, responseSender) -> {
            BlockPos pos = buf.readBlockPos();
            long destStationId = buf.readLong();
            String destStationName = buf.readUtf(128);
            int clientFare = buf.readInt();
            boolean useEmerald = buf.readableBytes() > 0 && buf.readBoolean();
            server.execute(() -> {
                Level world = player.getLevel();
                Station currentStation = MtrStationUtil.getStationByPos(pos, world);
                Station destStation = null;
                RailwayData railwayData = RailwayData.getInstance(world);
                if (railwayData != null && railwayData.dataCache != null && railwayData.dataCache.stationIdMap != null) {
                    destStation = railwayData.dataCache.stationIdMap.get(destStationId);
                }

                int fare;
                if (currentStation != null && destStation != null) {
                    fare = MtrFareUtil.calculateFareServer(world, currentStation, destStation);
                } else {
                    fare = Math.max(1, clientFare);
                }

                boolean paid = MtrFareUtil.chargeTicketPayment(world, player, fare, useEmerald);
                if (paid) {
                    ItemStack ticket = new ItemStack(MetroItems.ITEM_SINGLE_TRIP_TICKET);
                    CompoundTag nbt = ticket.getOrCreateTag();
                    nbt.putInt(ItemTicket.BALANCE, fare);
                    if (currentStation != null) {
                        nbt.putString(ItemTicket.START_STATION, currentStation.name.split("\\|")[0]);
                    }
                    String cleanDest = (destStation != null ? destStation.name : destStationName).split("\\|")[0];
                    nbt.putString(ItemTicket.END_STATION, cleanDest);
                    world.playSound(null, pos, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 1f, 1f);
                    if (world.getBlockEntity(pos) instanceof BlockEntityTicketVendor blockEntity) {
                        blockEntity.setItem(0, ticket);
                        CompoundTag beNbt = blockEntity.saveWithoutMetadata();
                        beNbt.putLong(BlockEntityTicketVendor.TICKET_ANIMATION_BEGIN_TIME, world.getGameTime());
                        blockEntity.load(beNbt);
                        blockEntity.setChanged();
                        world.sendBlockUpdated(pos, blockEntity.getBlockState(), blockEntity.getBlockState(), 3);
                        player.connection.send(blockEntity.getUpdatePacket());
                    } else {
                        player.getInventory().placeItemBackInInventory(ticket);
                    }
                    sendFareSync(player);
                }

                FriendlyByteBuf out = PacketByteBufs.create();
                out.writeBoolean(paid);
                ServerPlayNetworking.send(player, VENDOR_TX_RESULT, out);
            });
        });
    }

    private static void deductCurrencySafe(ServerPlayer player, Item item, int amount) {
        if (amount <= 0) {
            return;
        }
        if (item == Items.EMERALD) {
            MtrFareUtil.deductEmeralds(player, amount);
            return;
        }
        int remaining = amount;
        for (int i = 0; i < player.getInventory().items.size() && remaining > 0; i++) {
            ItemStack s = player.getInventory().items.get(i);
            if (!s.isEmpty() && s.getItem() == item) {
                int take = Math.min(remaining, s.getCount());
                s.shrink(take);
                remaining -= take;
            }
        }
        player.getInventory().setChanged();
    }

    public static final ResourceLocation TICKET_VENDOR_RESULT = new ResourceLocation(Metropolis.MOD_ID, "ticket_vendor_result");
    private static void registerTicketVendorResultReceiver() {
        ServerPlayNetworking.registerGlobalReceiver(TICKET_VENDOR_RESULT, (server, player, handler, buf, responseSender) -> {
            BlockPos pos = buf.readBlockPos();
            ItemStack stack = buf.readItem();
            int balance = buf.readInt();

            Item item = Metropolis.config.currencyItem;
            server.execute(() -> {
                Level world = player.getLevel();
                if (balance > 0) {
                    if (world != null && MtrFareUtil.getPlayerMtrBalance(world, player) >= balance) {
                        MtrFareUtil.addPlayerMtrBalance(world, player, -balance);
                        sendFareSync(player);
                    } else {
                        deductCurrencySafe(player, item, balance);
                    }
                }
                if (world != null) {
                    world.playSound(null, pos, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 1f, 1f);
                    if (world.getBlockEntity(pos) instanceof BlockEntityTicketVendor blockEntity) {
                        blockEntity.setItem(0, stack);
                        CompoundTag nbt = blockEntity.saveWithoutMetadata();
                        nbt.putLong(BlockEntityTicketVendor.TICKET_ANIMATION_BEGIN_TIME, world.getGameTime());
                        blockEntity.load(nbt);
                        player.connection.send(blockEntity.getUpdatePacket());
                    }
                }
            });
        });
    }

    public static final ResourceLocation TICKET_VENDOR_CLOSE = new ResourceLocation(Metropolis.MOD_ID, "ticket_vendor_close");
    private static void registerTicketVendorCloseReceiver() {
        ServerPlayNetworking.registerGlobalReceiver(TICKET_VENDOR_CLOSE, (server, player, handler, buf, responseSender) -> {
            BlockPos pos = buf.readBlockPos();
            ItemStack stack = buf.readItem();
            int balance = buf.readInt();
            Item item = Metropolis.config.currencyItem;
            server.execute(() -> {
                Level world = player.getLevel();
                if (stack.getItem() == MetroItems.ITEM_EXIT_TICKET && hasEnteredCardOrTicket(player)) {
                    if (world != null) {
                        world.playSound(null, pos, team.dovecotmc.metropolis.util.MtrSoundUtil.TICKET_BARRIER, SoundSource.BLOCKS, 1f, 1f);
                    }
                    player.displayClientMessage(
                            team.dovecotmc.metropolis.abstractinterface.util.MALocalizationUtil
                                    .translatableText("info.metropolis.exit_ticket.blocked_has_entered")
                                    .withStyle(net.minecraft.ChatFormatting.RED),
                            true
                    );
                    return;
                }
                deductCurrencySafe(player, item, balance);
                if (world != null) {
                    world.playSound(null, pos, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 1f, 1f);
                    if (world.getBlockEntity(pos) instanceof BlockEntityTicketVendor blockEntity) {
                        blockEntity.removeItemNoUpdate(1);
                        CompoundTag nbt = blockEntity.saveWithoutMetadata();
                        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                        blockEntity.load(nbt);
                        player.connection.send(blockEntity.getUpdatePacket());
                        MetroServerNetwork.removeInventoryItem(1, pos, player);
                    }
                }
            });
        });
    }

    private static boolean isEnteredTicketOrCard(ItemStack s) {
        if (s == null || s.isEmpty()) return false;
        if (s.getItem() instanceof ItemTicket || s.getItem() instanceof ItemCard) {
            return MtrFareUtil.hasEntryInfo(s);
        }
        if (team.dovecotmc.metropolis.api.BorderApiRegistry.isInternationalTicket(s)) {
            if (s.hasTag()) {
                String st = s.getTag().getString("intl_status");
                if ("CHECKED".equalsIgnoreCase(st) || "USED_PENDING_ENTRY".equalsIgnoreCase(st)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasEnteredCardOrTicket(ServerPlayer player) {
        for (ItemStack s : player.getInventory().items) {
            if (isEnteredTicketOrCard(s)) return true;
        }
        for (ItemStack s : player.getInventory().offhand) {
            if (isEnteredTicketOrCard(s)) return true;
        }
        return team.dovecotmc.metropolis.api.BorderApiRegistry.hasCheckedInternationalTicket(player);
    }

    public static final ResourceLocation FARE_ADJ_CLOSE = new ResourceLocation(Metropolis.MOD_ID, "fare_adj_close");
    private static void registerFareAdjCloseReceiver() {
        ServerPlayNetworking.registerGlobalReceiver(FARE_ADJ_CLOSE, (server, player, handler, buf, responseSender) -> {
            BlockPos pos = buf.readBlockPos();
            ItemStack stack = buf.readItem();
            int balance = buf.readInt();
            boolean useEmerald = buf.readableBytes() <= 0 || buf.readBoolean();
            server.execute(() -> {
                Level world = player.getLevel();
                if (!MtrFareUtil.chargeTicketPayment(world, player, balance, useEmerald)) {
                    return;
                }
                sendFareSync(player);
                if (world != null) {
                    world.playSound(null, pos, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 1f, 1f);
                    if (world.getBlockEntity(pos) instanceof BlockEntityFareAdj blockEntity) {
                        blockEntity.setItem(0, stack);
                        CompoundTag nbt = blockEntity.saveWithoutMetadata();
                        nbt.putLong(BlockEntityTicketVendor.TICKET_ANIMATION_BEGIN_TIME, world.getGameTime());
                        blockEntity.load(nbt);
                        player.connection.send(blockEntity.getUpdatePacket());
                    }
                }
            });
        });
    }

    public static final ResourceLocation GET_CURRENCY_ITEM = new ResourceLocation(Metropolis.MOD_ID, "get_currency_item");
    public static final ResourceLocation GET_CURRENCY_ITEM_RECEIVER = new ResourceLocation(Metropolis.MOD_ID, "get_currency_item_receiver");
    public static void registerCurrencyItemReceiver() {
        ServerPlayNetworking.registerGlobalReceiver(GET_CURRENCY_ITEM, (server, player, handler, buf, responseSender) -> {
            ServerPlayNetworking.send(player, GET_CURRENCY_ITEM_RECEIVER, PacketByteBufs.create().writeItem(new ItemStack(Metropolis.config.currencyItem)));
        });
    }

    public static final ResourceLocation GET_MAX_FARE = new ResourceLocation(Metropolis.MOD_ID, "get_max_fare");
    public static final ResourceLocation GET_MAX_FARE_RECEIVER = new ResourceLocation(Metropolis.MOD_ID, "get_max_fare_receiver");
    public static void registerMaxFareReceiver() {
        ServerPlayNetworking.registerGlobalReceiver(GET_MAX_FARE, (server, player, handler, buf, responseSender) -> {
            ServerPlayNetworking.send(player, GET_MAX_FARE_RECEIVER, PacketByteBufs.copy(PacketByteBufs.create().writeInt(Metropolis.config.maxFare)));
        });
    }

    public static final ResourceLocation C2S_TRAIN_STOP_SIGN_CHANGES = new ResourceLocation(Metropolis.MOD_ID, "c2s_receive_train_stop_sign_changes");
    private static void registerTrainStopSignChangesReceiver() {
        ServerPlayNetworking.registerGlobalReceiver(C2S_TRAIN_STOP_SIGN_CHANGES, (server, player, handler, buf, responseSender) -> {
            int index = buf.readInt();
            BlockPos pos = BlockPos.of(buf.readLong());
            server.execute(() -> {
                if (index < 0 || index > 32) return;
                if (player.blockPosition().distSqr(pos) > 64 * 64) return;
                Level level = player.getLevel();
                net.minecraft.world.level.block.state.BlockState state = level.getBlockState(pos);
                if (state.getBlock() instanceof team.dovecotmc.metropolis.block.BlockTrainStopSign) {
                    if (state.getValue(team.dovecotmc.metropolis.block.BlockTrainStopSign.INDEX) == index) return;
                    boolean consume = !player.isCreative();
                    ItemStack stack = player.getItemInHand(InteractionHand.MAIN_HAND);
                    if (stack.getItem().equals(net.minecraft.world.item.Items.INK_SAC)) {
                        level.setBlockAndUpdate(pos, state.setValue(team.dovecotmc.metropolis.block.BlockTrainStopSign.INDEX, index));
                        if (consume) {
                            stack.shrink(1);
                            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                        }
                    }
                }
            });
        });
    }

    public static void registerAll() {
        registerTicketVendorResultReceiver();
        registerTicketVendorCloseReceiver();
        registerCurrencyItemReceiver();
        registerMaxFareReceiver();
        registerFareAdjCloseReceiver();
        registerOpenCardChargeMenuReceiver();
        registerCardChargeConfirmReceiver();
        registerCardRefundConfirmReceiver();
        registerBuyIcCardReceiver();
        registerBuySingleTicketReceiver();
        registerTrainStopSignChangesReceiver();
        registerBuySpecialTicketReceiver();
    }

    public static final ResourceLocation SPECIAL_TICKET_VENDOR_GUI = new ResourceLocation(Metropolis.MOD_ID, "special_ticket_vendor_gui");
    public static final ResourceLocation BUY_SPECIAL_TICKET_CONFIRM = new ResourceLocation(Metropolis.MOD_ID, "buy_special_ticket_confirm");

    public static void openSpecialTicketVendorScreen(BlockPos pos, ServerPlayer player, team.dovecotmc.metropolis.block.BlockTicketVendor.VendorMode mode) {
        FriendlyByteBuf packet = PacketByteBufs.create();
        packet.writeBlockPos(pos);
        packet.writeInt(mode.id);
        packet.writeUtf(team.dovecotmc.metropolis.api.BorderApiRegistry.currencySymbol(player.getLevel(), pos), 16);

        java.util.Map<Long, String> hints = new java.util.LinkedHashMap<>();
        if (mode == team.dovecotmc.metropolis.block.BlockTicketVendor.VendorMode.AIR_FERRY
                && team.dovecotmc.metropolis.util.EmtrArrivalBridge.isAvailable()) {
            net.minecraft.server.level.ServerLevel sl = player.getLevel();
            Station cur = MtrStationUtil.getStationByPos(pos, sl);
            RailwayData rd = RailwayData.getInstance(sl);
            if (cur != null && rd != null && rd.platforms != null) {
                for (mtr.data.Platform plat : rd.platforms) {
                    if (plat == null) continue;
                    BlockPos pCenter = plat.getMidPos();
                    if (pCenter != null && cur.inArea(pCenter.getX(), pCenter.getZ())) {
                        team.dovecotmc.metropolis.util.EmtrArrivalBridge.ArrivalInfo info =
                                team.dovecotmc.metropolis.util.EmtrArrivalBridge.queryNextArrival(sl, plat.id, 0L);
                        if (info != null) {
                            StringBuilder sb = new StringBuilder();
                            if (info.platformName() != null && !info.platformName().isEmpty()) {
                                sb.append(info.platformName());
                            }
                            if (info.etaSeconds() >= 0L) {
                                if (sb.length() > 0) sb.append(" ");
                                long min = info.etaSeconds() / 60L;
                                long sec = info.etaSeconds() % 60L;
                                sb.append(min > 0 ? (min + "m" + sec + "s") : (sec + "s"));
                            }
                            if (sb.length() > 0) {
                                hints.put(plat.id, sb.toString());
                            }
                        }
                    }
                }
            }
        }
        packet.writeInt(hints.size());
        for (java.util.Map.Entry<Long, String> e : hints.entrySet()) {
            packet.writeLong(e.getKey());
            packet.writeUtf(e.getValue(), 64);
        }
        ServerPlayNetworking.send(player, SPECIAL_TICKET_VENDOR_GUI, packet);
    }

    private static void registerBuySpecialTicketReceiver() {
        ServerPlayNetworking.registerGlobalReceiver(BUY_SPECIAL_TICKET_CONFIRM, (server, player, handler, buf, responseSender) -> {
            BlockPos pos = buf.readBlockPos();
            int ticketKind = buf.readInt();
            long destStationId = buf.readLong();
            String destName = buf.readUtf(128);
            int clientFare = buf.readInt();
            String gateHint = buf.readUtf(64);
            boolean useEmerald = buf.readableBytes() > 0 && buf.readBoolean();
            server.execute(() -> {
                Level world = player.getLevel();
                Station origin = MtrStationUtil.getStationByPos(pos, world);
                int fare = Math.max(1, clientFare);
                boolean paid = MtrFareUtil.chargeTicketPayment(world, player, fare, useEmerald);

                if (paid) {
                    Item ticketItem;
                    if (ticketKind == 1) {
                        ticketItem = MetroItems.ITEM_FLIGHT_TICKET;
                    } else if (ticketKind == 2) {
                        ticketItem = MetroItems.ITEM_FERRY_TICKET;
                    } else {
                        ticketItem = MetroItems.ITEM_CABLE_CAR_TICKET;
                    }
                    ItemStack ticket = new ItemStack(ticketItem);
                    CompoundTag tag = ticket.getOrCreateTag();
                    tag.putInt(ItemTicket.BALANCE, fare);
                    if (origin != null) {
                        tag.putString(ItemTicket.START_STATION, origin.name.split("\\|")[0].trim());
                    }
                    if (!destName.isEmpty()) {
                        tag.putString(ItemTicket.END_STATION, destName);
                    }
                    if (!gateHint.isEmpty()) {
                        tag.putString(ItemTicket.GATE_NAME, gateHint);
                    }
                    if (ticketKind == 4) {
                        tag.putInt(ItemTicket.REMAINING_RIDES, 2);
                    } else if (ticketKind == 5) {
                        tag.putBoolean(ItemTicket.DAY_PASS, true);
                        tag.putLong(ItemTicket.VALID_DAY, world.getDayTime() / 24000L);
                    }
                    world.playSound(null, pos, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 1f, 1f);
                    if (world.getBlockEntity(pos) instanceof BlockEntityTicketVendor be) {
                        be.setItem(0, ticket);
                        CompoundTag beNbt = be.saveWithoutMetadata();
                        beNbt.putLong(BlockEntityTicketVendor.TICKET_ANIMATION_BEGIN_TIME, world.getGameTime());
                        be.load(beNbt);
                        player.connection.send(be.getUpdatePacket());
                    } else {
                        player.getInventory().add(ticket);
                    }
                    sendFareSync(player);
                }

                FriendlyByteBuf out = PacketByteBufs.create();
                out.writeBoolean(paid);
                ServerPlayNetworking.send(player, VENDOR_TX_RESULT, out);
            });
        });
    }
}
