package team.dovecotmc.metropolis.fare;

import mtr.data.RailwayData;
import mtr.data.Station;
import mtr.data.TicketSystem;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.scores.Score;
import team.dovecotmc.metropolis.Metropolis;
import team.dovecotmc.metropolis.abstractinterface.util.MALocalizationUtil;
import team.dovecotmc.metropolis.item.ItemCard;
import team.dovecotmc.metropolis.item.ItemTicket;

import java.lang.reflect.Method;

/**
 * Metropolis's fares, paid from MTR's own balance: the {@code mtr_balance} score that MTR's ticket machines top up and
 * its gates charge. Works on the original MTR 3 and on EMTR; when EMTR is installed its fare settings (distance or
 * route fares) are followed, otherwise MTR's zone fare is used. Server side only.
 */
public final class MtrFare {
    /** MTR's zone fare: a base fare plus one per zone crossed. The same in MTR 3 and EMTR. */
    public static final int BASE_FARE = 2;
    public static final int ZONE_FARE = 1;

    private static final boolean EMTR = FabricLoader.getInstance().isModLoaded("emtr");
    private static Method distanceFares;
    private static Method straightLineFares;
    private static Method fareForDistance;
    private static Method fareRoute;

    static {
        if (EMTR) {
            try {
                Class<?> serverConfig = Class.forName("mtr.data.ServerConfig");
                distanceFares = serverConfig.getMethod("distanceFares");
                straightLineFares = serverConfig.getMethod("straightLineFares");
                fareForDistance = serverConfig.getMethod("fareForDistance", double.class);
            } catch (ReflectiveOperationException e) {
                Metropolis.LOGGER.warn("EMTR found but its fare settings could not be read; using zone fares", e);
                distanceFares = null;
            }
            try {
                fareRoute = TicketSystem.class.getDeclaredMethod("fareRoute", RailwayData.class, int.class, int.class, Station.class);
                fareRoute.setAccessible(true);
            } catch (ReflectiveOperationException e) {
                fareRoute = null;
            }
        }
    }

    private MtrFare() {
    }

    // Balance

    public static int getBalance(Level world, Player player) {
        return score(world, player).getScore();
    }

    public static void addBalance(Level world, Player player, int amount) {
        score(world, player).add(amount);
    }

    /** Takes {@code amount} from the player's balance if it covers it. */
    public static boolean spend(Level world, Player player, int amount) {
        Score score = score(world, player);
        if (amount < 0 || score.getScore() < amount) {
            return false;
        }
        score.add(-amount);
        return true;
    }

    private static Score score(Level world, Player player) {
        TicketSystem.addObjectivesIfMissing(world);
        return TicketSystem.getPlayerScore(world, player, TicketSystem.BALANCE_OBJECTIVE);
    }

    // Currency

    public static int balancePerCurrencyItem() {
        return Math.max(1, Metropolis.config.balancePerCurrencyItem);
    }

