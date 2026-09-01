package team.dovecotmc.metropolis.region.web;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import team.dovecotmc.metropolis.Metropolis;
import team.dovecotmc.metropolis.cloud.MetroCloud;
import team.dovecotmc.metropolis.cloud.MetroCloudData;
import team.dovecotmc.metropolis.region.MetroPerms;
import team.dovecotmc.metropolis.region.MetroRank;
import team.dovecotmc.metropolis.region.MetroRegionData;
import team.dovecotmc.metropolis.region.MetroRegions;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/**
 * A small immigration control panel served over HTTP, for city managers who are not in game.
 *
 * <p>Guarded by the user name and PIN from the mod config. Everything it touches goes through the
 * server thread, so the save data is never read or written concurrently.
 *
 * <p><b>Plain HTTP.</b> Keep the default {@code 127.0.0.1} bind address and reach it through an SSH
 * tunnel or a reverse proxy that terminates TLS; exposing the port directly sends the PIN in clear
 * text.
 *
 * @author AimedOrpheus
 * @project Metropolis
 */
public class MetroWebServer {
    private static final String SESSION_COOKIE = "metro_session";
    private static final long SESSION_TTL_MILLIS = TimeUnit.HOURS.toMillis(2);
    private static final int MAX_FAILED_LOGINS = 5;
    private static final long LOCKOUT_MILLIS = TimeUnit.MINUTES.toMillis(5);
    private static final long SERVER_THREAD_TIMEOUT_SECONDS = 10L;
    private static final int MAX_BODY_BYTES = 16 * 1024;
    /** Stops one busy scanner from filling the lockout map with a million source addresses. */
    private static final int MAX_TRACKED_ADDRESSES = 4096;

    private static final Gson GSON = new Gson();

    /** Actions that edit the server wide rank table rather than one player. */
    private static final Set<String> RANK_TABLE_ACTIONS = Set.of(
            "rank_create", "rank_delete", "set_default_rank", "rank_mode", "rank_add", "rank_remove", "rank_clear");
    /** Actions whose region id must be a real region id before it reaches save data. */
    private static final Set<String> REGION_ACTIONS = Set.of(
            "ban", "unban", "warn", "note", "set_region", "set_start_region", "add_manager", "remove_manager");

    private static HttpServer httpServer;
    private static MinecraftServer minecraftServer;
    /** What the listening socket is actually bound to, which is not always what the config now says. */
    private static String boundAddress = "";
    private static int boundPort = 0;

    private static final Map<String, Long> SESSIONS = new ConcurrentHashMap<>();
    private static final Map<String, Attempts> FAILED_LOGINS = new ConcurrentHashMap<>();

    private MetroWebServer() {
    }

    // region Lifecycle

    public static synchronized boolean isRunning() {
        return httpServer != null;
    }

    public static synchronized String boundAddress() {
        return httpServer == null ? "" : boundAddress + ":" + boundPort;
    }

    public static synchronized String start(MinecraftServer server) {
        if (httpServer != null) {
            // Bind address and port are only read when the socket opens, so a config edit needs a
            // rebind rather than a no-op. Without this, changing the port looks like it did nothing.
            if (boundAddress.equals(Metropolis.config.webBindAddress) && boundPort == Metropolis.config.webPort) {
                return "already_running";
            }
            stop();
        }
        if (!Metropolis.config.hasWebCredentials()) {
            return "no_credentials";
        }

        try {
            HttpServer created = HttpServer.create(
                    new InetSocketAddress(Metropolis.config.webBindAddress, Metropolis.config.webPort), 0);
            created.createContext("/", MetroWebServer::handlePage);
            created.createContext("/api/login", MetroWebServer::handleLogin);
            created.createContext("/api/logout", MetroWebServer::handleLogout);
            created.createContext("/api/data", MetroWebServer::handleData);
            created.createContext("/api/action", MetroWebServer::handleAction);
            created.createContext("/api/cloud", MetroWebServer::handleCloud);
            created.createContext("/api/cloud/download", MetroWebServer::handleCloudDownload);
            created.setExecutor(Executors.newFixedThreadPool(2, runnable -> {
                Thread thread = new Thread(runnable, "metropolis-web");
                thread.setDaemon(true);
                return thread;
            }));
            created.start();

            httpServer = created;
            minecraftServer = server;
            boundAddress = Metropolis.config.webBindAddress;
            boundPort = Metropolis.config.webPort;
            Metropolis.LOGGER.info("Immigration web panel listening on {}:{}", boundAddress, boundPort);
            if (!"127.0.0.1".equals(boundAddress) && !"localhost".equals(boundAddress)) {
                Metropolis.LOGGER.warn("The immigration panel is reachable from outside this machine over plain "
                        + "HTTP. The user name and PIN travel unencrypted; put it behind a TLS reverse proxy.");
            }
            return "started";
        } catch (IOException e) {
            Metropolis.LOGGER.error("Could not start the immigration web panel on {}:{} - ",
                    Metropolis.config.webBindAddress, Metropolis.config.webPort, e);
            return "error";
        }
    }

