package team.dovecotmc.metropolis.client.gui.cloud;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import team.dovecotmc.metropolis.abstractinterface.util.MALocalizationUtil;
import team.dovecotmc.metropolis.client.network.MetroClientNetwork;
import team.dovecotmc.metropolis.cloud.CloudMenu;

import java.util.ArrayList;
import java.util.List;

/**
 * The cloud storage window.
 *
 * <p>Borrows the vanilla six row chest background rather than shipping a texture, and puts the tab
 * strip and the sorting controls around it. Those extras sit outside the panel, so the panel is not
 * centred on its own: it is placed so the strip above and the controls below stay on screen, and on
 * a screen too short to hold all three the controls are pinned to the bottom edge rather than
 * pushed past it.
 *
 * <p>Sharing is a panel drawn over this window instead of a screen of its own, so opening it never
 * closes the container. Its edits apply locally first and the server's answer replaces them, which
 * is what makes a share look instant.
 *
 * @author AimedOrpheus
 * @project Metropolis
 */
public class CloudScreen extends AbstractContainerScreen<CloudMenu> {
    private static final ResourceLocation BACKGROUND =
            new ResourceLocation("textures/gui/container/generic_54.png");

    private static final int TAB_WIDTH = 18;
    private static final int TAB_HEIGHT = 16;
    /** The tab strip's own height plus its gap, reserved above the panel. */
    private static final int TOP_EXTRA = TAB_HEIGHT + 1;
    private static final int COLOUR_DIM = 0x9AA1AD;

    private static final int PANEL_WIDTH = 256;
    private static final int PANEL_HEIGHT = 176;
    private static final int SHARE_ROWS = 5;

    private EditBox renameBox;

    private boolean shareOpen;
    private EditBox shareNameBox;
    /** Added as children only, so they can be drawn on top of the slots rather than under them. */
    private final List<AbstractWidget> shareWidgets = new ArrayList<>();
    private List<String> shares = new ArrayList<>();
    private List<String> sharedToMe = new ArrayList<>();
    private int sharePage;
    private int inboxPage;

    private int controlY;

    public CloudScreen(CloudMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = 176;
        this.imageHeight = 222;
        this.inventoryLabelY = this.imageHeight - 94;
    }

    @Override
    protected void init() {
        super.init();
        shareWidgets.clear();

        // The strip above and the control rows below have to fit too, so the panel is not simply centred.
        int rows = menu.ownStorage ? 2 : 1;
        int below = rows * 20 + 3;
        int total = TOP_EXTRA + imageHeight + below;
        topPos = Math.max(TOP_EXTRA, Math.min((height - total) / 2 + TOP_EXTRA, height - imageHeight - below));
        // On a screen too short for all of it, the controls stay on the bottom edge and overlap the panel.
        controlY = Math.min(topPos + imageHeight + 3, height - below + 3);

        if (shareOpen) {
            initSharePanel();
            return;
        }

        // One tab button per page, plus a trailing button to add another.
        for (int i = 0; i < menu.tabNames.size(); i++) {
            int index = i;
            Button tab = Button.builder(Component.literal(menu.tabNames.get(i)),
                            button -> send("open_tab", index, ""))
                    .bounds(leftPos + 6 + i * TAB_WIDTH, topPos - TOP_EXTRA, TAB_WIDTH, TAB_HEIGHT)
                    .build();
            tab.active = index != menu.tabIndex;
            addRenderableWidget(tab);
        }

        if (menu.tabNames.size() < 9) {
            addRenderableWidget(Button.builder(Component.literal("+"), button -> send("add_tab", menu.tabIndex, ""))
                    .bounds(leftPos + 6 + menu.tabNames.size() * TAB_WIDTH, topPos - TOP_EXTRA, TAB_WIDTH, TAB_HEIGHT)
                    .build());
        }

        // Beside the panel, because the rows below it are already full.
        addRenderableWidget(Button.builder(MALocalizationUtil.translatableText("gui.metropolis.cloud.share"),
                        button -> toggleShare(true))
                .bounds(leftPos + imageWidth + 2, topPos, 22, 20)
                .build());

        addRenderableWidget(Button.builder(MALocalizationUtil.translatableText("gui.metropolis.cloud.sort"),
                        button -> send("sort", menu.tabIndex, ""))
                .bounds(leftPos, controlY, 40, 18)
                .build());

        addRenderableWidget(Button.builder(MALocalizationUtil.translatableText(menu.autoSort
                                ? "gui.metropolis.cloud.auto_sort_on" : "gui.metropolis.cloud.auto_sort_off"),
                        button -> send("auto_sort", menu.tabIndex, ""))
                .bounds(leftPos + 42, controlY, 74, 18)
                .build());

        addRenderableWidget(Button.builder(MALocalizationUtil.translatableText("gui.metropolis.cloud.sort_all"),
                        button -> send("sort_all", menu.tabIndex, ""))
                .bounds(leftPos + 118, controlY, 58, 18)
                .build());

        // Only the owner may rename or delete their own pages.
        if (menu.ownStorage) {
            renameBox = new EditBox(this.font, leftPos, controlY + 20, 100, 16,
                    MALocalizationUtil.translatableText("gui.metropolis.cloud.rename"));
            renameBox.setMaxLength(24);
            if (!menu.tabNames.isEmpty()) {
                renameBox.setValue(menu.tabNames.get(Math.min(menu.tabIndex, menu.tabNames.size() - 1)));
            }
            addRenderableWidget(renameBox);

            addRenderableWidget(Button.builder(MALocalizationUtil.translatableText("gui.metropolis.cloud.rename"),
                            button -> send("rename_tab", menu.tabIndex, renameBox.getValue()))
                    .bounds(leftPos + 102, controlY + 19, 40, 18)
                    .build());

            addRenderableWidget(Button.builder(MALocalizationUtil.translatableText("gui.metropolis.cloud.remove_tab"),
                            button -> send("remove_tab", menu.tabIndex, ""))
                    .bounds(leftPos + 144, controlY + 19, 32, 18)
                    .build());
        }
    }

