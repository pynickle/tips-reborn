package com.euphony.tips_reborn.neoforge;

import com.euphony.tips_reborn.TipsReborn;
import com.euphony.tips_reborn.client.TipManager;
import com.euphony.tips_reborn.client.TipsRebornClient;
import com.euphony.tips_reborn.client.keymapping.TipsKeyMappings;
import com.euphony.tips_reborn.config.screen.ConfigScreens;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = TipsReborn.MOD_ID, dist = Dist.CLIENT)
public final class TipsRebornNeoForgeClient {
    public TipsRebornNeoForgeClient(IEventBus modBus) {
        TipsRebornClient.init();

        ModLoadingContext.get().registerExtensionPoint(
                IConfigScreenFactory.class,
                () -> (client, parent) -> ConfigScreens.open(parent)
        );

        modBus.addListener((AddClientReloadListenersEvent event) ->
                event.addListener(TipsReborn.id("tips"), (ResourceManagerReloadListener) TipManager.INSTANCE::reload));

        modBus.addListener((RegisterKeyMappingsEvent event) ->
                TipsKeyMappings.ALL.forEach(event::register));

        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) ->
                TipsRebornClient.onClientTick(Minecraft.getInstance()));

        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) ->
                TipsRebornClient.onDisconnect());
    }
}
