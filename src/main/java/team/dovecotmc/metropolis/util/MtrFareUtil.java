package team.dovecotmc.metropolis.util;

import com.google.gson.JsonObject;
import mtr.data.RailwayData;
import mtr.data.Station;
import mtr.data.TicketSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Score;
import net.minecraft.world.scores.Scoreboard;
import org.jetbrains.annotations.Nullable;
import team.dovecotmc.metropolis.abstractinterface.util.MALocalizationUtil;
import team.dovecotmc.metropolis.item.ItemCard;
import team.dovecotmc.metropolis.item.ItemTicket;

import java.lang.reflect.Method;
import java.util.List;
import java.util.function.IntSupplier;

/**
 * Integrates Metropolis tickets, IC cards, gates, and machines with EMTR / MTR's
 * balance scoreboard and configured fare system (zone-based or EMTR distance-based).
 * Uses reflection for EMTR 3.3.1-only classes so the mod compiles cleanly against MTR 3.2.2.
 */
public final class MtrFareUtil {
    public static final int IC_CARD_PRICE = 50;
    public static final int DEFAULT_BASE_FARE = 2;
    public static final int DEFAULT_ZONE_FARE = 1;
    public static final String TRANSFER_RECORDS = "transfer_records";
    public static final String TRANSFER_STATION = "station";
    public static final String TRANSFER_COUNT = "count";

    // Synced client-side snapshot of player's MTR balance and EMTR fare settings
    public static volatile int clientMtrBalance = 0;
    public static volatile IntSupplier clientBalanceSupplier = () -> clientMtrBalance;
    public static volatile boolean clientDistanceFares = false;
    public static volatile boolean clientStraightLineFares = false;
    public static volatile double clientFareBase = 2.0;
    public static volatile double clientFarePerKm = 0.0;
    public static volatile int clientFareMax = 0;

    // Reflection caches for EMTR 3.3.1 APIs
    private static boolean reflectionInitialized = false;
    private static Method serverConfigDistanceFares = null;
    private static Method serverConfigStraightLineFares = null;
    private static Method serverConfigFareForDistance = null;
    private static Method serverConfigDistanceFare = null;
    private static Method serverConfigToJson = null;
    private static Method ticketSystemFareRoute = null;

    private MtrFareUtil() {
    }

