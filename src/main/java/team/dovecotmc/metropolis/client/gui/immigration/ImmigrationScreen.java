package team.dovecotmc.metropolis.client.gui.immigration;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import team.dovecotmc.metropolis.abstractinterface.util.MALocalizationUtil;
import team.dovecotmc.metropolis.client.network.MetroClientNetwork;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The immigration desk: the player's International ID, their record book and, for city managers,
 * the controls to warn, ban and unban people in the regions they run.
 *
 * @author AimedOrpheus
 * @project Metropolis
 */
public class ImmigrationScreen extends Screen {
    private static final int PANEL_WIDTH = 340;
    private static final int PANEL_HEIGHT = 210;
    private static final int ROW_HEIGHT = 11;
    private static final int LIST_TOP_OFFSET = 58;
    /** Rows the manage list shows at once; the click test and the renderer must agree. */
    private static final int VISIBLE_ROWS = 8;
    /** The rank list is shorter because the rule it describes is drawn underneath it. */
    private static final int RANK_VISIBLE_ROWS = 5;

    private static final int COLOUR_TEXT = 0xE6E8EC;
    private static final int COLOUR_DIM = 0x9AA1AD;
    private static final int COLOUR_ACCENT = 0xE8B64C;
    private static final int COLOUR_BAD = 0xE2564D;
    private static final int COLOUR_GOOD = 0x4CAF7D;

    private enum Tab {ID, RECORDS, MANAGE, PERMS}

    private ImmigrationData data;
    private Tab tab = Tab.ID;
    private int scroll = 0;

    private UUID selected;
    private String selectedRank;
    private EditBox regionBox;
    private EditBox durationBox;
    private EditBox reasonBox;
    private EditBox commandBox;

    public ImmigrationScreen(CompoundTag snapshot) {
        super(MALocalizationUtil.translatableText("gui.metropolis.immigration.title"));
        this.data = new ImmigrationData(snapshot);
    }

    /** Swaps in a fresh snapshot without losing the current tab or selection. */
    public void update(CompoundTag snapshot) {
        this.data = new ImmigrationData(snapshot);
        if (this.minecraft != null) {
            rebuildWidgets();
        }
    }

    private int left() {
        return (this.width - PANEL_WIDTH) / 2;
    }

    private int top() {
        return (this.height - PANEL_HEIGHT) / 2;
    }

    @Override
    protected void init() {
        int x = left();
        int y = top();
        scroll = 0;

        addRenderableWidget(tabButton(x + 6, y + 20, "gui.metropolis.immigration.tab.id", Tab.ID));
        addRenderableWidget(tabButton(x + 82, y + 20, "gui.metropolis.immigration.tab.records", Tab.RECORDS));
        if (data.canManage()) {
            addRenderableWidget(tabButton(x + 158, y + 20, "gui.metropolis.immigration.tab.manage", Tab.MANAGE));
        } else if (tab == Tab.MANAGE) {
            tab = Tab.ID;
        }
        if (data.canManageRanks()) {
            addRenderableWidget(tabButton(x + 234, y + 20, "gui.metropolis.immigration.tab.perms", Tab.PERMS));
        } else if (tab == Tab.PERMS) {
            tab = Tab.ID;
        }

        if (selectedRank == null && !data.ranks.isEmpty()) {
            selectedRank = data.ranks.get(0).id;
        }

        switch (tab) {
            case ID -> initIdTab(x, y);
            case RECORDS -> {
                // Nothing but the list.
            }
            case MANAGE -> initManageTab(x, y);
            case PERMS -> initPermsTab(x, y);
        }

        addRenderableWidget(Button.builder(
                        MALocalizationUtil.translatableText("gui.metropolis.immigration.close"), button -> onClose())
                .bounds(x + PANEL_WIDTH - 56, y + PANEL_HEIGHT - 24, 50, 18)
                .build());
    }

    private Button tabButton(int x, int y, String key, Tab target) {
        Button button = Button.builder(MALocalizationUtil.translatableText(key), b -> {
            tab = target;
            rebuildWidgets();
        }).bounds(x, y, 70, 18).build();
        button.active = tab != target;
        return button;
    }

    private void initIdTab(int x, int y) {
        addRenderableWidget(Button.builder(
                        MALocalizationUtil.translatableText("gui.metropolis.immigration.reissue"),
                        button -> send("reissue_id", null, "", "", ""))
                .bounds(x + 6, y + PANEL_HEIGHT - 24, 120, 18)
                .build());

        Button changeStart = Button.builder(
                        MALocalizationUtil.translatableText("gui.metropolis.immigration.change_start_region"),
                        button -> send("update_start_region", null, "", "", ""))
                .bounds(x + 132, y + PANEL_HEIGHT - 24, 140, 18)
                .build();
        changeStart.active = data.self.canChangeStartRegion;
        addRenderableWidget(changeStart);
    }