    public static synchronized void stop() {
        if (httpServer != null) {
            httpServer.stop(0);
            httpServer = null;
            minecraftServer = null;
            boundAddress = "";
            boundPort = 0;
            SESSIONS.clear();
        }
    }

    // endregion

    // region Handlers

    private static void handlePage(HttpExchange exchange) throws IOException {
        if (!"GET".equals(exchange.getRequestMethod())) {
            respond(exchange, 405, "text/plain; charset=utf-8", "Method Not Allowed");
            return;
        }
        respond(exchange, 200, "text/html; charset=utf-8", MetroWebPage.HTML);
    }

    private static void handleLogin(HttpExchange exchange) throws IOException {
        if (!"POST".equals(exchange.getRequestMethod())) {
            respond(exchange, 405, "application/json", "{\"error\":\"method\"}");
            return;
        }

        String address = exchange.getRemoteAddress().getAddress().getHostAddress();
        if (FAILED_LOGINS.size() > MAX_TRACKED_ADDRESSES) {
            FAILED_LOGINS.values().removeIf(tracked -> !tracked.lockedOut());
        }
        Attempts attempts = FAILED_LOGINS.computeIfAbsent(address, key -> new Attempts());
        if (attempts.lockedOut()) {
            respond(exchange, 429, "application/json", "{\"error\":\"locked_out\"}");
            return;
        }

        JsonObject body = readJson(exchange);
        String username = body.has("username") ? body.get("username").getAsString() : "";
        String pin = body.has("pin") ? body.get("pin").getAsString() : "";

        boolean ok = MetroWebAuth.constantTimeEquals(username, Metropolis.config.webUsername)
                && MetroWebAuth.verify(pin, Metropolis.config.webPinHash);
        if (!ok) {
            attempts.fail();
            respond(exchange, 401, "application/json", "{\"error\":\"bad_credentials\"}");
            return;
        }

        FAILED_LOGINS.remove(address);
        String token = MetroWebAuth.newSessionToken();
        SESSIONS.put(token, System.currentTimeMillis() + SESSION_TTL_MILLIS);
        exchange.getResponseHeaders().add("Set-Cookie",
                SESSION_COOKIE + "=" + token + "; HttpOnly; SameSite=Strict; Path=/; Max-Age=" + (SESSION_TTL_MILLIS / 1000L));
        respond(exchange, 200, "application/json", "{\"ok\":true}");
    }

    private static void handleLogout(HttpExchange exchange) throws IOException {
        String token = sessionToken(exchange);
        if (token != null) {
            SESSIONS.remove(token);
        }
        exchange.getResponseHeaders().add("Set-Cookie", SESSION_COOKIE + "=; HttpOnly; SameSite=Strict; Path=/; Max-Age=0");
        respond(exchange, 200, "application/json", "{\"ok\":true}");
    }

