package com.euphony.tips_reborn.config.screen;

import com.euphony.tips_reborn.client.screen.ChatFormatEditorScreen;
import com.euphony.tips_reborn.client.screen.ScreenPositionEditorScreen;
import com.euphony.tips_reborn.client.screen.TipBrowserScreen;
import com.euphony.tips_reborn.config.TipsRebornConfig;
import com.euphony.tips_reborn.model.CyclePolicy;
import com.euphony.tips_reborn.model.PeriodicTipStyle;
import com.euphony.tips_reborn.model.TipAnchor;
import dev.isxander.yacl3.api.ButtonOption;
import dev.isxander.yacl3.api.ConfigCategory;
import dev.isxander.yacl3.api.ListOption;
import dev.isxander.yacl3.api.Option;
import dev.isxander.yacl3.api.OptionDescription;
import dev.isxander.yacl3.api.OptionGroup;
import dev.isxander.yacl3.api.YetAnotherConfigLib;
import dev.isxander.yacl3.api.controller.EnumControllerBuilder;
import dev.isxander.yacl3.api.controller.FloatSliderControllerBuilder;
import dev.isxander.yacl3.api.controller.IntegerSliderControllerBuilder;
import dev.isxander.yacl3.api.controller.StringControllerBuilder;
import dev.isxander.yacl3.api.controller.TickBoxControllerBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/**
 * Optional YetAnotherConfigLib (YACL) configuration screen.
 * All {@code dev.isxander.yacl3.*} imports are strictly isolated to this class.
 */
public final class YaclConfigScreen {
    private static final String PREFIX = "yacl3.config.tips_reborn:";

    private YaclConfigScreen() {
    }

    public static Screen create(Screen parent) {
        TipsRebornConfig config = TipsRebornConfig.get();
        TipsRebornConfig defaults = TipsRebornConfig.defaultSnapshot();

        return YetAnotherConfigLib.createBuilder()
                .title(t("title"))
                .category(buildGeneralCategory(config, defaults, parent))
                .category(buildLayoutCategory(config, defaults))
                .category(buildScreensCategory(config, defaults))
                .category(buildPeriodicCategory(config, defaults))
                .save(() -> {
                    config.normalize();
                    TipsRebornConfig.save();
                })
                .build()
                .generateScreen(parent);
    }

