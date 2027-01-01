package team.dovecotmc.metropolis.api;

import net.minecraft.world.item.ItemStack;

/**
 * Optional filter hook implemented by DLC mods (such as WahOnAr-Border) so that
 * vanilla MTR gates and Metropolis normal/IC/transfer turnstiles never accept international tickets.
 * Remains unregistered and completely inactive when no DLC mod is installed.
 */
public interface InternationalTicketFilter {
    boolean isInternationalTicket(ItemStack stack);
}
