package com.euphony.tips_reborn.platform;

import java.nio.file.Path;
import java.util.ServiceLoader;
import java.util.Set;

public final class Platform {
    private static final class Holder {
        static final TipsRebornPlatform INSTANCE = ServiceLoader.load(TipsRebornPlatform.class)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No Tips Reborn platform service found"));
    }

    private Platform() {
    }

    public static Path getConfigFolder() {
        return Holder.INSTANCE.getConfigDirectory();
    }

    public static boolean isModLoaded(String modId) {
        return Holder.INSTANCE.isModLoaded(modId);
    }

    public static Set<String> getModIds() {
        return Holder.INSTANCE.getLoadedModIds();
    }
}