    // region Share panel

    private int panelX() {
        return (width - PANEL_WIDTH) / 2;
    }

    private int panelY() {
        return Math.max(0, (height - PANEL_HEIGHT) / 2);
    }

    private void toggleShare(boolean open) {
        shareOpen = open;
        sharePage = 0;
        inboxPage = 0;
        rebuildWidgets();
    }

    private void initSharePanel() {
        int px = panelX();
        int py = panelY();
        int left = px + 8;
        int right = px + PANEL_WIDTH / 2 + 4;
        int columnWidth = PANEL_WIDTH / 2 - 12;

        sharePage = clampPage(sharePage, shares.size());
        inboxPage = clampPage(inboxPage, sharedToMe.size());

        for (int row = 0; row < SHARE_ROWS; row++) {
            int y = py + 36 + row * 16;

            int shareIndex = sharePage * SHARE_ROWS + row;
            if (shareIndex < shares.size()) {
                String name = shares.get(shareIndex);
                addShareWidget(Button.builder(Component.literal("✖"), button -> unshare(name))
                        .bounds(left + columnWidth - 14, y, 14, 14)
                        .build());
            }

            int inboxIndex = inboxPage * SHARE_ROWS + row;
            if (inboxIndex < sharedToMe.size()) {
                String name = sharedToMe.get(inboxIndex);
                addShareWidget(Button.builder(Component.literal(name), button -> send("open_owner", menu.tabIndex, name))
                        .bounds(right, y, columnWidth, 14)
                        .build());
            }
        }

        addPager(left, py + 118, columnWidth, shares.size(), sharePage, page -> sharePage = page);
        addPager(right, py + 118, columnWidth, sharedToMe.size(), inboxPage, page -> inboxPage = page);

        shareNameBox = new EditBox(this.font, left, py + 140, columnWidth - 40, 16,
                MALocalizationUtil.translatableText("gui.metropolis.cloud.share_name"));
        shareNameBox.setMaxLength(16);
        // The panel's only text input, so it keeps focus: typing then never lands on a button.
        shareNameBox.setCanLoseFocus(false);
        shareNameBox.setFocused(true);
        addShareWidget(shareNameBox);

        addShareWidget(Button.builder(MALocalizationUtil.translatableText("gui.metropolis.cloud.share_add"),
                        button -> shareTyped())
                .bounds(left + columnWidth - 38, py + 140, 38, 16)
                .build());

        addShareWidget(Button.builder(MALocalizationUtil.translatableText("gui.metropolis.cloud.share_close"),
                        button -> toggleShare(false))
                .bounds(right + columnWidth - 60, py + 140, 60, 16)
                .build());

    }

    private void addPager(int x, int y, int columnWidth, int size, int page, java.util.function.IntConsumer setter) {
        if (size <= SHARE_ROWS) {
            return;
        }
        addShareWidget(Button.builder(Component.literal("<"), button -> {
            setter.accept(Math.max(0, page - 1));
            rebuildWidgets();
        }).bounds(x, y, 16, 14).build());
        addShareWidget(Button.builder(Component.literal(">"), button -> {
            setter.accept(Math.min(clampPage(Integer.MAX_VALUE, size), page + 1));
            rebuildWidgets();
        }).bounds(x + columnWidth - 16, y, 16, 14).build());
    }

    private static int clampPage(int page, int size) {
        int last = Math.max(0, (size - 1) / SHARE_ROWS);
        return Math.max(0, Math.min(page, last));
    }

    /** Kept out of the renderable list so the panel can draw it above the item slots. */
    private void addShareWidget(AbstractWidget widget) {
        addWidget(widget);
        shareWidgets.add(widget);
    }

    private void shareTyped() {
        String name = shareNameBox.getValue().trim();
        if (name.isEmpty()) {
            return;
        }
        shareNameBox.setValue("");
        // Shown straight away; the server's answer replaces this list either way.
        if (shares.stream().noneMatch(existing -> existing.equalsIgnoreCase(name))) {
            shares.add(name);
        }
        rebuildWidgets();
        send("share", menu.tabIndex, name);
    }

    private void unshare(String name) {
        shares.removeIf(existing -> existing.equalsIgnoreCase(name));
        rebuildWidgets();
        send("unshare", menu.tabIndex, name);
    }

