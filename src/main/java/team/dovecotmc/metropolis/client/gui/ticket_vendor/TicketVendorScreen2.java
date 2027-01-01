package team.dovecotmc.metropolis.client.gui.ticket_vendor;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import mtr.client.ClientData;
import mtr.data.Route;
import mtr.data.RouteType;
import mtr.data.Station;
import mtr.data.TransportMode;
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
import team.dovecotmc.metropolis.api.BorderApiRegistry;
import team.dovecotmc.metropolis.block.BlockTicketVendor;
import team.dovecotmc.metropolis.client.network.MetroClientNetwork;
import team.dovecotmc.metropolis.util.MtrFareUtil;
import team.dovecotmc.metropolis.util.MtrStationUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Single-Trip / Local Air+Ferry / Cable Car ticket purchase screen aligned pixel-perfectly
 * to Metropolis's EV23 ticket_vendor_2_base.png.
 * Also supports optional DLC RegionResolver hooks (foreign-station hiding & currency symbol)
 * which remain completely dormant when no DLC mod is installed.
 */
public class TicketVendorScreen2 extends Screen {
    public static final ResourceLocation BG_TEXTURE_ID = new ResourceLocation(Metropolis.MOD_ID, "textures/gui/ticket_vendor_2/ticket_vendor_2_base.png");
    public static final ResourceLocation STATION_TAB_TEXTURE_ID = new ResourceLocation(Metropolis.MOD_ID, "textures/gui/ticket_vendor_2/station_tab_base.png");
    public static final ResourceLocation STATION_TAB_HOVER_ID = new ResourceLocation(Metropolis.MOD_ID, "textures/gui/ticket_vendor_2/station_tab_base_hover.png");
    public static final ResourceLocation VALUE_BTN_TEXTURE_ID = new ResourceLocation(Metropolis.MOD_ID, "textures/gui/ticket_vendor_2/value_button_base.png");
    public static final ResourceLocation VALUE_BTN_HOVER_ID = new ResourceLocation(Metropolis.MOD_ID, "textures/gui/ticket_vendor_2/value_button_base_hover.png");

    public static final int BG_TEXTURE_WIDTH = 256;
    public static final int BG_TEXTURE_HEIGHT = 196;
    public static final int TAB_W = 150;
    public static final int TAB_H = 16;
    public static final int BTN_W = 57;
    public static final int BTN_H = 16;

    public static final int LIST_X = 20;
    public static final int LIST_Y = 51;
    public static final int VISIBLE_ROWS = 8;

    public static final int RIGHT_BOX_X = 184;
    public static final int RIGHT_BOX_W = 56;
    public static final int CONFIRM_X = 183;
    public static final int CONFIRM_Y = 137;
    public static final int PAY_TOGGLE_Y = 122;
    public static final int PAY_TOGGLE_H = 12;
    public static final int BACK_X = 183;
    public static final int BACK_Y = 162;

    private static final Pattern ROUTE_KEYWORD_PATTERN = Pattern.compile("(?i)(.+?(?:綫|線|Line))");

    protected final BlockPos pos;
    protected final Screen parentScreen;
    protected final TicketVendorData data;
    protected final BlockTicketVendor.VendorMode vendorMode;
    protected final String currencySymbol;
    protected final Map<Long, String> arrivalHints;

    private enum Step {
        CATEGORY,
        ROUTES,
        STATIONS
    }

    private static class MergedRoute {
        final String displayName;
        final int color;
        final List<Route> routes = new ArrayList<>();

        MergedRoute(String displayName, int color) {
            this.displayName = displayName;
            this.color = color;
        }
    }

    private static class StationOption {
        final Station station;
        final String displayName;
        final int fare;
        final String gateHint;

        StationOption(Station station, String displayName, int fare, String gateHint) {
            this.station = station;
            this.displayName = displayName;
            this.fare = fare;
            this.gateHint = gateHint == null ? "" : gateHint;
        }
    }

    private Step currentStep = Step.CATEGORY;
    private final List<MergedRoute> mergedRoutes = new ArrayList<>();
    private MergedRoute selectedMergedRoute = null;
    private final List<StationOption> stationOptions = new ArrayList<>();
    private StationOption selectedStation = null;

    // 0 = normal rail, 1 = local flight, 2 = local ferry, 3 = cable single, 4 = cable round-trip, 5 = cable day pass
    private int activeTicketKind = 0;
    private int scrollOffset = 0;
    private boolean paymentFailed = false;
    private boolean payWithEmerald = false;
    private Station currentStation = null;

