package com.euphony.tips_reborn.mixin;

import com.euphony.tips_reborn.client.AdvancementCache;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.client.multiplayer.ClientAdvancements;
import net.minecraft.network.protocol.game.ClientboundUpdateAdvancementsPacket;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

@Mixin(ClientAdvancements.class)
public abstract class ClientAdvancementsMixin {
    @Shadow
    @Final
    private Map<AdvancementHolder, AdvancementProgress> progress;

    @Inject(method = "update", at = @At("RETURN"))
    private void tips_reborn$onUpdate(ClientboundUpdateAdvancementsPacket packet, CallbackInfo ci) {
        AdvancementCache.rebuildFrom(this.progress);
    }
}
