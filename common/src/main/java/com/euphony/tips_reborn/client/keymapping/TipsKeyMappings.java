package com.euphony.tips_reborn.client.keymapping;

import com.euphony.tips_reborn.TipsReborn;
import com.euphony.tips_reborn.client.TipRenderer;
import com.euphony.tips_reborn.client.screen.TipBrowserScreen;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.client.gui.screens.inventory.BookEditScreen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

import java.util.List;

/**
 * Client keybindings for browsing and manually cycling tips.
 * All defaults are unbound ({@link InputConstants#UNKNOWN}) to avoid conflicts.
 */
public final class TipsKeyMappings {
    public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(TipsReborn.id("tips_reborn"));

    public static final KeyMapping OPEN_BROWSER = new KeyMapping(
            "key.tips_reborn.open_browser",
            InputConstants.Type.KEYBOARD,
            InputConstants.UNKNOWN.getValue(),
            CATEGORY
    );

    public static final KeyMapping NEXT_TIP = new KeyMapping(
            "key.tips_reborn.next_tip",
            InputConstants.Type.KEYBOARD,
            InputConstants.UNKNOWN.getValue(),
            CATEGORY
    );

    public static final KeyMapping PREVIOUS_TIP = new KeyMapping(
            "key.tips_reborn.previous_tip",
            InputConstants.Type.KEYBOARD,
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
            Screen currentScreen = minecraft.gui.screen();
            if (!(currentScreen instanceof TipBrowserScreen)) {
                minecraft.gui.setScreen(new TipBrowserScreen(currentScreen));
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
     * Handles keyboard tip bindings while a {@link Screen} is open (e.g. Pause, Death, Title screens),
     * skipping when typing in a text box, editing a sign/book, or rebinding keys.
     */
    public static boolean handleScreenKeyPress(Minecraft minecraft, Screen screen, KeyEvent event) {
        if (minecraft == null || screen == null || event == null || shouldIgnoreScreenInput(screen)) {
            return false;
        }

        if (!OPEN_BROWSER.isUnbound() && OPEN_BROWSER.matches(event)) {
            if (!(screen instanceof TipBrowserScreen)) {
                minecraft.gui.setScreen(new TipBrowserScreen(screen));
                return true;
            }
            return false;
        }
        if (!NEXT_TIP.isUnbound() && NEXT_TIP.matches(event)) {
            return TipRenderer.INSTANCE.nextTip();
        }
        if (!PREVIOUS_TIP.isUnbound() && PREVIOUS_TIP.matches(event)) {
            return TipRenderer.INSTANCE.previousTip();
        }
        return false;
    }

    /**
     * Handles mouse-button tip bindings while a {@link Screen} is open,
     * skipping when rebinding keys or editing text.
     */
    public static boolean handleScreenMousePress(Minecraft minecraft, Screen screen, MouseButtonEvent event) {
        if (minecraft == null || screen == null || event == null || shouldIgnoreScreenInput(screen)) {
            return false;
        }

        if (!OPEN_BROWSER.isUnbound() && OPEN_BROWSER.matchesMouse(event)) {
            if (!(screen instanceof TipBrowserScreen)) {
                minecraft.gui.setScreen(new TipBrowserScreen(screen));
                return true;
            }
            return false;
        }
        if (!NEXT_TIP.isUnbound() && NEXT_TIP.matchesMouse(event)) {
            return TipRenderer.INSTANCE.nextTip();
        }
        if (!PREVIOUS_TIP.isUnbound() && PREVIOUS_TIP.matchesMouse(event)) {
            return TipRenderer.INSTANCE.previousTip();
        }
        return false;
    }

    private static boolean shouldIgnoreScreenInput(Screen screen) {
        if (screen instanceof KeyBindsScreen
                || screen instanceof AbstractSignEditScreen
                || screen instanceof BookEditScreen) {
            return true;
        }
        GuiEventListener focused = screen.getFocused();
        if (focused instanceof EditBox editBox && editBox.canConsumeInput()) {
            return true;
        }
        return focused instanceof MultiLineEditBox multiLine && multiLine.isVisible() && multiLine.isActive();
    }
}