    private void initManageTab(int x, int y) {
        int boxY = y + PANEL_HEIGHT - 48;

        regionBox = new EditBox(this.font, x + 6, boxY, 70, 16,
                MALocalizationUtil.translatableText("gui.metropolis.immigration.field.region"));
        regionBox.setMaxLength(32);
        regionBox.setValue(defaultRegion());
        addRenderableWidget(regionBox);

        durationBox = new EditBox(this.font, x + 80, boxY, 44, 16,
                MALocalizationUtil.translatableText("gui.metropolis.immigration.field.duration"));
        durationBox.setMaxLength(16);
        durationBox.setValue("7d");
        addRenderableWidget(durationBox);

        reasonBox = new EditBox(this.font, x + 128, boxY, PANEL_WIDTH - 134, 16,
                MALocalizationUtil.translatableText("gui.metropolis.immigration.field.reason"));
        reasonBox.setMaxLength(120);
        addRenderableWidget(reasonBox);

        int actionY = y + PANEL_HEIGHT - 24;
        addRenderableWidget(actionButton(x + 6, actionY, 46, "gui.metropolis.immigration.ban", "ban"));
        addRenderableWidget(actionButton(x + 56, actionY, 52, "gui.metropolis.immigration.unban", "unban"));
        addRenderableWidget(actionButton(x + 112, actionY, 46, "gui.metropolis.immigration.warn", "warn"));
        addRenderableWidget(actionButton(x + 162, actionY, 50, "gui.metropolis.immigration.note", "note"));
        addRenderableWidget(actionButton(x + 216, actionY, 44, "gui.metropolis.immigration.kick", "kick"));
    }

    private void initPermsTab(int x, int y) {
        commandBox = new EditBox(this.font, x + 6, y + PANEL_HEIGHT - 48, 120, 16,
                MALocalizationUtil.translatableText("gui.metropolis.immigration.field.command"));
        commandBox.setMaxLength(64);
        addRenderableWidget(commandBox);

        int actionY = y + PANEL_HEIGHT - 24;
        addRenderableWidget(rankButton(x + 6, actionY, 40, "gui.metropolis.immigration.perm_add", "rank_add"));
        addRenderableWidget(rankButton(x + 50, actionY, 52, "gui.metropolis.immigration.perm_remove", "rank_remove"));
        addRenderableWidget(rankButton(x + 106, actionY, 46, "gui.metropolis.immigration.perm_mode", "rank_mode"));

        // Applies the highlighted rank to whoever is highlighted on the manage tab.
        Button setRank = Button.builder(MALocalizationUtil.translatableText("gui.metropolis.immigration.set_rank"),
                        button -> sendRank("set_rank", selected))
                .bounds(x + 156, actionY, 64, 18)
                .build();
        setRank.active = selectedRank != null && selected != null;
        addRenderableWidget(setRank);
    }

    private Button rankButton(int x, int y, int width, String key, String action) {
        Button button = Button.builder(MALocalizationUtil.translatableText(key), b -> sendRank(action, null))
                .bounds(x, y, width, 18)
                .build();
        button.active = selectedRank != null;
        return button;
    }

    /** The other mode, so the mode button reads as a toggle. */
    private String nextMode() {
        ImmigrationData.Rank rank = selectedRankDef();
        return rank != null && "BLACKLIST".equals(rank.mode) ? "WHITELIST" : "BLACKLIST";
    }

    private ImmigrationData.Rank selectedRankDef() {
        for (ImmigrationData.Rank rank : data.ranks) {
            if (rank.id.equals(selectedRank)) {
                return rank;
            }
        }
        return null;
    }

    private void sendRank(String action, UUID target) {
        if (selectedRank == null) {
            return;
        }
        CompoundTag payload = new CompoundTag();
        payload.putString("action", action);
        payload.putString("rank", selectedRank);
        payload.putString("mode", nextMode());
        // The command name rides in the reason field, which the server already length checks.
        payload.putString("reason", commandBox == null ? "" : commandBox.getValue());
        payload.putString("region", "");
        payload.putString("duration", "");
        if (target != null) {
            payload.putUUID("target", target);
        }
        MetroClientNetwork.sendImmigrationAction(payload);
    }

