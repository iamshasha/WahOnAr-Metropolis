package team.dovecotmc.metropolis.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.model.ModelLoadingRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.screenhandler.v1.ScreenRegistry;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import team.dovecotmc.metropolis.Metropolis;
import team.dovecotmc.metropolis.block.BlockTrainStopSign;
import team.dovecotmc.metropolis.block.MetroBlocks;
import team.dovecotmc.metropolis.client.gui.train_stop_sign.TrainStopSignScreen;
import team.dovecotmc.metropolis.block.entity.MetroBlockEntities;
import team.dovecotmc.metropolis.client.block.entity.*;
import team.dovecotmc.metropolis.client.block.model.provider.MetroModelProvicer;
import team.dovecotmc.metropolis.client.config.MetroClientConfig;
import team.dovecotmc.metropolis.client.entity.EntitySittableRenderer;
import team.dovecotmc.metropolis.client.gui.CardChargeScreen;
import team.dovecotmc.metropolis.client.gui.MetroBlockPlaceHud;
import team.dovecotmc.metropolis.client.network.MetroClientNetwork;
import team.dovecotmc.metropolis.menu.MetroMenus;
import team.dovecotmc.metropolis.entity.MetroEntities;
import team.dovecotmc.metropolis.util.MtrFareUtil;

/**
 * @author Arrokoth
 * @project Metropolis
 * @copyright Copyright © 2023 Arrokoth All Rights Reserved.
 */
@SuppressWarnings("deprecation")
public class MetropolisClient implements ClientModInitializer {
    public static final MetroBlockPlaceHud BLOCK_PLACE_HUD = new MetroBlockPlaceHud();
    public static MetroClientConfig config = MetroClientConfig.load();

    @Override
    public void onInitializeClient() {
        if (FabricLoader.getInstance().isModLoaded("mtrsteamloco")) {
            Metropolis.LOGGER.info("MTR-NTE detected!");
        }
        if (FabricLoader.getInstance().isModLoaded("modmenu")) {
            Metropolis.LOGGER.info("Mod menu detected!");
        }

        MetroClientNetwork.registerAll();
        MtrFareUtil.clientBalanceSupplier = () -> {
            Minecraft mc = Minecraft.getInstance();
            return MtrFareUtil.getPlayerMtrBalance(mc.level, mc.player);
        };
        ScreenRegistry.register(MetroMenus.CARD_CHARGE_MENU, CardChargeScreen::new);

        BlockRenderLayerMap.INSTANCE.putBlock(MetroBlocks.BLOCK_TICKET_VENDOR_EM10, RenderType.cutout());
        BlockRenderLayerMap.INSTANCE.putBlock(MetroBlocks.BLOCK_TICKET_VENDOR_EV23, RenderType.cutout());
        BlockRenderLayerMap.INSTANCE.putBlock(MetroBlocks.BLOCK_FARE_ADJ_EV23_YELLOW, RenderType.cutout());
        BlockRenderLayerMap.INSTANCE.putBlock(MetroBlocks.BLOCK_TICKET_VENDOR_AIR_FERRY, RenderType.cutout());
        BlockRenderLayerMap.INSTANCE.putBlock(MetroBlocks.BLOCK_TICKET_VENDOR_CABLE_CAR, RenderType.cutout());
        BlockRenderLayerMap.INSTANCE.putBlock(MetroBlocks.BLOCK_TICKET_VENDOR_PANEL, RenderType.cutout());
        BlockRenderLayerMap.INSTANCE.putBlock(MetroBlocks.BLOCK_TICKET_VENDOR_TOP, RenderType.cutout());
        BlockRenderLayerMap.INSTANCE.putBlock(MetroBlocks.BLOCK_SECURITY_INSPECTION_MACHINE, RenderType.cutout());
        BlockRenderLayerMap.INSTANCE.putBlock(MetroBlocks.BLOCK_TRAIN_STOP_SIGN, RenderType.cutout());
        BlockRenderLayerMap.INSTANCE.putBlock(MetroBlocks.BLOCK_TRACKSIDE_SIGN_PILLAR, RenderType.cutout());
        BlockRenderLayerMap.INSTANCE.putBlock(MetroBlocks.BLOCK_BLIND_PATH, RenderType.cutout());
        BlockRenderLayerMap.INSTANCE.putBlock(MetroBlocks.BLOCK_PLATFORM_DOOR_CONTROLLER_PILLAR, RenderType.cutout());
        MetroBlocks.BLOCK_PLATFORM_DOOR_HALF_HEIGHT_MAP.values().forEach(b -> BlockRenderLayerMap.INSTANCE.putBlock(b, RenderType.cutout()));
        MetroBlocks.BLOCK_PLATFORM_DOOR_HALF_HEIGHT_GLASS_MAP.values().forEach(b -> BlockRenderLayerMap.INSTANCE.putBlock(b, RenderType.translucent()));
        MetroBlocks.BLOCK_PLATFORM_FENCE_HALF_HEIGHT_MAP.values().forEach(b -> BlockRenderLayerMap.INSTANCE.putBlock(b, RenderType.translucent()));
        BlockTrainStopSign.clientScreenOpener = (index, pos) -> Minecraft.getInstance().setScreen(new TrainStopSignScreen(index, pos));

        ModelLoadingRegistry.INSTANCE.registerResourceProvider(rm -> new MetroModelProvicer());

        BlockEntityRendererRegistry.register(MetroBlockEntities.BUMPER_BLOCK_ENTITY, ctx -> new BumperBlockEntityRenderer());
        BlockEntityRendererRegistry.register(MetroBlockEntities.CAMERA_BLOCK_ENTITY, ctx -> new CameraBlockEntityRenderer());
        BlockEntityRendererRegistry.register(MetroBlockEntities.TURNSTILE_BLOCK_ENTITY, ctx -> new TurnstileBlockEntityRenderer());
        BlockEntityRendererRegistry.register(MetroBlockEntities.FARE_ADJ_BLOCK_ENTITY, ctx -> new FareAdjBlockEntityRenderer());
        BlockEntityRendererRegistry.register(MetroBlockEntities.TICKET_VENDOR_BLOCK_ENTITY, ctx -> new TicketVendorBlockEntityRenderer());
        BlockEntityRendererRegistry.register(MetroBlockEntities.ITV_MONITOR_BLOCK_ENTITY, ctx -> new ITVMonitorBlockEntityRenderer());
        BlockEntityRendererRegistry.register(MetroBlockEntities.SECURITY_INSPECTION_MACHINE_BLOCK_ENTITY, ctx -> new SecurityInspectionMachineBlockEntityRenderer());
        BlockEntityRendererRegistry.register(MetroBlockEntities.PSD_SMALL_DOOR, ctx -> new BlockEntityRendererPSDSmallDoorSemiAuto());
        BlockEntityRendererRegistry.register(MetroBlockEntities.PLATFORM_DOOR_BLOCK_ENTITY, ctx -> new PlatformDoorBlockEntityRenderer());

        EntityRendererRegistry.register(MetroEntities.SITTABLE, EntitySittableRenderer::new);

        HudRenderCallback.EVENT.register(BLOCK_PLACE_HUD::render);
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new ResourceReloadListener());
    }

    private static class ResourceReloadListener implements SimpleSynchronousResourceReloadListener {
        @Override
        public ResourceLocation getFabricId() {
            return new ResourceLocation(Metropolis.MOD_ID, "metropolis_custom_resources");
        }

        @Override
        public void onResourceManagerReload(ResourceManager manager) {
            Metropolis.LOGGER.info("Reloading!");
            MetropolisClient.config = MetroClientConfig.load();
        }
    }
}
