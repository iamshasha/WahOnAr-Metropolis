package team.dovecotmc.metropolis.item;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import team.dovecotmc.metropolis.abstractinterface.util.MALocalizationUtil;
import team.dovecotmc.metropolis.util.MtrFareUtil;

import java.util.List;

/**
 * @author Arrokoth
 * @project Metropolis
 * @copyright Copyright © 2024 Arrokoth All Rights Reserved.
 */
public class ItemTicket extends Item implements InterfaceTicket {
    public static final String BALANCE = "balance";
    public static final String ENTERED_STATION = "entered_station";
    public static final String ENTERED_ZONE = "entered_zone";
    public static final String ENTERED_X = "entered_x";
    public static final String ENTERED_Z = "entered_z";
    public static final String ENTERED_STATION_ID = "entered_station_id";
    public static final String START_STATION = "start_station";
    public static final String END_STATION = "end_station";
    public static final String REMAINING_RIDES = "remaining_rides";
    public static final String DAY_PASS = "day_pass";
    public static final String VALID_DAY = "valid_day";
    public static final String GATE_NAME = "gate_name";
    public static final String TRANSPORT_MODE = "transport_mode";

    public final boolean disposable;

    public ItemTicket(Properties settings, boolean disposable) {
        super(settings.stacksTo(1));
        this.disposable = disposable;
    }

    /**
     * Returns the "entered / punched" variant item for this ticket type.
     */
    public Item getUsedVariant() {
        if (this == MetroItems.ITEM_FLIGHT_TICKET || this == MetroItems.ITEM_FLIGHT_TICKET_USED) {
            return MetroItems.ITEM_FLIGHT_TICKET_USED;
        }
        if (this == MetroItems.ITEM_FERRY_TICKET || this == MetroItems.ITEM_FERRY_TICKET_USED) {
            return MetroItems.ITEM_FERRY_TICKET_USED;
        }
        if (this == MetroItems.ITEM_CABLE_CAR_TICKET) {
            return MetroItems.ITEM_CABLE_CAR_TICKET;
        }
        return MetroItems.ITEM_SINGLE_TRIP_TICKET_USED;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level world, List<Component> tooltip, TooltipFlag context) {
        CompoundTag nbt = stack.getOrCreateTag();

        String stationName = nbt.getString(ENTERED_STATION).split("\\|")[0];
        if (nbt.contains(ENTERED_ZONE) && nbt.contains(ENTERED_STATION)) {
            tooltip.add(MALocalizationUtil.translatableText("tooltip.metropolis.ticket.entered_station", stationName));
        }

        MtrFareUtil.appendTransferTooltips(nbt, tooltip);

        if (nbt.contains(START_STATION) && nbt.contains(END_STATION)) {
            tooltip.add(MALocalizationUtil.translatableText("tooltip.metropolis.ticket.from_and_to", nbt.getString(START_STATION), nbt.getString(END_STATION)));
        }

        if (nbt.contains(GATE_NAME) && !nbt.getString(GATE_NAME).isEmpty()) {
            tooltip.add(MALocalizationUtil.translatableText("tooltip.metropolis.ticket.gate_name", nbt.getString(GATE_NAME)));
        }

        if (nbt.getBoolean(DAY_PASS)) {
            boolean valid = world == null || MtrFareUtil.isDayPassValid(world, nbt);
            tooltip.add(MALocalizationUtil.translatableText(valid
                    ? "tooltip.metropolis.ticket.day_pass_valid"
                    : "tooltip.metropolis.ticket.day_pass_expired"));
        } else if (nbt.contains(REMAINING_RIDES) && nbt.getInt(REMAINING_RIDES) > 1) {
            tooltip.add(MALocalizationUtil.translatableText("tooltip.metropolis.ticket.remaining_rides", nbt.getInt(REMAINING_RIDES)));
        }

        tooltip.add(MALocalizationUtil.translatableText("tooltip.metropolis.ticket.balance", nbt.getInt(BALANCE)));

        super.appendHoverText(stack, world, tooltip, context);
    }
}