    private static synchronized void initReflection() {
        if (reflectionInitialized) {
            return;
        }
        reflectionInitialized = true;
        try {
            Class<?> serverConfigClass = Class.forName("mtr.data.ServerConfig");
            serverConfigDistanceFares = serverConfigClass.getMethod("distanceFares");
            serverConfigStraightLineFares = serverConfigClass.getMethod("straightLineFares");
            serverConfigFareForDistance = serverConfigClass.getMethod("fareForDistance", double.class);
            try {
                serverConfigDistanceFare = serverConfigClass.getMethod("distanceFare", double.class, double.class, double.class, int.class);
            } catch (Throwable ignored) {
            }
            try {
                serverConfigToJson = serverConfigClass.getMethod("toJson");
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
            // Running on vanilla MTR 3.2.2 without EMTR ServerConfig
        }

        try {
            ticketSystemFareRoute = TicketSystem.class.getDeclaredMethod("fareRoute", RailwayData.class, int.class, int.class, Station.class);
            ticketSystemFareRoute.setAccessible(true);
        } catch (Throwable ignored) {
        }
    }

    // ==================== MTR Balance Helpers ====================

    public static int getDisplayMtrBalance() {
        try {
            return clientBalanceSupplier.getAsInt();
        } catch (Throwable ignored) {
            return clientMtrBalance;
        }
    }

    public static int getPlayerMtrBalance(@Nullable Level world, @Nullable Player player) {
        if (world == null || player == null) {
            return clientMtrBalance;
        }
        if (world.isClientSide()) {
            Scoreboard scoreboard = world.getScoreboard();
            Objective obj = scoreboard.getObjective(TicketSystem.BALANCE_OBJECTIVE);
            if (obj != null && scoreboard.hasPlayerScore(player.getScoreboardName(), obj)) {
                return scoreboard.getOrCreatePlayerScore(player.getScoreboardName(), obj).getScore();
            }
            return clientMtrBalance;
        }
        TicketSystem.addObjectivesIfMissing(world);
        return TicketSystem.getPlayerScore(world, player, TicketSystem.BALANCE_OBJECTIVE).getScore();
    }

    public static int addPlayerMtrBalance(Level world, Player player, int delta) {
        TicketSystem.addObjectivesIfMissing(world);
        Score score = TicketSystem.getPlayerScore(world, player, TicketSystem.BALANCE_OBJECTIVE);
        score.add(delta);
        return score.getScore();
    }

    // ==================== Fare Config Sync ====================

    public static boolean isServerDistanceFares() {
        initReflection();
        if (serverConfigDistanceFares != null) {
            try {
                return (Boolean) serverConfigDistanceFares.invoke(null);
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    public static boolean isServerStraightLineFares() {
        initReflection();
        if (serverConfigStraightLineFares != null) {
            try {
                return (Boolean) serverConfigStraightLineFares.invoke(null);
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    public static void writeFareSync(FriendlyByteBuf buf, Level world, Player player) {
        initReflection();
        int balance = getPlayerMtrBalance(world, player);
        boolean distanceFares = isServerDistanceFares();
        boolean straightLine = isServerStraightLineFares();
        double fareBase = DEFAULT_BASE_FARE;
        double farePerKm = 0.0;
        int fareMax = 0;

        if (serverConfigToJson != null) {
            try {
                Object obj = serverConfigToJson.invoke(null);
                if (obj instanceof JsonObject json) {
                    if (json.has("fare_base")) fareBase = json.get("fare_base").getAsDouble();
                    if (json.has("fare_per_km")) farePerKm = json.get("fare_per_km").getAsDouble();
                    if (json.has("fare_max")) fareMax = json.get("fare_max").getAsInt();
                }
            } catch (Throwable ignored) {
            }
        }

        buf.writeInt(balance);
        buf.writeBoolean(distanceFares);
        buf.writeBoolean(straightLine);
        buf.writeDouble(fareBase);
        buf.writeDouble(farePerKm);
        buf.writeInt(fareMax);
    }

    public static void readFareSync(FriendlyByteBuf buf) {
        clientMtrBalance = buf.readInt();
        clientDistanceFares = buf.readBoolean();
        clientStraightLineFares = buf.readBoolean();
        clientFareBase = buf.readDouble();
        clientFarePerKm = buf.readDouble();
        clientFareMax = buf.readInt();
    }

    // ==================== EMTR Fare Calculation ====================

    /**
     * Authoritative server-side fare calculation from an entered ticket/card NBT to an exit station.
     */
    public static int calculateFareServer(Level world, CompoundTag entryNbt, Station exitStation) {
        int entryZone = entryNbt.getInt(ItemTicket.ENTERED_ZONE);
        boolean hasCoords = entryNbt.contains(ItemTicket.ENTERED_X) && entryNbt.contains(ItemTicket.ENTERED_Z);
        int entryX = hasCoords ? entryNbt.getInt(ItemTicket.ENTERED_X) : exitStation.getCenter().getX();
        int entryZ = hasCoords ? entryNbt.getInt(ItemTicket.ENTERED_Z) : exitStation.getCenter().getZ();
        return calculateFareServer(world, entryZone, entryX, entryZ, exitStation);
    }

    /**
     * Authoritative server-side fare calculation between two stations.
     */
    public static int calculateFareServer(Level world, Station fromStation, Station toStation) {
        BlockPos fromCenter = fromStation.getCenter();
        return calculateFareServer(world, fromStation.zone, fromCenter.getX(), fromCenter.getZ(), toStation);
    }

    public static int calculateFareServer(Level world, int entryZone, int entryX, int entryZ, Station exitStation) {
        initReflection();
        if (isServerDistanceFares() && serverConfigFareForDistance != null) {
            try {
                BlockPos exitCenter = exitStation.getCenter();
                double distance;
                if (isServerStraightLineFares()) {
                    distance = Math.hypot(exitCenter.getX() - entryX, exitCenter.getZ() - entryZ);
                } else {
                    distance = -1.0;
                    if (ticketSystemFareRoute != null) {
                        RailwayData railwayData = RailwayData.getInstance(world);
                        if (railwayData != null) {
                            Object result = ticketSystemFareRoute.invoke(null, railwayData, entryX, entryZ, exitStation);
                            if (result instanceof Double d && d >= 0.0) {
                                distance = d;
                            }
                        }
                    }
                    if (distance < 0.0) {
                        distance = Math.hypot(exitCenter.getX() - entryX, exitCenter.getZ() - entryZ);
                    }
                }
                Object fareObj = serverConfigFareForDistance.invoke(null, distance);
                if (fareObj instanceof Integer fare) {
                    return Math.max(0, fare);
                }
            } catch (Throwable ignored) {
            }
        }
        return Math.max(0, DEFAULT_BASE_FARE + DEFAULT_ZONE_FARE * Math.abs(exitStation.zone - entryZone));
    }

    /**
     * Client-side fare estimate using synced EMTR ServerConfig parameters (or live ServerConfig when present).
     */
    public static int calculateFareClient(@Nullable Station fromStation, @Nullable Station toStation) {
        if (fromStation == null || toStation == null) {
            return DEFAULT_BASE_FARE;
        }
        BlockPos fromCenter = fromStation.getCenter();
        return calculateFareClient(fromStation.zone, fromCenter.getX(), fromCenter.getZ(), toStation);
    }

    public static int calculateFareClient(CompoundTag entryNbt, @Nullable Station exitStation) {
        if (exitStation == null) {
            return DEFAULT_BASE_FARE;
        }
        int entryZone = entryNbt.getInt(ItemTicket.ENTERED_ZONE);
        boolean hasCoords = entryNbt.contains(ItemTicket.ENTERED_X) && entryNbt.contains(ItemTicket.ENTERED_Z);
        int entryX = hasCoords ? entryNbt.getInt(ItemTicket.ENTERED_X) : exitStation.getCenter().getX();
        int entryZ = hasCoords ? entryNbt.getInt(ItemTicket.ENTERED_Z) : exitStation.getCenter().getZ();
        return calculateFareClient(entryZone, entryX, entryZ, exitStation);
    }

    public static int calculateFareClient(int entryZone, int entryX, int entryZ, Station exitStation) {
        initReflection();
        if (clientDistanceFares) {
            BlockPos exitCenter = exitStation.getCenter();
            double distance = Math.hypot(exitCenter.getX() - entryX, exitCenter.getZ() - entryZ);
            if (serverConfigDistanceFare != null) {
                try {
                    Object res = serverConfigDistanceFare.invoke(null, distance, clientFareBase, clientFarePerKm, clientFareMax);
                    if (res instanceof Integer fare) {
                        return Math.max(0, fare);
                    }
                } catch (Throwable ignored) {
                }
            }
            int raw = (int) Math.round(clientFareBase + (distance / 1000.0) * clientFarePerKm);
            if (clientFareMax > 0) {
                raw = Math.min(raw, clientFareMax);
            }
            return Math.max(0, raw);
        }
        return Math.max(0, DEFAULT_BASE_FARE + DEFAULT_ZONE_FARE * Math.abs(exitStation.zone - entryZone));
    }

    // ==================== Emerald Payment Helpers (1 Emerald = $1) ====================

    public static int countEmeralds(Player player) {
        Inventory inv = player.getInventory();
        int total = 0;
        for (ItemStack s : inv.items) {
            if (!s.isEmpty() && s.is(Items.EMERALD)) {
                total += s.getCount();
            }
        }
        for (ItemStack s : inv.offhand) {
            if (!s.isEmpty() && s.is(Items.EMERALD)) {
                total += s.getCount();
            }
        }
        return total;
    }

    public static boolean hasSmartCard(@org.jetbrains.annotations.Nullable Player player) {
        if (player == null) return false;
        for (ItemStack s : player.getInventory().items) {
            if (!s.isEmpty() && s.getItem() instanceof team.dovecotmc.metropolis.item.ItemCard) return true;
        }
        for (ItemStack s : player.getInventory().offhand) {
            if (!s.isEmpty() && s.getItem() instanceof team.dovecotmc.metropolis.item.ItemCard) return true;
        }
        return false;
    }

    /**
     * Charges ticket payment:
     * - Without an IC Card (ItemCard) in inventory, ALWAYS requires Emeralds.
     * - With an IC Card in inventory, honors the player's chosen method (useEmerald ? Emeralds : MTR balance).
     */
    public static boolean chargeTicketPayment(Level world, Player player, int amount, boolean useEmerald) {
        if (amount <= 0) return true;
        boolean mustEmerald = !hasSmartCard(player);
        if (mustEmerald || useEmerald) {
            return deductEmeralds(player, amount);
        }
        if (getPlayerMtrBalance(world, player) >= amount) {
            addPlayerMtrBalance(world, player, -amount);
            return true;
        }
        return false;
    }

    public static boolean deductEmeralds(Player player, int amount) {
        if (amount <= 0) {
            return true;
        }
        if (countEmeralds(player) < amount) {
            return false;
        }
        int remaining = amount;
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.items.size() && remaining > 0; i++) {
            ItemStack s = inv.items.get(i);
            if (!s.isEmpty() && s.is(Items.EMERALD)) {
                int take = Math.min(remaining, s.getCount());
                s.shrink(take);
                remaining -= take;
            }
        }
        for (int i = 0; i < inv.offhand.size() && remaining > 0; i++) {
            ItemStack s = inv.offhand.get(i);
            if (!s.isEmpty() && s.is(Items.EMERALD)) {
                int take = Math.min(remaining, s.getCount());
                s.shrink(take);
                remaining -= take;
            }
        }
        inv.setChanged();
        return remaining == 0;
    }

    public static void giveEmeralds(Player player, int amount) {
        int remaining = amount;
        while (remaining > 0) {
            int give = Math.min(64, remaining);
            player.getInventory().placeItemBackInInventory(new ItemStack(Items.EMERALD, give));
            remaining -= give;
        }
    }

    // ==================== Entry & Transfer History Helpers =====================

    public static boolean hasEntryInfo(ItemStack stack) {
        if (stack.isEmpty() || !stack.hasTag()) {
            return false;
        }
        CompoundTag nbt = stack.getTag();
        return nbt != null && nbt.contains(ItemTicket.ENTERED_STATION) && nbt.contains(ItemTicket.ENTERED_ZONE);
    }

    public static void writeEntryInfo(CompoundTag nbt, Station station) {
        BlockPos center = station.getCenter();
        nbt.putString(ItemTicket.ENTERED_STATION, station.name);
        nbt.putInt(ItemTicket.ENTERED_ZONE, station.zone);
        nbt.putInt(ItemTicket.ENTERED_X, center.getX());
        nbt.putInt(ItemTicket.ENTERED_Z, center.getZ());
        nbt.putLong(ItemTicket.ENTERED_STATION_ID, station.id);
        clearTransfers(nbt);
    }

    public static void clearEntryInfo(CompoundTag nbt) {
        nbt.remove(ItemCard.ENTERED_STATION);
        nbt.remove(ItemCard.ENTERED_ZONE);
        nbt.remove(ItemTicket.ENTERED_X);
        nbt.remove(ItemTicket.ENTERED_Z);
        nbt.remove(ItemTicket.ENTERED_STATION_ID);
        clearTransfers(nbt);
    }

    /**
     * Records a transfer at the given station on the ticket/card.
     * Same station increments its count (displayed as "在xx車站轉車×2", "×3", ...);
     * different stations are appended indefinitely.
     *
     * @return the updated transfer count at this station.
     */
    public static int recordTransfer(ItemStack stack, String stationName) {
        CompoundTag nbt = stack.getOrCreateTag();
        ListTag list = nbt.getList(TRANSFER_RECORDS, Tag.TAG_COMPOUND);
        String cleanName = stationName.split("\\|")[0];
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            if (cleanName.equals(entry.getString(TRANSFER_STATION))) {
                int next = entry.getInt(TRANSFER_COUNT) + 1;
                entry.putInt(TRANSFER_COUNT, next);
                nbt.put(TRANSFER_RECORDS, list);
                return next;
            }
        }
        CompoundTag newEntry = new CompoundTag();
        newEntry.putString(TRANSFER_STATION, cleanName);
        newEntry.putInt(TRANSFER_COUNT, 1);
        list.add(newEntry);
        nbt.put(TRANSFER_RECORDS, list);
        return 1;
    }

    public static void clearTransfers(CompoundTag nbt) {
        nbt.remove(TRANSFER_RECORDS);
    }

    public static void appendTransferTooltips(CompoundTag nbt, List<Component> tooltip) {
        if (!nbt.contains(TRANSFER_RECORDS, Tag.TAG_LIST)) {
            return;
        }
        ListTag list = nbt.getList(TRANSFER_RECORDS, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            String st = entry.getString(TRANSFER_STATION);
            int count = entry.getInt(TRANSFER_COUNT);
            if (count <= 1) {
                tooltip.add(MALocalizationUtil.translatableText("tooltip.metropolis.ticket.transferred_at", st));
            } else {
                tooltip.add(MALocalizationUtil.translatableText("tooltip.metropolis.ticket.transferred_at_count", st, count));
            }
        }
    }

    // ==================== 20.3.0 Legacy IC Migration, Cable Car & Cross-Border Helpers ====================

    public static void migrateLegacyCardBalance(@Nullable Level level, @Nullable Player player, ItemStack stack) {
        if (level == null || level.isClientSide() || player == null || stack == null || stack.isEmpty()) {
            return;
        }
        if (!(stack.getItem() instanceof ItemCard card) || card.infiniteBalance) {
            return;
        }
        if (!stack.hasTag()) {
            return;
        }
        CompoundTag nbt = stack.getTag();
        if (nbt != null && nbt.contains(ItemCard.BALANCE)) {
            int legacy = nbt.getInt(ItemCard.BALANCE);
            nbt.remove(ItemCard.BALANCE);
            if (legacy > 0) {
                addPlayerMtrBalance(level, player, legacy);
                String sym = team.dovecotmc.metropolis.api.BorderApiRegistry.currencySymbol(level, player.blockPosition());
                player.displayClientMessage(MALocalizationUtil.translatableText("info.metropolis.legacy_ic_migrated", sym, legacy), false);
            }
        }
    }

    public static boolean isDayPassValid(@Nullable Level level, @Nullable CompoundTag nbt) {
        if (nbt == null || !nbt.getBoolean(ItemTicket.DAY_PASS)) {
            return false;
        }
        if (level == null) {
            return true;
        }
        long currentDay = level.getDayTime() / 24000L;
        return nbt.getLong(ItemTicket.VALID_DAY) == currentDay;
    }

    public static int getRemainingRides(@Nullable CompoundTag nbt) {
        if (nbt == null || !nbt.contains(ItemTicket.REMAINING_RIDES)) {
            return 1;
        }
        return Math.max(1, nbt.getInt(ItemTicket.REMAINING_RIDES));
    }

    public static boolean isCrossCountryFareAdj(@Nullable Level level, @Nullable BlockPos machinePos, @Nullable CompoundTag ticketNbt) {
        if (!team.dovecotmc.metropolis.api.BorderApiRegistry.hasRegionResolver()
                || level == null || machinePos == null || ticketNbt == null) {
            return false;
        }
        if (!ticketNbt.contains(ItemTicket.ENTERED_X) || !ticketNbt.contains(ItemTicket.ENTERED_Z)) {
            return false;
        }
        BlockPos entryPos = new BlockPos(ticketNbt.getInt(ItemTicket.ENTERED_X), machinePos.getY(), ticketNbt.getInt(ItemTicket.ENTERED_Z));
        return team.dovecotmc.metropolis.api.BorderApiRegistry.isCrossCountry(level, entryPos, machinePos);
    }
}
