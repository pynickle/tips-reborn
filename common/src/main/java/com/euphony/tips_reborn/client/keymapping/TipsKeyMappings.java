package com.euphony.tips_reborn.client.keymapping;

import com.euphony.tips_reborn.client.TipRenderer;
import com.euphony.tips_reborn.client.screen.TipBrowserScreen;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;

import java.util.List;

/**
 * Client keybindings for browsing and manually cycling tips.
 * All defaults are unbound ({@link InputConstants#UNKNOWN}) to avoid conflicts.
 */
public final class TipsKeyMappings {
    public static final String CATEGORY = "key.categories.tips_reborn";

    public static final KeyMapping OPEN_BROWSER = new KeyMapping(
            "key.tips_reborn.open_browser",
            InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(),
            CATEGORY
    );

    public static final KeyMapping NEXT_TIP = new KeyMapping(
            "key.tips_reborn.next_tip",
            InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(),
            CATEGORY
    );

    public static final KeyMapping PREVIOUS_TIP = new KeyMapping(
            "key.tips_reborn.previous_tip",
            InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(),
            CATEGORY
    );

    public static final List<KeyMapping> ALL = List.of(OPEN_BROWSER, NEXT_TIP, PREVIOUS_TIP);

    private TipsKeyMappings() {
    }

    public static void handleClientTick(Minecraft minecraft) {
        if (minecraft == null) {
            return;
        }
        while (OPEN_BROWSER.consumeClick()) {
            if (!(minecraft.screen instanceof TipBrowserScreen)) {
                minecraft.setScreen(new TipBrowserScreen(minecraft.screen));
            }
        }
        while (NEXT_TIP.consumeClick()) {
            TipRenderer.INSTANCE.nextTip();
        }
        while (PREVIOUS_TIP.consumeClick()) {
            TipRenderer.INSTANCE.previousTip();
        }
    }

    /**
     * Handles tip keybindings while a {@link Screen} is open (e.g. Pause, Death, Title screens),
     * skipping when typing in a text box or rebinding keys.
     */
    public static boolean handleScreenKeyPress(Minecraft minecraft, Screen screen, int keyCode, int scanCode) {
        if (minecraft == null || screen == null) {
            return false;
        }
        if (screen instanceof KeyBindsScreen) {
            return false;
        }
        if (screen.getFocused() instanceof EditBox editBox && editBox.canConsumeInput()) {
            return false;
        }

        if (!OPEN_BROWSER.isUnbound() && OPEN_BROWSER.matches(keyCode, scanCode)) {
            if (!(screen instanceof TipBrowserScreen)) {
                minecraft.setScreen(new TipBrowserScreen(screen));
                return true;
            }
            return false;
        }
        if (!NEXT_TIP.isUnbound() && NEXT_TIP.matches(keyCode, scanCode)) {
            return TipRenderer.INSTANCE.nextTip();
        }
        if (!PREVIOUS_TIP.isUnbound() && PREVIOUS_TIP.matches(keyCode, scanCode)) {
            return TipRenderer.INSTANCE.previousTip();
        }
        return false;
    }
}
