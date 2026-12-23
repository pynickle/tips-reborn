package com.euphony.tips_reborn.client;

import com.euphony.tips_reborn.api.TipsRebornAPI;
import com.euphony.tips_reborn.config.TipsRebornConfig;
import com.euphony.tips_reborn.model.ScreenTarget;
import com.euphony.tips_reborn.service.DisplayConditionEvaluator;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.InBedChatScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.ProgressScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.WinScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Maps Minecraft screens to semantic {@link ScreenTarget} identifiers and applies
 * default-screen, whitelist, and blacklist rules from {@link TipsRebornConfig}.
 */
public final class VanillaScreenRegistry {
    private VanillaScreenRegistry() {
    }

    public static Set<String> getSemanticIds(Screen screen) {
        if (screen == null) {
            return Set.of();
        }
        Set<String> ids = new LinkedHashSet<>();

        if (screen instanceof LevelLoadingScreen) {
            ids.add("minecraft:loading");
        } else if (screen instanceof ReceivingLevelScreen) {
            ids.add("minecraft:receiving_level");
            ids.add("minecraft:loading");
        } else if (screen instanceof ProgressScreen) {
            ids.add("minecraft:progress");
            ids.add("minecraft:loading");
        } else if (screen instanceof GenericMessageScreen) {
            ids.add("minecraft:generic_message");
            ids.add("minecraft:loading");
        } else if (screen instanceof ConnectScreen) {
            ids.add("minecraft:connecting");
            ids.add("minecraft:loading");
        } else if (screen instanceof DisconnectedScreen) {
            ids.add("minecraft:disconnected");
            ids.add("minecraft:loading");
        } else if (screen instanceof PauseScreen) {
            ids.add("minecraft:pause");
        } else if (screen instanceof DeathScreen) {
            ids.add("minecraft:death");
        } else if (screen instanceof InBedChatScreen) {
            ids.add("minecraft:sleeping");
        } else if (screen instanceof TitleScreen) {
            ids.add("minecraft:title");
        } else if (screen instanceof OptionsScreen) {
            ids.add("minecraft:options");
        } else if (screen instanceof SelectWorldScreen) {
            ids.add("minecraft:world_selection");
        } else if (screen instanceof JoinMultiplayerScreen) {
            ids.add("minecraft:multiplayer");
        } else if (screen instanceof WinScreen) {
            ids.add("minecraft:credits");
        } else if (screen instanceof ChatScreen) {
            ids.add("minecraft:chat");
        }

        if (screen instanceof InventoryScreen) {
            ids.add("minecraft:inventory");
        } else if (screen instanceof CreativeModeInventoryScreen) {
            ids.add("minecraft:creative_inventory");
            ids.add("minecraft:inventory");
        }

        if (screen instanceof AbstractContainerScreen<?>) {
            ids.add("minecraft:container");
        }

        return ids;
    }

    public static boolean isDefaultScreen(Screen screen, TipsRebornConfig config) {
        if (screen == null) {
            return false;
        }
        TipsRebornConfig cfg = config == null ? TipsRebornConfig.defaultSnapshot() : config;

        if (cfg.showOnLoadingScreens && isLoadingOrConnectionScreen(screen)) {
            return true;
        }
        if (cfg.showOnPauseScreen && screen instanceof PauseScreen) {
            return true;
        }
        if (cfg.showOnDeathScreen && screen instanceof DeathScreen) {
            return true;
        }
        if (cfg.showOnSleepingScreen && screen instanceof InBedChatScreen) {
            return true;
        }
        if (cfg.showOnTitleScreen && screen instanceof TitleScreen) {
            return true;
        }
        if (cfg.showOnContainerScreens && screen instanceof AbstractContainerScreen<?>) {
            return true;
        }
        return TipsRebornAPI.isRegisteredDefaultScreen(screen.getClass());
    }

    public static ScreenTarget buildScreenTarget(
            Screen screen,
            TipsRebornConfig config,
            DisplayConditionEvaluator evaluator
    ) {
        if (screen == null) {
            return null;
        }
        TipsRebornConfig cfg = config == null ? TipsRebornConfig.defaultSnapshot() : config;
        Set<String> semanticIds = getSemanticIds(screen);
        boolean isDefault = isDefaultScreen(screen, cfg);
        ScreenTarget target = ScreenTarget.fromClass(screen.getClass(), isDefault, semanticIds);

        if (!isDefault && evaluator != null && cfg.screenWhitelist != null && !cfg.screenWhitelist.isEmpty()) {
            for (String rule : cfg.screenWhitelist) {
                if (evaluator.matchesScreenRule(rule, target)) {
                    return ScreenTarget.fromClass(screen.getClass(), true, semanticIds);
                }
            }
        }
        return target;
    }

    public static boolean isBlacklisted(
            ScreenTarget target,
            TipsRebornConfig config,
            DisplayConditionEvaluator evaluator
    ) {
        if (target == null || config == null || evaluator == null || config.screenBlacklist == null) {
            return false;
        }
        for (String rule : config.screenBlacklist) {
            if (evaluator.matchesScreenRule(rule, target)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isLoadingOrConnectionScreen(Screen screen) {
        return screen instanceof LevelLoadingScreen
                || screen instanceof ReceivingLevelScreen
                || screen instanceof ProgressScreen
                || screen instanceof GenericMessageScreen
                || screen instanceof ConnectScreen
                || screen instanceof DisconnectedScreen;
    }
}
