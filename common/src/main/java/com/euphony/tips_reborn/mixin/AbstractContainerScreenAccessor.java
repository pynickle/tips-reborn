package com.euphony.tips_reborn.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {
    @Accessor("leftPos")
    int tips_reborn$getLeftPos();

    @Accessor("topPos")
    int tips_reborn$getTopPos();

    @Accessor("imageWidth")
    int tips_reborn$getImageWidth();

    @Accessor("imageHeight")
    int tips_reborn$getImageHeight();
}