    private static void handleData(HttpExchange exchange) throws IOException {
        if (!requireSession(exchange)) {
            return;
        }

        JsonObject payload = onServerThread(MetroWebServer::collectData);
        respond(exchange, 200, "application/json", payload == null ? "{\"error\":\"timeout\"}" : GSON.toJson(payload));
    }

    private static void handleAction(HttpExchange exchange) throws IOException {
        if (!requireSession(exchange)) {
            return;
        }
        if (!"POST".equals(exchange.getRequestMethod())) {
            respond(exchange, 405, "application/json", "{\"error\":\"method\"}");
            return;
        }

        JsonObject body = readJson(exchange);
        JsonObject result = onServerThread(() -> applyAction(body));
        respond(exchange, 200, "application/json", result == null ? "{\"error\":\"timeout\"}" : GSON.toJson(result));
    }

    /** The cloud storage of one player, as JSON, for the panel to list. */
    private static void handleCloud(HttpExchange exchange) throws IOException {
        if (!requireSession(exchange)) {
            return;
        }
        UUID uuid = uuidParam(exchange);
        if (uuid == null) {
            respond(exchange, 400, "application/json", "{\"error\":\"bad_uuid\"}");
            return;
        }
        JsonObject payload = onServerThread(() -> collectCloud(uuid));
        respond(exchange, 200, "application/json", payload == null ? "{\"error\":\"timeout\"}" : GSON.toJson(payload));
    }

    /** The same storage as a plain text file the browser saves to disk. */
    private static void handleCloudDownload(HttpExchange exchange) throws IOException {
        if (!requireSession(exchange)) {
            return;
        }
        UUID uuid = uuidParam(exchange);
        if (uuid == null) {
            respond(exchange, 400, "text/plain; charset=utf-8", "bad uuid");
            return;
        }

        JsonObject wrapper = onServerThread(() -> {
            JsonObject result = new JsonObject();
            MinecraftServer server = minecraftServer;
            if (server != null) {
                MetroCloudData data = MetroCloudData.get(server);
                result.addProperty("text", MetroCloud.export(data, uuid));
                result.addProperty("name", data.account(uuid).ownerName);
            }
            return result;
        });
        if (wrapper == null || !wrapper.has("text")) {
            respond(exchange, 503, "text/plain; charset=utf-8", "server did not answer");
            return;
        }

        // A safe file name: anything outside these characters could steer the save dialog.
        String name = wrapper.get("name").getAsString().replaceAll("[^A-Za-z0-9_.-]", "");
        if (name.isEmpty()) {
            name = uuid.toString();
        }
        exchange.getResponseHeaders().set("Content-Disposition",
                "attachment; filename=\"cloud-" + name + ".txt\"");
        respond(exchange, 200, "text/plain; charset=utf-8", wrapper.get("text").getAsString());
    }

