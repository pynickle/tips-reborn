package com.euphony.tips_reborn.mixin;

import com.euphony.tips_reborn.client.keymapping.TipsKeyMappings;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void tips_reborn$onKeyPress(
            long handle,
            int action,
            KeyEvent event,
            CallbackInfo ci
    ) {
        if (action != InputConstants.PRESS || handle != this.minecraft.getWindow().handle()) {
            return;
        }
        if (this.minecraft.gui.overlay() != null) {
            return;
        }
        Screen screen = this.minecraft.gui.screen();
        if (screen != null
                && TipsKeyMappings.handleScreenKeyPress(this.minecraft, screen, event)) {
            ci.cancel();
        }
    }
}
