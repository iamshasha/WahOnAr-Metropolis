package team.dovecotmc.metropolis.api;

import mtr.data.Station;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Optional DLC hook for tapping non-standard electronic passes (e.g. Border Phone local e-tickets)
 * on standard Metropolis turnstiles. Dormant (returns 0) when no DLC is loaded.
 */
@FunctionalInterface
public interface TurnstileTapHook {
    /**
     * @return  1 = handled & ALLOW pass (open gate + grantPass + beep),
     *         -1 = handled & DENY pass (close gate temporarily; hook sent player message),
     *          0 = not handled (proceed with standard Metropolis turnstile logic).
     */
    int handleTap(Level world, BlockPos pos, ServerPlayer player, ItemStack held, Station station, int turnstileTypeIndex);
}
