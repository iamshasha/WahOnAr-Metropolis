package team.dovecotmc.metropolis.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import mtr.data.Station;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;
import team.dovecotmc.metropolis.Metropolis;
import team.dovecotmc.metropolis.abstractinterface.util.MALocalizationUtil;
import team.dovecotmc.metropolis.client.network.MetroClientNetwork;
import team.dovecotmc.metropolis.item.ItemCard;
import team.dovecotmc.metropolis.item.ItemTicket;
import team.dovecotmc.metropolis.menu.CardChargeMenu;
import team.dovecotmc.metropolis.util.MtrFareUtil;
import team.dovecotmc.metropolis.util.MtrStationUtil;

/**
 * Container screen styled in Metropolis 20.2.1's EV23 aesthetic for:
 * - Ticket Vendor top-up (MODE_VENDOR_CHARGE)
 * - Fare Adjustment Machine top-up / exit balance adjustment (MODE_FARE_ADJ_IC / MODE_FARE_ADJ_TICKET)
 * - Ticket Vendor refund to MTR balance or Emeralds (MODE_VENDOR_REFUND)
 */
public class CardChargeScreen extends AbstractContainerScreen<CardChargeMenu> {
    private static final ResourceLocation BG_TOP_TEXTURE_ID = new ResourceLocation(Metropolis.MOD_ID, "textures/gui/fare_adj_main/base.png");
    private static final ResourceLocation BUTTON_CONTINUE_TEXTURE_ID = new ResourceLocation(Metropolis.MOD_ID, "textures/gui/ticket_vendor_4/button_continue.png");
    private static final ResourceLocation BUTTON_CONTINUE_HOVER_ID = new ResourceLocation(Metropolis.MOD_ID, "textures/gui/ticket_vendor_4/button_continue_hover.png");
    private static final ResourceLocation BUTTON_NUMBER_TEXTURE_ID = new ResourceLocation(Metropolis.MOD_ID, "textures/gui/ticket_vendor_4/button_number.png");
    private static final ResourceLocation BUTTON_NUMBER_HOVER_ID = new ResourceLocation(Metropolis.MOD_ID, "textures/gui/ticket_vendor_4/button_number_hover.png");

    private static final int GUI_WIDTH = 256;
    private static final int GUI_HEIGHT = 222;
    private static final int TOP_TEX_HEIGHT = 196;

    private static final int KEYPAD_X = 152;
    private static final int KEYPAD_Y = 55;
    private static final int KEY_W = 18;
    private static final int KEY_H = 13;

    private static final int CONFIRM_X = 149;
    private static final int CONFIRM_Y = 110;
    private static final int CONFIRM_W = 60;
    private static final int CONFIRM_H = 15;

    // Refund mode buttons (strictly inside right side x=134..234)
    private static final int REFUND_BTN_X = 136;
    private static final int REFUND_MTR_Y = 58;
    private static final int REFUND_EM_Y = 84;
    private static final int REFUND_BTN_W = 96;
    private static final int REFUND_BTN_H = 18;

    private static final String[] KEY_LABELS = {
            "1", "2", "3",
            "4", "5", "6",
            "7", "8", "9",
            "C", "0", "←"
    };

    private String inputAmount = "0";
    private boolean paymentFailed = false;
    private boolean payWithEmerald = false;
    private static final int PAY_PILL_X = 16;
    private static final int PAY_PILL_Y = 104;
    private static final int PAY_PILL_W = 96;
    private static final int PAY_PILL_H = 13;

    public CardChargeScreen(CardChargeMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = GUI_WIDTH;
        this.imageHeight = GUI_HEIGHT;
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
    }

    public void onChargeResult(boolean success) {
        if (success) {
            this.paymentFailed = false;
            this.onClose();
        } else {
            this.paymentFailed = true;
        }
    }

    private int computeNeededExitFare(ItemStack stack) {
        if (stack.isEmpty() || !MtrFareUtil.hasEntryInfo(stack)) {
            return 0;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return 0;
        }
        Station currentStation = MtrStationUtil.getStationByPos(this.menu.machinePos, mc.level);
        if (currentStation == null) {
            return 0;
        }
        int fare = MtrFareUtil.calculateFareClient(stack.getOrCreateTag(), currentStation);
        int currentBalance = 0;
        if (stack.getItem() instanceof ItemCard) {
            currentBalance = MtrFareUtil.getPlayerMtrBalance(mc.level, mc.player);
        } else if (stack.getItem() instanceof ItemTicket) {
            currentBalance = stack.getOrCreateTag().getInt(ItemTicket.BALANCE);
        }
        return Math.max(0, fare - currentBalance);
    }

