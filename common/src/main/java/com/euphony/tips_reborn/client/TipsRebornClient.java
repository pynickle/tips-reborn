package com.euphony.tips_reborn.client;

import com.euphony.tips_reborn.TipsReborn;
import com.euphony.tips_reborn.client.keymapping.TipsKeyMappings;
import com.euphony.tips_reborn.config.TipsRebornConfig;
import net.minecraft.client.Minecraft;

/**
 * Shared client initialization and lifecycle hooks invoked by Fabric and NeoForge entrypoints.
 */
public final class TipsRebornClient {
    private TipsRebornClient() {
    }

    public static void init() {
        TipsRebornConfig.load();
        ScreenLayoutSnapshotCache.INSTANCE.load();
        TipsReborn.LOGGER.debug("Tips Reborn client initialized");
    }

    public static void onClientTick(Minecraft minecraft) {
        PeriodicTipService.INSTANCE.tick(minecraft);
        TipsKeyMappings.handleClientTick(minecraft);
    }

    public static void onDisconnect() {
        AdvancementCache.clear();
        TipManager.INSTANCE.onDisconnect();
        ScreenLayoutSnapshotCache.INSTANCE.onWorldStateChanged();
        PeriodicTipService.INSTANCE.reset();
    }
}
