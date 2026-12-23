package com.euphony.tips_reborn.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.ClickEvent;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.net.URI;

@Mixin(Screen.class)
public interface ScreenInvoker {
    @Invoker("defaultHandleGameClickEvent")
    static void tips_reborn$defaultHandleGameClickEvent(ClickEvent event, Minecraft minecraft, @Nullable Screen activeScreen) {
        throw new AssertionError();
    }

    @Invoker("defaultHandleClickEvent")
    static void tips_reborn$defaultHandleClickEvent(ClickEvent event, Minecraft minecraft, @Nullable Screen activeScreen) {
        throw new AssertionError();
    }

    @Invoker("clickUrlAction")
    static boolean tips_reborn$clickUrlAction(Minecraft minecraft, @Nullable Screen screen, URI uri) {
        throw new AssertionError();
    }
}
