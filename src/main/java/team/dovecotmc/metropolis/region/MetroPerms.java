package team.dovecotmc.metropolis.region;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import team.dovecotmc.metropolis.abstractinterface.util.MALocalizationUtil;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The permission gate: who outranks whom, and which commands a rank may run.
 *
 * <p>Command rules apply to players only. The console, command blocks and datapack functions always
 * pass, which is the escape hatch if a rank is given a whitelist that locks its own admins out. The
 * rank administration commands are also always open to a level 4 operator for the same reason.
 *
 * @author AimedOrpheus
 * @project Metropolis
 */
public final class MetroPerms {
    /** Never gated, so a bad rule can always be undone from in game by an operator. */
    private static final List<String> ESCAPE_COMMANDS = Arrays.asList("metro_rank", "metro_perm");

    /** A vanilla level 4 operator sits at the top of the ladder whatever rank they hold. */
    public static final int OPERATOR_LEVEL = MetroRank.LEVEL_OWNER;

    private MetroPerms() {
    }

    /** Rank ids share the shape of region ids, so they are safe in lang keys and in the web panel. */
    public static boolean isValidRankId(String rankId) {
        return MetroRegions.isValidRegion(rankId);
    }

    public static String normaliseRank(String rankId) {
        return rankId.toLowerCase(Locale.ROOT);
    }

    /** The higher of the player's rank level and the level a vanilla operator implies. */
    public static int levelOf(ServerPlayer player) {
        int rank = MetroRegionData.get(player.server).rankLevel(player.getUUID());
        return player.hasPermissions(4) ? Math.max(rank, OPERATOR_LEVEL) : rank;
    }

    /** Level of an offline or online player by UUID; the operator bonus needs them online. */
    public static int levelOf(MinecraftServer server, UUID uuid) {
        ServerPlayer online = server.getPlayerList().getPlayer(uuid);
        return online != null ? levelOf(online) : MetroRegionData.get(server).rankLevel(uuid);
    }

    /**
     * Whether the actor may take a moderation action against the target.
     *
     * <p>Equal levels do not outrank each other, so two city owners cannot ban one another.
     */
    public static boolean outranks(ServerPlayer actor, UUID target) {
        if (actor.getUUID().equals(target)) {
            return false;
        }
        return levelOf(actor) > levelOf(actor.server, target);
    }

    /** True when this source may run the command line. Non players are never gated. */
    public static boolean mayRunCommand(CommandSourceStack source, String command) {
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            return true;
        }

        String root = MetroRank.normaliseCommand(command);
        if (root.isEmpty()) {
            return true;
        }
        if (source.hasPermission(4) && ESCAPE_COMMANDS.contains(root)) {
            return true;
        }

        return MetroRegionData.get(player.server).rank(player.getUUID()).allows(root);
    }

    /** The message shown when the gate refuses a command. */
    public static Component deniedMessage(String command) {
        return MALocalizationUtil.translatableText("command.metropolis.perm.denied",
                MetroRank.normaliseCommand(command)).withStyle(ChatFormatting.RED);
    }

    /**
     * Records and performs a kick.
     *
     * @return false when the actor does not outrank the target.
     */
    public static boolean kick(ServerPlayer actor, ServerPlayer target, String reason, String actorName) {
        if (actor != null && !outranks(actor, target.getUUID())) {
            return false;
        }
        applyKick(target, reason, actorName);
        return true;
    }

    /** Kick with no in game actor behind it, used by the console and the web panel. */
    public static void applyKick(ServerPlayer target, String reason, String actorName) {
        MetroRegionData data = MetroRegionData.get(target.server);
        data.recordKick(target.getUUID(), data.get(target.getUUID()).region,
                MetroRegions.trimReason(reason), actorName);
        target.connection.disconnect(MALocalizationUtil.translatableText(
                "misc.metropolis.kicked", reason.isEmpty()
                        ? MALocalizationUtil.translatableText("misc.metropolis.region_ban.no_reason")
                        : Component.literal(reason)));
    }
}