    private static ConfigCategory buildGeneralCategory(
            TipsRebornConfig config,
            TipsRebornConfig defaults,
            Screen grandparent
    ) {
        return ConfigCategory.createBuilder()
                .name(t("category.general"))
                .group(OptionGroup.createBuilder()
                        .name(t("group.browser"))
                        .option(Option.<Boolean>createBuilder()
                                .name(t("enabled"))
                                .description(desc("enabled"))
                                .binding(defaults.enabled, () -> config.enabled, val -> config.enabled = val)
                                .controller(TickBoxControllerBuilder::create)
                                .build())
                        .option(Option.<Boolean>createBuilder()
                                .name(t("hideBuiltInTips"))
                                .description(desc("hideBuiltInTips"))
                                .binding(defaults.hideBuiltInTips, () -> config.hideBuiltInTips, val -> config.hideBuiltInTips = val)
                                .controller(TickBoxControllerBuilder::create)
                                .build())
                        .option(ButtonOption.createBuilder()
                                .name(t("openBrowser"))
                                .description(desc("openBrowser"))
                                .action((yaclScreen, option) -> Minecraft.getInstance().gui.setScreen(
                                        new TipBrowserScreen(null, () -> YaclConfigScreen.create(grandparent))
                                ))
                                .build())
                        .build())
                .group(OptionGroup.createBuilder()
                        .name(t("group.cycle"))
                        .option(Option.<CyclePolicy>createBuilder()
                                .name(t("cycleMode"))
                                .description(desc("cycleMode"))
                                .binding(defaults.cycleMode, () -> config.cycleMode, val -> config.cycleMode = val)
                                .controller(opt -> EnumControllerBuilder.create(opt)
                                        .enumClass(CyclePolicy.class)
                                        .formatValue(val -> t("enum.cycle_mode." + val.name().toLowerCase(Locale.ROOT))))
                                .build())
                        .option(Option.<Integer>createBuilder()
                                .name(t("defaultCycleTimeMs"))
                                .description(desc("defaultCycleTimeMs"))
                                .binding(defaults.defaultCycleTimeMs, () -> config.defaultCycleTimeMs, val -> config.defaultCycleTimeMs = val)
                                .controller(opt -> IntegerSliderControllerBuilder.create(opt)
                                        .range(TipsRebornConfig.MIN_CYCLE_TIME_MS, TipsRebornConfig.MAX_CYCLE_TIME_MS)
                                        .step(500))
                                .build())
                        .option(Option.<Integer>createBuilder()
                                .name(t("minCycleTimeMs"))
                                .description(desc("minCycleTimeMs"))
                                .binding(defaults.minCycleTimeMs, () -> config.minCycleTimeMs, val -> config.minCycleTimeMs = val)
                                .controller(opt -> IntegerSliderControllerBuilder.create(opt)
                                        .range(TipsRebornConfig.MIN_CYCLE_TIME_MS, TipsRebornConfig.MAX_MIN_CYCLE_TIME_MS)
                                        .step(500))
                                .build())
                        .option(Option.<Integer>createBuilder()
                                .name(t("maxCycleTimeMs"))
                                .description(desc("maxCycleTimeMs"))
                                .binding(defaults.maxCycleTimeMs, () -> config.maxCycleTimeMs, val -> config.maxCycleTimeMs = val)
                                .controller(opt -> IntegerSliderControllerBuilder.create(opt)
                                        .range(TipsRebornConfig.MIN_CYCLE_TIME_MS, TipsRebornConfig.MAX_CYCLE_TIME_MS)
                                        .step(500))
                                .build())
                        .option(Option.<Float>createBuilder()
                                .name(t("readingSpeedMultiplier"))
                                .description(desc("readingSpeedMultiplier"))
                                .binding(defaults.readingSpeedMultiplier, () -> config.readingSpeedMultiplier, val -> config.readingSpeedMultiplier = val)
                                .controller(opt -> FloatSliderControllerBuilder.create(opt)
                                        .range(TipsRebornConfig.MIN_READING_SPEED_MULTIPLIER, TipsRebornConfig.MAX_READING_SPEED_MULTIPLIER)
                                        .step(0.05f)
                                        .formatValue(val -> Component.literal(String.format(Locale.ROOT, "%.2fx", val))))
                                .build())
                        .build())
                .build();
    }

