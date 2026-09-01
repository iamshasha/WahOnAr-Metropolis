package team.dovecotmc.metropolis.client.gui.immigration;

import net.minecraft.network.chat.Component;
import team.dovecotmc.metropolis.abstractinterface.util.MALocalizationUtil;
import team.dovecotmc.metropolis.region.MetroLang;

import java.text.DateFormat;
import java.util.Date;

/**
 * Renders the server's timestamps in the viewer's own time zone.
 *
 * <p>The server decides <em>when</em> something happened and stores it as epoch milliseconds, which
 * carry no zone. Turning those milliseconds into a readable date only ever happens here, on the
 * client, so everyone reads bans and records in local time.
 *
 * @author AimedOrpheus
 * @project Metropolis
 */
public final class ImmigrationTime {
    // Follows the player's machine: DateFormat defaults to TimeZone.getDefault() and Locale.getDefault().
    private static final DateFormat DATE_FORMAT = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT);

    private ImmigrationTime() {
    }

    public static String at(long epochMillis) {
        synchronized (DATE_FORMAT) {
            return DATE_FORMAT.format(new Date(epochMillis));
        }
    }

    /** "permanent", or "start to end" in the viewer's time zone. */
    public static Component period(long start, long expiry) {
        if (expiry <= 0L) {
            return MALocalizationUtil.translatableText("misc.metropolis.region_ban.permanent");
        }
        return MALocalizationUtil.translatableText("misc.metropolis.region_ban.period", at(start), at(expiry));
    }

    public static Component reason(String reason) {
        return reason.isEmpty()
                ? MALocalizationUtil.translatableText("misc.metropolis.region_ban.no_reason")
                : Component.literal(reason);
    }

    /** Translated region name, falling back to the raw id for regions with no translation. */
    public static Component regionName(String region) {
        if (region == null || region.isEmpty()) {
            return MALocalizationUtil.translatableText("command.metropolis.id.no_region");
        }
        return MetroLang.text("region.metropolis." + region, region);
    }
}
