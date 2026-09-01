package team.dovecotmc.metropolis.client.gui.cloud;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import team.dovecotmc.metropolis.abstractinterface.util.MALocalizationUtil;
import team.dovecotmc.metropolis.client.network.MetroClientNetwork;
import team.dovecotmc.metropolis.mixins.MixinContainerScreenAccessor;

/**
 * Puts the cloud button and the {@code 0} shortcut on the player's inventory.
 *
 * <p>Both the survival and the creative inventory count. A mixin on {@code InventoryScreen} would
 * only ever cover the survival one, which is why creative had neither the button nor the key; the
 * screen events cover any window this class decides to accept.
 *
 * @author AimedOrpheus
 * @project Metropolis
 */
public final class CloudHotkey {
    /** GLFW's number row zero; the keypad zero is a different code and is left alone. */
    private static final int KEY_ZERO = 48;

    private CloudHotkey() {
    }

    public static void register() {
        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (!isPlayerInventory(screen)) {
                return;
            }

            MixinContainerScreenAccessor panel = (MixinContainerScreenAccessor) screen;
            // Just outside the panel's bottom left: inside it, this would sit on top of the slots.
            Screens.getButtons(screen).add(new CloudButton(
                    panel.metropolis$leftPos() - 24,
                    panel.metropolis$topPos() + panel.metropolis$imageHeight() - 20,
                    22, 20,
                    MALocalizationUtil.translatableText("gui.metropolis.cloud.button_hover"),
                    button -> MetroClientNetwork.requestCloud()));

            ScreenKeyboardEvents.allowKeyPress(screen).register((keyScreen, key, scanCode, modifiers) -> {
                if (key != KEY_ZERO || !isPlayerInventory(keyScreen)) {
                    return true;
                }
                // A focused box means the player is typing, so the key belongs to that box.
                // Creative's search bar keeps its own focus flag rather than the screen's, and it
                // reads the digit through charTyped, which this event cannot cancel.
                for (GuiEventListener child : keyScreen.children()) {
                    if (child instanceof EditBox box && box.isFocused()) {
                        return true;
                    }
                }
                // With the recipe book open the player is typing a search, same reasoning.
                if (keyScreen instanceof InventoryScreen inventory && inventory.getRecipeBookComponent().isVisible()) {
                    return true;
                }
                MetroClientNetwork.requestCloud();
                return false;
            });
        });
    }

    private static boolean isPlayerInventory(Screen screen) {
        return screen instanceof InventoryScreen || screen instanceof CreativeModeInventoryScreen;
    }
}
