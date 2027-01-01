package team.dovecotmc.metropolis.abstractinterface.util;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

public class MALocalizationUtil {
    public static MutableComponent literalText(String text) {
        return Component.literal(text);
    }

    public static MutableComponent translatableText(String key, Object... args) {
        return Component.translatable(key, args);
    }
}
