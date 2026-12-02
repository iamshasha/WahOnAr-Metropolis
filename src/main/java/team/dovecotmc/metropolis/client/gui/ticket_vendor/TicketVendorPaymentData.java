package team.dovecotmc.metropolis.client.gui.ticket_vendor;

import net.minecraft.network.chat.Component;
import team.dovecotmc.metropolis.fare.VendorRequest;

/**
 * @author Arrokoth
 * @project Metropolis
 * @copyright Copyright © 2024 Arrokoth All Rights Reserved.
 */
public class TicketVendorPaymentData {
    public final EnumTicketVendorPaymentType type;
    public final int value;
    public final Component[] descriptions;
    /** What to ask the server for when the player pays. */
    public final VendorRequest request;
    /** The request's amount: a ticket value or a number of currency items. */
    public final int requestValue;
    public final long stationId;

    public TicketVendorPaymentData(EnumTicketVendorPaymentType type, int value, Component[] descriptions, VendorRequest request, int requestValue, long stationId) {
        this.type = type;
        this.value = value;
        this.descriptions = descriptions;
        this.request = request;
        this.requestValue = requestValue;
        this.stationId = stationId;
    }

    public enum EnumTicketVendorPaymentType {
        SINGLE_TRIP,
        IC_CARD,
        IC_CARD_CHARGE
    }
}
