package team.dovecotmc.metropolis.network;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import team.dovecotmc.metropolis.Metropolis;
import team.dovecotmc.metropolis.cloud.MetroCloud;
import team.dovecotmc.metropolis.item.ItemRegionTool;
import team.dovecotmc.metropolis.region.MetroLang;
import team.dovecotmc.metropolis.region.MetroRegions;

/**
 * The packets behind the region system, the immigration screen and cloud storage.
 *
 * <p>Deliberately does not carry the ticket vendor and fare adjustment packets: on this branch those
 * belong to the MTR content, which upstream keeps in {@code team.dovecotmc.old.metropolis} behind an
 * MTR 4 check. Keeping the two apart is what lets upstream be merged again without a conflict here.
 *
 * @author Arrokoth
 * @project Metropolis
 * @copyright Copyright © 2024 Arrokoth All Rights Reserved.
 */
public class MetroServerNetwork {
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
    }
}
