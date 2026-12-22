package com.euphony.tips_reborn.platform;

import java.util.ServiceLoader;

public final class PlatformServices {
    private static final TipsRebornPlatform PLATFORM = ServiceLoader.load(TipsRebornPlatform.class)
            .findFirst()
            .orElseThrow(() -> new IllegalStateException("No Tips Reborn platform service found"));

    private PlatformServices() {
    }

    public static TipsRebornPlatform getPlatform() {
        return PLATFORM;
    }
}
