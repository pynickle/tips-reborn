package com.euphony.tips_reborn.fabric.platform;

import com.euphony.tips_reborn.model.ConditionContext;
import com.euphony.tips_reborn.platform.TipsRebornPlatform;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;

public final class FabricPlatformHelper implements TipsRebornPlatform {
    private volatile Set<String> cachedModIds;

    @Override
    public Path getConfigDirectory() {
        return FabricLoader.getInstance().getConfigDir();
    }

    @Override
    public boolean isModLoaded(String modId) {
        return FabricLoader.getInstance().isModLoaded(modId);
    }

    @Override
    public Set<String> getLoadedModIds() {
        Set<String> ids = this.cachedModIds;
        if (ids == null) {
            List<String> loaded = FabricLoader.getInstance().getAllMods().stream()
                    .map(mod -> mod.getMetadata().getId())
                    .toList();
            ids = ConditionContext.freezeClean(loaded);
            this.cachedModIds = ids;
        }
        return ids;
    }
}
