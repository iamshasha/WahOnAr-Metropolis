package team.dovecotmc.metropolis.client.gui.immigration;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import team.dovecotmc.metropolis.abstractinterface.util.MALocalizationUtil;
import team.dovecotmc.metropolis.client.network.MetroClientNetwork;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The region picker behind the region tool: type an id, search the ids the server knows, apply.
 *
 * <p>The search box doubles as the input, so an id that does not exist yet can still be typed in and
 * stamped onto a gate before anyone lives in that region.
 *
 * @author AimedOrpheus
 * @project Metropolis
 */
public class RegionToolScreen extends Screen {
    private static final int PANEL_WIDTH = 240;
    private static final int PANEL_HEIGHT = 180;
    private static final int ROW_HEIGHT = 11;
    private static final int LIST_TOP_OFFSET = 52;
    private static final int VISIBLE_ROWS = 8;

    private static final int COLOUR_TEXT = 0xE6E8EC;
    private static final int COLOUR_DIM = 0x9AA1AD;
    private static final int COLOUR_ACCENT = 0xE8B64C;

    private final List<String> regions;
    private final List<String> matches = new ArrayList<>();
    private String current;
    private int scroll = 0;
    private EditBox searchBox;

    public RegionToolScreen(String current, List<String> regions) {
        super(MALocalizationUtil.translatableText("gui.metropolis.region_tool.title"));
        this.current = current;
        this.regions = regions;
        this.matches.addAll(regions);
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

        searchBox = new EditBox(this.font, x + 8, y + 30, PANEL_WIDTH - 16, 16,
                MALocalizationUtil.translatableText("gui.metropolis.region_tool.search"));
        searchBox.setMaxLength(32);
        searchBox.setValue(current);
        searchBox.setResponder(text -> {
            filter(text);
            scroll = 0;
        });
        addRenderableWidget(searchBox);
        setInitialFocus(searchBox);
        filter(current);

        addRenderableWidget(Button.builder(MALocalizationUtil.translatableText("gui.metropolis.region_tool.apply"),
                        button -> apply(searchBox.getValue()))
                .bounds(x + 8, y + PANEL_HEIGHT - 24, 70, 18)
                .build());

        addRenderableWidget(Button.builder(MALocalizationUtil.translatableText("gui.metropolis.region_tool.clear"),
                        button -> apply(""))
                .bounds(x + 82, y + PANEL_HEIGHT - 24, 60, 18)
                .build());

        addRenderableWidget(Button.builder(MALocalizationUtil.translatableText("gui.metropolis.immigration.close"),
                        button -> onClose())
                .bounds(x + PANEL_WIDTH - 56, y + PANEL_HEIGHT - 24, 50, 18)
                .build());
    }

    private void filter(String needle) {
        String text = needle.trim().toLowerCase(Locale.ROOT);
        matches.clear();
        for (String region : regions) {
            if (text.isEmpty() || region.contains(text)) {
                matches.add(region);
            }
        }
    }

    private void apply(String region) {
        current = region.trim().toLowerCase(Locale.ROOT);
        MetroClientNetwork.sendRegionToolRegion(current);
        onClose();
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float delta) {
        renderBackground(guiGraphics);

        int x = left();
        int y = top();
        guiGraphics.fill( x, y, x + PANEL_WIDTH, y + PANEL_HEIGHT, 0xF01D2027);
        guiGraphics.fill( x, y, x + PANEL_WIDTH, y + 1, 0xFF2C313B);
        guiGraphics.fill( x, y + PANEL_HEIGHT - 1, x + PANEL_WIDTH, y + PANEL_HEIGHT, 0xFF2C313B);

        guiGraphics.drawString(this.font, this.title, x + 8, y + 7, COLOUR_ACCENT);
        guiGraphics.drawString(this.font, MALocalizationUtil.translatableText("gui.metropolis.region_tool.current",
                current.isEmpty() ? "-" : current), x + 8, y + 18, COLOUR_DIM);

        int listTop = y + LIST_TOP_OFFSET;
        scroll = Mth.clamp(scroll, 0, Math.max(0, matches.size() - VISIBLE_ROWS));

        for (int i = 0; i < VISIBLE_ROWS && i + scroll < matches.size(); i++) {
            String region = matches.get(i + scroll);
            int rowY = listTop + i * ROW_HEIGHT;
            boolean hovered = mouseX >= x + 8 && mouseX <= x + PANEL_WIDTH - 8
                    && mouseY >= rowY - 1 && mouseY < rowY + ROW_HEIGHT - 1;
            if (hovered) {
                guiGraphics.fill( x + 6, rowY - 1, x + PANEL_WIDTH - 6, rowY + ROW_HEIGHT - 2, 0x20FFFFFF);
            }
            guiGraphics.drawString(this.font, region, x + 10, rowY, COLOUR_TEXT);
            guiGraphics.drawString(this.font, ImmigrationTime.regionName(region), x + 90, rowY, COLOUR_DIM);
        }

        if (matches.isEmpty()) {
            guiGraphics.drawString(this.font, MALocalizationUtil.translatableText("gui.metropolis.region_tool.no_match"),
                    x + 10, listTop, COLOUR_DIM);
        }

        guiGraphics.drawString(this.font, (Component) MALocalizationUtil.translatableText("gui.metropolis.region_tool.hint"),
                x + 8, y + PANEL_HEIGHT - 38, COLOUR_DIM);

        super.render(guiGraphics, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int x = left();
        int index = (int) ((mouseY - (top() + LIST_TOP_OFFSET)) / ROW_HEIGHT);
        if (button == 0 && mouseX >= x + 6 && mouseX <= x + PANEL_WIDTH - 6 && index >= 0 && index < VISIBLE_ROWS) {
            int target = index + scroll;
            if (target < matches.size()) {
                // One click fills the box so the id can still be edited before it is applied.
                searchBox.setValue(matches.get(target));
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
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
}