    private static ConfigCategory buildLayoutCategory(TipsRebornConfig config, TipsRebornConfig defaults) {
        return ConfigCategory.createBuilder()
                .name(t("category.layout"))
                .group(OptionGroup.createBuilder()
                        .name(t("group.position"))
                        .option(Option.<TipAnchor>createBuilder()
                                .name(t("anchor"))
                                .description(desc("anchor"))
                                .binding(defaults.anchor, () -> config.anchor, val -> config.anchor = val)
                                .controller(opt -> EnumControllerBuilder.create(opt)
                                        .enumClass(TipAnchor.class)
                                        .formatValue(val -> t("enum.anchor." + val.name().toLowerCase(Locale.ROOT))))
                                .build())
                        .option(Option.<Integer>createBuilder()
                                .name(t("offsetX"))
                                .description(desc("offsetX"))
                                .binding(defaults.offsetX, () -> config.offsetX, val -> config.offsetX = val)
                                .controller(opt -> IntegerSliderControllerBuilder.create(opt)
                                        .range(TipsRebornConfig.MIN_OFFSET, TipsRebornConfig.MAX_OFFSET)
                                        .step(2))
                                .build())
                        .option(Option.<Integer>createBuilder()
                                .name(t("offsetY"))
                                .description(desc("offsetY"))
                                .binding(defaults.offsetY, () -> config.offsetY, val -> config.offsetY = val)
                                .controller(opt -> IntegerSliderControllerBuilder.create(opt)
                                        .range(TipsRebornConfig.MIN_OFFSET, TipsRebornConfig.MAX_OFFSET)
                                        .step(2))
                                .build())
                        .option(ButtonOption.createBuilder()
                                .name(t("screenPositions"))
                                .description(desc("screenPositions"))
                                .text(Component.translatable("gui.tips_reborn.screen_positions.edit"))
                                .action((yaclScreen, btn) -> Minecraft.getInstance().gui.setScreen(
                                        new ScreenPositionEditorScreen(yaclScreen)
                                ))
                                .build())
                        .option(Option.<Float>createBuilder()
                                .name(t("maxWidthPercent"))
                                .description(desc("maxWidthPercent"))
                                .binding(defaults.maxWidthPercent, () -> config.maxWidthPercent, val -> config.maxWidthPercent = val)
                                .controller(opt -> FloatSliderControllerBuilder.create(opt)
                                        .range(TipsRebornConfig.MIN_MAX_WIDTH_PERCENT, TipsRebornConfig.MAX_MAX_WIDTH_PERCENT)
                                        .step(0.05f)
                                        .formatValue(val -> Component.literal(Math.round(val * 100.0f) + "%")))
                                .build())
                        .option(Option.<Float>createBuilder()
                                .name(t("cardScale"))
                                .description(desc("cardScale"))
                                .binding(defaults.cardScale, () -> config.cardScale, val -> config.cardScale = val)
                                .controller(opt -> FloatSliderControllerBuilder.create(opt)
                                        .range(TipsRebornConfig.MIN_SCALE, TipsRebornConfig.MAX_SCALE)
                                        .step(0.05f)
                                        .formatValue(val -> Component.literal(String.format(Locale.ROOT, "%.2fx", val))))
                                .build())
                        .option(Option.<Float>createBuilder()
                                .name(t("textScale"))
                                .description(desc("textScale"))
                                .binding(defaults.textScale, () -> config.textScale, val -> config.textScale = val)
                                .controller(opt -> FloatSliderControllerBuilder.create(opt)
                                        .range(TipsRebornConfig.MIN_SCALE, TipsRebornConfig.MAX_SCALE)
                                        .step(0.05f)
                                        .formatValue(val -> Component.literal(String.format(Locale.ROOT, "%.2fx", val))))
                                .build())
                        .option(Option.<Boolean>createBuilder()
                                .name(t("avoidScreenWidgets"))
                                .description(desc("avoidScreenWidgets"))
                                .binding(defaults.avoidScreenWidgets, () -> config.avoidScreenWidgets, val -> config.avoidScreenWidgets = val)
                                .controller(TickBoxControllerBuilder::create)
                                .build())
                        .option(Option.<Float>createBuilder()
                                .name(t("minAvoidanceScale"))
                                .description(desc("minAvoidanceScale"))
                                .binding(defaults.minAvoidanceScale, () -> config.minAvoidanceScale, val -> config.minAvoidanceScale = val)
                                .controller(opt -> FloatSliderControllerBuilder.create(opt)
                                        .range(TipsRebornConfig.MIN_AVOIDANCE_SCALE_LOWER, TipsRebornConfig.MIN_AVOIDANCE_SCALE_UPPER)
                                        .step(0.05f)
                                        .formatValue(val -> Component.literal(String.format(Locale.ROOT, "%.2fx", val))))
                                .build())
                        .build())
                .group(OptionGroup.createBuilder()
                        .name(t("group.visuals"))
                        .option(Option.<Boolean>createBuilder()
                                .name(t("showBackgroundCard"))
                                .description(desc("showBackgroundCard"))
                                .binding(defaults.showBackgroundCard, () -> config.showBackgroundCard, val -> config.showBackgroundCard = val)
                                .controller(TickBoxControllerBuilder::create)
                                .build())
                        .option(Option.<Boolean>createBuilder()
                                .name(t("enableFadeAnimation"))
                                .description(desc("enableFadeAnimation"))
                                .binding(defaults.enableFadeAnimation, () -> config.enableFadeAnimation, val -> config.enableFadeAnimation = val)
                                .controller(TickBoxControllerBuilder::create)
                                .build())
                        .option(Option.<Boolean>createBuilder()
                                .name(t("showProgressBar"))
                                .description(desc("showProgressBar"))
                                .binding(defaults.showProgressBar, () -> config.showProgressBar, val -> config.showProgressBar = val)
                                .controller(TickBoxControllerBuilder::create)
                                .build())
                        .option(Option.<Boolean>createBuilder()
                                .name(t("showHoverControls"))
                                .description(desc("showHoverControls"))
                                .binding(defaults.showHoverControls, () -> config.showHoverControls, val -> config.showHoverControls = val)
                                .controller(TickBoxControllerBuilder::create)
                                .build())
                        .option(Option.<Boolean>createBuilder()
                                .name(t("showBrowserButton"))
                                .description(desc("showBrowserButton"))
                                .binding(defaults.showBrowserButton, () -> config.showBrowserButton, val -> config.showBrowserButton = val)
                                .controller(TickBoxControllerBuilder::create)
                                .build())
                        .build())
                .build();
    }

