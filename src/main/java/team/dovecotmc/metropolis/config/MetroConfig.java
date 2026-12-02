package team.dovecotmc.metropolis.config;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import team.dovecotmc.metropolis.Metropolis;
import team.dovecotmc.metropolis.region.MetroLang;
import team.dovecotmc.metropolis.region.web.MetroWebAuth;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * @author Arrokoth
 * @project Metropolis
 * @copyright Copyright © 2024 Arrokoth All Rights Reserved.
 */
public class MetroConfig {
    public static final Path CONFIG_FILE_PATH = FabricLoader.getInstance().getGameDir().resolve("config").resolve("metropolis").resolve("common.json");
    public JsonObject json;
    public static final List<String> DEFAULT_DANGER_ITEMS = List.of(
            BuiltInRegistries.ITEM.getKey(Items.TNT).toString(),
            BuiltInRegistries.ITEM.getKey(Items.TNT_MINECART).toString(),
            BuiltInRegistries.ITEM.getKey(Items.GUNPOWDER).toString(),
            BuiltInRegistries.ITEM.getKey(Items.SHEARS).toString(),
            BuiltInRegistries.ITEM.getKey(Items.ARROW).toString(),
            BuiltInRegistries.ITEM.getKey(Items.BOW).toString(),
            BuiltInRegistries.ITEM.getKey(Items.IRON_AXE).toString(),
            BuiltInRegistries.ITEM.getKey(Items.DIAMOND_AXE).toString(),
            BuiltInRegistries.ITEM.getKey(Items.NETHERITE_AXE).toString(),
            BuiltInRegistries.ITEM.getKey(Items.IRON_SWORD).toString(),
            BuiltInRegistries.ITEM.getKey(Items.DIAMOND_SWORD).toString(),
            BuiltInRegistries.ITEM.getKey(Items.NETHERITE_SWORD).toString()
    );
    public List<String> dangerItems;
    public Item currencyItem;
    public int maxFare;
    /** MTR balance given for one currency item, matching MTR's ticket machine. */
    public int balancePerCurrencyItem;

    // Immigration web panel. Disabled until an operator sets a user name and PIN.
    public boolean webEnabled;
    public String webBindAddress;
    public int webPort;
    public String webUsername;
    /** {@code iterations:salt:hash}; the plain PIN is never kept. */
    public String webPinHash;

    /** Translation keys an administrator added by hand, key to finished text. */
    public Map<String, String> customLang;

    public MetroConfig() {
        this.json = new JsonObject();
        this.dangerItems = DEFAULT_DANGER_ITEMS;
        this.currencyItem = Items.EMERALD;
        this.maxFare = 128;
        this.balancePerCurrencyItem = 10;
        this.webEnabled = false;
        this.webBindAddress = "127.0.0.1";
        this.webPort = 8765;
        this.webUsername = "";
        this.webPinHash = "";
        this.customLang = new LinkedHashMap<>();
    }

