package team.dovecotmc.metropolis.client.gui.ticket_vendor;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import team.dovecotmc.metropolis.Metropolis;
import team.dovecotmc.metropolis.abstractinterface.util.MALocalizationUtil;
import team.dovecotmc.metropolis.client.network.MetroClientNetwork;
import team.dovecotmc.metropolis.util.MtrFareUtil;

/**
 * IC Card purchase screen aligned pixel-perfectly to ticket_vendor_payment_base.png:
 * - Left recessed info box: x=36..169 (w=134), y=51..178 (h=128)
 * - Right button area:      x=171..247 (confirm & back centered at x=180, w=57)
 * ESC returns to TicketVendorScreen1.
 */
public class TicketVendorScreenBuyIC extends Screen {
    private static final ResourceLocation BG_TEXTURE_ID = new ResourceLocation(Metropolis.MOD_ID, "textures/gui/ticket_vendor_payment/ticket_vendor_payment_base.png");
    private static final ResourceLocation CONTINUE_BUTTON_TEXTURE_ID = new ResourceLocation(Metropolis.MOD_ID, "textures/gui/ticket_vendor_payment/continue_button.png");
    private static final ResourceLocation CONTINUE_BUTTON_HOVER_ID = new ResourceLocation(Metropolis.MOD_ID, "textures/gui/ticket_vendor_payment/continue_button_hover.png");
    private static final ResourceLocation BACK_BTN_TEXTURE_ID = new ResourceLocation(Metropolis.MOD_ID, "textures/gui/ticket_vendor_2/value_button_base.png");
    private static final ResourceLocation BACK_BTN_HOVER_ID = new ResourceLocation(Metropolis.MOD_ID, "textures/gui/ticket_vendor_2/value_button_base_hover.png");

    private static final int BG_TEXTURE_WIDTH = 256;
    private static final int BG_TEXTURE_HEIGHT = 196;
    private static final int BTN_W = 57;
    private static final int BTN_H = 16;

    // Exact box alignment measured from ticket_vendor_payment_base.png
    private static final int INFO_X = 41;
    private static final int INFO_W = 124;
    private static final int CONFIRM_X = 180;
    private static final int CONFIRM_Y = 128;
    private static final int BACK_X = 180;
    private static final int BACK_Y = 162;

    protected final Screen parentScreen;
    protected final BlockPos pos;
    private boolean paymentFailed = false;
    private boolean payWithEmerald = false;
    private static final int PAY_TOGGLE_Y = 112;
    private static final int PAY_TOGGLE_H = 12;

    public TicketVendorScreenBuyIC(BlockPos pos, Screen parentScreen, TicketVendorData data) {
        super(MALocalizationUtil.translatableText("gui.metropolis.ticket_vendor_buy_ic.title"));
        this.pos = pos;
        this.parentScreen = parentScreen;
    }

    public void onTxResult(boolean success) {
        if (success) {
            this.paymentFailed = false;
            if (this.minecraft != null) {
                this.minecraft.setScreen(null);
            }
        } else {
            this.paymentFailed = true;
        }
    }

    private void drawScaledClipped(PoseStack matrices, Component text, float x, float y, float maxWidth, float scale, int color, boolean shadow) {
        String clipped = this.font.plainSubstrByWidth(text.getString(), (int) (maxWidth / scale));
        matrices.pushPose();
        matrices.scale(scale, scale, 1f);
        if (shadow) {
            this.font.drawShadow(matrices, clipped, x / scale, y / scale, color);
        } else {
            this.font.draw(matrices, clipped, x / scale, y / scale, color);
        }
        matrices.popPose();
    }

