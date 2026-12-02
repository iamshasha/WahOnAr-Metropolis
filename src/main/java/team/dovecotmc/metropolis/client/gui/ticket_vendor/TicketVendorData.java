package team.dovecotmc.metropolis.client.gui.ticket_vendor;

import java.util.Map;

/**
 * @author Arrokoth
 * @project Metropolis
 * @copyright Copyright © 2024 Arrokoth All Rights Reserved.
 */
public class TicketVendorData {
    /** The server's fare from this vendor's station to each station, by station id. Empty outside a station. */
    public final Map<Long, Integer> fares;

    public TicketVendorData(Map<Long, Integer> fares) {
        this.fares = fares;
    }
}
