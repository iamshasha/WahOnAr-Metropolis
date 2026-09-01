package team.dovecotmc.metropolis.item;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import team.dovecotmc.metropolis.abstractinterface.util.MALocalizationUtil;
import team.dovecotmc.old.metropolis.block.entity.BlockEntityTurnstile;
import team.dovecotmc.metropolis.network.MetroServerNetwork;
import team.dovecotmc.metropolis.region.MetroRegionData;
import team.dovecotmc.metropolis.region.MetroRegions;

import java.util.List;

/**
 * Stamps a region onto a cross-border gate.
 *
 * <p>Right click a gate to write the region held on the tool onto that machine. Sneak and right
 * click the air to pick the region from a searchable list of every region the server knows.
 *
 * <p>Only the highest operator level may use it: the region on a gate decides which tag a player
 * leaves the gate wearing.
 *
 * @author AimedOrpheus
 * @project Metropolis
 */
public class ItemRegionTool extends Item {
    public static final String REGION = "metro_tool_region";

    public ItemRegionTool(Properties settings) {
        super(settings.stacksTo(1));
    }

    /** The region this tool will write, or an empty string when it has not been set yet. */
    public static String regionOf(ItemStack stack) {
        return stack.getOrCreateTag().getString(REGION);
    }

    public static void setRegion(ItemStack stack, String region) {
        stack.getOrCreateTag().putString(REGION, region);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level world = context.getLevel();
        Player player = context.getPlayer();
        if (world.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.SUCCESS;
        }
        if (!serverPlayer.hasPermissions(4)) {
            serverPlayer.displayClientMessage(MALocalizationUtil.translatableText(
                    "command.metropolis.region.no_permission").withStyle(ChatFormatting.RED), true);
            return InteractionResult.SUCCESS;
        }

        BlockPos pos = context.getClickedPos();
        if (!(world.getBlockEntity(pos) instanceof BlockEntityTurnstile turnstile)) {
            return InteractionResult.PASS;
        }

        String region = MetroRegions.normalise(regionOf(context.getItemInHand()));
        if (!region.isEmpty() && !MetroRegions.isValidRegion(region)) {
            serverPlayer.displayClientMessage(MALocalizationUtil.translatableText(
                    "info.metropolis.region_tool.bad_region").withStyle(ChatFormatting.RED), true);
            return InteractionResult.SUCCESS;
        }

        turnstile.region = region;
        turnstile.setChanged();
        serverPlayer.connection.send(turnstile.getUpdatePacket());

        serverPlayer.displayClientMessage(region.isEmpty()
                ? MALocalizationUtil.translatableText("info.metropolis.region_tool.cleared").withStyle(ChatFormatting.YELLOW)
                : MALocalizationUtil.translatableText("info.metropolis.region_tool.stamped",
                MetroRegions.regionName(region)).withStyle(ChatFormatting.GREEN), true);
        return InteractionResult.SUCCESS;
    }

    /** Sneak and right click opens the picker; a plain right click just reports the current region. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level world, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (world.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResultHolder.success(stack);
        }
        if (!serverPlayer.hasPermissions(4)) {
            serverPlayer.displayClientMessage(MALocalizationUtil.translatableText(
                    "command.metropolis.region.no_permission").withStyle(ChatFormatting.RED), true);
            return InteractionResultHolder.success(stack);
        }

        if (player.isShiftKeyDown()) {
            MetroServerNetwork.openRegionToolScreen(serverPlayer, regionOf(stack),
                    MetroRegionData.get(serverPlayer.server).knownRegions());
        } else {
            String region = regionOf(stack);
            serverPlayer.displayClientMessage(region.isEmpty()
                    ? MALocalizationUtil.translatableText("info.metropolis.region_tool.unset")
                    : MALocalizationUtil.translatableText("info.metropolis.region_tool.holding",
                    MetroRegions.regionName(region)), true);
        }
        return InteractionResultHolder.success(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level world, List<Component> tooltip, TooltipFlag context) {
        CompoundTag nbt = stack.getOrCreateTag();
        String region = nbt.getString(REGION);
        tooltip.add((region.isEmpty()
                ? MALocalizationUtil.translatableText("tooltip.metropolis.region_tool.unset")
                : MALocalizationUtil.translatableText("tooltip.metropolis.region_tool.region",
                MetroRegions.regionName(region))).withStyle(ChatFormatting.GRAY));
        tooltip.add(MALocalizationUtil.translatableText("tooltip.metropolis.region_tool.hint")
                .withStyle(ChatFormatting.DARK_GRAY));
        super.appendHoverText(stack, world, tooltip, context);
    }
}
