package com.euphony.tips_reborn.fabric;

import com.euphony.tips_reborn.TipsReborn;
import com.euphony.tips_reborn.client.TipManager;
import com.euphony.tips_reborn.client.TipsRebornClient;
import com.euphony.tips_reborn.client.keymapping.TipsKeyMappings;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

public final class TipsRebornFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        TipsRebornClient.init();

        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(
                TipsReborn.id("tips"),
                (ResourceManagerReloadListener) TipManager.INSTANCE::reload
        );

        TipsKeyMappings.ALL.forEach(KeyMappingHelper::registerKeyMapping);

        ClientTickEvents.END_CLIENT_TICK.register(TipsRebornClient::onClientTick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> TipsRebornClient.onDisconnect());
    }
}