    /** Takes {@code count} of the configured currency item from the player, or nothing if they hold fewer. */
    public static boolean takeCurrency(Player player, int count) {
        Item item = Metropolis.config.currencyItem;
        if (count < 0 || player.getInventory().countItem(item) < count) {
            return false;
        }
        int left = count;
        for (int i = 0; i < player.getInventory().getContainerSize() && left > 0; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(item)) {
                int taken = Math.min(left, stack.getCount());
                stack.shrink(taken);
                left -= taken;
            }
        }
        player.getInventory().setChanged();
        return true;
    }

    // Fares

    /** What a journey from {@code from} to {@code to} costs, by the rules of whichever MTR is installed. */
    public static int fare(Level world, Station from, Station to) {
        if (from == null || to == null) {
            return BASE_FARE;
        }
        BlockPos center = from.getCenter();
        return center == null ? zoneFare(from.zone, to.zone) : fare(world, from.zone, center.getX(), center.getZ(), true, to);
    }

    /**
     * What a journey costs when only what a ticket recorded at entry is known. Without the entry station's position,
     * a distance fare cannot be worked out, so the zone fare is used.
     */
    public static int fare(Level world, int fromZone, int fromX, int fromZ, boolean hasPosition, Station to) {
        if (hasPosition && invokeBoolean(distanceFares)) {
            try {
                BlockPos center = to.getCenter();
                double meters = Double.NaN;
                RailwayData railwayData = RailwayData.getInstance(world);
                if (fareRoute != null && railwayData != null && !invokeBoolean(straightLineFares)) {
                    meters = (double) fareRoute.invoke(null, railwayData, fromX, fromZ, to);
                }
                if (Double.isNaN(meters)) {
                    meters = Math.hypot(center.getX() - fromX, center.getZ() - fromZ);
                }
                return (int) fareForDistance.invoke(null, meters);
            } catch (Exception e) {
                Metropolis.LOGGER.warn("EMTR distance fare failed; using zone fare", e);
            }
        }
        return zoneFare(fromZone, to.zone);
    }

    public static int zoneFare(int fromZone, int toZone) {
        return BASE_FARE + ZONE_FARE * Math.abs(toZone - fromZone);
    }

    private static boolean invokeBoolean(Method method) {
        if (method == null) {
            return false;
        }
        try {
            return (boolean) method.invoke(null);
        } catch (Exception e) {
            return false;
        }
    }

    // Tickets

    /** Stamps a new paper ticket with its value, counted in MTR balance. */
    public static void setTicketValue(CompoundTag ticket, int value) {
        ticket.putInt(ItemTicket.BALANCE, value);
        ticket.putBoolean(ItemTicket.MTR_UNITS, true);
    }

    /** A paper ticket's value in MTR balance. Tickets sold before were counted in currency items, one per item. */
    public static int ticketValue(CompoundTag ticket) {
        int value = ticket.getInt(ItemTicket.BALANCE);
        return ticket.getBoolean(ItemTicket.MTR_UNITS) ? value : value * balancePerCurrencyItem();
    }

    /** Records the entry station on a paper ticket, with its position so a distance fare can be charged at exit. */
    public static void stampEntry(CompoundTag ticket, Station station) {
        ticket.putString(ItemTicket.ENTERED_STATION, station.name);
        ticket.putInt(ItemTicket.ENTERED_ZONE, station.zone);
        BlockPos center = station.getCenter();
        if (center != null) {
            ticket.putInt(ItemTicket.ENTERED_X, center.getX());
            ticket.putInt(ItemTicket.ENTERED_Z, center.getZ());
        }
    }

    /** The fare a stamped paper ticket owes on leaving at {@code exit}. */
    public static int ticketFare(Level world, CompoundTag ticket, Station exit) {
        boolean hasPosition = ticket.contains(ItemTicket.ENTERED_X) && ticket.contains(ItemTicket.ENTERED_Z);
        return fare(world, ticket.getInt(ItemTicket.ENTERED_ZONE), ticket.getInt(ItemTicket.ENTERED_X), ticket.getInt(ItemTicket.ENTERED_Z), hasPosition, exit);
    }

    // Cards

    /**
     * Cards used to carry their own balance. Moves whatever an old card still holds into the holder's MTR balance and
     * clears it from the card, so it can only ever be claimed once.
     *
     * @return the zone the card was tapped in at under the old system, or {@code null} if it was not mid journey
     */
    public static Integer migrateCard(Level world, Player player, ItemStack stack) {
        if (!(stack.getItem() instanceof ItemCard card) || card.infiniteBalance || !stack.hasTag()) {
            return null;
        }
        CompoundTag nbt = stack.getTag();
        Integer legacyEntryZone = nbt.contains(ItemCard.ENTERED_ZONE) ? nbt.getInt(ItemCard.ENTERED_ZONE) : null;
        if (nbt.contains(ItemCard.BALANCE)) {
            // Card balances were counted in currency items, one per item.
            int stored = nbt.getInt(ItemCard.BALANCE) * balancePerCurrencyItem();
            if (stored > 0) {
                addBalance(world, player, stored);
                player.displayClientMessage(MALocalizationUtil.translatableText("info.metropolis.card_balance_moved", stored, getBalance(world, player)), false);
            }
        }
        nbt.remove(ItemCard.BALANCE);
        nbt.remove(ItemCard.MAX_VALUE);
        nbt.remove(ItemCard.ENTERED_STATION);
        nbt.remove(ItemCard.ENTERED_ZONE);
        return legacyEntryZone;
    }
}
