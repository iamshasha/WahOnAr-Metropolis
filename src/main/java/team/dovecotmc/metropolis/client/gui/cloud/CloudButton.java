package team.dovecotmc.metropolis.client.gui.cloud;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import team.dovecotmc.metropolis.Metropolis;

/**
 * The inventory's cloud storage button: a vanilla button face with the cloud icon drawn on it.
 *
 * <p>The message stays empty so the icon is the only thing on the face, but it is still set on the
 * widget for the narrator and the tooltip.
 *
 * @author AimedOrpheus
 * @project Metropolis
 */
public class CloudButton extends Button {
    private static final ResourceLocation ICON =
            new ResourceLocation(Metropolis.MOD_ID, "textures/gui/cloud_button.png");
    private static final int ICON_SIZE = 16;

    public CloudButton(int x, int y, int width, int height, Component narration, OnPress onPress) {
        super(x, y, width, height, Component.empty(), onPress, DEFAULT_NARRATION);
        setMessage(Component.empty());
        setTooltip(net.minecraft.client.gui.components.Tooltip.create(narration));
    }

    @Override
    public void renderWidget(PoseStack poseStack, int mouseX, int mouseY, float delta) {
        super.renderWidget(poseStack, mouseX, mouseY, delta);

        RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionTexShader);
        // Dim the icon with the widget so a disabled button does not look active.
        RenderSystem.setShaderColor(1f, 1f, 1f, this.alpha);
        RenderSystem.setShaderTexture(0, ICON);
        RenderSystem.enableBlend();
        blit(poseStack,
                getX() + (this.width - ICON_SIZE) / 2,
                getY() + (this.height - ICON_SIZE) / 2,
                0, 0, ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE);
        RenderSystem.disableBlend();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
    }
}
