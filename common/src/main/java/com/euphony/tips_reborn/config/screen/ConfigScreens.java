package com.euphony.tips_reborn.config.screen;

import com.euphony.tips_reborn.platform.Platform;
import net.minecraft.client.gui.screens.Screen;

/**
 * Factory for opening the Tips Reborn configuration screen without referencing YACL classes directly,
 * allowing the mod to run with zero required runtime dependencies.
 */
public final class ConfigScreens {
    private static final String YACL_MOD_ID = "yet_another_config_lib_v3";

    private ConfigScreens() {
    }

    public static Screen open(Screen parent) {
        if (Platform.isModLoaded(YACL_MOD_ID)) {
            return YaclConfigScreen.create(parent);
        }
        return new MissingYaclScreen(parent);
    }
}
