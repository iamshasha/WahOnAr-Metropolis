package team.dovecotmc.metropolis.cloud;

import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.MenuType;
import team.dovecotmc.metropolis.Metropolis;

/**
 * Menu types the mod registers.
 *
 * @author AimedOrpheus
 * @project Metropolis
 */
public class MetroMenus {
    public static final MenuType<CloudMenu> CLOUD_MENU = Registry.register(
            BuiltInRegistries.MENU,
            new ResourceLocation(Metropolis.MOD_ID, "cloud"),
            new ExtendedScreenHandlerType<>(CloudMenu::new));

    private MetroMenus() {
    }

    public static void initialize() {
        Metropolis.LOGGER.info("Initializing Menus");
    }
}
