package team.dovecotmc.metropolis.mixins;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Reads where a container window ended up, so widgets can be placed beside it.
 *
 * <p>The cloud button is added through Fabric's screen events rather than a mixin per screen, which
 * is what lets it appear on the creative inventory as well as the survival one. Those events hand
 * over a {@link net.minecraft.client.gui.screens.Screen}, and the panel's position is protected, so
 * this is the one piece that still needs a mixin.
 *
 * @author AimedOrpheus
 * @project Metropolis
 */
@Mixin(AbstractContainerScreen.class)
public interface MixinContainerScreenAccessor {
    @Accessor("leftPos")
    int metropolis$leftPos();

    @Accessor("topPos")
    int metropolis$topPos();

    @Accessor("imageHeight")
    int metropolis$imageHeight();
}
