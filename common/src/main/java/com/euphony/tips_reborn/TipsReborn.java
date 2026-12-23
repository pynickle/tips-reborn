package com.euphony.tips_reborn;

import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class TipsReborn {
    public static final String MOD_ID = "tips_reborn";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private TipsReborn() {
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }
}
