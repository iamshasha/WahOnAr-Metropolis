package team.dovecotmc.metropolis.network;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.Container;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import mtr.data.Station;
import team.dovecotmc.metropolis.abstractinterface.util.MALocalizationUtil;
import team.dovecotmc.metropolis.fare.MtrFare;
import team.dovecotmc.metropolis.fare.VendorRequest;
import team.dovecotmc.metropolis.item.ItemTicket;
import team.dovecotmc.metropolis.item.MetroItems;
import team.dovecotmc.metropolis.util.MtrStationUtil;

import java.util.Set;
import team.dovecotmc.metropolis.Metropolis;
import team.dovecotmc.metropolis.block.entity.BlockEntityFareAdj;
import team.dovecotmc.metropolis.block.entity.BlockEntityTicketVendor;
import team.dovecotmc.metropolis.cloud.MetroCloud;
import team.dovecotmc.metropolis.item.ItemRegionTool;
import team.dovecotmc.metropolis.region.MetroLang;
import team.dovecotmc.metropolis.region.MetroRegions;

/**
 * @author Arrokoth
 * @project Metropolis
 * @copyright Copyright © 2024 Arrokoth All Rights Reserved.
 */
public class MetroServerNetwork {
    public static final ResourceLocation TICKET_VENDOR_GUI = new ResourceLocation(Metropolis.MOD_ID, "ticket_vendor_gui");
    /**
     * Opens the ticket vendor with everything it shows priced by the server: the player's MTR balance, the exchange
     * rate, and the fare to every station from the one the vendor stands in.
     *
     * @param charge open straight on the top-up page
     */
    public static void openTicketVendorScreen(BlockPos pos, ServerPlayer player, boolean charge) {
        Level world = player.getLevel();
        FriendlyByteBuf packet = PacketByteBufs.create();
        packet.writeBlockPos(pos);
        packet.writeBoolean(charge);
        writeMoney(packet, world, player);

        Station here = MtrStationUtil.getStationByPos(pos, world);
        Set<Station> stations = here == null ? Set.of() : MtrStationUtil.getStations(world);
        packet.writeVarInt(stations.size());
        for (Station station : stations) {
            packet.writeLong(station.id);
            packet.writeVarInt(MtrFare.fare(world, here, station));
        }
        ServerPlayNetworking.send(player, TICKET_VENDOR_GUI, packet);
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
        writeMoney(packet, player.getLevel(), player);
        ServerPlayNetworking.send(player, FARE_ADJ_GUI, packet);
    }

    /** Balance, exchange rate, currency item and exit ticket price, in that order. */
    private static void writeMoney(FriendlyByteBuf packet, Level world, ServerPlayer player) {
        packet.writeVarInt(MtrFare.getBalance(world, player));
        packet.writeVarInt(MtrFare.balancePerCurrencyItem());
        packet.writeItem(new ItemStack(Metropolis.config.currencyItem));
        packet.writeVarInt(Math.max(0, Metropolis.config.maxFare));
    }

    public static final ResourceLocation VENDOR_REQUEST = new ResourceLocation(Metropolis.MOD_ID, "vendor_request");
    private static void registerVendorRequestReceiver() {
        ServerPlayNetworking.registerGlobalReceiver(VENDOR_REQUEST, (server, player, handler, buf, responseSender) -> {
            BlockPos pos = buf.readBlockPos();
            VendorRequest request = VendorRequest.byId(buf.readVarInt());
            int value = buf.readVarInt();
            long stationId = buf.readLong();
            if (request != null) {
                server.execute(() -> handleVendorRequest(player, pos, request, value, stationId));
            }
        });
    }

