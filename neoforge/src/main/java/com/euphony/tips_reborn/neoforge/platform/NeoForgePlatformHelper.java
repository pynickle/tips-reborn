package com.euphony.tips_reborn.neoforge.platform;

import com.euphony.tips_reborn.model.ConditionContext;
import com.euphony.tips_reborn.platform.TipsRebornPlatform;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforgespi.language.IModInfo;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;

public final class NeoForgePlatformHelper implements TipsRebornPlatform {
    private volatile Set<String> cachedModIds;

    @Override
    public Path getConfigDirectory() {
        return FMLPaths.CONFIGDIR.get();
    }

    @Override
    public boolean isModLoaded(String modId) {
        return ModList.get().isLoaded(modId);
    }

    @Override
    public Set<String> getLoadedModIds() {
        Set<String> ids = this.cachedModIds;
        if (ids == null) {
            List<String> loaded = ModList.get().getMods().stream()
                    .map(IModInfo::getModId)
                    .toList();
            ids = ConditionContext.freezeClean(loaded);
            this.cachedModIds = ids;
        }
        return ids;
    }
}
