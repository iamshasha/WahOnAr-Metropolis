package team.dovecotmc.metropolis.api;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * Optional region resolution hook implemented by DLC mods (such as WahOnAr-Border).
 * Remains unregistered and completely inactive when no DLC mod is installed.
 */
public interface RegionResolver {
    /**
     * Resolves the region ID at the given world position, or null/empty if unknown.
     */
    @Nullable
    String resolveRegion(Level level, BlockPos pos);

    /**
     * Resolves the parent country ID for a given region ID (or returns the region ID itself if top-level).
     */
    @Nullable
    String resolveCountry(@Nullable String regionId);

    /**
     * Returns the display currency symbol for the given region ID (defaults to "$").
     */
    default String currencySymbol(@Nullable String regionId) {
        return "$";
    }
}
