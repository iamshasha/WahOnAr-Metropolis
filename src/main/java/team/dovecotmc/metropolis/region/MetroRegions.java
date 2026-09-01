package team.dovecotmc.metropolis.region;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import team.dovecotmc.metropolis.Metropolis;
import team.dovecotmc.metropolis.abstractinterface.util.MALocalizationUtil;
import team.dovecotmc.metropolis.config.MetroConfig;
import team.dovecotmc.metropolis.item.ItemIDCard;
import team.dovecotmc.metropolis.network.MetroServerNetwork;
import team.dovecotmc.metropolis.region.web.MetroWebServer;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The "International ID" region system: commands, persistence hookup, the 72 hour stay prompt,
 * region bans and the immigration screen back end.
 *
 * @author AimedOrpheus
 * @project Metropolis
 */
public class MetroRegions {
    /** Region ids that ship with a translated name; servers may still invent their own. */
    public static final List<String> BUILTIN_REGIONS =
            Arrays.asList("srn", "woa", "wtc", "hsr", "bfr");

    /** How many characters of the player UUID make up the ID card number. */
    private static final int ID_DIGITS = 8;

    /** Keeps the screen packet well below the vanilla packet size limit on busy servers. */
    private static final int MAX_LISTED_PEOPLE = 200;
    /**
     * Other people's record books are summarised in the list; 200 people times a full 128 entry
     * book would blow past the custom payload size limit and drop the player from the server.
     */
    private static final int MAX_LISTED_RECORDS = 12;

    /** Region ids come from untrusted clients too, so they are held to the same shape everywhere. */
    private static final java.util.regex.Pattern REGION_PATTERN = java.util.regex.Pattern.compile("[a-z0-9_.+-]{1,32}");
    /** Reasons end up in save data; a modified client must not be able to write a novel. */
    public static final int MAX_REASON_LENGTH = 256;
    /** Prefix of the scoreboard tag that says which region a player is standing in. */
    public static final String TAG_PREFIX = "IN";

    private static final SimpleCommandExceptionType BAD_DURATION = new SimpleCommandExceptionType(
            MALocalizationUtil.translatableText("command.metropolis.region_ban.bad_duration"));
    private static final SimpleCommandExceptionType CONSOLE_ONLY = new SimpleCommandExceptionType(
            MALocalizationUtil.translatableText("command.metropolis.web.console_only"));
    private static final SimpleCommandExceptionType BAD_RANK = new SimpleCommandExceptionType(
            MALocalizationUtil.translatableText("command.metropolis.rank.unknown"));

    /** How often the area sweep runs. Five times a second: a border reads as instant, and a full
     * sweep is one bounding box test per player per registered area. */
    private static final int AREA_SWEEP_TICKS = 4;