    private static void handleVendorRequest(ServerPlayer player, BlockPos pos, VendorRequest request, int value, long stationId) {
        Level world = player.getLevel();
        if (player.distanceToSqr(Vec3.atCenterOf(pos)) > 64) {
            return;
        }
        BlockEntity blockEntity = world.getBlockEntity(pos);
        boolean fromVendor = blockEntity instanceof BlockEntityTicketVendor;
        if (request == VendorRequest.EXIT_TICKET ? !(blockEntity instanceof BlockEntityFareAdj) : !fromVendor) {
            return;
        }

        switch (request) {
            case SINGLE_TRIP_VALUE -> {
                if (value < 1 || value > Math.max(1, Metropolis.config.maxFare)) {
                    return;
                }
                ItemStack ticket = new ItemStack(MetroItems.ITEM_SINGLE_TRIP_TICKET);
                MtrFare.setTicketValue(ticket.getOrCreateTag(), value);
                if (payFromBalance(player, world, value)) {
                    deliver(player, world, pos, (Container) blockEntity, ticket);
                }
            }
            case SINGLE_TRIP_TO -> {
                Station from = MtrStationUtil.getStationByPos(pos, world);
                Station to = MtrStationUtil.getStations(world).stream().filter(station -> station.id == stationId).findFirst().orElse(null);
                if (from == null || to == null) {
                    return;
                }
                int fare = MtrFare.fare(world, from, to);
                ItemStack ticket = new ItemStack(MetroItems.ITEM_SINGLE_TRIP_TICKET);
                CompoundTag nbt = ticket.getOrCreateTag();
                MtrFare.setTicketValue(nbt, fare);
                nbt.putString(ItemTicket.START_STATION, from.name.split("\\|")[0]);
                nbt.putString(ItemTicket.END_STATION, to.name.split("\\|")[0]);
                if (payFromBalance(player, world, fare)) {
                    deliver(player, world, pos, (Container) blockEntity, ticket);
                }
            }
            case IC_CARD, TOP_UP -> {
                if (value < (request == VendorRequest.TOP_UP ? 1 : 0)) {
                    return;
                }
                if (!MtrFare.takeCurrency(player, value)) {
                    player.displayClientMessage(MALocalizationUtil.translatableText("info.metropolis.not_enough_currency"), true);
                    return;
                }
                MtrFare.addBalance(world, player, value * MtrFare.balancePerCurrencyItem());
                player.displayClientMessage(MALocalizationUtil.translatableText("info.metropolis.balance_topped_up", value * MtrFare.balancePerCurrencyItem(), MtrFare.getBalance(world, player)), true);
                if (request == VendorRequest.IC_CARD) {
                    deliver(player, world, pos, (Container) blockEntity, new ItemStack(MetroItems.ITEM_CARD));
                } else {
                    world.playSound(null, pos, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 1f, 1f);
                }
            }
            case EXIT_TICKET -> {
                if (payFromBalance(player, world, Math.max(0, Metropolis.config.maxFare))) {
                    deliver(player, world, pos, (Container) blockEntity, new ItemStack(MetroItems.ITEM_EXIT_TICKET));
                }
            }
        }
    }

    private static boolean payFromBalance(ServerPlayer player, Level world, int price) {
        if (MtrFare.spend(world, player, price)) {
            return true;
        }
        player.displayClientMessage(MALocalizationUtil.translatableText("info.metropolis.not_enough_mtr_balance", price, MtrFare.getBalance(world, player)), true);
        return false;
    }

    /** Puts what was bought in the machine's tray for the player to collect, handing back anything left there first. */
    private static void deliver(ServerPlayer player, Level world, BlockPos pos, Container machine, ItemStack stack) {
        ItemStack waiting = machine.getItem(0);
        if (!waiting.isEmpty()) {
            player.getInventory().placeItemBackInInventory(waiting);
        }
        machine.setItem(0, stack);
        world.playSound(null, pos, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 1f, 1f);
        if (machine instanceof BlockEntity blockEntity) {
            CompoundTag nbt = blockEntity.saveWithoutMetadata();
            nbt.putLong(BlockEntityTicketVendor.TICKET_ANIMATION_BEGIN_TIME, world.getGameTime());
            blockEntity.load(nbt);
            blockEntity.setChanged();
            ClientboundBlockEntityDataPacket update = ClientboundBlockEntityDataPacket.create(blockEntity);
            player.connection.send(update);
        }
    }

    public static final ResourceLocation IMMIGRATION_GUI = new ResourceLocation(Metropolis.MOD_ID, "immigration_gui");
    public static void openImmigrationScreen(ServerPlayer player, CompoundTag snapshot) {
        FriendlyByteBuf packet = PacketByteBufs.create();
        packet.writeNbt(snapshot);
        ServerPlayNetworking.send(player, IMMIGRATION_GUI, packet);
    }

    public static final ResourceLocation REGION_BAN_NOTICE = new ResourceLocation(Metropolis.MOD_ID, "region_ban_notice");
    /**
     * Sends a ban notice as raw data rather than finished text: the timestamps stay epoch
     * milliseconds so the client can print them in its own time zone.
     *
     * @param asTitle true for the bounce title and subtitle, false for a chat line.
     */
    public static void sendBanNotice(ServerPlayer player, String region, String reason, long start, long expiry, boolean asTitle) {
        FriendlyByteBuf packet = PacketByteBufs.create();
        packet.writeUtf(region);
        packet.writeUtf(reason);
        packet.writeLong(start);
        packet.writeLong(expiry);
        packet.writeBoolean(asTitle);
        ServerPlayNetworking.send(player, REGION_BAN_NOTICE, packet);
    }

