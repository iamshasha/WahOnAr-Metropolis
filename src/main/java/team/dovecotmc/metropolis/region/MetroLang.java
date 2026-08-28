package team.dovecotmc.metropolis.region;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Translation keys an administrator adds at run time, on top of the mod's own lang files.
 *
 * <p>The overrides live in {@code custom_lang} in the config file. The server reads them, hands the
 * whole map to every client that joins, and re-sends it on {@code /metro_lang reload}, so a name can
 * be corrected without anyone restarting or shipping a resource pack.
 *
 * <p>An override wins over the shipped translation, and text built from an override is a literal, so
 * it reads the same in chat, on the immigration screen and in the web panel.
 *
 * <p><b>Ceiling:</b> this only covers keys the mod itself renders through {@link #text}. It is not a
 * resource pack and does not touch vanilla or other mods' text.
 *
 * @author AimedOrpheus
 * @project Metropolis
 */
public final class MetroLang {
    /** Read from the network thread and the server thread, so it has to be concurrent. */
    private static final Map<String, String> OVERRIDES = new ConcurrentHashMap<>();

    private MetroLang() {
    }

    public static void replaceAll(Map<String, String> values) {
        OVERRIDES.clear();
        values.forEach((key, value) -> {
            if (key != null && !key.isEmpty() && value != null) {
                OVERRIDES.put(key, value);
            }
        });
    }

    public static void put(String key, String value) {
        OVERRIDES.put(key, value);
    }

    public static boolean remove(String key) {
        return OVERRIDES.remove(key) != null;
    }

    public static Map<String, String> all() {
        return Collections.unmodifiableMap(OVERRIDES);
    }

    public static int size() {
        return OVERRIDES.size();
    }

    /** The override if there is one, otherwise the shipped translation with the fallback behind it. */
    public static Component text(String key, String fallback) {
        String custom = OVERRIDES.get(key);
        return custom != null ? Component.literal(custom) : Component.translatableWithFallback(key, fallback);
    }

    /** The override as plain text, for the web panel and the console, or null when there is none. */
    public static String raw(String key) {
        return OVERRIDES.get(key);
    }

    public static CompoundTag toTag() {
        CompoundTag tag = new CompoundTag();
        OVERRIDES.forEach(tag::putString);
        return tag;
    }

    public static void fromTag(CompoundTag tag) {
        OVERRIDES.clear();
        tag.getAllKeys().forEach(key -> OVERRIDES.put(key, tag.getString(key)));
    }
}
