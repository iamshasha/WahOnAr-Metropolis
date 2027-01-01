package team.dovecotmc.metropolis.api;

import mtr.data.Station;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * Central optional hook registry for Metropolis DLC extensions (e.g. WahOnAr-Border).
 * All hooks stay null/inactive when no DLC mod is loaded, preserving 100% standalone Metropolis behavior.
 */
public final class BorderApiRegistry {
    private static volatile @Nullable RegionResolver regionResolver = null;
    private static volatile @Nullable InternationalTicketFilter ticketFilter = null;
    private static volatile @Nullable TurnstileTapHook turnstileTapHook = null;
    private static volatile @Nullable java.util.function.Predicate<net.minecraft.server.level.ServerPlayer> checkedIntlTicketChecker = null;
    @FunctionalInterface
    public interface HiddenVendorRouteChecker {
        boolean isHidden(@Nullable Level level, @Nullable BlockPos vendorPos, String routeName);
    }

    private static volatile @Nullable HiddenVendorRouteChecker hiddenVendorRouteChecker = null;
    private static volatile @Nullable HiddenVendorRouteChecker hiddenVendorStationChecker = null;

    private BorderApiRegistry() {
    }

    public static void registerRegionResolver(@Nullable RegionResolver resolver) {
        regionResolver = resolver;
    }

    @Nullable
    public static RegionResolver getRegionResolver() {
        return regionResolver;
    }

    public static boolean hasRegionResolver() {
        return regionResolver != null;
    }

    public static void registerTicketFilter(@Nullable InternationalTicketFilter filter) {
        ticketFilter = filter;
    }

    @Nullable
    public static InternationalTicketFilter getTicketFilter() {
        return ticketFilter;
    }

    public static void registerTurnstileTapHook(@Nullable TurnstileTapHook hook) {
        turnstileTapHook = hook;
    }

