package com.euphony.tips_reborn.mixin;

import com.euphony.tips_reborn.client.TipRenderer;
import com.euphony.tips_reborn.client.keymapping.TipsKeyMappings;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.InputQuirks;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import org.lwjgl.glfw.GLFW;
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

    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void tips_reborn$onButton(
            long handle,
            MouseButtonInfo rawButtonInfo,
            int action,
            CallbackInfo ci
    ) {
        if (action != GLFW.GLFW_PRESS) {
            return;
        }
        Window window = this.minecraft.getWindow();
        if (handle != window.handle()) {
            return;
        }
        if (this.minecraft.getOverlay() != null || this.minecraft.screen == null) {
            return;
        }
        boolean macCtrlLeftClick = InputQuirks.SIMULATE_RIGHT_CLICK_WITH_LONG_LEFT_CLICK
                && rawButtonInfo.button() == 0
                && (rawButtonInfo.modifiers() & GLFW.GLFW_MOD_CONTROL) != 0;
        MouseButtonInfo effectiveButtonInfo = macCtrlLeftClick
                ? new MouseButtonInfo(1, rawButtonInfo.modifiers())
                : rawButtonInfo;

        double mouseX = MouseHandler.getScaledXPos(window, this.xpos);
        double mouseY = MouseHandler.getScaledYPos(window, this.ypos);
        MouseButtonEvent event = new MouseButtonEvent(mouseX, mouseY, effectiveButtonInfo);

        if (effectiveButtonInfo.button() == 0
                && TipRenderer.INSTANCE.mouseClicked(this.minecraft.screen, mouseX, mouseY, 0)) {
            ci.cancel();
            return;
        }

        if (TipsKeyMappings.handleScreenMousePress(this.minecraft, this.minecraft.screen, event)) {
            ci.cancel();
        }
    }
}
