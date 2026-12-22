package com.euphony.tips_reborn.platform;

import java.nio.file.Path;
import java.util.Set;

public interface TipsRebornPlatform {
    Path getConfigDirectory();

    boolean isModLoaded(String modId);

    Set<String> getLoadedModIds();

    String getModDisplayName(String modId);

    PlatformType getPlatformType();
}
