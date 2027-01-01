package team.dovecotmc.metropolis.client.gui.train_stop_sign;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import team.dovecotmc.metropolis.Metropolis;
import team.dovecotmc.metropolis.client.network.MetroClientNetwork;

public class TrainStopSignScreen extends Screen {
    public static final ResourceLocation ATLAS = new ResourceLocation(Metropolis.MOD_ID, "textures/block/sign/train_stop_sign/gui.png");
    private static final int ARROW_W = 32;
    private static final int ARROW_H = 24;
    private int index;
    private final BlockPos blockPos;

    public TrainStopSignScreen(int index, BlockPos blockPos) {
        super(Component.translatable("screen.metropolis.train_stop_sign"));
        this.index = Math.floorMod(index, 33);
        this.blockPos = blockPos;
    }

    private int getUpX() { return this.width / 2 - ARROW_W / 2; }
    private int getUpY() { return this.height / 2 - ARROW_H / 2 - 84; }
    private int getDownX() { return this.width / 2 - ARROW_W / 2; }
    private int getDownY() { return this.height / 2 - ARROW_H / 2 + 84; }

    @Override
    public void render(PoseStack poseStack, int mouseX, int mouseY, float delta) {
        this.renderBackground(poseStack);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);

        RenderSystem.setShaderTexture(0, ATLAS);
        blit(poseStack, this.width / 2 - 64, this.height / 2 - 64, 128, 128, 0.0f, 0.0f, 32, 32, 64, 64);

        if (this.index == 0) {
            RenderSystem.setShaderTexture(0, ATLAS);
            blit(poseStack, this.width / 2 - 64, this.height / 2 - 64, 128, 128, 0.0f, 32.0f, 32, 32, 64, 64);
        } else {
            int nw = 72;
            int nh = 72;
            ResourceLocation numTex = new ResourceLocation(Metropolis.MOD_ID, "textures/block/sign/train_stop_sign/numbers/" + this.index + ".png");
            RenderSystem.setShaderTexture(0, numTex);
            blit(poseStack, this.width / 2 - nw / 2, this.height / 2 - nh / 2, nw, nh, 0.0f, 0.0f, 9, 9, 9, 9);
        }

        RenderSystem.setShaderTexture(0, ATLAS);
        blit(poseStack, getUpX(), getUpY(), ARROW_W, ARROW_H, 32.0f, 0.0f, 8, 6, 64, 64);
        blit(poseStack, getDownX(), getDownY(), ARROW_W, ARROW_H, 40.0f, 0.0f, 8, 6, 64, 64);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            int upX = getUpX();
            int upY = getUpY();
            if (mouseX >= upX && mouseY >= upY && mouseX <= upX + ARROW_W && mouseY <= upY + ARROW_H) {
                nextIndex();
                playDownSound(Minecraft.getInstance().getSoundManager());
                return true;
            }
            int downX = getDownX();
            int downY = getDownY();
            if (mouseX >= downX && mouseY >= downY && mouseX <= downX + ARROW_W && mouseY <= downY + ARROW_H) {
                previousIndex();
                playDownSound(Minecraft.getInstance().getSoundManager());
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (delta > 0) {
            nextIndex();
            playDownSound(Minecraft.getInstance().getSoundManager());
            return true;
        } else if (delta < 0) {
            previousIndex();
            playDownSound(Minecraft.getInstance().getSoundManager());
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    private void nextIndex() {
        this.index = (this.index + 1) % 33;
    }

    private void previousIndex() {
        this.index = (this.index - 1 + 33) % 33;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        super.onClose();
        if (Minecraft.getInstance().getConnection() != null) {
            MetroClientNetwork.sendTrainStopSignChanges(this.index, this.blockPos);
        }
    }

    public void playDownSound(SoundManager soundManager) {
        soundManager.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
    }
}
