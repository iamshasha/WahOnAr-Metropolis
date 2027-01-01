package team.dovecotmc.metropolis.mixins;

import mtr.data.Station;
import mtr.data.TicketSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import team.dovecotmc.metropolis.abstractinterface.util.MALocalizationUtil;
import team.dovecotmc.metropolis.item.IItemOpenGate;
import team.dovecotmc.metropolis.item.ItemCard;
import team.dovecotmc.metropolis.item.ItemTicket;
import team.dovecotmc.metropolis.item.MetroItems;
import team.dovecotmc.metropolis.network.MetroServerNetwork;
import team.dovecotmc.metropolis.util.MtrFareUtil;
import team.dovecotmc.metropolis.util.MtrStationUtil;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Integrates MTR-type walk-through ticket barriers with Metropolis single-trip tickets & IC cards,
 * while preserving native MTR entry/exit actionbar messages (gui.mtr.enter_barrier / gui.mtr.exit_barrier).
 */
@Mixin(value = TicketSystem.class, remap = false)
public class MixinTicketSystem {
    private static final int NO_ENTRY_FINE = 1000;
    private static final Map<UUID, Long> LAST_FAIL_SOUND_TICK = new ConcurrentHashMap<>();

    private static void playFailSoundThrottled(Level world, BlockPos pos, Player player, SoundEvent failSound) {
        if (failSound == null) return;
        long now = world.getGameTime();
        Long prev = LAST_FAIL_SOUND_TICK.get(player.getUUID());
        if (prev == null || now - prev >= 20L) {
            LAST_FAIL_SOUND_TICK.put(player.getUUID(), now);
            world.playSound(null, pos, failSound, SoundSource.BLOCKS, 1f, 1f);
        }
    }

    @Inject(method = "passThrough", at = @At("HEAD"), cancellable = true)
    private static void metropolis$inventoryTicketBarrierPassThrough(
            Level world,
            BlockPos pos,
            Player player,
            boolean isEntrance,
            boolean isConcessionary,
            SoundEvent entrySound,
            SoundEvent entrySoundConcessionary,
            SoundEvent exitSound,
            SoundEvent exitSoundConcessionary,
            SoundEvent failSound,
            boolean remindIfNoRecord,
            CallbackInfoReturnable<TicketSystem.EnumTicketBarrierOpen> cir
    ) {
        if (world == null || world.isClientSide() || player == null) {
            return;
        }

        Station station = MtrStationUtil.getStationByPos(pos, world);
        if (station == null) {
            cir.setReturnValue(TicketSystem.EnumTicketBarrierOpen.CLOSED);
            return;
        }
        String stationDisplay = station.name.replace('|', ' ');

        if (team.dovecotmc.metropolis.api.BorderApiRegistry.isInternationalTicket(player.getMainHandItem())
                || team.dovecotmc.metropolis.api.BorderApiRegistry.isInternationalTicket(player.getOffhandItem())) {
            playFailSoundThrottled(world, pos, player, failSound);
            player.displayClientMessage(MALocalizationUtil.translatableText("info.metropolis.use_international_turnstile"), true);
            cir.setReturnValue(TicketSystem.EnumTicketBarrierOpen.CLOSED);
            return;
        }

        Inventory inv = player.getInventory();
        boolean hasIntlTicket = false;
        int unenteredTicketSlot = -1;
        boolean unenteredTicketOffhand = false;
        int enteredTicketSlot = -1;
        boolean enteredTicketOffhand = false;
        ItemStack unenteredCard = ItemStack.EMPTY;
        ItemStack enteredCard = ItemStack.EMPTY;
        ItemStack exitTicket = ItemStack.EMPTY;

        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack s = inv.items.get(i);
            if (s.isEmpty()) continue;
            if (team.dovecotmc.metropolis.api.BorderApiRegistry.isInternationalTicket(s)) {
                hasIntlTicket = true;
                continue;
            }
            if (s.getItem() instanceof IItemOpenGate && exitTicket.isEmpty()) {
                exitTicket = s;
            } else if (s.getItem() instanceof ItemTicket) {
                if (MtrFareUtil.hasEntryInfo(s)) {
                    if (enteredTicketSlot == -1) enteredTicketSlot = i;
                } else {
                    if (unenteredTicketSlot == -1) unenteredTicketSlot = i;
                }
            } else if (s.getItem() instanceof ItemCard) {
                if (MtrFareUtil.hasEntryInfo(s)) {
                    if (enteredCard.isEmpty()) enteredCard = s;
                } else {
                    if (unenteredCard.isEmpty()) unenteredCard = s;
                }
            }
        }
        for (int i = 0; i < inv.offhand.size(); i++) {
            ItemStack s = inv.offhand.get(i);
            if (s.isEmpty()) continue;
            if (team.dovecotmc.metropolis.api.BorderApiRegistry.isInternationalTicket(s)) {
                hasIntlTicket = true;
                continue;
            }
            if (s.getItem() instanceof IItemOpenGate && exitTicket.isEmpty()) {
                exitTicket = s;
            } else if (s.getItem() instanceof ItemTicket) {
                if (MtrFareUtil.hasEntryInfo(s)) {
                    if (enteredTicketSlot == -1) { enteredTicketSlot = i; enteredTicketOffhand = true; }
                } else {
                    if (unenteredTicketSlot == -1) { unenteredTicketSlot = i; unenteredTicketOffhand = true; }
                }
            } else if (s.getItem() instanceof ItemCard) {
                if (MtrFareUtil.hasEntryInfo(s)) {
                    if (enteredCard.isEmpty()) enteredCard = s;
                } else {
                    if (unenteredCard.isEmpty()) unenteredCard = s;
                }
            }
        }

