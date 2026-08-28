package team.dovecotmc.metropolis.item;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import team.dovecotmc.metropolis.abstractinterface.util.MALocalizationUtil;
import team.dovecotmc.metropolis.region.MetroRegionData;
import team.dovecotmc.metropolis.region.MetroRegions;

import java.util.List;
import java.util.UUID;

/**
 * @author Arrokoth
 * @project Metropolis
 * @copyright Copyright © 2024 Arrokoth All Rights Reserved.
 */
public class ItemIDCard extends Item implements InterfaceTicket {
    // I left these constants here in case other parts of your mod or InterfaceTicket still need to write/read them,
    // but they are no longer displayed in the tooltip.
    public static final String BALANCE = "balance";
    public static final String MAX_VALUE = "max_value";
    public static final String ENTERED_STATION = "entered_station";
    public static final String ENTERED_ZONE = "entered_zone";

    /** International ID identity, written the first time a player claims a blank card. */
    public static final String OWNER = "id_owner";
    public static final String OWNER_NAME = "id_owner_name";
    public static final String ID_NUMBER = "id_number";
    /** Bumped whenever the holder asks for a new ID, which is what kills copied cards. */
    public static final String GENERATION = "id_generation";

    public final boolean infiniteBalance;

    public ItemIDCard(Properties settings, boolean infiniteBalance) {
        super(settings.stacksTo(1));
        this.infiniteBalance = infiniteBalance;
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return infiniteBalance;
    }

    @Override
    public int getEnchantmentValue() {
        return 0;
    }

    @Override
    public boolean isEnchantable(ItemStack stack) {
        return false;
    }

    /** Claims a blank card for the holder, or reports the card back to them. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level world, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (world.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResultHolder.success(stack);
        }

        CompoundTag nbt = stack.getOrCreateTag();
        MetroRegionData data = MetroRegionData.get(serverPlayer.server);
        MetroRegionData.Entry entry = data.get(serverPlayer.getUUID());

        if (!nbt.hasUUID(OWNER)) {
            nbt.putUUID(OWNER, serverPlayer.getUUID());
            nbt.putString(OWNER_NAME, serverPlayer.getGameProfile().getName());
            nbt.putString(ID_NUMBER, MetroRegions.idNumber(serverPlayer.getUUID()));
            nbt.putInt(GENERATION, entry.idGeneration);
            serverPlayer.sendSystemMessage(MALocalizationUtil.translatableText("info.metropolis.id_card.claimed",
                    nbt.getString(ID_NUMBER)).withStyle(ChatFormatting.GREEN));
            return InteractionResultHolder.success(stack);
        }

        serverPlayer.sendSystemMessage(isValidFor(stack, serverPlayer.getUUID(), entry.idGeneration)
                ? MALocalizationUtil.translatableText("info.metropolis.id_card.valid",
                nbt.getString(ID_NUMBER)).withStyle(ChatFormatting.GREEN)
                : MALocalizationUtil.translatableText("info.metropolis.id_card.invalid").withStyle(ChatFormatting.RED));
        return InteractionResultHolder.success(stack);
    }

    /** A card only works for the player it was issued to, and only while its generation is current. */
    public static boolean isValidFor(ItemStack stack, UUID holder, int currentGeneration) {
        CompoundTag nbt = stack.getOrCreateTag();
        if (!nbt.hasUUID(OWNER)) {
            return false;
        }
        return nbt.getUUID(OWNER).equals(holder) && nbt.getInt(GENERATION) >= currentGeneration;
    }

    /**
     * Brings a card the holder already owns up to a new generation.
     *
     * @return true if this stack was one of theirs and was restamped.
     */
    public static boolean reissue(ItemStack stack, UUID owner, int generation) {
        if (!(stack.getItem() instanceof ItemIDCard)) {
            return false;
        }

        CompoundTag nbt = stack.getOrCreateTag();
        if (!nbt.hasUUID(OWNER) || !nbt.getUUID(OWNER).equals(owner)) {
            return false;
        }

        nbt.putInt(GENERATION, generation);
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level world, List<Component> tooltip, TooltipFlag context) {
        CompoundTag nbt = stack.getOrCreateTag();

        if (nbt.hasUUID(OWNER)) {
            tooltip.add(MALocalizationUtil.translatableText("tooltip.metropolis.id_card.holder", nbt.getString(OWNER_NAME))
                    .withStyle(ChatFormatting.GRAY));
            tooltip.add(MALocalizationUtil.translatableText("tooltip.metropolis.id_card.number", nbt.getString(ID_NUMBER))
                    .withStyle(ChatFormatting.GRAY));
            tooltip.add(MALocalizationUtil.translatableText("tooltip.metropolis.id_card.generation", nbt.getInt(GENERATION))
                    .withStyle(ChatFormatting.DARK_GRAY));
        } else {
            tooltip.add(MALocalizationUtil.translatableText("tooltip.metropolis.id_card.blank").withStyle(ChatFormatting.GRAY));
        }

        // RETAINED: Station entry logic (since it isn't balance-related)
        if (nbt.contains(ENTERED_STATION)) {
            String stationName = nbt.getString(ENTERED_STATION).split("\\|")[0];
            if (nbt.contains(ENTERED_ZONE)) {
                tooltip.add(MALocalizationUtil.translatableText("tooltip.metropolis.ticket.entered_station", stationName));
            }
        }

        super.appendHoverText(stack, world, tooltip, context);
    }
}