    private int computeRefundAmount(ItemStack stack) {
        if (stack.isEmpty() || MtrFareUtil.hasEntryInfo(stack)) {
            return 0;
        }
        if (stack.getItem() instanceof ItemTicket) {
            return Math.max(0, stack.getOrCreateTag().getInt(ItemTicket.BALANCE));
        }
        if (stack.getItem() instanceof ItemCard card && !card.infiniteBalance) {
            return MtrFareUtil.IC_CARD_PRICE;
        }
        return 0;
    }

    private void drawScaledClipped(PoseStack matrices, Component text, float x, float y, float maxWidth, float scale, int color) {
        String clipped = this.font.plainSubstrByWidth(text.getString(), (int) (maxWidth / scale));
        matrices.pushPose();
        matrices.scale(scale, scale, 1f);
        this.font.draw(matrices, clipped, x / scale, y / scale, color);
        matrices.popPose();
    }

    @Override
    protected void renderBg(PoseStack matrices, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;

        RenderSystem.assertOnRenderThread();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        // Top section: authentic Metropolis EV23 base texture
        RenderSystem.setShaderTexture(0, BG_TOP_TEXTURE_ID);
        blit(matrices, x, y, 0, 0, GUI_WIDTH, 136, GUI_WIDTH, TOP_TEX_HEIGHT);

        // Matching Metropolis gray lower frame for player inventory
        fill(matrices, x, y + 134, x + GUI_WIDTH, y + GUI_HEIGHT, 0xFF3F3F3F);
        fill(matrices, x + 2, y + 135, x + GUI_WIDTH - 2, y + GUI_HEIGHT - 2, 0xFFC6C6C6);
        fill(matrices, x + 4, y + 136, x + GUI_WIDTH - 4, y + GUI_HEIGHT - 4, 0xFFD9D9D9);

        // Card slot recess on the left
        int sx = x + CardChargeMenu.CARD_SLOT_X - 1;
        int sy = y + CardChargeMenu.CARD_SLOT_Y - 1;
        fill(matrices, sx - 2, sy - 2, sx + 20, sy + 20, 0xFF555555);
        fill(matrices, sx, sy, sx + 18, sy + 18, 0xFF8B8B8B);
        fill(matrices, sx + 1, sy + 1, sx + 17, sy + 17, 0xFFC6C6C6);

        if (this.menu.isRefundMode()) {
            // Refund to MTR Balance button
            int rx = x + REFUND_BTN_X;
            int ry1 = y + REFUND_MTR_Y;
            boolean h1 = mouseX >= rx && mouseX < rx + REFUND_BTN_W && mouseY >= ry1 && mouseY < ry1 + REFUND_BTN_H;
            RenderSystem.setShaderTexture(0, h1 ? BUTTON_CONTINUE_HOVER_ID : BUTTON_CONTINUE_TEXTURE_ID);
            RenderSystem.setShaderColor(h1 ? 1.0f : 236f / 256f, h1 ? 150f / 256f : 122f / 256f, h1 ? 196f / 256f : 178f / 256f, 1f);
            blit(matrices, rx, ry1, 0, 0, REFUND_BTN_W, REFUND_BTN_H, REFUND_BTN_W, REFUND_BTN_H);
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            Component t1 = MALocalizationUtil.translatableText("gui.metropolis.card_refund.to_mtr");
            this.font.drawShadow(matrices, t1, rx + (REFUND_BTN_W - this.font.width(t1)) / 2f, ry1 + 5, 0xFFFFFF);

            // Refund to Emeralds button
            int ry2 = y + REFUND_EM_Y;
            boolean h2 = mouseX >= rx && mouseX < rx + REFUND_BTN_W && mouseY >= ry2 && mouseY < ry2 + REFUND_BTN_H;
            RenderSystem.setShaderTexture(0, h2 ? BUTTON_CONTINUE_HOVER_ID : BUTTON_CONTINUE_TEXTURE_ID);
            RenderSystem.setShaderColor(h2 ? 70f / 256f : 46f / 256f, h2 ? 196f / 256f : 168f / 256f, h2 ? 98f / 256f : 75f / 256f, 1f);
            blit(matrices, rx, ry2, 0, 0, REFUND_BTN_W, REFUND_BTN_H, REFUND_BTN_W, REFUND_BTN_H);
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            Component t2 = MALocalizationUtil.translatableText("gui.metropolis.card_refund.to_emerald");
            this.font.drawShadow(matrices, t2, rx + (REFUND_BTN_W - this.font.width(t2)) / 2f, ry2 + 5, 0xFFFFFF);
        } else {
            // Numeric display box above keypad
            fill(matrices, x + KEYPAD_X - 3, y + 40, x + KEYPAD_X + KEY_W * 3 + 3, y + 52, 0xFF3F3F3F);
            fill(matrices, x + KEYPAD_X - 2, y + 41, x + KEYPAD_X + KEY_W * 3 + 2, y + 51, 0xFF1F242D);

            // Metropolis numeric keypad
            for (int i = 0; i < 12; i++) {
                int row = i / 3;
                int col = i % 3;
                int bx = x + KEYPAD_X + col * KEY_W;
                int by = y + KEYPAD_Y + row * KEY_H;
                boolean hover = mouseX >= bx && mouseX < bx + KEY_W && mouseY >= by && mouseY < by + KEY_H;
                RenderSystem.setShaderTexture(0, hover ? BUTTON_NUMBER_HOVER_ID : BUTTON_NUMBER_TEXTURE_ID);
                blit(matrices, bx, by, 0, 0, KEY_W, KEY_H, KEY_W, KEY_H);
                String label = KEY_LABELS[i];
                int lw = this.font.width(label);
                this.font.draw(matrices, label, bx + (KEY_W - lw) / 2f, by + 3, 0x3F3F3F);
            }

            // Metropolis gold continue/confirm button
            int cx = x + CONFIRM_X;
            int cy = y + CONFIRM_Y;
            boolean confirmHover = mouseX >= cx && mouseX < cx + CONFIRM_W && mouseY >= cy && mouseY < cy + CONFIRM_H;
            if (confirmHover) {
                RenderSystem.setShaderTexture(0, BUTTON_CONTINUE_HOVER_ID);
            } else {
                RenderSystem.setShaderTexture(0, BUTTON_CONTINUE_TEXTURE_ID);
                RenderSystem.setShaderColor(241f / 256f, 175f / 256f, 21f / 256f, 1f);
            }
            blit(matrices, cx, cy, 0, 0, CONFIRM_W, CONFIRM_H, CONFIRM_W, CONFIRM_H);
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);

            Component confirmText = MALocalizationUtil.translatableText("gui.metropolis.common.confirm");
            int cw = this.font.width(confirmText);
            this.font.drawShadow(matrices, confirmText, cx + (CONFIRM_W - cw) / 2f, cy + 4, 0xFFFFFF);
        }

