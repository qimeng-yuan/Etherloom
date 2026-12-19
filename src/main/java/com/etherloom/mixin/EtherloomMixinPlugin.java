package com.etherloom.mixin;

import net.minecraftforge.fml.loading.FMLLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Guards optional mod-compatibility mixins so Etherloom loads cleanly with zero errors
 * when optional mods such as Create are not installed.
 */
public final class EtherloomMixinPlugin implements IMixinConfigPlugin {

    private static final String CREATE_MIXIN_PREFIX = "com.etherloom.mixin.compat.create.";
    private boolean createLoaded;

    @Override
    public void onLoad(String mixinPackage) {
        this.createLoaded = FMLLoader.getLoadingModList().getModFileById("create") != null;
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.startsWith(CREATE_MIXIN_PREFIX)) {
            return this.createLoaded;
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