    private static int tickCounter = 0;
    private static int areaTickCounter = 0;

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            registerGetId(dispatcher, "getid");
            registerGetId(dispatcher, "GetID");
            registerImmigration(dispatcher);
            registerSetRegion(dispatcher, "set_region", false);
            registerSetRegion(dispatcher, "set_start_region", true);
            registerRegionBan(dispatcher);
            registerRegionUnban(dispatcher);
            registerRegionNote(dispatcher, "region_warn", true);
            registerRegionNote(dispatcher, "region_note", false);
            registerRegionManager(dispatcher);
            registerRankCommands(dispatcher);
            registerPermCommands(dispatcher);
            registerKickCommand(dispatcher);
            registerLangCommands(dispatcher);
            registerWebCommands(dispatcher);
            registerAreaCommands(dispatcher);
        });

        ServerTickEvents.END_SERVER_TICK.register(MetroRegions::onServerTick);

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            MetroRegionData data = MetroRegionData.get(server);
            data.rememberName(handler.player.getUUID(), handler.player.getGameProfile().getName());
            // Tags do not survive a /tag sweep or a data wipe, so the mod restates the one it owns.
            String region = data.get(handler.player.getUUID()).region;
            if (!region.isEmpty()) {
                applyRegionTag(handler.player, data, region);
            }
            // Without this the client would render the shipped names until the next reload.
            MetroServerNetwork.sendLang(handler.player);
        });

        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            if (Metropolis.config.webEnabled && Metropolis.config.hasWebCredentials()) {
                MetroWebServer.start(server);
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> MetroWebServer.stop());
    }

    // region Shared helpers

    /** Region ids are case insensitive; the lower case form is the storage and lang key form. */
    public static String normalise(String region) {
        return region.toLowerCase(Locale.ROOT);
    }

    /** Translated region name: an administrator's override first, then the lang files, then the id. */
    public static Component regionName(String region) {
        return MetroLang.text("region.metropolis." + normalise(region), region);
    }

    /** The scoreboard tag a player wears while they are inside this region, e.g. {@code INWTC}. */
    public static String regionTag(String region) {
        return TAG_PREFIX + normalise(region).toUpperCase(Locale.ROOT);
    }

    /**
     * Moves a player through a stamped cross-border gate.
     *
     * <p>Refuses and bounces them when they are banned from the far side. Otherwise their current
     * region is updated, the tag for the region they left is removed and the new one is added.
     *
     * @return false when the gate must stay shut.
     */
    public static boolean crossBorder(ServerPlayer player, String region) {
        String target = normalise(region);
        if (target.isEmpty()) {
            // An unstamped gate is just a gate; it opens the way it always did.
            return true;
        }

        MetroRegionData data = MetroRegionData.get(player.server);
        MetroRegionData.Ban ban = data.activeBan(player.getUUID(), target);
        if (ban != null) {
            denyEntry(player, ban);
            return false;
        }

        boolean moved = !target.equals(data.get(player.getUUID()).region);
        data.setRegion(player.getUUID(), target);
        applyRegionTag(player, data, target);
        if (moved) {
            player.sendSystemMessage(MALocalizationUtil.translatableText(
                    "info.metropolis.region.entered", regionName(target), regionTag(target))
                    .withStyle(ChatFormatting.AQUA));
        }
        return true;
    }

    /** Swaps the region tags: every other known region's tag comes off, this one goes on. */
    public static void applyRegionTag(ServerPlayer player, MetroRegionData data, String region) {
        String wanted = regionTag(region);
        // Only tags this mod hands out are touched, so an unrelated INxxx tag is left alone.
        for (String known : data.knownRegions()) {
            String tag = regionTag(known);
            if (!tag.equals(wanted)) {
                player.removeTag(tag);
            }
        }
        player.addTag(wanted);
    }

    /**
     * Parses {@code 7d}, {@code 12h30m}, {@code 90s} and {@code perm}.
     *
     * @return milliseconds, 0 for a permanent ban, or -1 when the input is not a duration.
     */
    public static long parseDurationMillis(String input) {
        String text = input.toLowerCase(Locale.ROOT);
        if (text.equals("perm") || text.equals("permanent") || text.equals("forever")) {
            return 0L;
        }

        long total = 0L;
        StringBuilder digits = new StringBuilder();
        boolean parsedAny = false;
        for (char c : text.toCharArray()) {
            if (Character.isDigit(c)) {
                digits.append(c);
                continue;
            }
            if (digits.length() == 0) {
                return -1L;
            }

            long unit = switch (c) {
                case 's' -> 1000L;
                case 'm' -> 60_000L;
                case 'h' -> 3_600_000L;
                case 'd' -> 86_400_000L;
                default -> -1L;
            };
            if (unit < 0L) {
                return -1L;
            }

            try {
                total = Math.addExact(total, Math.multiplyExact(Long.parseLong(digits.toString()), unit));
            } catch (ArithmeticException | NumberFormatException e) {
                return -1L;
            }
            digits.setLength(0);
            parsedAny = true;
        }

        return digits.length() > 0 || !parsedAny || total <= 0L ? -1L : total;
    }

    /** First few digits of the player UUID, grouped for readability. */
    public static String idNumber(UUID uuid) {
        String hex = uuid.toString().replace("-", "").substring(0, ID_DIGITS).toUpperCase(Locale.ROOT);
        return hex.substring(0, ID_DIGITS / 2) + "-" + hex.substring(ID_DIGITS / 2);
    }

    public static boolean isValidRegion(String region) {
        return region != null && REGION_PATTERN.matcher(region).matches();
    }

    public static String trimReason(String reason) {
        return reason.length() <= MAX_REASON_LENGTH ? reason : reason.substring(0, MAX_REASON_LENGTH);
    }

    /** True when this player may act on the given region: highest OP level or its city manager. */
    public static boolean mayManage(ServerPlayer player, String region) {
        return player.hasPermissions(4)
                || MetroRegionData.get(player.server).manages(player.getUUID(), normalise(region));
    }

    // endregion

    // region Commands

    /** Command blocks, the console and datapack functions may run it; players need the highest OP level. */
    private static boolean isOperatorSource(CommandSourceStack source) {
        return source.hasPermission(4) || !(source.getEntity() instanceof Player);
    }

    private static void registerGetId(CommandDispatcher<CommandSourceStack> dispatcher, String name) {
        dispatcher.register(Commands.literal(name)
                .executes(ctx -> {
                    showId(ctx.getSource().getPlayerOrException());
                    return 1;
                })
                .then(Commands.literal("update_start_region")
                        .executes(ctx -> updateStartRegion(ctx.getSource().getPlayerOrException())))
                .then(Commands.literal("bans")
                        .executes(ctx -> openImmigration(ctx.getSource().getPlayerOrException()))));
    }

    private static void registerImmigration(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("immigration")
                .executes(ctx -> openImmigration(ctx.getSource().getPlayerOrException())));
    }

    private static int openImmigration(ServerPlayer player) {
        MetroServerNetwork.openImmigrationScreen(player, snapshotFor(player));
        return 1;
    }

    private static void registerSetRegion(CommandDispatcher<CommandSourceStack> dispatcher, String name, boolean start) {
        dispatcher.register(Commands.literal(name)
                .requires(MetroRegions::isOperatorSource)
                .then(Commands.argument("targets", EntityArgument.players())
                        .then(regionArgument()
                                .executes(ctx -> {
                                    Collection<ServerPlayer> targets = EntityArgument.getPlayers(ctx, "targets");
                                    String region = normalise(StringArgumentType.getString(ctx, "region"));
                                    MetroRegionData data = MetroRegionData.get(ctx.getSource().getServer());

                                    int changed = 0;
                                    for (ServerPlayer target : targets) {
                                        MetroRegionData.Ban ban = data.activeBan(target.getUUID(), region);
                                        if (ban != null) {
                                            // Banned: the border refuses them instead of moving them across.
                                            denyEntry(target, ban);
                                            ctx.getSource().sendFailure(MALocalizationUtil.translatableText(
                                                    "command.metropolis.set_region.denied",
                                                    target.getGameProfile().getName(), regionName(region)));
                                            continue;
                                        }

                                        if (start) {
                                            data.setStartRegion(target.getUUID(), region);
                                        } else {
                                            data.setRegion(target.getUUID(), region);
                                        }
                                        target.sendSystemMessage(MALocalizationUtil.translatableText(
                                                start ? "command.metropolis.set_start_region.notify" : "command.metropolis.set_region.notify",
                                                regionName(region)));
                                        changed++;
                                    }

                                    int finalChanged = changed;
                                    ctx.getSource().sendSuccess(() -> MALocalizationUtil.translatableText(
                                            start ? "command.metropolis.set_start_region.success" : "command.metropolis.set_region.success",
                                            finalChanged, regionName(region)), true);
                                    return changed;
                                }))));
    }

    private static void registerRegionBan(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("region_ban")
                .requires(MetroRegions::isOperatorSource)
                .then(Commands.argument("targets", EntityArgument.players())
                        .then(regionArgument()
                                .then(Commands.argument("duration", StringArgumentType.word())
                                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                                new String[]{"1h", "1d", "7d", "30d", "perm"}, builder))
                                        .executes(ctx -> applyBan(ctx.getSource(),
                                                EntityArgument.getPlayers(ctx, "targets"),
                                                StringArgumentType.getString(ctx, "region"),
                                                StringArgumentType.getString(ctx, "duration"),
                                                ""))
                                        .then(Commands.argument("reason", StringArgumentType.greedyString())
                                                .executes(ctx -> applyBan(ctx.getSource(),
                                                        EntityArgument.getPlayers(ctx, "targets"),
                                                        StringArgumentType.getString(ctx, "region"),
                                                        StringArgumentType.getString(ctx, "duration"),
                                                        StringArgumentType.getString(ctx, "reason"))))))));
    }

    private static void registerRegionUnban(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("region_unban")
                .requires(MetroRegions::isOperatorSource)
                .then(Commands.argument("targets", EntityArgument.players())
                        .then(regionArgument()
                                .executes(ctx -> {
                                    Collection<ServerPlayer> targets = EntityArgument.getPlayers(ctx, "targets");
                                    String region = normalise(StringArgumentType.getString(ctx, "region"));
                                    MetroRegionData data = MetroRegionData.get(ctx.getSource().getServer());

                                    int lifted = 0;
                                    for (ServerPlayer target : targets) {
                                        if (data.unban(target.getUUID(), region, ctx.getSource().getTextName())) {
                                            lifted++;
                                            target.sendSystemMessage(MALocalizationUtil.translatableText(
                                                            "command.metropolis.region_unban.notify", regionName(region))
                                                    .withStyle(ChatFormatting.GREEN));
                                        }
                                    }

                                    int finalLifted = lifted;
                                    ctx.getSource().sendSuccess(() -> MALocalizationUtil.translatableText(
                                            "command.metropolis.region_unban.success", finalLifted, regionName(region)), true);
                                    return lifted;
                                }))));
    }

    private static void registerRegionNote(CommandDispatcher<CommandSourceStack> dispatcher, String name, boolean warning) {
        dispatcher.register(Commands.literal(name)
                .requires(MetroRegions::isOperatorSource)
                .then(Commands.argument("targets", EntityArgument.players())
                        .then(regionArgument()
                                .then(Commands.argument("reason", StringArgumentType.greedyString())
                                        .executes(ctx -> {
                                            Collection<ServerPlayer> targets = EntityArgument.getPlayers(ctx, "targets");
                                            String region = normalise(StringArgumentType.getString(ctx, "region"));
                                            String reason = StringArgumentType.getString(ctx, "reason");
                                            String actor = ctx.getSource().getTextName();
                                            MetroRegionData data = MetroRegionData.get(ctx.getSource().getServer());

                                            for (ServerPlayer target : targets) {
                                                if (warning) {
                                                    data.warn(target.getUUID(), region, reason, actor);
                                                    target.sendSystemMessage(MALocalizationUtil.translatableText(
                                                                    "command.metropolis.region_warn.notify", regionName(region), reason)
                                                            .withStyle(ChatFormatting.YELLOW));
                                                } else {
                                                    data.note(target.getUUID(), region, reason, actor);
                                                }
                                            }

                                            ctx.getSource().sendSuccess(() -> MALocalizationUtil.translatableText(
                                                    warning ? "command.metropolis.region_warn.success" : "command.metropolis.region_note.success",
                                                    targets.size(), regionName(region)), true);
                                            return targets.size();
                                        })))));
    }

    private static void registerRegionManager(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("region_manager")
                .requires(MetroRegions::isOperatorSource)
                .then(Commands.literal("add")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .then(regionArgument()
                                        .executes(ctx -> changeManagers(ctx.getSource(),
                                                EntityArgument.getPlayers(ctx, "targets"),
                                                StringArgumentType.getString(ctx, "region"), true)))))
                .then(Commands.literal("remove")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .then(regionArgument()
                                        .executes(ctx -> changeManagers(ctx.getSource(),
                                                EntityArgument.getPlayers(ctx, "targets"),
                                                StringArgumentType.getString(ctx, "region"), false))))));
    }

    private static int changeManagers(CommandSourceStack source, Collection<ServerPlayer> targets, String rawRegion, boolean add) {
        String region = normalise(rawRegion);
        MetroRegionData data = MetroRegionData.get(source.getServer());

        int changed = 0;
        for (ServerPlayer target : targets) {
            boolean ok = add ? data.addManager(target.getUUID(), region) : data.removeManager(target.getUUID(), region);
            if (ok) {
                changed++;
                target.sendSystemMessage(MALocalizationUtil.translatableText(
                                add ? "command.metropolis.region_manager.granted" : "command.metropolis.region_manager.revoked",
                                regionName(region))
                        .withStyle(ChatFormatting.AQUA));
            }
        }

        int finalChanged = changed;
        source.sendSuccess(() -> MALocalizationUtil.translatableText(
                add ? "command.metropolis.region_manager.add_success" : "command.metropolis.region_manager.remove_success",
                finalChanged, regionName(region)), true);
        return changed;
    }

    // region Ranks, permissions and kicks

    private static void registerRankCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("metro_rank")
                .requires(MetroRegions::isOperatorSource)
                .then(Commands.literal("list")
                        .executes(ctx -> listRanks(ctx.getSource())))
                .then(Commands.literal("set")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .then(rankArgument()
                                        .executes(ctx -> setRanks(ctx.getSource(),
                                                EntityArgument.getPlayers(ctx, "targets"),
                                                StringArgumentType.getString(ctx, "rank"))))))
                .then(Commands.literal("of")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(ctx -> {
                                    MetroRegionData data = MetroRegionData.get(ctx.getSource().getServer());
                                    Collection<ServerPlayer> targets = EntityArgument.getPlayers(ctx, "targets");
                                    for (ServerPlayer target : targets) {
                                        ctx.getSource().sendSuccess(() -> MALocalizationUtil.translatableText(
                                                "command.metropolis.rank.of",
                                                target.getGameProfile().getName(),
                                                data.rankId(target.getUUID()),
                                                MetroPerms.levelOf(target)), false);
                                    }
                                    return targets.size();
                                })))
                .then(Commands.literal("create")
                        .then(Commands.argument("rank", StringArgumentType.word())
                                .then(Commands.argument("level", IntegerArgumentType.integer(0, 100))
                                        .executes(ctx -> {
                                            String rankId = MetroPerms.normaliseRank(StringArgumentType.getString(ctx, "rank"));
                                            if (!MetroPerms.isValidRankId(rankId)) {
                                                throw BAD_RANK.create();
                                            }
                                            MetroRank created = MetroRegionData.get(ctx.getSource().getServer())
                                                    .createRank(rankId, IntegerArgumentType.getInteger(ctx, "level"));
                                            if (created == null) {
                                                ctx.getSource().sendFailure(MALocalizationUtil.translatableText(
                                                        "command.metropolis.rank.exists", rankId));
                                                return 0;
                                            }
                                            ctx.getSource().sendSuccess(() -> MALocalizationUtil.translatableText(
                                                    "command.metropolis.rank.created", rankId, created.level), true);
                                            return 1;
                                        }))))
                .then(Commands.literal("delete")
                        .then(rankArgument()
                                .executes(ctx -> {
                                    String rankId = MetroPerms.normaliseRank(StringArgumentType.getString(ctx, "rank"));
                                    if (!MetroRegionData.get(ctx.getSource().getServer()).deleteRank(rankId)) {
                                        ctx.getSource().sendFailure(MALocalizationUtil.translatableText(
                                                "command.metropolis.rank.undeletable", rankId));
                                        return 0;
                                    }
                                    ctx.getSource().sendSuccess(() -> MALocalizationUtil.translatableText(
                                            "command.metropolis.rank.deleted", rankId), true);
                                    return 1;
                                })))
                .then(Commands.literal("default")
                        .then(rankArgument()
                                .executes(ctx -> {
                                    String rankId = MetroPerms.normaliseRank(StringArgumentType.getString(ctx, "rank"));
                                    if (!MetroRegionData.get(ctx.getSource().getServer()).setDefaultRank(rankId)) {
                                        throw BAD_RANK.create();
                                    }
                                    ctx.getSource().sendSuccess(() -> MALocalizationUtil.translatableText(
                                            "command.metropolis.rank.default_set", rankId), true);
                                    return 1;
                                }))));
    }

    private static int listRanks(CommandSourceStack source) {
        MetroRegionData data = MetroRegionData.get(source.getServer());
        source.sendSuccess(() -> MALocalizationUtil.translatableText("command.metropolis.rank.list_header",
                data.defaultRank()).withStyle(ChatFormatting.GOLD), false);
        data.allRanks().values().forEach(rank -> source.sendSuccess(() -> MALocalizationUtil.translatableText(
                "command.metropolis.rank.list_line", rank.id, rank.level,
                MALocalizationUtil.translatableText("misc.metropolis.perm_mode." + rank.mode.name().toLowerCase(Locale.ROOT)),
                rank.commands().isEmpty()
                        ? MALocalizationUtil.translatableText("command.metropolis.perm.none")
                        : Component.literal(String.join(", ", rank.commands()))), false));
        return data.allRanks().size();
    }

    private static int setRanks(CommandSourceStack source, Collection<ServerPlayer> targets, String rawRank)
            throws CommandSyntaxException {
        String rankId = MetroPerms.normaliseRank(rawRank);
        MetroRegionData data = MetroRegionData.get(source.getServer());
        if (data.rankDef(rankId) == null) {
            throw BAD_RANK.create();
        }

        String actor = source.getTextName();
        for (ServerPlayer target : targets) {
            data.setRank(target.getUUID(), rankId, actor);
            target.sendSystemMessage(MALocalizationUtil.translatableText("command.metropolis.rank.notify", rankId)
                    .withStyle(ChatFormatting.AQUA));
        }

        source.sendSuccess(() -> MALocalizationUtil.translatableText("command.metropolis.rank.set_success",
                targets.size(), rankId), true);
        return targets.size();
    }

    private static void registerPermCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("metro_perm")
                .requires(MetroRegions::isOperatorSource)
                .then(rankArgument()
                        .then(Commands.literal("mode")
                                .then(Commands.argument("mode", StringArgumentType.word())
                                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                                new String[]{"blacklist", "whitelist"}, builder))
                                        .executes(ctx -> {
                                            MetroRank rank = requireRank(ctx.getSource(), StringArgumentType.getString(ctx, "rank"));
                                            rank.mode = MetroRank.Mode.of(StringArgumentType.getString(ctx, "mode"));
                                            MetroRegionData.get(ctx.getSource().getServer()).setDirty();
                                            ctx.getSource().sendSuccess(() -> MALocalizationUtil.translatableText(
                                                    "command.metropolis.perm.mode_set", rank.id,
                                                    modeName(rank)), true);
                                            return 1;
                                        })))
                        .then(Commands.literal("add")
                                .then(commandArgument()
                                        .executes(ctx -> changeCommandRule(ctx.getSource(),
                                                StringArgumentType.getString(ctx, "rank"),
                                                StringArgumentType.getString(ctx, "command"), true))))
                        .then(Commands.literal("remove")
                                .then(commandArgument()
                                        .executes(ctx -> changeCommandRule(ctx.getSource(),
                                                StringArgumentType.getString(ctx, "rank"),
                                                StringArgumentType.getString(ctx, "command"), false))))
                        .then(Commands.literal("clear")
                                .executes(ctx -> {
                                    MetroRank rank = requireRank(ctx.getSource(), StringArgumentType.getString(ctx, "rank"));
                                    rank.clearCommands();
                                    MetroRegionData.get(ctx.getSource().getServer()).setDirty();
                                    ctx.getSource().sendSuccess(() -> MALocalizationUtil.translatableText(
                                            "command.metropolis.perm.cleared", rank.id), true);
                                    return 1;
                                }))
                        .then(Commands.literal("list")
                                .executes(ctx -> {
                                    MetroRank rank = requireRank(ctx.getSource(), StringArgumentType.getString(ctx, "rank"));
                                    ctx.getSource().sendSuccess(() -> MALocalizationUtil.translatableText(
                                            "command.metropolis.perm.list", rank.id, modeName(rank),
                                            rank.commands().isEmpty()
                                                    ? MALocalizationUtil.translatableText("command.metropolis.perm.none")
                                                    : Component.literal(String.join(", ", rank.commands()))), false);
                                    return rank.commands().size();
                                }))));
    }

    private static Component modeName(MetroRank rank) {
        return MALocalizationUtil.translatableText(
                "misc.metropolis.perm_mode." + rank.mode.name().toLowerCase(Locale.ROOT));
    }

    private static MetroRank requireRank(CommandSourceStack source, String rawRank) throws CommandSyntaxException {
        MetroRank rank = MetroRegionData.get(source.getServer()).rankDef(MetroPerms.normaliseRank(rawRank));
        if (rank == null) {
            throw BAD_RANK.create();
        }
        return rank;
    }

    private static int changeCommandRule(CommandSourceStack source, String rawRank, String command, boolean add)
            throws CommandSyntaxException {
        MetroRank rank = requireRank(source, rawRank);
        boolean changed = add ? rank.addCommand(command) : rank.removeCommand(command);
        if (!changed) {
            source.sendFailure(MALocalizationUtil.translatableText("command.metropolis.perm.unchanged",
                    MetroRank.normaliseCommand(command), rank.id));
            return 0;
        }

        MetroRegionData.get(source.getServer()).setDirty();
        source.sendSuccess(() -> MALocalizationUtil.translatableText(
                add ? "command.metropolis.perm.added" : "command.metropolis.perm.removed",
                MetroRank.normaliseCommand(command), rank.id, modeName(rank)), true);
        return 1;
    }

    private static void registerKickCommand(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("metro_kick")
                .requires(source -> isOperatorSource(source) || isRegionManagerSource(source))
                .then(Commands.argument("targets", EntityArgument.players())
                        .executes(ctx -> applyKicks(ctx.getSource(), EntityArgument.getPlayers(ctx, "targets"), ""))
                        .then(Commands.argument("reason", StringArgumentType.greedyString())
                                .executes(ctx -> applyKicks(ctx.getSource(),
                                        EntityArgument.getPlayers(ctx, "targets"),
                                        StringArgumentType.getString(ctx, "reason"))))));
    }

    /** City owners may clear their own region without holding the highest operator level. */
    private static boolean isRegionManagerSource(CommandSourceStack source) {
        return source.getEntity() instanceof ServerPlayer player
                && !MetroRegionData.get(player.server).managedRegions(player.getUUID()).isEmpty();
    }

    private static int applyKicks(CommandSourceStack source, Collection<ServerPlayer> targets, String reason) {
        ServerPlayer actor = source.getEntity() instanceof ServerPlayer player ? player : null;
        String actorName = source.getTextName();
        String trimmed = trimReason(reason);

        int kicked = 0;
        for (ServerPlayer target : targets) {
            if (actor != null && !MetroPerms.outranks(actor, target.getUUID())) {
                source.sendFailure(MALocalizationUtil.translatableText("command.metropolis.kick.outranked",
                        target.getGameProfile().getName()));
                continue;
            }
            MetroPerms.applyKick(target, trimmed, actorName);
            kicked++;
        }

        int finalKicked = kicked;
        source.sendSuccess(() -> MALocalizationUtil.translatableText("command.metropolis.kick.success", finalKicked), true);
        return kicked;
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> rankArgument() {
        return Commands.argument("rank", StringArgumentType.word())
                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                        MetroRegionData.get(ctx.getSource().getServer()).allRanks().keySet(), builder));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> commandArgument() {
        return Commands.argument("command", StringArgumentType.word())
                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                        ctx.getSource().getServer().getCommands().getDispatcher().getRoot().getChildren().stream()
                                .map(com.mojang.brigadier.tree.CommandNode::getName).toList(), builder));
    }

    // endregion

    // region Custom translations

    private static void registerLangCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("metro_lang")
                .requires(MetroRegions::isOperatorSource)
                .then(Commands.literal("reload")
                        .executes(ctx -> {
                            // Re-reads config/metropolis/common.json, so a hand edit needs no restart.
                            MetroConfig.reload();
                            pushLang(ctx.getSource().getServer());
                            ctx.getSource().sendSuccess(() -> MALocalizationUtil.translatableText(
                                    "command.metropolis.lang.reloaded", MetroLang.size()), true);
                            return MetroLang.size();
                        }))
                .then(Commands.literal("list")
                        .executes(ctx -> {
                            if (MetroLang.all().isEmpty()) {
                                ctx.getSource().sendSuccess(() -> MALocalizationUtil.translatableText(
                                        "command.metropolis.lang.empty"), false);
                                return 0;
                            }
                            MetroLang.all().forEach((key, value) -> ctx.getSource().sendSuccess(() -> 
                                    MALocalizationUtil.translatableText("command.metropolis.lang.line", key, value), false));
                            return MetroLang.size();
                        }))
                .then(Commands.literal("set")
                        .then(Commands.argument("key", StringArgumentType.word())
                                .then(Commands.argument("value", StringArgumentType.greedyString())
                                        .executes(ctx -> setLang(ctx.getSource(),
                                                StringArgumentType.getString(ctx, "key"),
                                                StringArgumentType.getString(ctx, "value"))))))
                .then(Commands.literal("unset")
                        .then(Commands.argument("key", StringArgumentType.word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(MetroLang.all().keySet(), builder))
                                .executes(ctx -> setLang(ctx.getSource(),
                                        StringArgumentType.getString(ctx, "key"), null)))));
    }

    private static int setLang(CommandSourceStack source, String key, String value) {
        Metropolis.config.setCustomLang(key, value);
        pushLang(source.getServer());
        source.sendSuccess(() -> MALocalizationUtil.translatableText(
                value == null ? "command.metropolis.lang.unset" : "command.metropolis.lang.set",
                key, value == null ? "" : value), true);
        return 1;
    }

    /** Every client renders from its own copy, so a change has to be pushed to all of them. */
    private static void pushLang(MinecraftServer server) {
        server.getPlayerList().getPlayers().forEach(MetroServerNetwork::sendLang);
    }

    // endregion

    private static void registerWebCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("metro_web")
                .requires(MetroRegions::isOperatorSource)
                .then(Commands.literal("login")
                        .then(Commands.argument("username", StringArgumentType.word())
                                .then(Commands.argument("pin", StringArgumentType.word())
                                        .executes(ctx -> {
                                            // A PIN typed in chat would be visible to anyone watching, so the
                                            // console (or a command block) is the only place this may run.
                                            if (ctx.getSource().getEntity() != null) {
                                                throw CONSOLE_ONLY.create();
                                            }
                                            Metropolis.config.setWebCredentials(
                                                    StringArgumentType.getString(ctx, "username"),
                                                    StringArgumentType.getString(ctx, "pin"));
                                            ctx.getSource().sendSuccess(() -> 
                                                    MALocalizationUtil.translatableText("command.metropolis.web.credentials_set"), true);
                                            return 1;
                                        }))))
                .then(Commands.literal("start")
                        .executes(ctx -> {
                            // Picks up a hand edit to web_bind_address or web_port without a restart.
                            MetroConfig.reload();
                            Metropolis.config.setWebEnabled(true);
                            String result = MetroWebServer.start(ctx.getSource().getServer());
                            ctx.getSource().sendSuccess(() -> 
                                    MALocalizationUtil.translatableText("command.metropolis.web." + result,
                                            Metropolis.config.webBindAddress, Metropolis.config.webPort), true);
                            return "started".equals(result) ? 1 : 0;
                        }))
                .then(Commands.literal("stop")
                        .executes(ctx -> {
                            Metropolis.config.setWebEnabled(false);
                            MetroWebServer.stop();
                            ctx.getSource().sendSuccess(() -> 
                                    MALocalizationUtil.translatableText("command.metropolis.web.stopped"), true);
                            return 1;
                        }))
                .then(Commands.literal("restart")
                        .executes(ctx -> {
                            MetroConfig.reload();
                            MetroWebServer.stop();
                            Metropolis.config.setWebEnabled(true);
                            String result = MetroWebServer.start(ctx.getSource().getServer());
                            ctx.getSource().sendSuccess(() -> 
                                    MALocalizationUtil.translatableText("command.metropolis.web." + result,
                                            Metropolis.config.webBindAddress, Metropolis.config.webPort), true);
                            return "started".equals(result) ? 1 : 0;
                        }))
                .then(Commands.literal("status")
                        .executes(ctx -> {
                            // Reports the socket that is actually open, not what the config file wishes for.
                            boolean running = MetroWebServer.isRunning();
                            ctx.getSource().sendSuccess(() -> MALocalizationUtil.translatableText(
                                    running ? "command.metropolis.web.status_running" : "command.metropolis.web.status_stopped",
                                    Metropolis.config.webBindAddress, Metropolis.config.webPort), false);
                            if (running) {
                                ctx.getSource().sendSuccess(() -> MALocalizationUtil.translatableText(
                                        "command.metropolis.web.status_bound", MetroWebServer.boundAddress()), false);
                            }
                            if (!Metropolis.config.hasWebCredentials()) {
                                ctx.getSource().sendSuccess(() -> MALocalizationUtil.translatableText(
                                        "command.metropolis.web.status_no_credentials")
                                        .withStyle(ChatFormatting.RED), false);
                            }
                            return 1;
                        })));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> regionArgument() {
        return Commands.argument("region", StringArgumentType.word())
                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                        MetroRegionData.get(ctx.getSource().getServer()).knownRegions(), builder));
    }

    private static int applyBan(CommandSourceStack source, Collection<ServerPlayer> targets,
                                String rawRegion, String duration, String reason) throws CommandSyntaxException {
        long millis = parseDurationMillis(duration);
        if (millis < 0L) {
            throw BAD_DURATION.create();
        }

        String region = normalise(rawRegion);
        long now = System.currentTimeMillis();
        MetroRegionData data = MetroRegionData.get(source.getServer());

        for (ServerPlayer target : targets) {
            MetroRegionData.Ban ban = new MetroRegionData.Ban(
                    region, reason, source.getTextName(), now, millis == 0L ? 0L : now + millis);
            data.ban(target.getUUID(), ban);
            notifyBanned(target, ban);
        }

        source.sendSuccess(() -> MALocalizationUtil.translatableText("command.metropolis.region_ban.success",
                targets.size(), regionName(region)), true);
        return targets.size();
    }

    private static void showId(ServerPlayer player) {
        MetroRegionData data = MetroRegionData.get(player.server);
        MetroRegionData.Entry entry = data.get(player.getUUID());
        Component region = entry.startRegion.isEmpty()
                ? MALocalizationUtil.translatableText("command.metropolis.id.no_region")
                : regionName(entry.startRegion);

        player.sendSystemMessage(MALocalizationUtil.translatableText("command.metropolis.id.header")
                .withStyle(ChatFormatting.GOLD));
        player.sendSystemMessage(MALocalizationUtil.translatableText("command.metropolis.id.name", player.getGameProfile().getName()));
        player.sendSystemMessage(MALocalizationUtil.translatableText("command.metropolis.id.number", idNumber(player.getUUID())));
        player.sendSystemMessage(MALocalizationUtil.translatableText("command.metropolis.id.generation", entry.idGeneration));
        player.sendSystemMessage(MALocalizationUtil.translatableText("command.metropolis.id.region", region));
        player.sendSystemMessage(openImmigrationButton());

        if (entry.canChangeStartRegion()) {
            player.sendSystemMessage(changeStartRegionPrompt());
        }
    }

    private static int updateStartRegion(ServerPlayer player) {
        MetroRegionData data = MetroRegionData.get(player.server);
        MetroRegionData.Entry entry = data.get(player.getUUID());
        if (!entry.canChangeStartRegion()) {
            player.sendSystemMessage(MALocalizationUtil.translatableText("command.metropolis.region.not_eligible")
                    .withStyle(ChatFormatting.RED));
            return 0;
        }

        String region = entry.region;
        data.setStartRegion(player.getUUID(), region);
        player.sendSystemMessage(MALocalizationUtil.translatableText("command.metropolis.region.updated", regionName(region))
                .withStyle(ChatFormatting.GREEN));
        return 1;
    }

    // endregion

    // region Border enforcement

    /** Tells a player they were just banned and, if they are standing in that region, shows them out. */
    public static void notifyBanned(ServerPlayer player, MetroRegionData.Ban ban) {
        // The server owns the timestamps; the client turns them into a date in its own time zone.
        MetroServerNetwork.sendBanNotice(player, ban.region, ban.reason, ban.start, ban.expiry, false);
        player.sendSystemMessage(openImmigrationButton());

        if (ban.region.equals(MetroRegionData.get(player.server).get(player.getUUID()).region)) {
            denyEntry(player, ban);
        }
    }

    /** Bounces the player away from the border and tells them why. */
    public static void denyEntry(ServerPlayer player, MetroRegionData.Ban ban) {
        Vec3 look = player.getLookAngle();
        Vec3 back = new Vec3(-look.x, 0.0, -look.z);
        if (back.lengthSqr() < 1.0E-4) {
            back = new Vec3(0.0, 0.0, 1.0);
        }
        back = back.normalize().scale(1.2);
        player.setDeltaMovement(back.x, 0.42, back.z);
        player.hurtMarked = true; // Makes the server push the new velocity to the client.

        MetroServerNetwork.sendBanNotice(player, ban.region, ban.reason, ban.start, ban.expiry, true);
    }

    // endregion

    // region Immigration screen

    /** Everything the immigration screen shows this player, as one tag. */
    public static CompoundTag snapshotFor(ServerPlayer player) {
        MinecraftServer server = player.server;
        MetroRegionData data = MetroRegionData.get(server);
        UUID uuid = player.getUUID();

        CompoundTag root = new CompoundTag();
        root.put("self", playerTag(server, data, uuid, player.getGameProfile().getName(), Integer.MAX_VALUE));
        root.putBoolean("is_op", player.hasPermissions(4));
        root.putInt("level", MetroPerms.levelOf(player));
        root.putString("default_rank", data.defaultRank());

        // The rank table is small and the same for everyone, so the whole thing rides along.
        ListTag ranksTag = new ListTag();
        data.allRanks().values().forEach(rank -> {
            CompoundTag rankTag = rank.save();
            rankTag.putString("id", rank.id);
            ranksTag.add(rankTag);
        });
        root.put("ranks", ranksTag);

        Set<String> managed = new HashSet<>(data.managedRegions(uuid));
        ListTag managedTag = new ListTag();
        managed.forEach(region -> managedTag.add(StringTag.valueOf(region)));
        root.put("manages", managedTag);

        ListTag regionsTag = new ListTag();
        data.knownRegions().forEach(region -> regionsTag.add(StringTag.valueOf(region)));
        root.put("regions", regionsTag);

        // Managers see the people they are responsible for; operators see everyone.
        ListTag peopleTag = new ListTag();
        if (player.hasPermissions(4) || !managed.isEmpty()) {
            for (Map.Entry<UUID, MetroRegionData.Entry> other : data.allEntries().entrySet()) {
                MetroRegionData.Entry entry = other.getValue();
                boolean relevant = player.hasPermissions(4)
                        || managed.contains(entry.region)
                        || managed.contains(entry.startRegion)
                        || entry.bans.keySet().stream().anyMatch(managed::contains);
                if (relevant) {
                    peopleTag.add(playerTag(server, data, other.getKey(), entry.name, MAX_LISTED_RECORDS));
                }
                if (peopleTag.size() >= MAX_LISTED_PEOPLE) {
                    // ponytail: the screen is a browser, not a census; the web panel has the full list.
                    break;
                }
            }
        }
        root.put("people", peopleTag);

        return root;
    }

    private static CompoundTag playerTag(MinecraftServer server, MetroRegionData data, UUID uuid,
                                         String fallbackName, int recordLimit) {
        MetroRegionData.Entry entry = data.get(uuid);
        ServerPlayer online = server.getPlayerList().getPlayer(uuid);

        CompoundTag tag = new CompoundTag();
        tag.putUUID("uuid", uuid);
        tag.putString("name", online != null ? online.getGameProfile().getName()
                : (fallbackName == null || fallbackName.isEmpty() ? uuid.toString() : fallbackName));
        tag.putBoolean("online", online != null);
        tag.putString("id_number", idNumber(uuid));
        tag.putInt("id_generation", entry.idGeneration);
        tag.putString("start_region", entry.startRegion);
        tag.putString("region", entry.region);
        tag.putLong("seconds", entry.seconds);
        tag.putBoolean("can_change_start_region", entry.canChangeStartRegion());
        tag.putString("rank", data.rankId(uuid));
        tag.putInt("rank_level", online != null ? MetroPerms.levelOf(online) : data.rankLevel(uuid));

        ListTag bansTag = new ListTag();
        data.activeBans(uuid).forEach(ban -> bansTag.add(ban.save()));
        tag.put("bans", bansTag);

        ListTag recordsTag = new ListTag();
        int firstRecord = Math.max(0, entry.records.size() - recordLimit);
        for (int i = firstRecord; i < entry.records.size(); i++) {
            recordsTag.add(entry.records.get(i).save());
        }
        tag.put("records", recordsTag);

        ListTag managesTag = new ListTag();
        data.managedRegions(uuid).forEach(region -> managesTag.add(StringTag.valueOf(region)));
        tag.put("manages", managesTag);

        return tag;
    }

    /** Handles one action sent from the immigration screen. Permission is checked here, not on the client. */
    public static void handleScreenAction(ServerPlayer player, CompoundTag payload) {
        MetroRegionData data = MetroRegionData.get(player.server);
        String action = payload.getString("action");
        String region = normalise(payload.getString("region"));
        String reason = trimReason(payload.getString("reason"));
        String actor = player.getGameProfile().getName();

        switch (action) {
            case "refresh" -> {
                // Nothing to do; the snapshot below is the answer.
            }
            case "update_start_region" -> updateStartRegion(player);
            case "reissue_id" -> {
                int generation = data.reissueId(player.getUUID(), actor);
                // Everyone else's copy is now stale; the holder's own card is restamped so a
                // reissue does not leave them stranded without a card.
                reissueHeldCards(player, generation);
                player.sendSystemMessage(MALocalizationUtil.translatableText(
                                "command.metropolis.id.reissued", idNumber(player.getUUID()), generation)
                        .withStyle(ChatFormatting.GREEN));
            }
            case "ban", "unban", "warn", "note" -> {
                if (!payload.hasUUID("target") || !isValidRegion(region) || !mayManage(player, region)) {
                    player.sendSystemMessage(MALocalizationUtil.translatableText("command.metropolis.region.no_permission")
                            .withStyle(ChatFormatting.RED));
                    break;
                }
                UUID target = payload.getUUID("target");
                // A city owner may not ban someone who outranks them.
                if (action.equals("ban") && !MetroPerms.outranks(player, target)) {
                    player.sendSystemMessage(MALocalizationUtil.translatableText("command.metropolis.kick.outranked",
                            data.get(target).name).withStyle(ChatFormatting.RED));
                    break;
                }
                applyManagerAction(player, data, action, target, region, reason,
                        payload.getString("duration"), actor);
            }
            case "kick" -> {
                ServerPlayer online = payload.hasUUID("target")
                        ? player.server.getPlayerList().getPlayer(payload.getUUID("target")) : null;
                boolean allowed = online != null
                        && (player.hasPermissions(4) || mayManage(player, data.get(online.getUUID()).region))
                        && MetroPerms.outranks(player, online.getUUID());
                if (!allowed) {
                    player.sendSystemMessage(MALocalizationUtil.translatableText("command.metropolis.region.no_permission")
                            .withStyle(ChatFormatting.RED));
                    break;
                }
                MetroPerms.applyKick(online, reason, actor);
            }
            case "set_rank", "rank_mode", "rank_add", "rank_remove", "rank_create", "rank_delete", "set_default_rank" -> {
                // The rank table is server wide, so only the highest operator level may touch it.
                if (!player.hasPermissions(4)) {
                    player.sendSystemMessage(MALocalizationUtil.translatableText("command.metropolis.region.no_permission")
                            .withStyle(ChatFormatting.RED));
                    break;
                }
                applyRankAction(player, data, action, payload, reason, actor);
            }
            default -> Metropolis.LOGGER.warn("Unknown immigration action from {}: {}", actor, action);
        }

        MetroServerNetwork.openImmigrationScreen(player, snapshotFor(player));
    }

    private static void applyManagerAction(ServerPlayer player, MetroRegionData data, String action,
                                           UUID target, String region, String reason, String duration, String actor) {
        switch (action) {
            case "ban" -> {
                long millis = parseDurationMillis(duration);
                if (millis < 0L) {
                    player.sendSystemMessage(MALocalizationUtil.translatableText("command.metropolis.region_ban.bad_duration")
                            .withStyle(ChatFormatting.RED));
                    return;
                }
                long now = System.currentTimeMillis();
                MetroRegionData.Ban ban = new MetroRegionData.Ban(
                        region, reason, actor, now, millis == 0L ? 0L : now + millis);
                data.ban(target, ban);

                ServerPlayer online = player.server.getPlayerList().getPlayer(target);
                if (online != null) {
                    notifyBanned(online, ban);
                }
            }
            case "unban" -> {
                if (data.unban(target, region, actor)) {
                    ServerPlayer online = player.server.getPlayerList().getPlayer(target);
                    if (online != null) {
                        online.sendSystemMessage(MALocalizationUtil.translatableText(
                                        "command.metropolis.region_unban.notify", regionName(region))
                                .withStyle(ChatFormatting.GREEN));
                    }
                }
            }
            case "warn" -> {
                data.warn(target, region, reason, actor);
                ServerPlayer online = player.server.getPlayerList().getPlayer(target);
                if (online != null) {
                    online.sendSystemMessage(MALocalizationUtil.translatableText(
                                    "command.metropolis.region_warn.notify", regionName(region), reason)
                            .withStyle(ChatFormatting.YELLOW));
                }
            }
            case "note" -> data.note(target, region, reason, actor);
            default -> Metropolis.LOGGER.warn("Unhandled manager action: {}", action);
        }
    }

    /**
     * Rank and command rule edits from the immigration screen. The caller has already checked that
     * this player holds the highest operator level.
     */
    private static void applyRankAction(ServerPlayer player, MetroRegionData data, String action,
                                        CompoundTag payload, String reason, String actor) {
        String rankId = MetroPerms.normaliseRank(payload.getString("rank"));
        if (!MetroPerms.isValidRankId(rankId)) {
            player.sendSystemMessage(MALocalizationUtil.translatableText("command.metropolis.rank.unknown")
                    .withStyle(ChatFormatting.RED));
            return;
        }

        // Everything below this line except create and default needs the rank to already exist.
        MetroRank rank = data.rankDef(rankId);
        switch (action) {
            case "set_rank" -> {
                if (!payload.hasUUID("target") || !data.setRank(payload.getUUID("target"), rankId, actor)) {
                    player.sendSystemMessage(MALocalizationUtil.translatableText("command.metropolis.rank.unknown")
                            .withStyle(ChatFormatting.RED));
                }
            }
            case "rank_create" -> {
                if (data.createRank(rankId, Mth.clamp(payload.getInt("level"), 0, 100)) == null) {
                    player.sendSystemMessage(MALocalizationUtil.translatableText("command.metropolis.rank.exists", rankId)
                            .withStyle(ChatFormatting.RED));
                }
            }
            case "rank_delete" -> {
                if (!data.deleteRank(rankId)) {
                    player.sendSystemMessage(MALocalizationUtil.translatableText("command.metropolis.rank.undeletable", rankId)
                            .withStyle(ChatFormatting.RED));
                }
            }
            case "set_default_rank" -> data.setDefaultRank(rankId);
            case "rank_mode" -> {
                if (rank != null) {
                    rank.mode = MetroRank.Mode.of(payload.getString("mode"));
                    data.setDirty();
                }
            }
            case "rank_add" -> {
                // The command name travels in the reason field, which is already length checked.
                if (rank != null && rank.addCommand(reason)) {
                    data.setDirty();
                }
            }
            case "rank_remove" -> {
                if (rank != null && rank.removeCommand(reason)) {
                    data.setDirty();
                }
            }
            default -> Metropolis.LOGGER.warn("Unhandled rank action: {}", action);
        }
    }

    /** Restamps every ID card in this player's inventory that was issued to them. */
    public static void reissueHeldCards(ServerPlayer player, int generation) {
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemIDCard.reissue(inventory.getItem(slot), player.getUUID(), generation);
        }
    }

    // endregion

    // region Region areas

    /**
     * Moves players into the region of whatever area they are standing in.
     *
     * <p>This is the command block chain the server used to run, in one place: enter the box, get
     * the sound and the title, get the region tag, lose the tags of every other region. Nothing
     * happens while a player stays put, and leaving an area on its own changes nothing - the tag is
     * long lived by design, and only another area or a border gate replaces it.
     */
    private static void sweepAreas(MinecraftServer server) {
        MetroRegionData data = MetroRegionData.get(server);
        if (data.areas().isEmpty()) {
            return;
        }

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            MetroRegionData.Area area = data.areaAt(
                    player.level().dimension().location().toString(), player.getBoundingBox());
            if (area == null) {
                continue;
            }

            String target = normalise(area.region);
            if (target.equals(data.get(player.getUUID()).region)) {
                continue;
            }

            // No gate to hold shut here, so a banned player simply is not admitted to the region.
            if (data.activeBan(player.getUUID(), target) != null) {
                continue;
            }

            data.setRegion(player.getUUID(), target);
            applyRegionTag(player, data, target);
            announceRegion(player, target);
        }
    }

    /** The sound and the title the command block chain played on entry. */
    private static void announceRegion(ServerPlayer player, String region) {
        player.connection.send(new ClientboundSetTitlesAnimationPacket(5, 40, 10));
        player.connection.send(new ClientboundSetTitleTextPacket(
                regionName(region).copy().withStyle(ChatFormatting.AQUA)));
        player.connection.send(new ClientboundSetSubtitleTextPacket(
                MALocalizationUtil.translatableText("subtitle.metropolis.region.entered", regionTag(region))));
        player.level().playSound(null, player.blockPosition(),
                SoundEvents.PLAYER_LEVELUP, SoundSource.MASTER, 0.5f, 1.4f);
    }

    private static void registerAreaCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("metro_area")
                .requires(MetroRegions::isOperatorSource)
                .then(Commands.literal("add")
                        .then(regionArgument()
                                .then(Commands.argument("origin", BlockPosArgument.blockPos())
                                        .then(Commands.argument("dx", IntegerArgumentType.integer(-4096, 4096))
                                                .then(Commands.argument("dy", IntegerArgumentType.integer(-4096, 4096))
                                                        .then(Commands.argument("dz", IntegerArgumentType.integer(-4096, 4096))
                                                                .executes(MetroRegions::addArea)))))))
                .then(Commands.literal("list")
                        .executes(ctx -> listAreas(ctx.getSource())))
                .then(Commands.literal("remove")
                        .then(Commands.argument("index", IntegerArgumentType.integer(1))
                                .executes(ctx -> removeArea(ctx.getSource(),
                                        IntegerArgumentType.getInteger(ctx, "index") - 1)))));
    }

    private static int addArea(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx)
            throws CommandSyntaxException {
        String region = normalise(StringArgumentType.getString(ctx, "region"));
        if (!isValidRegion(region)) {
            ctx.getSource().sendFailure(MALocalizationUtil.translatableText("command.metropolis.area.bad_region"));
            return 0;
        }

        BlockPos origin = BlockPosArgument.getLoadedBlockPos(ctx, "origin");
        MetroRegionData data = MetroRegionData.get(ctx.getSource().getServer());
        // Origin plus size, the same shape as the selector volume this replaces.
        MetroRegionData.Area area = MetroRegionData.Area.ofVolume(region,
                ctx.getSource().getLevel().dimension().location().toString(),
                origin.getX(), origin.getY(), origin.getZ(),
                IntegerArgumentType.getInteger(ctx, "dx"),
                IntegerArgumentType.getInteger(ctx, "dy"),
                IntegerArgumentType.getInteger(ctx, "dz"));
        data.addArea(area);

        ctx.getSource().sendSuccess(() -> MALocalizationUtil.translatableText("command.metropolis.area.added",
                data.areas().size(), regionName(region), describeArea(area)), true);
        return 1;
    }

    private static int listAreas(CommandSourceStack source) {
        MetroRegionData data = MetroRegionData.get(source.getServer());
        List<MetroRegionData.Area> areas = data.areas();
        source.sendSuccess(() -> MALocalizationUtil.translatableText("command.metropolis.area.header", areas.size())
                .withStyle(ChatFormatting.GOLD), false);
        for (int i = 0; i < areas.size(); i++) {
            MetroRegionData.Area area = areas.get(i);
            // The message is built lazily now, so the row number has to outlive the loop variable.
            int number = i + 1;
            source.sendSuccess(() -> MALocalizationUtil.translatableText("command.metropolis.area.line",
                    number, regionTag(area.region), describeArea(area)), false);
        }
        return areas.size();
    }

    private static int removeArea(CommandSourceStack source, int index) {
        MetroRegionData data = MetroRegionData.get(source.getServer());
        MetroRegionData.Area removed = data.removeArea(index);
        if (removed == null) {
            source.sendFailure(MALocalizationUtil.translatableText("command.metropolis.area.no_such"));
            return 0;
        }
        source.sendSuccess(() -> MALocalizationUtil.translatableText("command.metropolis.area.removed",
                regionName(removed.region), describeArea(removed)), true);
        return 1;
    }

    private static Component describeArea(MetroRegionData.Area area) {
        return MALocalizationUtil.literalText(String.format(Locale.ROOT,
                "%s %d %d %d .. %d %d %d",
                area.dimension, area.minX, area.minY, area.minZ, area.maxX, area.maxY, area.maxZ));
    }

    // endregion

    // region 72 hour stay prompt

    private static void onServerTick(MinecraftServer server) {
        if (++areaTickCounter >= AREA_SWEEP_TICKS) {
            areaTickCounter = 0;
            sweepAreas(server);
        }

        if (++tickCounter < 20) {
            return;
        }
        tickCounter = 0;

        MetroRegionData data = MetroRegionData.get(server);
        boolean changed = false;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            MetroRegionData.Entry entry = data.get(player.getUUID());
            // Only time spent away from the region the ID belongs to counts.
            if (entry.region.isEmpty() || entry.region.equals(entry.startRegion)) {
                continue;
            }

            entry.seconds++;
            changed = true;

            if (!entry.prompted && entry.seconds >= MetroRegionData.PROMPT_AFTER_SECONDS) {
                entry.prompted = true;
                player.sendSystemMessage(MALocalizationUtil.translatableText("command.metropolis.region.prompt", regionName(entry.region))
                        .withStyle(ChatFormatting.YELLOW));
                player.sendSystemMessage(changeStartRegionPrompt());
            }
        }

        if (changed) {
            data.setDirty();
        }
    }

    private static MutableComponent changeStartRegionPrompt() {
        return button("command.metropolis.region.prompt_button", "command.metropolis.region.prompt_hover",
                "/getid update_start_region", ChatFormatting.AQUA);
    }

    private static MutableComponent openImmigrationButton() {
        return button("command.metropolis.immigration.button", "command.metropolis.immigration.hover",
                "/immigration", ChatFormatting.YELLOW);
    }

    private static MutableComponent button(String label, String hover, String command, ChatFormatting colour) {
        return MALocalizationUtil.translatableText(label)
                .withStyle(style -> style
                        .withColor(colour)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                MALocalizationUtil.translatableText(hover))));
    }

    // endregion
}