        boolean hasTicketOrCard = unenteredTicketSlot != -1 || enteredTicketSlot != -1
                || !unenteredCard.isEmpty() || !enteredCard.isEmpty()
                || (!isEntrance && !exitTicket.isEmpty());

        if (!hasTicketOrCard) {
            playFailSoundThrottled(world, pos, player, failSound);
            player.displayClientMessage(MALocalizationUtil.translatableText(hasIntlTicket ? "info.metropolis.use_international_turnstile" : "info.metropolis.no_card_or_ticket"), true);
            cir.setReturnValue(TicketSystem.EnumTicketBarrierOpen.CLOSED);
            return;
        }

        TicketSystem.EnumTicketBarrierOpen openState = isConcessionary
                ? TicketSystem.EnumTicketBarrierOpen.OPEN_CONCESSIONARY
                : TicketSystem.EnumTicketBarrierOpen.OPEN;

        if (isEntrance) {
            int displayBal;
            if (unenteredTicketSlot != -1) {
                ItemStack orig = unenteredTicketOffhand ? inv.offhand.get(unenteredTicketSlot) : inv.items.get(unenteredTicketSlot);
                CompoundTag tag = orig.getOrCreateTag().copy();
                MtrFareUtil.writeEntryInfo(tag, station);
                displayBal = tag.getInt(ItemTicket.BALANCE);
                ItemStack used = new ItemStack(((ItemTicket) orig.getItem()).getUsedVariant());
                used.setTag(tag);
                if (unenteredTicketOffhand) {
                    inv.offhand.set(unenteredTicketSlot, used);
                } else {
                    inv.items.set(unenteredTicketSlot, used);
                }
                inv.setChanged();
            } else if (!unenteredCard.isEmpty()) {
                MtrFareUtil.migrateLegacyCardBalance(world, player, unenteredCard);
                MtrFareUtil.writeEntryInfo(unenteredCard.getOrCreateTag(), station);
                displayBal = MtrFareUtil.getPlayerMtrBalance(world, player);
                inv.setChanged();
            } else {
                // Reject re-entry when player only carries already-entered ticket(s)/card(s)
                playFailSoundThrottled(world, pos, player, failSound);
                player.displayClientMessage(MALocalizationUtil.translatableText("info.metropolis.to_service_center"), true);
                cir.setReturnValue(TicketSystem.EnumTicketBarrierOpen.CLOSED);
                return;
            }

            // Preserve native MTR entry message
            player.displayClientMessage(Component.translatable("gui.mtr.enter_barrier", stationDisplay, displayBal), true);
            SoundEvent sfx = isConcessionary ? entrySoundConcessionary : entrySound;
            if (sfx != null) {
                world.playSound(null, pos, sfx, SoundSource.BLOCKS, 1f, 1f);
            }
            cir.setReturnValue(openState);
            return;
        }

        // EXIT barrier
        if (!exitTicket.isEmpty()) {
            exitTicket.shrink(1);
            inv.setChanged();
            int mtrBal = MtrFareUtil.getPlayerMtrBalance(world, player);
            player.displayClientMessage(Component.translatable("gui.mtr.exit_barrier", stationDisplay, 0, mtrBal), true);
            SoundEvent sfx = isConcessionary ? exitSoundConcessionary : exitSound;
            if (sfx != null) {
                world.playSound(null, pos, sfx, SoundSource.BLOCKS, 1f, 1f);
            }
            cir.setReturnValue(openState);
            return;
        }

