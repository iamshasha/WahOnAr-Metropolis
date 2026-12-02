package team.dovecotmc.metropolis.fare;

/**
 * What a player asks a ticket vendor or fare adjustment machine for. The client only names the request; the server
 * prices it and makes the item, so nothing the client sends is trusted as money or as an item.
 */
public enum VendorRequest {
    /** A paper ticket of a chosen value, paid from the MTR balance. */
    SINGLE_TRIP_VALUE(false),
    /** A paper ticket to a chosen station, priced by the server and paid from the MTR balance. */
    SINGLE_TRIP_TO(false),
    /** A new card, with the given number of currency items paid into the MTR balance. */
    IC_CARD(true),
    /** The given number of currency items paid into the MTR balance. */
    TOP_UP(true),
    /** An exit ticket from the fare adjustment machine, paid from the MTR balance. */
    EXIT_TICKET(false);

    public final boolean paidWithCurrency;

    VendorRequest(boolean paidWithCurrency) {
        this.paidWithCurrency = paidWithCurrency;
    }

    public static VendorRequest byId(int id) {
        VendorRequest[] values = values();
        return id >= 0 && id < values.length ? values[id] : null;
    }
}
