package team.dovecotmc.metropolis.client.gui.base;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The part of 1.20's {@code GuiGraphics} the upstream screens use, drawn with 1.19.4's {@link PoseStack}. Keeping the
 * same method names lets screens ported from upstream stay line for line the same as upstream.
 */
@Environment(EnvType.CLIENT)
public final class GuiCanvas {
    private final PoseStack pose;

    public GuiCanvas(PoseStack pose) {
        this.pose = pose;
    }

    public PoseStack pose() {
        return pose;
    }

    public int guiWidth() {
        return Minecraft.getInstance().getWindow().getGuiScaledWidth();
    }

    public int guiHeight() {
        return Minecraft.getInstance().getWindow().getGuiScaledHeight();
    }

    public void fill(int x1, int y1, int x2, int y2, int color) {
        GuiComponent.fill(pose, x1, y1, x2, y2, color);
    }

    public void drawString(Font font, String text, int x, int y, int color) {
        font.drawShadow(pose, text, x, y, color);
    }

    public void drawString(Font font, Component text, int x, int y, int color) {
        font.drawShadow(pose, text, x, y, color);
    }

    /** Draws a {@code width} by {@code height} region of the texture at its own size. */
    public void blit(ResourceLocation texture, int x, int y, float u, float v, int width, int height, int textureWidth, int textureHeight) {
        RenderSystem.setShaderTexture(0, texture);
        GuiComponent.blit(pose, x, y, u, v, width, height, textureWidth, textureHeight);
    }

    /** Draws a {@code uWidth} by {@code vHeight} region of the texture stretched to {@code width} by {@code height}. */
    public void blit(ResourceLocation texture, int x, int y, int width, int height, float u, float v, int uWidth, int vHeight, int textureWidth, int textureHeight) {
        RenderSystem.setShaderTexture(0, texture);
        GuiComponent.blit(pose, x, y, width, height, u, v, uWidth, vHeight, textureWidth, textureHeight);
    }
}
