package team.dovecotmc.metropolis.client.gui.pixel_art;

import com.mojang.blaze3d.vertex.PoseStack;
import team.dovecotmc.metropolis.client.gui.base.GuiCanvas;
import net.minecraft.network.chat.Component;
import team.dovecotmc.metropolis.client.gui.base.BaseMetropolisScreen;
import team.dovecotmc.metropolis.client.gui.base.components.TextButton;

public class ScreenPixelArt extends BaseMetropolisScreen {
    private final TextButton button;
    private int x = 0;

    public ScreenPixelArt() {
        super("pixel_art");
        this.button = new TextButton(this, () -> {
            x -= 64;
        });
    }

    @Override
    protected void init() {
        super.init();
    }

    @Override
    public void render(PoseStack poseStack, int mouseX, int mouseY, float tickDelta) {
        GuiCanvas guiGraphics = new GuiCanvas(poseStack);
        renderBackground(poseStack);

        button.setText(Component.literal("Metropolis test"), 8, 0xFFFFFFFF);
        button.setPosition(getRoot().getWidth() - 64f + x - button.getWidth(), 64f);

        super.render(poseStack, mouseX, mouseY, tickDelta);
    }
}