    public static int handleTurnstileTap(Level world, BlockPos pos, net.minecraft.server.level.ServerPlayer player,
                                         ItemStack held, Station station, int turnstileTypeIndex) {
        TurnstileTapHook hook = turnstileTapHook;
        if (hook == null || held == null || held.isEmpty()) {
            return 0;
        }
        try {
            return hook.handleTap(world, pos, player, held, station, turnstileTypeIndex);
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public static void registerCheckedIntlTicketChecker(@Nullable java.util.function.Predicate<net.minecraft.server.level.ServerPlayer> checker) {
        checkedIntlTicketChecker = checker;
    }

    public static boolean hasCheckedInternationalTicket(@Nullable net.minecraft.server.level.ServerPlayer player) {
        java.util.function.Predicate<net.minecraft.server.level.ServerPlayer> fn = checkedIntlTicketChecker;
        if (fn == null || player == null) return false;
        try {
            return fn.test(player);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void registerHiddenVendorRouteChecker(@Nullable HiddenVendorRouteChecker checker) {
        hiddenVendorRouteChecker = checker;
    }

    public static boolean isVendorRouteHidden(@Nullable Level level, @Nullable BlockPos vendorPos, @Nullable String routeName) {
        HiddenVendorRouteChecker fn = hiddenVendorRouteChecker;
        if (fn == null || routeName == null || routeName.isEmpty()) return false;
        try {
            return fn.isHidden(level, vendorPos, routeName);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void registerHiddenVendorStationChecker(@Nullable HiddenVendorRouteChecker checker) {
        hiddenVendorStationChecker = checker;
    }

    public static boolean isVendorStationHidden(@Nullable Level level, @Nullable BlockPos vendorPos, @Nullable String stationName) {
        HiddenVendorRouteChecker fn = hiddenVendorStationChecker;
        if (fn == null || stationName == null || stationName.isEmpty()) return false;
        try {
            return fn.isHidden(level, vendorPos, stationName);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isInternationalTicket(ItemStack stack) {
        InternationalTicketFilter filter = ticketFilter;
        if (filter == null || stack == null || stack.isEmpty()) {
            return false;
        }
        try {
            return filter.isInternationalTicket(stack);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static String currencySymbol(@Nullable Level level, @Nullable BlockPos pos) {
        RegionResolver resolver = regionResolver;
        if (resolver == null || level == null || pos == null) {
            return "$";
        }
        try {
            String region = resolver.resolveRegion(level, pos);
            String sym = resolver.currencySymbol(region);
            return (sym == null || sym.isEmpty()) ? "$" : sym;
        } catch (Throwable ignored) {
            return "$";
        }
    }

    public static boolean isCrossCountry(@Nullable Level level, @Nullable BlockPos posA, @Nullable BlockPos posB) {
        RegionResolver resolver = regionResolver;
        if (resolver == null || level == null || posA == null || posB == null) {
            return false;
        }
        try {
            String regA = resolver.resolveRegion(level, posA);
            String regB = resolver.resolveRegion(level, posB);
            if (regA == null || regA.isEmpty() || regB == null || regB.isEmpty()) {
                return false;
            }
            // Support shared multi-region 2D boxes like "woa,wtc" (comma/space/+ separated)
            String[] partsA = regA.split("[,\\s+]+");
            String[] partsB = regB.split("[,\\s+]+");
            boolean anyA = false, anyB = false;
            for (String a : partsA) {
                if (a.isEmpty()) continue;
                String ca = resolver.resolveCountry(a);
                if (ca == null || ca.isEmpty()) continue;
                anyA = true;
                for (String b : partsB) {
                    if (b.isEmpty()) continue;
                    String cb = resolver.resolveCountry(b);
                    if (cb == null || cb.isEmpty()) continue;
                    anyB = true;
                    if (ca.equalsIgnoreCase(cb)) {
                        return false; // Shared country -> domestic / local!
                    }
                }
            }
            return anyA && anyB;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isForeignStation(@Nullable Level level, @Nullable BlockPos originPos, @Nullable Station station) {
        if (regionResolver == null || level == null || originPos == null || station == null) {
            return false;
        }
        BlockPos stationCenter = station.getCenter();
        if (stationCenter == null) {
            return false;
        }
        return isCrossCountry(level, originPos, stationCenter);
    }

    public static boolean hasResolvedRegion(@Nullable Level level, @Nullable BlockPos pos) {
        RegionResolver resolver = regionResolver;
        if (resolver == null || level == null || pos == null) return false;
        try {
            String reg = resolver.resolveRegion(level, pos);
            return reg != null && !reg.isEmpty();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Returns true if {@code station} is genuinely domestic to {@code originPos}:
     * - If originPos itself is in a shared multi-country box (e.g. woa,wtc), any non-foreign station counts.
     * - If originPos is in a single-country region (e.g. woa), the station must also belong solely to that country
     *   (not merely grazing a shared multi-country box like woa,wtc).
     */
    public static boolean isPureDomesticStation(@Nullable Level level, @Nullable BlockPos originPos, @Nullable Station station) {
        RegionResolver resolver = regionResolver;
        if (resolver == null || level == null || originPos == null || station == null) {
            return true;
        }
        if (isForeignStation(level, originPos, station)) {
            return false;
        }
        BlockPos stationCenter = station.getCenter();
        if (stationCenter == null) return true;
        try {
            String regA = resolver.resolveRegion(level, originPos);
            String regB = resolver.resolveRegion(level, stationCenter);
            if (regA == null || regA.isEmpty() || regB == null || regB.isEmpty()) return true;
            java.util.Set<String> countriesA = new java.util.LinkedHashSet<>();
            for (String a : regA.split("[,\\s+]+")) {
                if (a.isEmpty()) continue;
                String ca = resolver.resolveCountry(a);
                if (ca != null && !ca.isEmpty()) countriesA.add(ca.toLowerCase(java.util.Locale.ROOT));
            }
            if (countriesA.size() != 1) {
                // Vendor itself is in a shared multi-country box (e.g. woa,wtc) -> allow all non-foreign stations
                return true;
            }
            String myCountry = countriesA.iterator().next();
            java.util.Set<String> countriesB = new java.util.LinkedHashSet<>();
            for (String b : regB.split("[,\\s+]+")) {
                if (b.isEmpty()) continue;
                String cb = resolver.resolveCountry(b);
                if (cb != null && !cb.isEmpty()) countriesB.add(cb.toLowerCase(java.util.Locale.ROOT));
            }
            return countriesB.size() == 1 && countriesB.contains(myCountry);
        } catch (Throwable ignored) {
            return true;
        }
    }
}
