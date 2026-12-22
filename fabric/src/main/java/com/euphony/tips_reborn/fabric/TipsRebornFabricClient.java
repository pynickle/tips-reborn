package com.euphony.tips_reborn.fabric;

import com.euphony.tips_reborn.TipsReborn;
import com.euphony.tips_reborn.client.TipManager;
import com.euphony.tips_reborn.client.TipsRebornClient;
import com.euphony.tips_reborn.client.keymapping.TipsKeyMappings;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;

public final class TipsRebornFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        TipsRebornClient.init();

        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(
                new SimpleSynchronousResourceReloadListener() {
                    private static final ResourceLocation ID = TipsReborn.id("tips");

                    @Override
                    public ResourceLocation getFabricId() {
                        return ID;
                    }

                    @Override
                    public void onResourceManagerReload(ResourceManager resourceManager) {
                        TipManager.INSTANCE.reload(resourceManager);
                    }
                }
        );

        TipsKeyMappings.ALL.forEach(KeyBindingHelper::registerKeyBinding);

        ClientTickEvents.END_CLIENT_TICK.register(TipsRebornClient::onClientTick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> TipsRebornClient.onDisconnect());
    }
}
