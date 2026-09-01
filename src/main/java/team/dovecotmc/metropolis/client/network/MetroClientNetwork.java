package team.dovecotmc.metropolis.client.network;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import team.dovecotmc.metropolis.abstractinterface.util.MALocalizationUtil;
import team.dovecotmc.metropolis.client.gui.cloud.CloudScreen;
import team.dovecotmc.metropolis.client.gui.immigration.ImmigrationScreen;
import team.dovecotmc.metropolis.client.gui.immigration.ImmigrationTime;
import team.dovecotmc.metropolis.client.gui.immigration.RegionToolScreen;
import team.dovecotmc.metropolis.network.MetroServerNetwork;
import team.dovecotmc.metropolis.region.MetroLang;

/**
 * Client side of the region system, the immigration screen and cloud storage.
 *
 * <p>The ticket vendor and fare adjustment packets are not here: on this branch they belong to the
 * MTR content in {@code team.dovecotmc.old.metropolis}.
 *
 * @author Arrokoth
 * @project Metropolis
 * @copyright Copyright © 2024 Arrokoth All Rights Reserved.
 */
public class MetroClientNetwork {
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
    }
}