        // Player inventory slots
        int invX = x + CardChargeMenu.INV_START_X - 1;
        int invY = y + CardChargeMenu.INV_START_Y - 1;
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 9; c++) {
                int slotX = invX + c * 18;
                int slotY = invY + r * 18;
                fill(matrices, slotX, slotY, slotX + 18, slotY + 18, 0xFF8B8B8B);
                fill(matrices, slotX + 1, slotY + 1, slotX + 17, slotY + 17, 0xFFC6C6C6);
            }
        }
        for (int c = 0; c < 9; c++) {
            int slotX = invX + c * 18;
            int slotY = invY + 58;
            fill(matrices, slotX, slotY, slotX + 18, slotY + 18, 0xFF8B8B8B);
            fill(matrices, slotX + 1, slotY + 1, slotX + 17, slotY + 17, 0xFFC6C6C6);
        }

        RenderSystem.disableBlend();
    }

    @Override
    protected void renderLabels(PoseStack matrices, int mouseX, int mouseY) {
        MultiBufferSource.BufferSource immediate = MultiBufferSource.immediate(Tesselator.getInstance().getBuilder());
        String headerTitle = this.font.plainSubstrByWidth(this.title.getString(), 200);
        this.font.drawInBatch8xOutline(
                MALocalizationUtil.literalText(headerTitle).getVisualOrderText(),
                36,
                12,
                0xFFFFFF,
                0x16161B,
                matrices.last().pose(),
                immediate,
                15728880
        );
        immediate.endBatch();

        ItemStack stack = this.menu.getInsertedStack();
        Minecraft mc = Minecraft.getInstance();
        float smallScale = 0.85f;

        drawScaledClipped(matrices, MALocalizationUtil.translatableText("gui.metropolis.card_charge.put_item"), 16, 33, 102, smallScale, 0x3F3F3F);

        if (this.menu.isRefundMode()) {
            if (stack.isEmpty()) {
                drawScaledClipped(matrices, MALocalizationUtil.translatableText("gui.metropolis.card_charge.no_item"), 16, 82, 102, smallScale, 0x555555);
            } else if (MtrFareUtil.hasEntryInfo(stack)) {
                drawScaledClipped(matrices, MALocalizationUtil.translatableText("gui.metropolis.card_refund.entered_error"), 16, 82, 106, smallScale, 0xCC2222);
            } else {
                int refund = computeRefundAmount(stack);
                drawScaledClipped(matrices, MALocalizationUtil.translatableText("gui.metropolis.card_refund.amount", refund), 16, 82, 106, smallScale, 0x2E7D32);
            }

            int refund = computeRefundAmount(stack);
            drawScaledClipped(matrices, MALocalizationUtil.translatableText("gui.metropolis.card_refund.amount", refund), 136, 38, 100, 0.9f, 0x3F3F3F);

            if (this.paymentFailed) {
                Component failText = MALocalizationUtil.translatableText("gui.metropolis.card_refund.failed");
                float s = 0.85f;
                float fw = this.font.width(failText) * s;
                matrices.pushPose();
                matrices.scale(s, s, 1f);
                this.font.draw(matrices, failText, (REFUND_BTN_X + (REFUND_BTN_W - fw) / 2f) / s, (REFUND_EM_Y + REFUND_BTN_H + 5) / s, 0xCC2222);
                matrices.popPose();
            }
            return;
        }

        if (stack.isEmpty()) {
            drawScaledClipped(matrices, MALocalizationUtil.translatableText("gui.metropolis.card_charge.no_item"), 16, 82, 102, smallScale, 0x555555);
        } else {
            int bal = (stack.getItem() instanceof ItemCard)
                    ? MtrFareUtil.getPlayerMtrBalance(mc.level, mc.player)
                    : stack.getOrCreateTag().getInt(ItemTicket.BALANCE);
            drawScaledClipped(matrices, MALocalizationUtil.translatableText("gui.metropolis.card_charge.current_balance", bal), 16, 82, 102, smallScale, 0x3F3F3F);

            if (this.menu.isFareAdjustmentMode() && !MtrFareUtil.hasEntryInfo(stack)) {
                drawScaledClipped(matrices, MALocalizationUtil.translatableText("gui.metropolis.card_charge.no_entry_info"), 16, 96, 102, smallScale, 0xCC2222);
            } else if (stack.getItem() instanceof ItemCard) {
                drawScaledClipped(matrices, MALocalizationUtil.translatableText("gui.metropolis.card_charge.emerald_only"), 16, 96, 102, smallScale, 0x2E7D32);
                if (mc.player != null) {
                    int emeralds = MtrFareUtil.countEmeralds(mc.player);
                    drawScaledClipped(matrices, MALocalizationUtil.translatableText("gui.metropolis.card_charge.emeralds", emeralds), 16, 110, 102, smallScale, 0x0F766E);
                }
            } else if (stack.getItem() instanceof ItemTicket) {
                boolean hasCard = MtrFareUtil.hasSmartCard(mc.player);
                boolean effEm = !hasCard || this.payWithEmerald;
                int pillBg = !hasCard ? 0xFF475569 : (effEm ? 0xFF166534 : 0xFF1E40AF);
                fill(matrices, PAY_PILL_X, PAY_PILL_Y, PAY_PILL_X + PAY_PILL_W, PAY_PILL_Y + PAY_PILL_H, pillBg);
                String pKey = !hasCard ? "gui.metropolis.pay.emerald_no_card"
                        : (effEm ? "gui.metropolis.pay.emerald" : "gui.metropolis.pay.mtr");
                drawScaledClipped(matrices, MALocalizationUtil.translatableText(pKey), PAY_PILL_X + 3, PAY_PILL_Y + 3, PAY_PILL_W - 6, 0.78f, 0xFFFFFF);
            }
        }

        if (this.menu.isFareAdjustmentMode()) {
            int needed = computeNeededExitFare(stack);
            Component needText = MALocalizationUtil.translatableText("gui.metropolis.card_charge.need_fare", needed);
            drawScaledClipped(matrices, needText, 128, 30, 112, 0.85f, 0xCC2222);
        }

        String amtStr = this.font.plainSubstrByWidth("$" + this.inputAmount, 54);
        this.font.drawShadow(matrices, amtStr, KEYPAD_X, 42, 0xFFFFFF);

        if (this.paymentFailed) {
            Component failText = MALocalizationUtil.translatableText("gui.metropolis.common.payment_failed");
            float s = 0.8f;
            float fw = this.font.width(failText) * s;
            matrices.pushPose();
            matrices.scale(s, s, 1f);
            this.font.draw(matrices, failText, (CONFIRM_X + (CONFIRM_W - fw) / 2f) / s, (CONFIRM_Y + CONFIRM_H + 1) / s, 0xCC2222);
            matrices.popPose();
        }
    }

    @Override
    public void render(PoseStack matrices, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(matrices);
        super.render(matrices, mouseX, mouseY, partialTick);
        this.renderTooltip(matrices, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            int x = this.leftPos;
            int y = this.topPos;

            if (this.menu.isRefundMode()) {
                int rx = x + REFUND_BTN_X;
                int ry1 = y + REFUND_MTR_Y;
                if (mouseX >= rx && mouseX < rx + REFUND_BTN_W && mouseY >= ry1 && mouseY < ry1 + REFUND_BTN_H) {
                    playClickSound();
                    submitRefund(0);
                    return true;
                }
                int ry2 = y + REFUND_EM_Y;
                if (mouseX >= rx && mouseX < rx + REFUND_BTN_W && mouseY >= ry2 && mouseY < ry2 + REFUND_BTN_H) {
                    playClickSound();
                    submitRefund(1);
                    return true;
                }
                return super.mouseClicked(mouseX, mouseY, button);
            }

            for (int i = 0; i < 12; i++) {
                int row = i / 3;
                int col = i % 3;
                int bx = x + KEYPAD_X + col * KEY_W;
                int by = y + KEYPAD_Y + row * KEY_H;
                if (mouseX >= bx && mouseX < bx + KEY_W && mouseY >= by && mouseY < by + KEY_H) {
                    playClickSound();
                    handleKeyPress(KEY_LABELS[i]);
                    return true;
                }
            }

            ItemStack insSt = this.menu.getInsertedStack();
            if (insSt.getItem() instanceof ItemTicket
                    && mouseX >= x + PAY_PILL_X && mouseX < x + PAY_PILL_X + PAY_PILL_W
                    && mouseY >= y + PAY_PILL_Y && mouseY < y + PAY_PILL_Y + PAY_PILL_H) {
                if (MtrFareUtil.hasSmartCard(Minecraft.getInstance().player)) {
                    playClickSound();
                    this.payWithEmerald = !this.payWithEmerald;
                    this.paymentFailed = false;
                }
                return true;
            }
            int cx = x + CONFIRM_X;
            int cy = y + CONFIRM_Y;
            if (mouseX >= cx && mouseX < cx + CONFIRM_W && mouseY >= cy && mouseY < cy + CONFIRM_H) {
                playClickSound();
                submitCharge();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!this.menu.isRefundMode()) {
            if (keyCode >= GLFW.GLFW_KEY_0 && keyCode <= GLFW.GLFW_KEY_9) {
                handleKeyPress(String.valueOf(keyCode - GLFW.GLFW_KEY_0));
                return true;
            }
            if (keyCode >= GLFW.GLFW_KEY_KP_0 && keyCode <= GLFW.GLFW_KEY_KP_9) {
                handleKeyPress(String.valueOf(keyCode - GLFW.GLFW_KEY_KP_0));
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_BACKSPACE) {
                handleKeyPress("←");
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                submitCharge();
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void handleKeyPress(String key) {
        this.paymentFailed = false;
        if ("C".equals(key)) {
            this.inputAmount = "0";
            return;
        }
        if ("←".equals(key)) {
            if (this.inputAmount.length() > 1) {
                this.inputAmount = this.inputAmount.substring(0, this.inputAmount.length() - 1);
            } else {
                this.inputAmount = "0";
            }
            return;
        }
        String next = "0".equals(this.inputAmount) ? key : (this.inputAmount + key);
        try {
            long parsed = Long.parseLong(next);
            if (parsed <= 999999L) {
                this.inputAmount = String.valueOf(parsed);
            }
        } catch (NumberFormatException ignored) {
        }
    }

    private void submitCharge() {
        int amount;
        try {
            amount = Integer.parseInt(this.inputAmount);
        } catch (NumberFormatException e) {
            this.paymentFailed = true;
            return;
        }
        if (amount <= 0 || this.menu.getInsertedStack().isEmpty()) {
            this.paymentFailed = true;
            return;
        }
        if (this.menu.isFareAdjustmentMode() && !MtrFareUtil.hasEntryInfo(this.menu.getInsertedStack())) {
            this.paymentFailed = true;
            return;
        }
        boolean useEmerald = !MtrFareUtil.hasSmartCard(Minecraft.getInstance().player) || this.payWithEmerald;
        MetroClientNetwork.confirmCardCharge(amount, useEmerald);
    }

    private void submitRefund(int target) {
        ItemStack stack = this.menu.getInsertedStack();
        if (computeRefundAmount(stack) <= 0) {
            this.paymentFailed = true;
            return;
        }
        this.paymentFailed = false;
        MetroClientNetwork.confirmCardRefund(target);
    }

    private void playClickSound() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }
}