    public static final ResourceLocation IMMIGRATION_ACTION = new ResourceLocation(Metropolis.MOD_ID, "immigration_action");
    private static void registerImmigrationActionReceiver() {
        ServerPlayNetworking.registerGlobalReceiver(IMMIGRATION_ACTION, (server, player, handler, buf, responseSender) -> {
            CompoundTag payload = buf.readNbt();
            if (payload == null) {
                return;
            }
            server.execute(() -> MetroRegions.handleScreenAction(player, payload));
        });
    }

    public static final ResourceLocation REGION_TOOL_GUI = new ResourceLocation(Metropolis.MOD_ID, "region_tool_gui");
    /** Hands the picker the regions the server knows about, so the client never guesses the list. */
    public static void openRegionToolScreen(ServerPlayer player, String current, java.util.Collection<String> regions) {
        FriendlyByteBuf packet = PacketByteBufs.create();
        packet.writeUtf(current);
        packet.writeVarInt(regions.size());
        regions.forEach(packet::writeUtf);
        ServerPlayNetworking.send(player, REGION_TOOL_GUI, packet);
    }

    public static final ResourceLocation REGION_TOOL_SET = new ResourceLocation(Metropolis.MOD_ID, "region_tool_set");
    private static void registerRegionToolReceiver() {
        ServerPlayNetworking.registerGlobalReceiver(REGION_TOOL_SET, (server, player, handler, buf, responseSender) -> {
            String region = buf.readUtf(32);
            server.execute(() -> {
                // The client only asks; the server decides whether this player may hold a stamped tool.
                if (!player.hasPermissions(4)) {
                    return;
                }
                String normalised = MetroRegions.normalise(region);
                if (!normalised.isEmpty() && !MetroRegions.isValidRegion(normalised)) {
                    return;
                }
                ItemStack stack = player.getItemInHand(InteractionHand.MAIN_HAND);
                if (stack.getItem() instanceof ItemRegionTool) {
                    ItemRegionTool.setRegion(stack, normalised);
                }
            });
        });
    }

    public static final ResourceLocation LANG_SYNC = new ResourceLocation(Metropolis.MOD_ID, "lang_sync");
    /** Pushes the administrator's translation overrides so the client renders the same text. */
    public static void sendLang(ServerPlayer player) {
        FriendlyByteBuf packet = PacketByteBufs.create();
        packet.writeNbt(MetroLang.toTag());
        ServerPlayNetworking.send(player, LANG_SYNC, packet);
    }

    public static final ResourceLocation CLOUD_OPEN = new ResourceLocation(Metropolis.MOD_ID, "cloud_open");
    private static void registerCloudOpenReceiver() {
        ServerPlayNetworking.registerGlobalReceiver(CLOUD_OPEN, (server, player, handler, buf, responseSender) ->
                server.execute(() -> MetroCloud.open(player, player.getUUID(), 0)));
    }

    public static final ResourceLocation CLOUD_UPDATE = new ResourceLocation(Metropolis.MOD_ID, "cloud_update");
    /** Refreshes the open cloud window in place, so no screen is torn down and rebuilt. */
    public static void sendCloudUpdate(ServerPlayer player, CompoundTag snapshot) {
        FriendlyByteBuf packet = PacketByteBufs.create();
        packet.writeNbt(snapshot);
        ServerPlayNetworking.send(player, CLOUD_UPDATE, packet);
    }

    public static final ResourceLocation CLOUD_ACTION = new ResourceLocation(Metropolis.MOD_ID, "cloud_action");
    private static void registerCloudActionReceiver() {
        ServerPlayNetworking.registerGlobalReceiver(CLOUD_ACTION, (server, player, handler, buf, responseSender) -> {
            CompoundTag payload = buf.readNbt();
            if (payload == null) {
                return;
            }
            server.execute(() -> MetroCloud.handleAction(player, payload));
        });
    }

    public static void registerAll() {
        registerImmigrationActionReceiver();
        registerRegionToolReceiver();
        registerCloudOpenReceiver();
        registerCloudActionReceiver();
        registerVendorRequestReceiver();
    }
}