    public TicketVendorScreen2(BlockPos pos, Screen parentScreen, TicketVendorData data) {
        this(pos, parentScreen, data, BlockTicketVendor.VendorMode.RAIL, null, Collections.emptyMap());
    }

    public TicketVendorScreen2(
            BlockPos pos,
            Screen parentScreen,
            TicketVendorData data,
            BlockTicketVendor.VendorMode vendorMode,
            String serverCurrencySymbol,
            Map<Long, String> arrivalHints
    ) {
        super(resolveTitle(vendorMode));
        this.pos = pos;
        this.parentScreen = parentScreen;
        this.data = data;
        this.vendorMode = vendorMode == null ? BlockTicketVendor.VendorMode.RAIL : vendorMode;
        String resolved = serverCurrencySymbol;
        if (resolved == null || resolved.isEmpty()) {
            Minecraft mc = Minecraft.getInstance();
            resolved = BorderApiRegistry.currencySymbol(mc.level, pos);
        }
        this.currencySymbol = (resolved == null || resolved.isEmpty()) ? "$" : resolved;
        this.arrivalHints = arrivalHints == null ? Collections.emptyMap() : arrivalHints;
    }

    private static Component resolveTitle(BlockTicketVendor.VendorMode mode) {
        if (mode == BlockTicketVendor.VendorMode.AIR_FERRY) {
            return MALocalizationUtil.translatableText("gui.metropolis.ticket_vendor_air_ferry.title");
        }
        if (mode == BlockTicketVendor.VendorMode.CABLE_CAR) {
            return MALocalizationUtil.translatableText("gui.metropolis.ticket_vendor_cable_car.title");
        }
        return MALocalizationUtil.translatableText("gui.metropolis.ticket_vendor_2.title");
    }

    @Override
    protected void init() {
        super.init();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            this.currentStation = MtrStationUtil.getStationByPos(this.pos, mc.level);
        }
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

    public static String extractMergeKeyword(String rawName) {
        if (rawName == null || rawName.isEmpty()) {
            return "";
        }
        String[] parts = rawName.split("\\|");
        for (String part : parts) {
            String trimmed = part.trim();
            Matcher m = ROUTE_KEYWORD_PATTERN.matcher(trimmed);
            if (m.find()) {
                return m.group(1).trim();
            }
        }
        return parts[0].trim();
    }

