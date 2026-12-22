package com.euphony.tips_reborn.mixin;

import com.euphony.tips_reborn.client.TipRenderer;
import com.euphony.tips_reborn.client.keymapping.TipsKeyMappings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    private double xpos;

    @Shadow
    private double ypos;

    @Inject(method = "onPress", at = @At("HEAD"), cancellable = true)
    private void tips_reborn$onMousePress(
            long windowPointer,
            int button,
            int action,
            int modifiers,
            CallbackInfo ci
    ) {
        if (action != 1) {
            return;
        }
        if (windowPointer != this.minecraft.getWindow().getWindow()) {
            return;
        }
        if (this.minecraft.getOverlay() != null || this.minecraft.screen == null) {
            return;
        }
        boolean macCtrlLeftClick = Minecraft.ON_OSX
                && button == 0
                && ((modifiers & 2) == 2 || Screen.hasControlDown());
        int effectiveButton = macCtrlLeftClick ? 1 : button;

        if (effectiveButton == 0) {
            double mouseX = this.xpos * this.minecraft.getWindow().getGuiScaledWidth()
                    / (double) this.minecraft.getWindow().getScreenWidth();
            double mouseY = this.ypos * this.minecraft.getWindow().getGuiScaledHeight()
                    / (double) this.minecraft.getWindow().getScreenHeight();
            if (TipRenderer.INSTANCE.mouseClicked(this.minecraft.screen, mouseX, mouseY, effectiveButton)) {
                ci.cancel();
                return;
            }
        }

        if (TipsKeyMappings.handleScreenMousePress(this.minecraft, this.minecraft.screen, effectiveButton)) {
            ci.cancel();
        }
    }
}