    private Button actionButton(int x, int y, int width, String key, String action) {
        Button button = Button.builder(MALocalizationUtil.translatableText(key),
                        b -> send(action, selected, regionBox.getValue(), durationBox.getValue(), reasonBox.getValue()))
                .bounds(x, y, width, 18)
                .build();
        button.active = selected != null;
        return button;
    }

    private String defaultRegion() {
        if (!data.manages.isEmpty()) {
            return data.manages.get(0);
        }
        return data.self.region.isEmpty() ? "" : data.self.region;
    }

    private void send(String action, UUID target, String region, String duration, String reason) {
        CompoundTag payload = new CompoundTag();
        payload.putString("action", action);
        payload.putString("region", region);
        payload.putString("duration", duration);
        payload.putString("reason", reason);
        if (target != null) {
            payload.putUUID("target", target);
        }
        MetroClientNetwork.sendImmigrationAction(payload);
    }

    // region Rendering

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float delta) {
        renderBackground(guiGraphics);

        int x = left();
        int y = top();
        guiGraphics.fill( x, y, x + PANEL_WIDTH, y + PANEL_HEIGHT, 0xF01D2027);
        guiGraphics.fill( x, y, x + PANEL_WIDTH, y + 1, 0xFF2C313B);
        guiGraphics.fill( x, y + PANEL_HEIGHT - 1, x + PANEL_WIDTH, y + PANEL_HEIGHT, 0xFF2C313B);

        guiGraphics.drawString(this.font, this.title, x + 8, y + 7, COLOUR_ACCENT);

        switch (tab) {
            case ID -> renderIdTab(guiGraphics, x, y);
            case RECORDS -> renderLines(guiGraphics, x, y, recordLines());
            case MANAGE -> renderManageTab(guiGraphics, x, y, mouseX, mouseY);
            case PERMS -> renderPermsTab(guiGraphics, x, y, mouseX, mouseY);
        }

        super.render(guiGraphics, mouseX, mouseY, delta);
    }

    private void renderIdTab(GuiGraphics guiGraphics, int x, int y) {
        ImmigrationData.Person self = data.self;
        int textY = y + 46;

        guiGraphics.drawString(this.font, MALocalizationUtil.translatableText("gui.metropolis.immigration.id_card"), x + 8, textY, COLOUR_ACCENT);
        textY += 14;
        textY = line(guiGraphics, x, textY, "gui.metropolis.immigration.name", Component.literal(self.name));
        textY = line(guiGraphics, x, textY, "gui.metropolis.immigration.number",
                Component.literal(self.idNumber + "  (gen " + self.idGeneration + ")"));
        textY = line(guiGraphics, x, textY, "gui.metropolis.immigration.belongs_to", regionText(self.startRegion));
        textY = line(guiGraphics, x, textY, "gui.metropolis.immigration.currently_in", regionText(self.region));
        textY = line(guiGraphics, x, textY, "gui.metropolis.immigration.time_in_region",
                Component.literal(hoursMinutes(self.seconds)));

        if (!self.bans.isEmpty()) {
            textY += 4;
            guiGraphics.drawString(this.font, MALocalizationUtil.translatableText("gui.metropolis.immigration.active_bans"), x + 8, textY, COLOUR_BAD);
            textY += 12;
            for (ImmigrationData.Ban ban : self.bans) {
                guiGraphics.drawString(this.font, banSummary(ban), x + 12, textY, COLOUR_TEXT);
                textY += ROW_HEIGHT;
            }
        }

        guiGraphics.drawString(this.font, MALocalizationUtil.translatableText("gui.metropolis.immigration.reissue_hint"),
                x + 8, y + PANEL_HEIGHT - 38, COLOUR_DIM);
    }

    private int line(GuiGraphics guiGraphics, int x, int y, String labelKey, Component value) {
        Component label = MALocalizationUtil.translatableText(labelKey);
        guiGraphics.drawString(this.font, label, x + 12, y, COLOUR_DIM);
        guiGraphics.drawString(this.font, value, x + 12 + 96, y, COLOUR_TEXT);
        return y + ROW_HEIGHT;
    }

    private void renderManageTab(GuiGraphics guiGraphics, int x, int y, int mouseX, int mouseY) {
        guiGraphics.drawString(this.font, MALocalizationUtil.translatableText("gui.metropolis.immigration.people",
                data.people.size()), x + 8, y + 44, COLOUR_ACCENT);

        int listTop = y + LIST_TOP_OFFSET;
        List<ImmigrationData.Person> people = data.people;
        scroll = Mth.clamp(scroll, 0, Math.max(0, people.size() - VISIBLE_ROWS));

        for (int i = 0; i < VISIBLE_ROWS && i + scroll < people.size(); i++) {
            ImmigrationData.Person person = people.get(i + scroll);
            int rowY = listTop + i * ROW_HEIGHT;
            boolean hovered = mouseX >= x + 8 && mouseX <= x + PANEL_WIDTH - 8 && mouseY >= rowY - 1 && mouseY < rowY + ROW_HEIGHT - 1;
            boolean isSelected = person.uuid.equals(selected);

            if (isSelected || hovered) {
                guiGraphics.fill( x + 6, rowY - 1, x + PANEL_WIDTH - 6, rowY + ROW_HEIGHT - 2, isSelected ? 0x40E8B64C : 0x20FFFFFF);
            }

            guiGraphics.drawString(this.font, person.name, x + 10, rowY, person.online ? COLOUR_GOOD : COLOUR_TEXT);
            guiGraphics.drawString(this.font, person.idNumber, x + 110, rowY, COLOUR_DIM);
            guiGraphics.drawString(this.font, regionText(person.region), x + 180, rowY, COLOUR_DIM);
            if (!person.bans.isEmpty()) {
                guiGraphics.drawString(this.font, MALocalizationUtil.translatableText(
                        "gui.metropolis.immigration.ban_count", person.bans.size()), x + 260, rowY, COLOUR_BAD);
            }
        }

        if (people.isEmpty()) {
            guiGraphics.drawString(this.font, MALocalizationUtil.translatableText("gui.metropolis.immigration.no_people"),
                    x + 10, listTop, COLOUR_DIM);
        }
    }

    /** Rank list on top, the highlighted rank's command rule underneath. */
    private void renderPermsTab(GuiGraphics guiGraphics, int x, int y, int mouseX, int mouseY) {
        guiGraphics.drawString(this.font, MALocalizationUtil.translatableText("gui.metropolis.immigration.ranks",
                data.ranks.size(), data.defaultRank), x + 8, y + 44, COLOUR_ACCENT);

        int listTop = y + LIST_TOP_OFFSET;
        int visible = RANK_VISIBLE_ROWS;
        scroll = Mth.clamp(scroll, 0, Math.max(0, data.ranks.size() - visible));

        for (int i = 0; i < visible && i + scroll < data.ranks.size(); i++) {
            ImmigrationData.Rank rank = data.ranks.get(i + scroll);
            int rowY = listTop + i * ROW_HEIGHT;
            boolean hovered = mouseX >= x + 8 && mouseX <= x + PANEL_WIDTH - 8 && mouseY >= rowY - 1 && mouseY < rowY + ROW_HEIGHT - 1;
            boolean isSelected = rank.id.equals(selectedRank);

            if (isSelected || hovered) {
                guiGraphics.fill( x + 6, rowY - 1, x + PANEL_WIDTH - 6, rowY + ROW_HEIGHT - 2, isSelected ? 0x40E8B64C : 0x20FFFFFF);
            }

            guiGraphics.drawString(this.font, rank.id, x + 10, rowY, rank.id.equals(data.defaultRank) ? COLOUR_GOOD : COLOUR_TEXT);
            guiGraphics.drawString(this.font, MALocalizationUtil.translatableText("gui.metropolis.immigration.rank_level", rank.level),
                    x + 110, rowY, COLOUR_DIM);
            guiGraphics.drawString(this.font, modeText(rank.mode), x + 170, rowY,
                    "WHITELIST".equals(rank.mode) ? COLOUR_ACCENT : COLOUR_DIM);
            guiGraphics.drawString(this.font, MALocalizationUtil.translatableText(
                    "gui.metropolis.immigration.command_count", rank.commands.size()), x + 250, rowY, COLOUR_DIM);
        }

        ImmigrationData.Rank rank = selectedRankDef();
        int detailY = listTop + visible * ROW_HEIGHT + 6;
        if (rank == null) {
            guiGraphics.drawString(this.font, MALocalizationUtil.translatableText("gui.metropolis.immigration.no_rank"),
                    x + 8, detailY, COLOUR_DIM);
            return;
        }

        guiGraphics.drawString(this.font, MALocalizationUtil.translatableText("gui.metropolis.immigration.rule_header",
                rank.id, modeText(rank.mode)), x + 8, detailY, COLOUR_ACCENT);
        String commands = rank.commands.isEmpty() ? "-" : String.join(", ", rank.commands);
        guiGraphics.drawString(this.font, this.font.plainSubstrByWidth(commands, PANEL_WIDTH - 20),
                x + 8, detailY + 11, COLOUR_TEXT);
        guiGraphics.drawString(this.font, MALocalizationUtil.translatableText("gui.metropolis.immigration.rule_hint"),
                x + 8, detailY + 22, COLOUR_DIM);
    }

    private static Component modeText(String mode) {
        return MALocalizationUtil.translatableText(
                "misc.metropolis.perm_mode." + ("WHITELIST".equals(mode) ? "whitelist" : "blacklist"));
    }

    private void renderLines(GuiGraphics guiGraphics, int x, int y, List<Component> lines) {
        int listTop = y + 44;
        int visible = (PANEL_HEIGHT - 60) / ROW_HEIGHT;
        scroll = Mth.clamp(scroll, 0, Math.max(0, lines.size() - visible));

        for (int i = 0; i < visible && i + scroll < lines.size(); i++) {
            guiGraphics.drawString(this.font, lines.get(i + scroll), x + 8, listTop + i * ROW_HEIGHT, COLOUR_TEXT);
        }

        if (lines.isEmpty()) {
            guiGraphics.drawString(this.font, MALocalizationUtil.translatableText("gui.metropolis.immigration.no_records"),
                    x + 8, listTop, COLOUR_DIM);
        }
    }

    private List<Component> recordLines() {
        ImmigrationData.Person person = selectedPerson();
        List<Component> lines = new ArrayList<>();

        lines.add(MALocalizationUtil.translatableText("gui.metropolis.immigration.records_for", person.name)
                .withStyle(style -> style.withColor(COLOUR_ACCENT)));

        for (ImmigrationData.Ban ban : person.bans) {
            lines.add(banSummary(ban));
        }

        for (int i = person.records.size() - 1; i >= 0; i--) {
            ImmigrationData.Record record = person.records.get(i);
            lines.add(MALocalizationUtil.translatableText("gui.metropolis.immigration.record_line",
                    MALocalizationUtil.translatableText("misc.metropolis.record_type." + record.type.toLowerCase()),
                    regionText(record.region),
                    ImmigrationTime.reason(record.reason),
                    ImmigrationTime.at(record.time),
                    record.actor));
        }

        return lines;
    }

    /** The manage tab drives the records tab, so a manager can read anyone they are allowed to see. */
    private ImmigrationData.Person selectedPerson() {
        if (selected != null) {
            for (ImmigrationData.Person person : data.people) {
                if (person.uuid.equals(selected)) {
                    return person;
                }
            }
        }
        return data.self;
    }

    private Component banSummary(ImmigrationData.Ban ban) {
        return MALocalizationUtil.translatableText("gui.metropolis.immigration.ban_line",
                regionText(ban.region),
                ImmigrationTime.reason(ban.reason),
                ImmigrationTime.period(ban.start, ban.expiry));
    }

    private static Component regionText(String region) {
        return ImmigrationTime.regionName(region);
    }

    private static String hoursMinutes(long seconds) {
        return (seconds / 3600L) + "h " + ((seconds % 3600L) / 60L) + "m";
    }

    // endregion

    // region Input

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int listIndex = listIndexAt(mouseX, mouseY);
        if (button == 0 && listIndex >= 0) {
            if (tab == Tab.MANAGE && listIndex < data.people.size()) {
                UUID clicked = data.people.get(listIndex).uuid;
                selected = clicked.equals(selected) ? null : clicked;
                rebuildWidgets();
                return true;
            }
            if (tab == Tab.PERMS && listIndex < data.ranks.size()) {
                selectedRank = data.ranks.get(listIndex).id;
                rebuildWidgets();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /** Index into the visible list under the cursor, or -1 when the cursor is off the list. */
    private int listIndexAt(double mouseX, double mouseY) {
        if (tab != Tab.MANAGE && tab != Tab.PERMS) {
            return -1;
        }
        int x = left();
        if (mouseX < x + 6 || mouseX > x + PANEL_WIDTH - 6) {
            return -1;
        }
        int rows = tab == Tab.PERMS ? RANK_VISIBLE_ROWS : VISIBLE_ROWS;
        int index = (int) ((mouseY - (top() + LIST_TOP_OFFSET)) / ROW_HEIGHT);
        return index >= 0 && index < rows ? index + scroll : -1;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        scroll = Math.max(0, scroll - (int) Math.signum(amount));
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // endregion
}