    @Override
    public void render(PoseStack matrices, int mouseX, int mouseY, float delta) {
        this.fillGradient(matrices, 0, 0, this.width, this.height, -1072689136, -804253680);

        int x = (this.width - BG_TEXTURE_WIDTH) / 2;
        int y = (this.height - BG_TEXTURE_HEIGHT) / 2;

        RenderSystem.assertOnRenderThread();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        RenderSystem.setShaderTexture(0, BG_TEXTURE_ID);
        blit(matrices, x, y, 0, 0, BG_TEXTURE_WIDTH, BG_TEXTURE_HEIGHT, BG_TEXTURE_WIDTH, BG_TEXTURE_HEIGHT);

        // Confirm button
        int cx = x + CONFIRM_X;
        int cy = y + CONFIRM_Y;
        boolean confirmHover = mouseX >= cx && mouseX < cx + BTN_W && mouseY >= cy && mouseY < cy + BTN_H;
        RenderSystem.setShaderTexture(0, confirmHover ? CONTINUE_BUTTON_HOVER_ID : CONTINUE_BUTTON_TEXTURE_ID);
        blit(matrices, cx, cy, 0, 0, BTN_W, BTN_H, BTN_W, BTN_H);

        // Back button
        int bx = x + BACK_X;
        int by = y + BACK_Y;
        boolean backHover = mouseX >= bx && mouseX < bx + BTN_W && mouseY >= by && mouseY < by + BTN_H;
        RenderSystem.setShaderTexture(0, backHover ? BACK_BTN_HOVER_ID : BACK_BTN_TEXTURE_ID);
        blit(matrices, bx, by, 0, 0, BTN_W, BTN_H, BTN_W, BTN_H);

        RenderSystem.disableBlend();

        // Header title
        MultiBufferSource.BufferSource immediate = MultiBufferSource.immediate(Tesselator.getInstance().getBuilder());
        this.font.drawInBatch8xOutline(
                this.title.getVisualOrderText(),
                x + 36,
                y + 12,
                0xFFFFFF,
                0x16161B,
                matrices.last().pose(),
                immediate,
                15728880
        );
        immediate.endBatch();

        Minecraft mc = Minecraft.getInstance();
        int mtrBalance = MtrFareUtil.getPlayerMtrBalance(mc.level, mc.player);
        int emeralds = mc.player != null ? MtrFareUtil.countEmeralds(mc.player) : 0;

        // Info text strictly inside left recessed box (x=36..169, y=51..178)
        drawScaledClipped(matrices, MALocalizationUtil.translatableText("gui.metropolis.buy_ic.price", MtrFareUtil.IC_CARD_PRICE), x + INFO_X, y + 60, INFO_W, 0.85f, 0xFFFFFF, true);
        drawScaledClipped(matrices, MALocalizationUtil.translatableText("gui.metropolis.buy_ic.mtr_bound_note"), x + INFO_X, y + 80, INFO_W, 0.85f, 0xE2E8F0, true);
        drawScaledClipped(matrices, MALocalizationUtil.translatableText("tooltip.metropolis.card.mtr_balance", mtrBalance), x + INFO_X, y + 104, INFO_W, 0.9f, 0xFFE066, true);
        drawScaledClipped(matrices, MALocalizationUtil.translatableText("gui.metropolis.card_charge.emeralds", emeralds), x + INFO_X, y + 122, INFO_W, 0.9f, 0x86EFAC, true);

        // Payment method toggle pill
        boolean hasCard = MtrFareUtil.hasSmartCard(mc.player);
        boolean effEm = !hasCard || this.payWithEmerald;
        boolean canAfford = effEm ? (emeralds >= MtrFareUtil.IC_CARD_PRICE) : (mtrBalance >= MtrFareUtil.IC_CARD_PRICE);
        int px = x + CONFIRM_X;
        int py = y + PAY_TOGGLE_Y;
        boolean pHov = hasCard && mouseX >= px && mouseX < px + BTN_W && mouseY >= py && mouseY < py + PAY_TOGGLE_H;
        int pillBg = !canAfford ? 0xFF991B1B
                : (!hasCard ? 0xFF475569
                : (effEm ? (pHov ? 0xFF15803D : 0xFF166534) : (pHov ? 0xFF1D4ED8 : 0xFF1E40AF)));
        fill(matrices, px, py, px + BTN_W, py + PAY_TOGGLE_H, pillBg);
        String pKey = !hasCard ? "gui.metropolis.pay.emerald_no_card"
                : (effEm ? "gui.metropolis.pay.emerald" : "gui.metropolis.pay.mtr");
        drawScaledClipped(matrices, MALocalizationUtil.translatableText(pKey), px + 2, py + 3, BTN_W - 4, 0.70f, 0xFFFFFF, true);

        // Confirm label
        Component confirmText = MALocalizationUtil.translatableText("gui.metropolis.common.confirm");
        this.font.drawShadow(matrices, confirmText, cx + (BTN_W - this.font.width(confirmText)) / 2f, cy + 4, 0xFFFFFF);

        // Payment failed strictly below Confirm button (y=147)
        if (this.paymentFailed) {
            Component failText = MALocalizationUtil.translatableText("gui.metropolis.common.payment_failed");
            float fs = 0.8f;
            float fw = this.font.width(failText) * fs;
            matrices.pushPose();
            matrices.scale(fs, fs, 1f);
            this.font.draw(matrices, failText, (cx + (BTN_W - fw) / 2f) / fs, (cy + BTN_H + 3) / fs, 0xCC2222);
            matrices.popPose();
        }

        // Back label
        Component backText = MALocalizationUtil.translatableText("gui.metropolis.common.back");
        this.font.draw(matrices, backText, bx + (BTN_W - this.font.width(backText)) / 2f, by + 4, 0x3F3F3F);

        super.render(matrices, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            int x = (this.width - BG_TEXTURE_WIDTH) / 2;
            int y = (this.height - BG_TEXTURE_HEIGHT) / 2;

            int cx = x + CONFIRM_X;
            int py = y + PAY_TOGGLE_Y;
            if (mouseX >= cx && mouseX < cx + BTN_W && mouseY >= py && mouseY < py + PAY_TOGGLE_H) {
                if (MtrFareUtil.hasSmartCard(Minecraft.getInstance().player)) {
                    playClickSound();
                    this.payWithEmerald = !this.payWithEmerald;
                    this.paymentFailed = false;
                }
                return true;
            }
            int cy = y + CONFIRM_Y;
            if (mouseX >= cx && mouseX < cx + BTN_W && mouseY >= cy && mouseY < cy + BTN_H) {
                playClickSound();
                this.paymentFailed = false;
                boolean useEmerald = !MtrFareUtil.hasSmartCard(Minecraft.getInstance().player) || this.payWithEmerald;
                MetroClientNetwork.confirmBuyIcCard(this.pos, useEmerald);
                return true;
            }

            int bx = x + BACK_X;
            int by = y + BACK_Y;
            if (mouseX >= bx && mouseX < bx + BTN_W && mouseY >= by && mouseY < by + BTN_H) {
                playClickSound();
                this.onClose();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parentScreen);
        }
    }

    private void playClickSound() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }
}