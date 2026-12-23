package com.euphony.tips_reborn.client;

import com.euphony.tips_reborn.api.TipsRebornAPI;
import com.euphony.tips_reborn.client.screen.ChatFormatEditorScreen;
import com.euphony.tips_reborn.client.screen.ScreenPositionEditorScreen;
import com.euphony.tips_reborn.client.screen.TipBrowserScreen;
import com.euphony.tips_reborn.config.TipsRebornConfig;
import com.euphony.tips_reborn.config.screen.MissingYaclScreen;
import com.euphony.tips_reborn.model.ConditionContext;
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
import java.util.concurrent.ConcurrentHashMap;

/**
 * Maps Minecraft screens to semantic {@link ScreenTarget} identifiers and applies
 * default-screen, whitelist, and blacklist rules from {@link TipsRebornConfig}.
 */
public final class VanillaScreenRegistry {
    private static final String YACL_PACKAGE_PREFIX = "dev.isxander.yacl3.";

    private record CachedScreenMeta(
            Set<String> semanticIds,
            Set<String> classHierarchyNames,
            ScreenTarget defaultTrue,
            ScreenTarget defaultFalse
    ) {
    }

    private static final ConcurrentHashMap<Class<?>, CachedScreenMeta> SCREEN_META_CACHE = new ConcurrentHashMap<>();

    private VanillaScreenRegistry() {
    }

    /**
     * Unified check for Tips Reborn internal UI screens and optional YACL config screens
     * where tip rendering and layout snapshot capture must always be skipped.
     */
    public static boolean isInternalOrConfigScreen(Screen screen) {
        if (screen == null) {
            return true;
        }
        if (screen instanceof TipBrowserScreen
                || screen instanceof ChatFormatEditorScreen
                || screen instanceof ScreenPositionEditorScreen
                || screen instanceof MissingYaclScreen) {
            return true;
        }
        return screen.getClass().getName().startsWith(YACL_PACKAGE_PREFIX);
    }

    public static Set<String> getSemanticIds(Screen screen) {
        if (screen == null) {
            return Set.of();
        }
        return getOrComputeMeta(screen.getClass()).semanticIds();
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
        CachedScreenMeta meta = getOrComputeMeta(screen.getClass());
        boolean isDefault = isDefaultScreen(screen, cfg);
        ScreenTarget target = isDefault ? meta.defaultTrue() : meta.defaultFalse();

        if (!isDefault && evaluator != null && cfg.screenWhitelist != null && !cfg.screenWhitelist.isEmpty()) {
            for (String rule : cfg.screenWhitelist) {
                if (evaluator.matchesScreenRule(rule, target)) {
                    return meta.defaultTrue();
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

    private static CachedScreenMeta getOrComputeMeta(Class<?> screenClass) {
        return SCREEN_META_CACHE.computeIfAbsent(screenClass, VanillaScreenRegistry::computeMeta);
    }

    private static CachedScreenMeta computeMeta(Class<?> screenClass) {
        Set<String> semanticIds = ConditionContext.freezeClean(computeSemanticIds(screenClass));
        Set<String> hierarchyNames = ScreenTarget.collectClassHierarchyNames(screenClass);
        ScreenTarget defaultTrue = new ScreenTarget(true, semanticIds, hierarchyNames);
        ScreenTarget defaultFalse = new ScreenTarget(false, semanticIds, hierarchyNames);
        return new CachedScreenMeta(semanticIds, hierarchyNames, defaultTrue, defaultFalse);
    }

    private static Set<String> computeSemanticIds(Class<?> screenClass) {
        Set<String> ids = new LinkedHashSet<>();

        if (LevelLoadingScreen.class.isAssignableFrom(screenClass)) {
            ids.add("minecraft:loading");
        } else if (ReceivingLevelScreen.class.isAssignableFrom(screenClass)) {
            ids.add("minecraft:receiving_level");
            ids.add("minecraft:loading");
        } else if (ProgressScreen.class.isAssignableFrom(screenClass)) {
            ids.add("minecraft:progress");
            ids.add("minecraft:loading");
        } else if (GenericMessageScreen.class.isAssignableFrom(screenClass)) {
            ids.add("minecraft:generic_message");
            ids.add("minecraft:loading");
        } else if (ConnectScreen.class.isAssignableFrom(screenClass)) {
            ids.add("minecraft:connecting");
            ids.add("minecraft:loading");
        } else if (DisconnectedScreen.class.isAssignableFrom(screenClass)) {
            ids.add("minecraft:disconnected");
            ids.add("minecraft:loading");
        } else if (PauseScreen.class.isAssignableFrom(screenClass)) {
            ids.add("minecraft:pause");
        } else if (DeathScreen.class.isAssignableFrom(screenClass)) {
            ids.add("minecraft:death");
        } else if (InBedChatScreen.class.isAssignableFrom(screenClass)) {
            ids.add("minecraft:sleeping");
        } else if (TitleScreen.class.isAssignableFrom(screenClass)) {
            ids.add("minecraft:title");
        } else if (OptionsScreen.class.isAssignableFrom(screenClass)) {
            ids.add("minecraft:options");
        } else if (SelectWorldScreen.class.isAssignableFrom(screenClass)) {
            ids.add("minecraft:world_selection");
        } else if (JoinMultiplayerScreen.class.isAssignableFrom(screenClass)) {
            ids.add("minecraft:multiplayer");
        } else if (WinScreen.class.isAssignableFrom(screenClass)) {
            ids.add("minecraft:credits");
        } else if (ChatScreen.class.isAssignableFrom(screenClass)) {
            ids.add("minecraft:chat");
        }

        if (InventoryScreen.class.isAssignableFrom(screenClass)) {
            ids.add("minecraft:inventory");
        } else if (CreativeModeInventoryScreen.class.isAssignableFrom(screenClass)) {
            ids.add("minecraft:creative_inventory");
            ids.add("minecraft:inventory");
        }

        if (AbstractContainerScreen.class.isAssignableFrom(screenClass)) {
            ids.add("minecraft:container");
        }

        return ids;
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