    private void renderSharePanel(PoseStack poseStack, int mouseX, int mouseY, float delta) {
        int px = panelX();
        int py = panelY();
        int left = px + 8;
        int right = px + PANEL_WIDTH / 2 + 4;
        int columnWidth = PANEL_WIDTH / 2 - 12;

        fill(poseStack, px, py, px + PANEL_WIDTH, py + PANEL_HEIGHT, 0xF0100010);
        fill(poseStack, px + 1, py + 1, px + PANEL_WIDTH - 1, py + 2, 0x505000FF);
        fill(poseStack, px + 1, py + PANEL_HEIGHT - 2, px + PANEL_WIDTH - 1, py + PANEL_HEIGHT - 1, 0x505000FF);

        this.font.draw(poseStack, MALocalizationUtil.translatableText("gui.metropolis.cloud.share_title"),
                left, py + 10, 0xFFFFFF);
        this.font.draw(poseStack, MALocalizationUtil.translatableText("gui.metropolis.cloud.share_mine", shares.size()),
                left, py + 24, COLOUR_DIM);
        this.font.draw(poseStack, MALocalizationUtil.translatableText("gui.metropolis.cloud.share_theirs", sharedToMe.size()),
                right, py + 24, COLOUR_DIM);

        for (int row = 0; row < SHARE_ROWS; row++) {
            int index = sharePage * SHARE_ROWS + row;
            if (index < shares.size()) {
                this.font.draw(poseStack, this.font.plainSubstrByWidth(shares.get(index), columnWidth - 18),
                        left + 2, py + 39 + row * 16, 0xFFFFFF);
            }
        }

        for (AbstractWidget widget : shareWidgets) {
            widget.render(poseStack, mouseX, mouseY, delta);
        }
    }

    // endregion

    private void send(String action, int tab, String name) {
        CompoundTag payload = new CompoundTag();
        payload.putString("action", action);
        payload.putUUID("owner", menu.owner);
        payload.putInt("tab", tab);
        payload.putString("name", name);
        MetroClientNetwork.sendCloudAction(payload);
    }

    /** The server's answer to an action: applied to this window rather than opening a new one. */
    public void applyUpdate(CompoundTag snapshot) {
        menu.tabIndex = snapshot.getInt("tab");
        menu.autoSort = snapshot.getBoolean("auto_sort");
        menu.tabNames = readStrings(snapshot, "names");
        shares = readStrings(snapshot, "shares");
        sharedToMe = readStrings(snapshot, "shared_to_me");
        rebuildWidgets();
    }

    private static List<String> readStrings(CompoundTag tag, String key) {
        ListTag list = tag.getList(key, Tag.TAG_STRING);
        List<String> values = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            values.add(list.getString(i));
        }
        return values;
    }

    @Override
    protected void renderBg(PoseStack poseStack, float delta, int mouseX, int mouseY) {
        RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionTexShader);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.setShaderTexture(0, BACKGROUND);
        blit(poseStack, leftPos, topPos, 0, 0, imageWidth, CloudMenu.ROWS * 18 + 17);
        blit(poseStack, leftPos, topPos + CloudMenu.ROWS * 18 + 17, 0, 126, imageWidth, 96);
    }

    @Override
    protected void renderLabels(PoseStack poseStack, int mouseX, int mouseY) {
        super.renderLabels(poseStack, mouseX, mouseY);
        if (!menu.ownStorage) {
            this.font.draw(poseStack, MALocalizationUtil.translatableText("gui.metropolis.cloud.shared_note"),
                    8, 6 + 10, COLOUR_DIM);
        }
    }

    @Override
    public void render(PoseStack poseStack, int mouseX, int mouseY, float delta) {
        renderBackground(poseStack);
        super.render(poseStack, mouseX, mouseY, delta);
        if (shareOpen) {
            // Drawn last, because the slots are drawn after the widgets are.
            renderSharePanel(poseStack, mouseX, mouseY, delta);
        } else {
            renderTooltip(poseStack, mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (shareOpen) {
            // The panel covers the slots, so a click on it must never reach one.
            // No setFocused here: a handler may have rebuilt the widgets already, and the name box
            // holds its own focus regardless.
            for (var child : List.copyOf(this.children())) {
                if (child.mouseClicked(mouseX, mouseY, button)) {
                    return true;
                }
            }
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (shareOpen) {
            if (keyCode == 256) {
                toggleShare(false);
                return true;
            }
            if (keyCode == 257 || keyCode == 335) {
                shareTyped();
                return true;
            }
            if (shareNameBox != null && shareNameBox.keyPressed(keyCode, scanCode, modifiers)) {
                return true;
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        // The rename box must swallow typing, including the inventory key.
        if (renameBox != null && renameBox.isFocused() && keyCode != 256) {
            return renameBox.keyPressed(keyCode, scanCode, modifiers) || super.keyPressed(keyCode, scanCode, modifiers);
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (shareOpen && shareNameBox != null) {
            return shareNameBox.charTyped(codePoint, modifiers);
        }
        return super.charTyped(codePoint, modifiers);
    }
}