    private boolean isStationAllowedLocal(Station st) {
        if (st == null) return false;
        if (this.currentStation != null && st.id == this.currentStation.id) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && BorderApiRegistry.isVendorStationHidden(mc.level, this.pos, st.name)) {
            return false;
        }
        if (BorderApiRegistry.hasRegionResolver() && mc.level != null) {
            return !BorderApiRegistry.isForeignStation(mc.level, this.pos, st);
        }
        return true;
    }

    private boolean routeHasAllowedLocalStation(Route route) {
        if (route == null || route.platformIds == null) return false;
        Minecraft mc = Minecraft.getInstance();
        boolean regionActive = BorderApiRegistry.hasRegionResolver()
                && mc.level != null
                && BorderApiRegistry.hasResolvedRegion(mc.level, this.pos);

        boolean hasSelectableDest = false;
        java.util.Set<Long> localStations = new java.util.HashSet<>();
        java.util.Set<Long> foreignStations = new java.util.HashSet<>();
        boolean hasPureDomestic = false;

        for (Route.RoutePlatform rp : route.platformIds) {
            Station st = ClientData.DATA_CACHE.platformIdToStation.get(rp.platformId);
            if (st == null) continue;
            if (isStationAllowedLocal(st)) {
                hasSelectableDest = true;
            }
            if (regionActive) {
                if (BorderApiRegistry.isForeignStation(mc.level, this.pos, st)) {
                    foreignStations.add(st.id);
                } else {
                    localStations.add(st.id);
                    if (BorderApiRegistry.isPureDomesticStation(mc.level, this.pos, st)) {
                        hasPureDomestic = true;
                    }
                }
            }
        }
        if (!hasSelectableDest) return false;
        if (regionActive && !foreignStations.isEmpty()) {
            // Cross-border route (e.g. WTC international HSR grazing a shared woa,wtc station or stopping at 1 woa station):
            // Only show as a local route if it actually connects >= 2 domestic stations AND enters pure domestic territory.
            if (localStations.size() < 2 || !hasPureDomestic) {
                return false;
            }
        }
        return true;
    }

    private void loadMergedRoutesRail(RouteType type) {
        this.activeTicketKind = 0;
        this.mergedRoutes.clear();
        this.selectedMergedRoute = null;
        this.stationOptions.clear();
        this.selectedStation = null;
        this.scrollOffset = 0;
        this.paymentFailed = false;

        Map<String, MergedRoute> grouped = new LinkedHashMap<>();
        if (ClientData.ROUTES != null) {
            for (Route route : ClientData.ROUTES) {
                if (route == null || route.isHidden || route.routeType != type || team.dovecotmc.metropolis.api.BorderApiRegistry.isVendorRouteHidden(Minecraft.getInstance().level, this.pos, route.name)) {
                    continue;
                }
                if (route.transportMode == TransportMode.AIRPLANE
                        || route.transportMode == TransportMode.BOAT
                        || route.transportMode == TransportMode.CABLE_CAR) {
                    continue;
                }
                if (!routeHasAllowedLocalStation(route)) {
                    continue;
                }
                String keyword = extractMergeKeyword(route.name);
                if (keyword.isEmpty()) {
                    keyword = route.name.split("\\|")[0].trim();
                }
                String groupKey = keyword.toLowerCase(Locale.ROOT) + "#" + route.color;
                final String finalKeyword = keyword;
                MergedRoute mr = grouped.computeIfAbsent(groupKey, k -> new MergedRoute(finalKeyword, route.color));
                mr.routes.add(route);
            }
        }
        this.mergedRoutes.addAll(grouped.values());
        this.currentStep = Step.ROUTES;
    }

    private void loadMergedRoutesByTransport(TransportMode mode, int ticketKind) {
        this.activeTicketKind = ticketKind;
        this.mergedRoutes.clear();
        this.selectedMergedRoute = null;
        this.stationOptions.clear();
        this.selectedStation = null;
        this.scrollOffset = 0;
        this.paymentFailed = false;

        Map<String, MergedRoute> grouped = new LinkedHashMap<>();
        if (ClientData.ROUTES != null) {
            for (Route route : ClientData.ROUTES) {
                if (route == null || route.isHidden || route.transportMode != mode || team.dovecotmc.metropolis.api.BorderApiRegistry.isVendorRouteHidden(Minecraft.getInstance().level, this.pos, route.name)) {
                    continue;
                }
                if (!routeHasAllowedLocalStation(route)) {
                    continue;
                }
                String keyword = extractMergeKeyword(route.name);
                if (keyword.isEmpty()) {
                    keyword = route.name.split("\\|")[0].trim();
                }
                String groupKey = keyword.toLowerCase(Locale.ROOT) + "#" + route.color;
                final String finalKeyword = keyword;
                MergedRoute mr = grouped.computeIfAbsent(groupKey, k -> new MergedRoute(finalKeyword, route.color));
                mr.routes.add(route);
            }
        }
        this.mergedRoutes.addAll(grouped.values());
        this.currentStep = Step.ROUTES;
    }

    private String findRouteArrivalHint(MergedRoute mergedRoute) {
        if (mergedRoute == null || this.arrivalHints.isEmpty()) {
            return "";
        }
        for (Route route : mergedRoute.routes) {
            if (route.platformIds == null) continue;
            for (Route.RoutePlatform rp : route.platformIds) {
                String hint = this.arrivalHints.get(rp.platformId);
                if (hint != null && !hint.isEmpty()) {
                    return hint;
                }
            }
        }
        return "";
    }

    private void loadStationsForRoute(MergedRoute mergedRoute) {
        this.selectedMergedRoute = mergedRoute;
        this.stationOptions.clear();
        this.selectedStation = null;
        this.scrollOffset = 0;
        this.paymentFailed = false;

        Set<Long> seenIds = new LinkedHashSet<>();
        Set<String> seenNames = new LinkedHashSet<>();
        String routeHint = findRouteArrivalHint(mergedRoute);

        for (Route route : mergedRoute.routes) {
            if (route.platformIds == null) {
                continue;
            }
            for (Route.RoutePlatform rp : route.platformIds) {
                Station st = ClientData.DATA_CACHE.platformIdToStation.get(rp.platformId);
                if (!isStationAllowedLocal(st)) {
                    continue;
                }
                String cleanName = st.name.split("\\|")[0].trim();
                if (seenIds.contains(st.id) || seenNames.contains(cleanName)) {
                    continue;
                }
                seenIds.add(st.id);
                seenNames.add(cleanName);
                int baseFare = MtrFareUtil.calculateFareClient(this.currentStation, st);
                int fare = (this.activeTicketKind == 4) ? baseFare * 2 : baseFare;
                this.stationOptions.add(new StationOption(st, cleanName, fare, routeHint));
            }
        }
        this.currentStep = Step.STATIONS;
    }

    private int getListSize() {
        if (this.currentStep == Step.ROUTES) return this.mergedRoutes.size();
        if (this.currentStep == Step.STATIONS) return this.stationOptions.size();
        return 0;
    }

    private void drawScaledClipped(PoseStack matrices, String text, float x, float y, float maxWidth, float scale, int color, boolean shadow) {
        String clipped = this.font.plainSubstrByWidth(text, (int) (maxWidth / scale));
        matrices.pushPose();
        matrices.scale(scale, scale, 1f);
        if (shadow) {
            this.font.drawShadow(matrices, clipped, x / scale, y / scale, color);
        } else {
            this.font.draw(matrices, clipped, x / scale, y / scale, color);
        }
        matrices.popPose();
    }

    private String[] getCategoryKeys() {
        if (this.vendorMode == BlockTicketVendor.VendorMode.AIR_FERRY) {
            return new String[]{
                    "gui.metropolis.ticket_vendor_air_ferry.type.flight",
                    "gui.metropolis.ticket_vendor_air_ferry.type.ferry"
            };
        }
        if (this.vendorMode == BlockTicketVendor.VendorMode.CABLE_CAR) {
            return new String[]{
                    "gui.metropolis.ticket_vendor_cable_car.type.single",
                    "gui.metropolis.ticket_vendor_cable_car.type.round_trip",
                    "gui.metropolis.ticket_vendor_cable_car.type.day_pass"
            };
        }
        return new String[]{
                "gui.metropolis.ticket_vendor_2.type.normal",
                "gui.metropolis.ticket_vendor_2.type.high_speed",
                "gui.metropolis.ticket_vendor_2.type.light_rail"
        };
    }

    private int[] getCategoryColors() {
        if (this.vendorMode == BlockTicketVendor.VendorMode.AIR_FERRY) {
            return new int[]{0xFF0284C7, 0xFF0D9488};
        }
        if (this.vendorMode == BlockTicketVendor.VendorMode.CABLE_CAR) {
            return new int[]{0xFF16A34A, 0xFF2563EB, 0xFFD97706};
        }
        return new int[]{0xFF2563EB, 0xFFD97706, 0xFF16A34A};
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

        int lx = x + LIST_X;
        int ly = y + LIST_Y;

        if (this.currentStep == Step.CATEGORY) {
            String[] keys = getCategoryKeys();
            int[] colors = getCategoryColors();
            for (int i = 0; i < keys.length; i++) {
                int ry = ly + i * 20;
                boolean hover = mouseX >= lx && mouseX < lx + TAB_W && mouseY >= ry && mouseY < ry + TAB_H;
                RenderSystem.setShaderTexture(0, hover ? STATION_TAB_HOVER_ID : STATION_TAB_TEXTURE_ID);
                blit(matrices, lx, ry, 0, 0, TAB_W, TAB_H, TAB_W, TAB_H);
                fill(matrices, lx + 2, ry + 2, lx + 6, ry + TAB_H - 2, colors[i]);
                String label = MALocalizationUtil.translatableText(keys[i]).getString();
                drawScaledClipped(matrices, label, lx + 10, ry + 4, TAB_W - 14, 0.9f, 0x3F3F3F, false);
            }
        } else if (this.currentStep == Step.ROUTES) {
            int end = Math.min(this.mergedRoutes.size(), this.scrollOffset + VISIBLE_ROWS);
            for (int i = this.scrollOffset; i < end; i++) {
                MergedRoute mr = this.mergedRoutes.get(i);
                int ry = ly + (i - this.scrollOffset) * TAB_H;
                boolean hover = mouseX >= lx && mouseX < lx + TAB_W && mouseY >= ry && mouseY < ry + TAB_H;
                RenderSystem.setShaderTexture(0, hover ? STATION_TAB_HOVER_ID : STATION_TAB_TEXTURE_ID);
                blit(matrices, lx, ry, 0, 0, TAB_W, TAB_H, TAB_W, TAB_H);
                fill(matrices, lx + 2, ry + 2, lx + 6, ry + TAB_H - 2, 0xFF000000 | (mr.color & 0xFFFFFF));
                drawScaledClipped(matrices, mr.displayName, lx + 10, ry + 4, TAB_W - 14, 0.9f, 0x3F3F3F, false);
            }
        } else if (this.currentStep == Step.STATIONS) {
            int end = Math.min(this.stationOptions.size(), this.scrollOffset + VISIBLE_ROWS);
            for (int i = this.scrollOffset; i < end; i++) {
                StationOption opt = this.stationOptions.get(i);
                int ry = ly + (i - this.scrollOffset) * TAB_H;
                boolean selected = this.selectedStation == opt;
                boolean hover = mouseX >= lx && mouseX < lx + TAB_W && mouseY >= ry && mouseY < ry + TAB_H;
                RenderSystem.setShaderTexture(0, (hover || selected) ? STATION_TAB_HOVER_ID : STATION_TAB_TEXTURE_ID);
                blit(matrices, lx, ry, 0, 0, TAB_W, TAB_H, TAB_W, TAB_H);
                String fareStr = this.currencySymbol + opt.fare;
                int fw = (int) (this.font.width(fareStr) * 0.9f);
                drawScaledClipped(matrices, opt.displayName, lx + 5, ry + 4, TAB_W - fw - 14, 0.9f, selected ? 0x1D4ED8 : 0x3F3F3F, false);
                drawScaledClipped(matrices, fareStr, lx + TAB_W - fw - 5, ry + 4, fw + 4, 0.9f, 0x0F766E, false);
            }
        }

        if (this.selectedStation != null) {
            int cx = x + CONFIRM_X;
            int cy = y + CONFIRM_Y;
            boolean confirmHover = mouseX >= cx && mouseX < cx + BTN_W && mouseY >= cy && mouseY < cy + BTN_H;
            RenderSystem.setShaderTexture(0, confirmHover ? VALUE_BTN_HOVER_ID : VALUE_BTN_TEXTURE_ID);
            blit(matrices, cx, cy, 0, 0, BTN_W, BTN_H, BTN_W, BTN_H);
        }

        int bx = x + BACK_X;
        int by = y + BACK_Y;
        boolean backHover = mouseX >= bx && mouseX < bx + BTN_W && mouseY >= by && mouseY < by + BTN_H;
        RenderSystem.setShaderTexture(0, backHover ? VALUE_BTN_HOVER_ID : VALUE_BTN_TEXTURE_ID);
        blit(matrices, bx, by, 0, 0, BTN_W, BTN_H, BTN_W, BTN_H);

        RenderSystem.disableBlend();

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

        String sub;
        if (this.currentStep == Step.CATEGORY) {
            sub = MALocalizationUtil.translatableText("gui.metropolis.ticket_vendor_2.select_route_type").getString();
        } else if (this.currentStep == Step.ROUTES) {
            sub = MALocalizationUtil.translatableText("gui.metropolis.ticket_vendor_2.select_route").getString();
        } else {
            sub = this.selectedMergedRoute != null ? this.selectedMergedRoute.displayName : "";
        }
        drawScaledClipped(matrices, sub, x + LIST_X, y + 36, TAB_W, 0.9f, 0x3F3F3F, false);

        if (this.currentStep == Step.ROUTES && this.mergedRoutes.isEmpty()) {
            drawScaledClipped(matrices, MALocalizationUtil.translatableText("gui.metropolis.ticket_vendor_2.no_routes").getString(), lx + 4, ly + 6, TAB_W - 8, 0.85f, 0xFFFFFF, true);
        } else if (this.currentStep == Step.STATIONS && this.stationOptions.isEmpty()) {
            drawScaledClipped(matrices, MALocalizationUtil.translatableText("gui.metropolis.ticket_vendor_2.no_stations").getString(), lx + 4, ly + 6, TAB_W - 8, 0.85f, 0xFFFFFF, true);
        }

        int rx = x + RIGHT_BOX_X + 3;
        int rw = RIGHT_BOX_W - 6;
        if (this.selectedStation == null) {
            matrices.pushPose();
            float s = 0.78f;
            matrices.scale(s, s, 1f);
            this.font.drawWordWrap(matrices, MALocalizationUtil.translatableText("gui.metropolis.ticket_vendor_2.select_station_hint"), (int) (rx / s), (int) ((y + 58) / s), (int) (rw / s), 0xFFFFFF);
            matrices.popPose();
        } else {
            drawScaledClipped(matrices, this.selectedStation.displayName, rx, y + 54, rw, 0.82f, 0xFFFFFF, true);

            matrices.pushPose();
            float s = 0.76f;
            matrices.scale(s, s, 1f);
            Component prompt = Component.literal(this.currencySymbol + this.selectedStation.fare);
            this.font.drawWordWrap(matrices, prompt, (int) (rx / s), (int) ((y + 66) / s), (int) (rw / s), 0xFFE066);
            matrices.popPose();

            if (!this.selectedStation.gateHint.isEmpty()) {
                drawScaledClipped(matrices, this.selectedStation.gateHint, rx, y + 82, rw, 0.68f, 0x93C5FD, true);
            }

            Minecraft mc = Minecraft.getInstance();
            boolean hasCard = MtrFareUtil.hasSmartCard(mc.player);
            boolean effectiveEmerald = !hasCard || this.payWithEmerald;
            int mtrBal = MtrFareUtil.getPlayerMtrBalance(mc.level, mc.player);
            int emBal = mc.player != null ? MtrFareUtil.countEmeralds(mc.player) : 0;
            drawScaledClipped(matrices, "MTR:" + this.currencySymbol + mtrBal, rx, y + 98, rw, 0.70f, hasCard ? 0xE2E8F0 : 0x94A3B8, true);
            drawScaledClipped(matrices, MALocalizationUtil.translatableText("gui.metropolis.ticket_vendor_2.em_bal", emBal).getString(), rx, y + 109, rw, 0.70f, 0x86EFAC, true);

            int px = x + CONFIRM_X;
            int py = y + PAY_TOGGLE_Y;
            boolean pHov = hasCard && mouseX >= px && mouseX < px + BTN_W && mouseY >= py && mouseY < py + PAY_TOGGLE_H;
            boolean canAfford = effectiveEmerald ? (emBal >= this.selectedStation.fare) : (mtrBal >= this.selectedStation.fare);
            int pillBg = !canAfford ? 0xFF991B1B
                    : (!hasCard ? 0xFF475569
                    : (effectiveEmerald ? (pHov ? 0xFF15803D : 0xFF166534) : (pHov ? 0xFF1D4ED8 : 0xFF1E40AF)));
            fill(matrices, px, py, px + BTN_W, py + PAY_TOGGLE_H, pillBg);
            String payKey = !hasCard ? "gui.metropolis.pay.emerald_no_card"
                    : (effectiveEmerald ? "gui.metropolis.pay.emerald" : "gui.metropolis.pay.mtr");
            drawScaledClipped(matrices, MALocalizationUtil.translatableText(payKey).getString(), px + 3, py + 3, BTN_W - 6, 0.70f, 0xFFFFFF, true);

            Component confirmText = MALocalizationUtil.translatableText("gui.metropolis.common.confirm");
            this.font.draw(matrices, confirmText, x + CONFIRM_X + (BTN_W - this.font.width(confirmText)) / 2f, y + CONFIRM_Y + 4, 0x3F3F3F);

            if (this.paymentFailed) {
                Component failText = MALocalizationUtil.translatableText("gui.metropolis.common.payment_failed");
                float fs = 0.8f;
                float fw = this.font.width(failText) * fs;
                matrices.pushPose();
                matrices.scale(fs, fs, 1f);
                this.font.drawShadow(matrices, failText, (x + CONFIRM_X + (BTN_W - fw) / 2f) / fs, (y + CONFIRM_Y + BTN_H + 3) / fs, 0xFF5555);
                matrices.popPose();
            }
        }

        Component backText = MALocalizationUtil.translatableText("gui.metropolis.common.back");
        this.font.draw(matrices, backText, bx + (BTN_W - this.font.width(backText)) / 2f, by + 4, 0x3F3F3F);

        super.render(matrices, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) {
            return super.mouseClicked(mouseX, mouseY, button);
        }

        int x = (this.width - BG_TEXTURE_WIDTH) / 2;
        int y = (this.height - BG_TEXTURE_HEIGHT) / 2;

        int bx = x + BACK_X;
        int by = y + BACK_Y;
        if (mouseX >= bx && mouseX < bx + BTN_W && mouseY >= by && mouseY < by + BTN_H) {
            playClickSound();
            goBack();
            return true;
        }

        int lx = x + LIST_X;
        int ly = y + LIST_Y;

        if (this.currentStep == Step.CATEGORY) {
            String[] keys = getCategoryKeys();
            for (int i = 0; i < keys.length; i++) {
                int ry = ly + i * 20;
                if (mouseX >= lx && mouseX < lx + TAB_W && mouseY >= ry && mouseY < ry + TAB_H) {
                    playClickSound();
                    if (this.vendorMode == BlockTicketVendor.VendorMode.AIR_FERRY) {
                        if (i == 0) {
                            loadMergedRoutesByTransport(TransportMode.AIRPLANE, 1);
                        } else {
                            loadMergedRoutesByTransport(TransportMode.BOAT, 2);
                        }
                    } else if (this.vendorMode == BlockTicketVendor.VendorMode.CABLE_CAR) {
                        if (i == 0) {
                            loadMergedRoutesByTransport(TransportMode.CABLE_CAR, 3);
                        } else if (i == 1) {
                            loadMergedRoutesByTransport(TransportMode.CABLE_CAR, 4);
                        } else {
                            this.activeTicketKind = 5;
                            String label = MALocalizationUtil.translatableText("gui.metropolis.ticket_vendor_cable_car.type.day_pass").getString();
                            int dayFare = Math.max(10, MtrFareUtil.DEFAULT_BASE_FARE * 5);
                            this.selectedStation = new StationOption(this.currentStation, label, dayFare, "");
                            this.paymentFailed = false;
                        }
                    } else {
                        RouteType[] types = {RouteType.NORMAL, RouteType.HIGH_SPEED, RouteType.LIGHT_RAIL};
                        loadMergedRoutesRail(types[i]);
                    }
                    return true;
                }
            }
        } else if (this.currentStep == Step.ROUTES) {
            int end = Math.min(this.mergedRoutes.size(), this.scrollOffset + VISIBLE_ROWS);
            for (int i = this.scrollOffset; i < end; i++) {
                int ry = ly + (i - this.scrollOffset) * TAB_H;
                if (mouseX >= lx && mouseX < lx + TAB_W && mouseY >= ry && mouseY < ry + TAB_H) {
                    playClickSound();
                    loadStationsForRoute(this.mergedRoutes.get(i));
                    return true;
                }
            }
        } else if (this.currentStep == Step.STATIONS) {
            int end = Math.min(this.stationOptions.size(), this.scrollOffset + VISIBLE_ROWS);
            for (int i = this.scrollOffset; i < end; i++) {
                int ry = ly + (i - this.scrollOffset) * TAB_H;
                if (mouseX >= lx && mouseX < lx + TAB_W && mouseY >= ry && mouseY < ry + TAB_H) {
                    playClickSound();
                    this.selectedStation = this.stationOptions.get(i);
                    this.paymentFailed = false;
                    return true;
                }
            }
        }

        if (this.selectedStation != null) {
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
                long destId = this.selectedStation.station != null ? this.selectedStation.station.id : 0L;
                if (this.activeTicketKind == 0) {
                    MetroClientNetwork.confirmBuySingleTicket(
                            this.pos,
                            destId,
                            this.selectedStation.displayName,
                            this.selectedStation.fare,
                            useEmerald
                    );
                } else {
                    MetroClientNetwork.confirmBuySpecialTicket(
                            this.pos,
                            this.activeTicketKind,
                            destId,
                            this.selectedStation.displayName,
                            this.selectedStation.fare,
                            this.selectedStation.gateHint,
                            useEmerald
                    );
                }
                return true;
            }
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        int maxScroll = Math.max(0, getListSize() - VISIBLE_ROWS);
        if (maxScroll > 0) {
            this.scrollOffset = Math.max(0, Math.min(maxScroll, this.scrollOffset - (int) Math.signum(delta)));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    private void goBack() {
        this.paymentFailed = false;
        if (this.currentStep == Step.STATIONS) {
            this.currentStep = Step.ROUTES;
            this.selectedStation = null;
            this.scrollOffset = 0;
        } else if (this.currentStep == Step.ROUTES) {
            this.currentStep = Step.CATEGORY;
            this.selectedStation = null;
            this.scrollOffset = 0;
        } else if (this.minecraft != null) {
            this.minecraft.setScreen(this.parentScreen);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        goBack();
    }

    private void playClickSound() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }
}