    private static ConfigCategory buildScreensCategory(TipsRebornConfig config, TipsRebornConfig defaults) {
        return ConfigCategory.createBuilder()
                .name(t("category.screens"))
                .group(OptionGroup.createBuilder()
                        .name(t("group.default_screens"))
                        .option(Option.<Boolean>createBuilder()
                                .name(t("showOnLoadingScreens"))
                                .description(desc("showOnLoadingScreens"))
                                .binding(defaults.showOnLoadingScreens, () -> config.showOnLoadingScreens, val -> config.showOnLoadingScreens = val)
                                .controller(TickBoxControllerBuilder::create)
                                .build())
                        .option(Option.<Boolean>createBuilder()
                                .name(t("showOnPauseScreen"))
                                .description(desc("showOnPauseScreen"))
                                .binding(defaults.showOnPauseScreen, () -> config.showOnPauseScreen, val -> config.showOnPauseScreen = val)
                                .controller(TickBoxControllerBuilder::create)
                                .build())
                        .option(Option.<Boolean>createBuilder()
                                .name(t("showOnDeathScreen"))
                                .description(desc("showOnDeathScreen"))
                                .binding(defaults.showOnDeathScreen, () -> config.showOnDeathScreen, val -> config.showOnDeathScreen = val)
                                .controller(TickBoxControllerBuilder::create)
                                .build())
                        .option(Option.<Boolean>createBuilder()
                                .name(t("showOnSleepingScreen"))
                                .description(desc("showOnSleepingScreen"))
                                .binding(defaults.showOnSleepingScreen, () -> config.showOnSleepingScreen, val -> config.showOnSleepingScreen = val)
                                .controller(TickBoxControllerBuilder::create)
                                .build())
                        .option(Option.<Boolean>createBuilder()
                                .name(t("showOnTitleScreen"))
                                .description(desc("showOnTitleScreen"))
                                .binding(defaults.showOnTitleScreen, () -> config.showOnTitleScreen, val -> config.showOnTitleScreen = val)
                                .controller(TickBoxControllerBuilder::create)
                                .build())
                        .option(Option.<Boolean>createBuilder()
                                .name(t("showOnContainerScreens"))
                                .description(desc("showOnContainerScreens"))
                                .binding(defaults.showOnContainerScreens, () -> config.showOnContainerScreens, val -> config.showOnContainerScreens = val)
                                .controller(TickBoxControllerBuilder::create)
                                .build())
                        .build())
                .group(ListOption.<String>createBuilder()
                        .name(t("screenWhitelist"))
                        .description(desc("screenWhitelist"))
                        .binding(
                                List.of(),
                                () -> new ArrayList<>(config.screenWhitelist),
                                val -> config.screenWhitelist = new ArrayList<>(val)
                        )
                        .controller(StringControllerBuilder::create)
                        .initial("")
                        .build())
                .group(ListOption.<String>createBuilder()
                        .name(t("screenBlacklist"))
                        .description(desc("screenBlacklist"))
                        .binding(
                                List.of(),
                                () -> new ArrayList<>(config.screenBlacklist),
                                val -> config.screenBlacklist = new ArrayList<>(val)
                        )
                        .controller(StringControllerBuilder::create)
                        .initial("")
                        .build())
                .group(ListOption.<String>createBuilder()
                        .name(t("mutedSources"))
                        .description(desc("mutedSources"))
                        .binding(
                                List.of(),
                                () -> new ArrayList<>(config.mutedSources),
                                val -> config.mutedSources = new LinkedHashSet<>(val)
                        )
                        .controller(StringControllerBuilder::create)
                        .initial("")
                        .build())
                .group(ListOption.<String>createBuilder()
                        .name(t("mutedTips"))
                        .description(desc("mutedTips"))
                        .binding(
                                List.of(),
                                () -> new ArrayList<>(config.mutedTips),
                                val -> config.mutedTips = new LinkedHashSet<>(val)
                        )
                        .controller(StringControllerBuilder::create)
                        .initial("")
                        .build())
                .build();
    }

