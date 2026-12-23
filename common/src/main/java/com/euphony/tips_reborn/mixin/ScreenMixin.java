package com.euphony.tips_reborn.mixin;

import com.euphony.tips_reborn.client.TipRenderer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Screen.class)
public abstract class ScreenMixin {
    @Inject(
            method = "extractRenderStateWithTooltipAndSubtitles",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;extractDeferredElements()V"
            )
    )
    private void tips_reborn$onExtractRenderState(
            GuiGraphicsExtractor graphics,
            CallbackInfo ci
    ) {
        TipRenderer.INSTANCE.render(graphics, (Screen) (Object) this, graphics.mouseX(), graphics.mouseY());
    }
}
