package team.dovecotmc.metropolis.client.gui.cloud;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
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
 * <p>Borrows the vanilla six row chest background rather than shipping a texture. Everything the
 * window owns lives inside that panel or in the tab strip directly above it, so the whole thing is
 * 239 pixels tall — inside the 240 the game guarantees an interface always has.
 *
 * <p>An earlier build put two rows of controls underneath the panel instead. That needed 282 pixels
 * and there was no way to get it: below that the rows were pinned to the bottom edge and drew on top
 * of the hotbar, with the rename box hanging off the screen. The controls that did not fit are now
 * behind the Manage button, in a panel drawn over this window rather than a screen of its own, so
 * opening it never closes the container. Its edits apply locally first and the server's answer
 * replaces them, which is what makes a share look instant.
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
    private static final int COLOUR_HEADING = 0xE0E0E0;

    /** The manage panel: three columns of 92 with 4 pixel gutters inside an 8 pixel margin. */
    private static final int PANEL_WIDTH = 300;
    private static final int PANEL_HEIGHT = 176;
    private static final int COLUMN_WIDTH = 92;
    private static final int MANAGE_ROWS = 5;

    private boolean manageOpen;
    private EditBox renameBox;
    private EditBox shareNameBox;
    /** Added as children only, so they can be drawn on top of the slots rather than under them. */
    private final List<AbstractWidget> manageWidgets = new ArrayList<>();
    private List<String> shares = new ArrayList<>();
    private List<String> sharedToMe = new ArrayList<>();
    private int sharePage;
    private int inboxPage;

    public CloudScreen(CloudMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = 176;
        this.imageHeight = 222;
        this.inventoryLabelY = this.imageHeight - 94;
    }

    @Override
    protected void init() {
        super.init();
        manageWidgets.clear();

        // The tab strip sits above the panel, so that much room is reserved before centring.
        topPos = topPosFor(height, imageHeight);

        if (manageOpen) {
            initManagePanel();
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

        // Inside the panel's own title row, right aligned: the only two controls kept to hand.
        addRenderableWidget(Button.builder(MALocalizationUtil.translatableText("gui.metropolis.cloud.sort"),
                        button -> send("sort", menu.tabIndex, ""))
                .bounds(leftPos + 96, topPos + 1, 36, 16)
                .tooltip(Tooltip.create(MALocalizationUtil.translatableText("gui.metropolis.cloud.sort")))
                .build());

        addRenderableWidget(Button.builder(MALocalizationUtil.translatableText("gui.metropolis.cloud.manage"),
                        button -> toggleManage(true))
                .bounds(leftPos + 134, topPos + 1, 36, 16)
                .tooltip(Tooltip.create(MALocalizationUtil.translatableText("gui.metropolis.cloud.manage_hover")))
                .build());
    }

    /**
     * Where the panel's top edge goes, given the interface height.
     *
     * <p>Pulled out as its own function because the previous layout got this wrong and shipped: it
     * reserved 43 pixels of controls below the panel as well, could not have them, and drew them over
     * the hotbar. Everything now sits inside the panel or in the strip above it, and this holds the
     * one rule that is left — the strip stays on screen and the panel bottom does not leave it.
     */
    public static int topPosFor(int height, int imageHeight) {
        int total = TOP_EXTRA + imageHeight;
        return Math.max(TOP_EXTRA, Math.min((height - total) / 2 + TOP_EXTRA, height - imageHeight));
    }

    // region Manage panel

    private int panelX() {
        return (width - PANEL_WIDTH) / 2;
    }

    private int panelY() {
        return Math.max(0, (height - PANEL_HEIGHT) / 2);
    }

    private void toggleManage(boolean open) {
        manageOpen = open;
        sharePage = 0;
        inboxPage = 0;
        rebuildWidgets();
    }

    private void initManagePanel() {
        int px = panelX();
        int py = panelY();
        int col1 = px + 8;
        int col2 = col1 + COLUMN_WIDTH + 4;
        int col3 = col2 + COLUMN_WIDTH + 4;

        sharePage = clampPage(sharePage, shares.size());
        inboxPage = clampPage(inboxPage, sharedToMe.size());

        // Column one: this tab, then sorting.
        if (menu.ownStorage) {
            renameBox = new EditBox(this.font, col1, py + 34, COLUMN_WIDTH - 42, 16,
                    MALocalizationUtil.translatableText("gui.metropolis.cloud.rename"));
            renameBox.setMaxLength(24);
            if (!menu.tabNames.isEmpty()) {
                renameBox.setValue(menu.tabNames.get(Math.min(menu.tabIndex, menu.tabNames.size() - 1)));
            }
            addManageWidget(renameBox);

            addManageWidget(Button.builder(MALocalizationUtil.translatableText("gui.metropolis.cloud.rename"),
                            button -> send("rename_tab", menu.tabIndex, renameBox.getValue()))
                    .bounds(col1 + COLUMN_WIDTH - 40, py + 34, 40, 16)
                    .build());

            addManageWidget(Button.builder(MALocalizationUtil.translatableText("gui.metropolis.cloud.remove_tab"),
                            button -> send("remove_tab", menu.tabIndex, ""))
                    .bounds(col1, py + 52, COLUMN_WIDTH, 16)
                    .build());
        }

        addManageWidget(Button.builder(MALocalizationUtil.translatableText("gui.metropolis.cloud.sort"),
                        button -> send("sort", menu.tabIndex, ""))
                .bounds(col1, py + 84, COLUMN_WIDTH, 16)
                .build());

        addManageWidget(Button.builder(MALocalizationUtil.translatableText("gui.metropolis.cloud.sort_all"),
                        button -> send("sort_all", menu.tabIndex, ""))
                .bounds(col1, py + 102, COLUMN_WIDTH, 16)
                .build());

        addManageWidget(Button.builder(MALocalizationUtil.translatableText(menu.autoSort
                                ? "gui.metropolis.cloud.auto_sort_on" : "gui.metropolis.cloud.auto_sort_off"),
                        button -> send("auto_sort", menu.tabIndex, ""))
                .bounds(col1, py + 120, COLUMN_WIDTH, 16)
                .build());

        // Columns two and three: who you share with, and who shares with you.
        for (int row = 0; row < MANAGE_ROWS; row++) {
            int y = py + 34 + row * 16;

            int shareIndex = sharePage * MANAGE_ROWS + row;
            if (shareIndex < shares.size()) {
                String name = shares.get(shareIndex);
                addManageWidget(Button.builder(Component.literal("x"), button -> unshare(name))
                        .bounds(col2 + COLUMN_WIDTH - 14, y, 14, 14)
                        .tooltip(Tooltip.create(MALocalizationUtil.translatableText(
                                "gui.metropolis.cloud.unshare_hover", name)))
                        .build());
            }

            int inboxIndex = inboxPage * MANAGE_ROWS + row;
            if (inboxIndex < sharedToMe.size()) {
                String name = sharedToMe.get(inboxIndex);
                addManageWidget(Button.builder(Component.literal(name),
                                button -> send("open_owner", menu.tabIndex, name))
                        .bounds(col3, y, COLUMN_WIDTH, 14)
                        .build());
            }
        }

        addPager(col2, py + 116, shares.size(), sharePage, page -> sharePage = page);
        addPager(col3, py + 116, sharedToMe.size(), inboxPage, page -> inboxPage = page);

        shareNameBox = new EditBox(this.font, col2, py + 134, COLUMN_WIDTH - 40, 16,
                MALocalizationUtil.translatableText("gui.metropolis.cloud.share_name"));
        shareNameBox.setMaxLength(16);
        // Focused on open so the common case is type-and-enter. It can lose focus like any box,
        // which it has to: the rename box beside it needs to be able to take it.
        shareNameBox.setFocused(true);
        addManageWidget(shareNameBox);

        addManageWidget(Button.builder(MALocalizationUtil.translatableText("gui.metropolis.cloud.share_add"),
                        button -> shareTyped())
                .bounds(col2 + COLUMN_WIDTH - 38, py + 134, 38, 16)
                .build());

        addManageWidget(Button.builder(MALocalizationUtil.translatableText("gui.metropolis.cloud.share_close"),
                        button -> toggleManage(false))
                .bounds(px + (PANEL_WIDTH - 60) / 2, py + PANEL_HEIGHT - 22, 60, 16)
                .build());
    }

    private void addPager(int x, int y, int size, int page, java.util.function.IntConsumer setter) {
        if (size <= MANAGE_ROWS) {
            return;
        }
        addManageWidget(Button.builder(Component.literal("<"), button -> {
            setter.accept(Math.max(0, page - 1));
            rebuildWidgets();
        }).bounds(x, y, 16, 14).build());
        addManageWidget(Button.builder(Component.literal(">"), button -> {
            setter.accept(Math.min(clampPage(Integer.MAX_VALUE, size), page + 1));
            rebuildWidgets();
        }).bounds(x + COLUMN_WIDTH - 16, y, 16, 14).build());
    }

    private static int clampPage(int page, int size) {
        int last = Math.max(0, (size - 1) / MANAGE_ROWS);
        return Math.max(0, Math.min(page, last));
    }

    /** Kept out of the renderable list so the panel can draw it above the item slots. */
    private void addManageWidget(AbstractWidget widget) {
        addWidget(widget);
        manageWidgets.add(widget);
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

    private void renderManagePanel(PoseStack poseStack, int mouseX, int mouseY, float delta) {
        int px = panelX();
        int py = panelY();
        int col1 = px + 8;
        int col2 = col1 + COLUMN_WIDTH + 4;
        int col3 = col2 + COLUMN_WIDTH + 4;

        fill(poseStack, px, py, px + PANEL_WIDTH, py + PANEL_HEIGHT, 0xF0100010);
        fill(poseStack, px + 1, py + 1, px + PANEL_WIDTH - 1, py + 2, 0x505000FF);
        fill(poseStack, px + 1, py + PANEL_HEIGHT - 2, px + PANEL_WIDTH - 1, py + PANEL_HEIGHT - 1, 0x505000FF);

        this.font.draw(poseStack, MALocalizationUtil.translatableText("gui.metropolis.cloud.manage_title"),
                col1, py + 10, 0xFFFFFF);

        if (menu.ownStorage) {
            this.font.draw(poseStack, MALocalizationUtil.translatableText("gui.metropolis.cloud.this_tab"),
                    col1, py + 24, COLOUR_HEADING);
        }
        this.font.draw(poseStack, MALocalizationUtil.translatableText("gui.metropolis.cloud.sorting"),
                col1, py + 74, COLOUR_HEADING);
        this.font.draw(poseStack, MALocalizationUtil.translatableText("gui.metropolis.cloud.share_mine", shares.size()),
                col2, py + 24, COLOUR_HEADING);
        this.font.draw(poseStack, MALocalizationUtil.translatableText("gui.metropolis.cloud.share_theirs", sharedToMe.size()),
                col3, py + 24, COLOUR_HEADING);

        for (int row = 0; row < MANAGE_ROWS; row++) {
            int index = sharePage * MANAGE_ROWS + row;
            if (index < shares.size()) {
                this.font.draw(poseStack, this.font.plainSubstrByWidth(shares.get(index), COLUMN_WIDTH - 18),
                        col2 + 2, py + 37 + row * 16, 0xFFFFFF);
            }
        }

        for (AbstractWidget widget : manageWidgets) {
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
        if (manageOpen) {
            // Drawn last, because the slots are drawn after the widgets are.
            renderManagePanel(poseStack, mouseX, mouseY, delta);
        } else {
            renderTooltip(poseStack, mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (manageOpen) {
            // The panel covers the slots, so a click on it must never reach one. No setFocused
            // either: a handler may have rebuilt the widgets, and the boxes hold their own focus.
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
        if (manageOpen) {
            if (keyCode == 256) {
                toggleManage(false);
                return true;
            }
            // Enter commits whichever box the player is actually in.
            if (keyCode == 257 || keyCode == 335) {
                if (renameBox != null && renameBox.isFocused()) {
                    send("rename_tab", menu.tabIndex, renameBox.getValue());
                } else {
                    shareTyped();
                }
                return true;
            }
            if (renameBox != null && renameBox.isFocused()
                    && renameBox.keyPressed(keyCode, scanCode, modifiers)) {
                return true;
            }
            if (shareNameBox != null && shareNameBox.keyPressed(keyCode, scanCode, modifiers)) {
                return true;
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (manageOpen) {
            if (renameBox != null && renameBox.isFocused()) {
                return renameBox.charTyped(codePoint, modifiers);
            }
            if (shareNameBox != null) {
                return shareNameBox.charTyped(codePoint, modifiers);
            }
        }
        return super.charTyped(codePoint, modifiers);
    }
}
