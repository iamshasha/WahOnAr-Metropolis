package team.dovecotmc.metropolis.menu;

import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.MenuType;
import team.dovecotmc.metropolis.Metropolis;

public class MetroMenus {
    public static final MenuType<CardChargeMenu> CARD_CHARGE_MENU = Registry.register(
            BuiltInRegistries.MENU,
            new ResourceLocation(Metropolis.MOD_ID, "card_charge"),
            new ExtendedScreenHandlerType<>(CardChargeMenu::new));

    private MetroMenus() {}

    public static void initialize() {
        Metropolis.LOGGER.info("Initializing Menus");
    }
}