        // Priority 1: Entered Single-Trip Ticket
        if (enteredTicketSlot != -1) {
            ItemStack tkt = enteredTicketOffhand ? inv.offhand.get(enteredTicketSlot) : inv.items.get(enteredTicketSlot);
            CompoundTag nbt = tkt.getOrCreateTag();
            boolean isDayPass = nbt.getBoolean(ItemTicket.DAY_PASS);
            int remainingRides = MtrFareUtil.getRemainingRides(nbt);
            int cost = isDayPass ? 0 : MtrFareUtil.calculateFareServer(world, nbt, station);
            int balance = nbt.getInt(ItemTicket.BALANCE);
            if (isDayPass && !MtrFareUtil.isDayPassValid(world, nbt)) {
                playFailSoundThrottled(world, pos, player, failSound);
                player.displayClientMessage(MALocalizationUtil.translatableText("tooltip.metropolis.ticket.day_pass_expired"), true);
                cir.setReturnValue(TicketSystem.EnumTicketBarrierOpen.CLOSED);
                return;
            }
            if (!isDayPass && balance < cost) {
                playFailSoundThrottled(world, pos, player, failSound);
                player.displayClientMessage(MALocalizationUtil.translatableText("info.metropolis.no_enough_balance"), true);
                cir.setReturnValue(TicketSystem.EnumTicketBarrierOpen.CLOSED);
                return;
            }
            if (isDayPass) {
                MtrFareUtil.clearEntryInfo(nbt);
            } else if (remainingRides > 1) {
                nbt.putInt(ItemTicket.REMAINING_RIDES, remainingRides - 1);
                nbt.putInt(ItemTicket.BALANCE, Math.max(0, balance - cost));
                MtrFareUtil.clearEntryInfo(nbt);
            } else {
                tkt.shrink(1);
            }
            inv.setChanged();
            // Preserve native MTR exit message
            player.displayClientMessage(Component.translatable("gui.mtr.exit_barrier", stationDisplay, cost, Math.max(0, balance - cost)), true);
            SoundEvent sfx = isConcessionary ? exitSoundConcessionary : exitSound;
            if (sfx != null) {
                world.playSound(null, pos, sfx, SoundSource.BLOCKS, 1f, 1f);
            }
            cir.setReturnValue(openState);
            return;
        }

        // Priority 2: Entered IC Card
        if (!enteredCard.isEmpty()) {
            MtrFareUtil.migrateLegacyCardBalance(world, player, enteredCard);
            ItemCard card = (ItemCard) enteredCard.getItem();
            CompoundTag nbt = enteredCard.getOrCreateTag();
            int cost = MtrFareUtil.calculateFareServer(world, nbt, station);
            int balance = card.infiniteBalance ? Integer.MAX_VALUE : MtrFareUtil.getPlayerMtrBalance(world, player);
            if (balance < cost) {
                playFailSoundThrottled(world, pos, player, failSound);
                player.displayClientMessage(MALocalizationUtil.translatableText("info.metropolis.no_enough_balance"), true);
                cir.setReturnValue(TicketSystem.EnumTicketBarrierOpen.CLOSED);
                return;
            }
            int remaining = balance;
            if (!card.infiniteBalance) {
                remaining = MtrFareUtil.addPlayerMtrBalance(world, player, -cost);
                if (player instanceof ServerPlayer sp) {
                    MetroServerNetwork.sendFareSync(sp);
                }
            }
            MtrFareUtil.clearEntryInfo(nbt);
            inv.setChanged();
            // Preserve native MTR exit message
            player.displayClientMessage(Component.translatable("gui.mtr.exit_barrier", stationDisplay, cost, remaining), true);
            SoundEvent sfx = isConcessionary ? exitSoundConcessionary : exitSound;
            if (sfx != null) {
                world.playSound(null, pos, sfx, SoundSource.BLOCKS, 1f, 1f);
            }
            cir.setReturnValue(openState);
            return;
        }

        // Creative / infinite balance card exempt from $1000 no-entry fine
        if (!unenteredCard.isEmpty() && ((ItemCard) unenteredCard.getItem()).infiniteBalance) {
            int curBal = MtrFareUtil.getPlayerMtrBalance(world, player);
            player.displayClientMessage(Component.translatable("gui.mtr.exit_barrier", stationDisplay, 0, curBal), true);
            SoundEvent sfx = isConcessionary ? exitSoundConcessionary : exitSound;
            if (sfx != null) {
                world.playSound(null, pos, sfx, SoundSource.BLOCKS, 1f, 1f);
            }
            cir.setReturnValue(openState);
            return;
        }

        // Priority 3: Has ticket/card in inventory, but NO entry record -> deduct $1000 & open exit gate
        int remaining = MtrFareUtil.addPlayerMtrBalance(world, player, -NO_ENTRY_FINE);
        if (unenteredTicketSlot != -1) {
            ItemStack tkt = unenteredTicketOffhand ? inv.offhand.get(unenteredTicketSlot) : inv.items.get(unenteredTicketSlot);
            tkt.shrink(1);
            inv.setChanged();
        }
        if (player instanceof ServerPlayer sp) {
            MetroServerNetwork.sendFareSync(sp);
        }
        player.displayClientMessage(Component.translatable("gui.mtr.exit_barrier", stationDisplay, NO_ENTRY_FINE, remaining), true);
        SoundEvent sfx = isConcessionary ? exitSoundConcessionary : exitSound;
        if (sfx != null) {
            world.playSound(null, pos, sfx, SoundSource.BLOCKS, 1f, 1f);
        }
        cir.setReturnValue(openState);
    }
}