    private static ConfigCategory buildPeriodicCategory(TipsRebornConfig config, TipsRebornConfig defaults) {
        return ConfigCategory.createBuilder()
                .name(t("category.periodic"))
                .group(OptionGroup.createBuilder()
                        .name(t("group.periodic_settings"))
                        .option(Option.<Boolean>createBuilder()
                                .name(t("periodicTipsEnabled"))
                                .description(desc("periodicTipsEnabled"))
                                .binding(defaults.periodicTipsEnabled, () -> config.periodicTipsEnabled, val -> config.periodicTipsEnabled = val)
                                .controller(TickBoxControllerBuilder::create)
                                .build())
                        .option(Option.<Integer>createBuilder()
                                .name(t("periodicIntervalSeconds"))
                                .description(desc("periodicIntervalSeconds"))
                                .binding(defaults.periodicIntervalSeconds, () -> config.periodicIntervalSeconds, val -> config.periodicIntervalSeconds = val)
                                .controller(opt -> IntegerSliderControllerBuilder.create(opt)
                                        .range(TipsRebornConfig.MIN_PERIODIC_INTERVAL_SECONDS, TipsRebornConfig.MAX_PERIODIC_INTERVAL_SECONDS)
                                        .step(30))
                                .build())
                        .option(Option.<PeriodicTipStyle>createBuilder()
                                .name(t("periodicStyle"))
                                .description(desc("periodicStyle"))
                                .binding(defaults.periodicStyle, () -> config.periodicStyle, val -> config.periodicStyle = val)
                                .controller(opt -> EnumControllerBuilder.create(opt)
                                        .enumClass(PeriodicTipStyle.class)
                                        .formatValue(val -> t("enum.periodic_style." + val.name().toLowerCase(Locale.ROOT))))
                                .build())
                        .option(ButtonOption.createBuilder()
                                .name(t("periodicChatFormat"))
                                .description(desc("periodicChatFormat"))
                                .text(Component.translatable("gui.tips_reborn.chat_format.edit"))
                                .action((yaclScreen, btn) -> Minecraft.getInstance().gui.setScreen(
                                        new ChatFormatEditorScreen(yaclScreen)
                                ))
                                .build())
                        .option(Option.<Boolean>createBuilder()
                                .name(t("periodicToastUseTipTitle"))
                                .description(desc("periodicToastUseTipTitle"))
                                .binding(defaults.periodicToastUseTipTitle, () -> config.periodicToastUseTipTitle, val -> config.periodicToastUseTipTitle = val)
                                .controller(TickBoxControllerBuilder::create)
                                .build())
                        .build())
                .build();
    }

    private static Component t(String key) {
        return Component.translatable(PREFIX + key);
    }

    private static OptionDescription desc(String key) {
        return OptionDescription.of(Component.translatable(PREFIX + key + ".desc"));
    }
}