    public void refresh() {
        // Add default properties
        if (!json.has("danger_items")) {
            JsonArray array = new JsonArray();
            for (String i : DEFAULT_DANGER_ITEMS) {
                array.add(i);
            }
            json.add("danger_items", array);
        }
        this.dangerItems = new ArrayList<>();
        json.getAsJsonArray("danger_items").iterator().forEachRemaining(jsonElement -> {
            dangerItems.add(jsonElement.getAsString());
        });

        if (!json.has("currency_item")) {
            json.addProperty("currency_item", BuiltInRegistries.ITEM.getKey(Items.EMERALD).toString());
        }
        Item currency = BuiltInRegistries.ITEM.get(new ResourceLocation(json.get("currency_item").getAsString()));
        this.currencyItem = new ItemStack(currency).isEmpty() ? Items.EMERALD : currency;

        if (!json.has("max_fare")) {
            json.addProperty("max_fare", 128);
        }
        this.maxFare = json.get("max_fare").getAsInt();

        if (!json.has("balance_per_currency_item")) {
            json.addProperty("balance_per_currency_item", 10);
        }
        this.balancePerCurrencyItem = Math.max(1, json.get("balance_per_currency_item").getAsInt());

        if (!json.has("web_enabled")) {
            json.addProperty("web_enabled", false);
        }
        this.webEnabled = json.get("web_enabled").getAsBoolean();

        if (!json.has("web_bind_address")) {
            json.addProperty("web_bind_address", "127.0.0.1");
        }
        this.webBindAddress = json.get("web_bind_address").getAsString();

        if (!json.has("web_port")) {
            json.addProperty("web_port", 8765);
        }
        this.webPort = json.get("web_port").getAsInt();

        if (!json.has("web_username")) {
            json.addProperty("web_username", "");
        }
        this.webUsername = json.get("web_username").getAsString();

        if (!json.has("web_pin_hash")) {
            json.addProperty("web_pin_hash", "");
        }
        this.webPinHash = json.get("web_pin_hash").getAsString();

        // Convenience: an operator may drop a plain PIN in the file; hash it and wipe it at once
        // so the readable PIN never survives a restart.
        if (json.has("web_pin") && !json.get("web_pin").getAsString().isEmpty()) {
            this.webPinHash = MetroWebAuth.hash(json.get("web_pin").getAsString());
            json.addProperty("web_pin_hash", this.webPinHash);
            json.addProperty("web_pin", "");
        } else if (!json.has("web_pin")) {
            json.addProperty("web_pin", "");
        }

        if (!json.has("custom_lang")) {
            json.add("custom_lang", new JsonObject());
        }
        this.customLang = new LinkedHashMap<>();
        JsonObject lang = json.getAsJsonObject("custom_lang");
        for (String key : lang.keySet()) {
            this.customLang.put(key, lang.get(key).getAsString());
        }
        // Whatever is on disk is what the mod renders, so a hand edit plus a reload is enough.
        MetroLang.replaceAll(this.customLang);
    }

    /** Writes one translation override back to the config file and applies it at once. */
    public void setCustomLang(String key, String value) {
        JsonObject lang = json.getAsJsonObject("custom_lang");
        if (value == null) {
            lang.remove(key);
            customLang.remove(key);
            MetroLang.remove(key);
        } else {
            lang.addProperty(key, value);
            customLang.put(key, value);
            MetroLang.put(key, value);
        }
        writeToDisk();
    }

    /** Re-reads the config file so hand edits take effect without a restart. */
    public static MetroConfig reload() {
        MetroConfig fresh = load();
        Metropolis.config.json = fresh.json;
        Metropolis.config.refresh();
        return Metropolis.config;
    }

    /** Stores new panel credentials and writes them straight back to disk. */
    public void setWebCredentials(String username, String pin) {
        this.webUsername = username;
        this.webPinHash = MetroWebAuth.hash(pin);
        json.addProperty("web_username", this.webUsername);
        json.addProperty("web_pin_hash", this.webPinHash);
        json.addProperty("web_pin", "");
        writeToDisk();
    }

    public void setWebEnabled(boolean enabled) {
        this.webEnabled = enabled;
        json.addProperty("web_enabled", enabled);
        writeToDisk();
    }

    public boolean hasWebCredentials() {
        return !webUsername.isEmpty() && !webPinHash.isEmpty();
    }

    public void writeToDisk() {
        try {
            new File(CONFIG_FILE_PATH.getParent().toUri()).mkdirs();
            Files.writeString(CONFIG_FILE_PATH, (new GsonBuilder()).setPrettyPrinting().create().toJson(json));
        } catch (Exception e) {
            Metropolis.LOGGER.error("Could not save configuration file: ", e);
        }
    }

    public static MetroConfig load() {
        JsonObject obj = null;
        MetroConfig config = new MetroConfig();
        if (Files.exists(CONFIG_FILE_PATH)) {
            try {
                byte[] bytes = Files.readAllBytes(CONFIG_FILE_PATH);
                obj = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
            } catch (Exception e) {
                Metropolis.LOGGER.error("Could not load configuration file: ", e);
            }
        } else {
            save(config);
        }
        if (obj != null) {
            config.json = obj;
        }
        config.refresh();
        MetroConfig.save(config);
        return config;
    }

    public static void save(MetroConfig config) {
        try {
            config.refresh();
            new File(CONFIG_FILE_PATH.getParent().toUri()).mkdirs();
            Files.writeString(CONFIG_FILE_PATH, (new GsonBuilder()).setPrettyPrinting().create().toJson(config.json));
        } catch (Exception e) {
            Metropolis.LOGGER.error("Could not save configuration file: ", e);
        }
    }
}
