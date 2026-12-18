package com.concerrox.modpackcore.mixin;

import java.util.List;
import java.util.Set;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Skips mixins that target optional mods when those mods are not installed.
 */
public final class ModpackCoreMixinPlugin implements IMixinConfigPlugin {
    private static final String XAERO_WORLD_MAP_MOD_ID = "xaeroworldmap";
    private static final String XAERO_WORLD_MAP_MIXIN = "GuiMapMixin";
    private static final String XAERO_MAP_HIGHLIGHTS_MIXIN = "XaeroMapHighlightsMixin";

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.endsWith(XAERO_WORLD_MAP_MIXIN)
            || mixinClassName.endsWith(XAERO_MAP_HIGHLIGHTS_MIXIN)) {
            return isModLoaded(XAERO_WORLD_MAP_MOD_ID);
        }
        return true;
    }

    private static boolean isModLoaded(String modId) {
        LoadingModList mods = FMLLoader.getLoadingModList();
        if (mods == null) {
            return false;
        }
        return mods.getModFiles().stream()
            .flatMap(file -> file.getMods().stream())
            .anyMatch(mod -> modId.equals(mod.getModId()));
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
