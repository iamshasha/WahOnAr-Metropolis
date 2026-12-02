package team.dovecotmc.metropolis.mixins;

import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Picks the train mixins for whichever MTR is installed. EMTR scans Metropolis platforms itself, so the scanDoors
 * replacement is only applied on the original MTR 3, where it is the only thing that makes those platforms open doors.
 */
public class MetropolisMixinPlugin implements IMixinConfigPlugin {
    private static final String MIXIN_TRAIN = "team.dovecotmc.metropolis.mixins.MixinTrain";

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (MIXIN_TRAIN.equals(mixinClassName)) {
            return !FabricLoader.getInstance().isModLoaded("emtr");
        }
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