    /** Reads {@code ?uuid=} from the query string. */
    private static UUID uuidParam(HttpExchange exchange) {
        String query = exchange.getRequestURI().getQuery();
        if (query == null) {
            return null;
        }
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0 && pair.substring(0, eq).equals("uuid")) {
                try {
                    return UUID.fromString(java.net.URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
                } catch (IllegalArgumentException e) {
                    return null;
                }
            }
        }
        return null;
    }

    // endregion

    // region Server thread work

    private static JsonObject collectCloud(UUID uuid) {
        MinecraftServer server = minecraftServer;
        JsonObject payload = new JsonObject();
        if (server == null) {
            payload.addProperty("error", "no_server");
            return payload;
        }

        MetroCloudData data = MetroCloudData.get(server);
        MetroCloudData.Account account = data.account(uuid);
        payload.addProperty("owner", account.ownerName);
        payload.addProperty("autoSort", account.autoSort);

        JsonArray shares = new JsonArray();
        account.sharedWith.forEach(other -> shares.add(data.account(other).ownerName.isEmpty()
                ? other.toString() : data.account(other).ownerName));
        payload.add("sharedWith", shares);

        JsonArray tabs = new JsonArray();
        for (MetroCloudData.Tab tab : account.tabs) {
            JsonObject tabJson = new JsonObject();
            tabJson.addProperty("name", tab.name);
            JsonArray items = new JsonArray();
            for (int slot = 0; slot < tab.container.getContainerSize(); slot++) {
                net.minecraft.world.item.ItemStack stack = tab.container.getItem(slot);
                if (stack.isEmpty()) {
                    continue;
                }
                JsonObject item = new JsonObject();
                item.addProperty("slot", slot);
                item.addProperty("id", net.minecraft.core.registries.BuiltInRegistries.ITEM
                        .getKey(stack.getItem()).toString());
                item.addProperty("count", stack.getCount());
                item.addProperty("name", stack.getHoverName().getString());
                // The panel shows whether a stack carries NBT without dumping the whole tag.
                item.addProperty("hasNbt", stack.hasTag());
                items.add(item);
            }
            tabJson.add("items", items);
            tabs.add(tabJson);
        }
        payload.add("tabs", tabs);
        return payload;
    }

    private static JsonObject collectData() {
        MinecraftServer server = minecraftServer;
        JsonObject payload = new JsonObject();
        if (server == null) {
            payload.addProperty("error", "no_server");
            return payload;
        }

        MetroRegionData data = MetroRegionData.get(server);

        JsonArray regions = new JsonArray();
        data.knownRegions().forEach(regions::add);
        payload.add("regions", regions);

        payload.addProperty("defaultRank", data.defaultRank());
        JsonArray ranks = new JsonArray();
        data.allRanks().values().forEach(rank -> {
            JsonObject rankJson = new JsonObject();
            rankJson.addProperty("id", rank.id);
            rankJson.addProperty("level", rank.level);
            rankJson.addProperty("mode", rank.mode.name());
            JsonArray commands = new JsonArray();
            rank.commands().forEach(commands::add);
            rankJson.add("commands", commands);
            ranks.add(rankJson);
        });
        payload.add("ranks", ranks);

        Map<UUID, String> online = new HashMap<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            online.put(player.getUUID(), player.getGameProfile().getName());
        }

        JsonArray players = new JsonArray();
        data.allEntries().forEach((uuid, entry) -> {
            JsonObject json = new JsonObject();
            json.addProperty("uuid", uuid.toString());
            json.addProperty("name", online.getOrDefault(uuid, entry.name.isEmpty() ? uuid.toString() : entry.name));
            json.addProperty("online", online.containsKey(uuid));
            json.addProperty("idNumber", MetroRegions.idNumber(uuid));
            json.addProperty("idGeneration", entry.idGeneration);
            json.addProperty("startRegion", entry.startRegion);
            json.addProperty("region", entry.region);
            json.addProperty("secondsInRegion", entry.seconds);
            json.addProperty("rank", data.rankId(uuid));
            json.addProperty("rankLevel", data.rankLevel(uuid));

            JsonArray bans = new JsonArray();
            for (MetroRegionData.Ban ban : data.activeBans(uuid)) {
                JsonObject banJson = new JsonObject();
                banJson.addProperty("region", ban.region);
                banJson.addProperty("reason", ban.reason);
                banJson.addProperty("bannedBy", ban.bannedBy);
                banJson.addProperty("start", ban.start);
                banJson.addProperty("expiry", ban.expiry);
                bans.add(banJson);
            }
            json.add("bans", bans);

            JsonArray records = new JsonArray();
            for (MetroRegionData.Record record : entry.records) {
                JsonObject recordJson = new JsonObject();
                recordJson.addProperty("type", record.type.name());
                recordJson.addProperty("region", record.region);
                recordJson.addProperty("reason", record.reason);
                recordJson.addProperty("actor", record.actor);
                recordJson.addProperty("time", record.time);
                recordJson.addProperty("expiry", record.expiry);
                records.add(recordJson);
            }
            json.add("records", records);

            JsonArray manages = new JsonArray();
            data.managedRegions(uuid).forEach(manages::add);
            json.add("manages", manages);

            players.add(json);
        });
        payload.add("players", players);

        return payload;
    }

    private static JsonObject applyAction(JsonObject body) {
        MinecraftServer server = minecraftServer;
        JsonObject result = new JsonObject();
        if (server == null) {
            result.addProperty("error", "no_server");
            return result;
        }

        String action = string(body, "action");
        MetroRegionData data = MetroRegionData.get(server);
        String region = MetroRegions.normalise(string(body, "region"));
        String reason = MetroRegions.trimReason(string(body, "reason"));
        String rankId = MetroPerms.normaliseRank(string(body, "rank"));
        String actor = "web:" + Metropolis.config.webUsername;

        // Rank table edits are server wide and carry no player or region.
        if (RANK_TABLE_ACTIONS.contains(action)) {
            return applyRankTableAction(data, action, rankId, body, result);
        }

        UUID uuid;
        try {
            uuid = UUID.fromString(string(body, "uuid"));
        } catch (IllegalArgumentException e) {
            result.addProperty("error", "bad_uuid");
            return result;
        }

        // Region ids reach the save file and the panel's own markup, so they are checked here
        // rather than trusted from the request body.
        if (REGION_ACTIONS.contains(action) && !MetroRegions.isValidRegion(region)) {
            result.addProperty("error", "bad_region");
            return result;
        }

        switch (action) {
            case "ban" -> {
                long millis = MetroRegions.parseDurationMillis(string(body, "duration"));
                if (millis < 0L) {
                    result.addProperty("error", "bad_duration");
                    return result;
                }
                long now = System.currentTimeMillis();
                MetroRegionData.Ban ban = new MetroRegionData.Ban(
                        region, reason, actor, now, millis == 0L ? 0L : now + millis);
                data.ban(uuid, ban);
                ServerPlayer player = server.getPlayerList().getPlayer(uuid);
                if (player != null) {
                    MetroRegions.notifyBanned(player, ban);
                }
            }
            case "unban" -> {
                if (!data.unban(uuid, region, actor)) {
                    result.addProperty("error", "not_banned");
                    return result;
                }
            }
            case "warn" -> data.warn(uuid, region, reason, actor);
            case "note" -> data.note(uuid, region, reason, actor);
            case "reissue_id" -> result.addProperty("generation", data.reissueId(uuid, actor));
            case "set_region" -> {
                if (data.activeBan(uuid, region) != null) {
                    result.addProperty("error", "banned_from_region");
                    return result;
                }
                data.setRegion(uuid, region);
            }
            case "set_start_region" -> data.setStartRegion(uuid, region);
            case "add_manager" -> data.addManager(uuid, region);
            case "remove_manager" -> data.removeManager(uuid, region);
            case "set_rank" -> {
                if (!data.setRank(uuid, rankId, actor)) {
                    result.addProperty("error", "unknown_rank");
                    return result;
                }
            }
            case "kick" -> {
                ServerPlayer player = server.getPlayerList().getPlayer(uuid);
                if (player == null) {
                    result.addProperty("error", "not_online");
                    return result;
                }
                MetroPerms.applyKick(player, reason, actor);
            }
            default -> {
                result.addProperty("error", "unknown_action");
                return result;
            }
        }

        result.addProperty("ok", true);
        return result;
    }

    /** Creating, deleting and editing ranks. Nothing here touches a specific player. */
    private static JsonObject applyRankTableAction(MetroRegionData data, String action, String rankId,
                                                   JsonObject body, JsonObject result) {
        if (!MetroPerms.isValidRankId(rankId)) {
            result.addProperty("error", "bad_rank");
            return result;
        }

        switch (action) {
            case "rank_create" -> {
                int level = body.has("level") ? body.get("level").getAsInt() : MetroRank.LEVEL_CITIZEN;
                if (data.createRank(rankId, Math.max(0, Math.min(100, level))) == null) {
                    result.addProperty("error", "rank_exists");
                    return result;
                }
            }
            case "rank_delete" -> {
                if (!data.deleteRank(rankId)) {
                    result.addProperty("error", "undeletable_rank");
                    return result;
                }
            }
            case "set_default_rank" -> {
                if (!data.setDefaultRank(rankId)) {
                    result.addProperty("error", "unknown_rank");
                    return result;
                }
            }
            default -> {
                MetroRank rank = data.rankDef(rankId);
                if (rank == null) {
                    result.addProperty("error", "unknown_rank");
                    return result;
                }
                switch (action) {
                    case "rank_mode" -> rank.mode = MetroRank.Mode.of(string(body, "mode"));
                    case "rank_add" -> {
                        if (!rank.addCommand(string(body, "command"))) {
                            result.addProperty("error", "unchanged");
                            return result;
                        }
                    }
                    case "rank_remove" -> {
                        if (!rank.removeCommand(string(body, "command"))) {
                            result.addProperty("error", "unchanged");
                            return result;
                        }
                    }
                    case "rank_clear" -> rank.clearCommands();
                    default -> {
                        result.addProperty("error", "unknown_action");
                        return result;
                    }
                }
                data.setDirty();
            }
        }

        result.addProperty("ok", true);
        return result;
    }

    // endregion

    // region Plumbing

    private static boolean requireSession(HttpExchange exchange) throws IOException {
        String token = sessionToken(exchange);
        Long expiry = token == null ? null : SESSIONS.get(token);
        if (expiry == null) {
            respond(exchange, 401, "application/json", "{\"error\":\"unauthorised\"}");
            return false;
        }
        if (System.currentTimeMillis() > expiry) {
            SESSIONS.remove(token);
            respond(exchange, 401, "application/json", "{\"error\":\"expired\"}");
            return false;
        }
        return true;
    }

    private static String sessionToken(HttpExchange exchange) {
        List<String> cookies = exchange.getRequestHeaders().get("Cookie");
        if (cookies == null) {
            return null;
        }
        for (String header : cookies) {
            for (String cookie : header.split(";")) {
                String trimmed = cookie.trim();
                if (trimmed.startsWith(SESSION_COOKIE + "=")) {
                    return trimmed.substring(SESSION_COOKIE.length() + 1);
                }
            }
        }
        return null;
    }

    private static JsonObject readJson(HttpExchange exchange) throws IOException {
        try (InputStream in = exchange.getRequestBody()) {
            byte[] bytes = in.readNBytes(MAX_BODY_BYTES);
            if (bytes.length == 0) {
                return new JsonObject();
            }
            return JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (RuntimeException e) {
            return new JsonObject();
        }
    }

    private static String string(JsonObject json, String key) {
        return json.has(key) && !json.get(key).isJsonNull() ? json.get(key).getAsString() : "";
    }

    /** Runs the supplier on the Minecraft server thread; null when the server does not answer in time. */
    private static JsonObject onServerThread(Supplier<JsonObject> work) {
        MinecraftServer server = minecraftServer;
        if (server == null) {
            return null;
        }

        CompletableFuture<JsonObject> future = new CompletableFuture<>();
        server.execute(() -> {
            try {
                future.complete(work.get());
            } catch (RuntimeException e) {
                Metropolis.LOGGER.error("Immigration web panel action failed: ", e);
                future.completeExceptionally(e);
            }
        });

        try {
            return future.get(SERVER_THREAD_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (ExecutionException | TimeoutException e) {
            return null;
        }
    }

    private static void respond(HttpExchange exchange, int status, String contentType, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.getResponseHeaders().set("Referrer-Policy", "no-referrer");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static class Attempts {
        private int count;
        private long lockedUntil;

        synchronized boolean lockedOut() {
            if (System.currentTimeMillis() < lockedUntil) {
                return true;
            }
            if (lockedUntil > 0L) {
                lockedUntil = 0L;
                count = 0;
            }
            return false;
        }

        synchronized void fail() {
            if (++count >= MAX_FAILED_LOGINS) {
                lockedUntil = System.currentTimeMillis() + LOCKOUT_MILLIS;
                count = 0;
            }
        }
    }

    // endregion
}
