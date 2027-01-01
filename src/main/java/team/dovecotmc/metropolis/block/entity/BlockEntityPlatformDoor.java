package team.dovecotmc.metropolis.block.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

public class BlockEntityPlatformDoor extends BlockEntity {
    public static final int ANIMATION_TIME = 20;
    private BlockPos controllerPos = null;
    private long lastToggleTime = 0L;

    public BlockEntityPlatformDoor(BlockPos pos, BlockState state) {
        super(MetroBlockEntities.PLATFORM_DOOR_BLOCK_ENTITY, pos, state);
    }

    public float getOpenValue(Level level, float tickDelta) {
        if (controllerPos == null || level == null) {
            return 1.0f;
        }
        return Mth.clamp(((float) (level.getGameTime() - lastToggleTime) + tickDelta) / (float) ANIMATION_TIME, 0.0f, 1.0f);
    }

    public void setBindingBlock(BlockPos pos) {
        this.controllerPos = pos;
    }

    public void setLastToggleTime(long time) {
        this.lastToggleTime = time;
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("controller_pos", 4)) {
            this.controllerPos = BlockPos.of(tag.getLong("controller_pos"));
        }
        this.lastToggleTime = tag.getLong("last_toggle_time");
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (this.controllerPos != null) {
            tag.putLong("controller_pos", this.controllerPos.asLong());
        }
        tag.putLong("last_toggle_time", this.lastToggleTime);
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }
}
