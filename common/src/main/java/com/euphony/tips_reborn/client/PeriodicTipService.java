package com.euphony.tips_reborn.client;

import com.euphony.tips_reborn.config.TipsRebornConfig;
import com.euphony.tips_reborn.model.ConditionContext;
import com.euphony.tips_reborn.model.PeriodicTipStyle;
import com.euphony.tips_reborn.model.TipDefinition;
import com.euphony.tips_reborn.service.TipBagScheduler;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.List;

/**
 * Periodically delivers contextual tips in-world via chat or system toast using an
 * independent {@link TipBagScheduler}.
 */
public final class PeriodicTipService {
    public static final PeriodicTipService INSTANCE = new PeriodicTipService();
    private static final SystemToast.SystemToastId PERIODIC_TOAST_ID = new SystemToast.SystemToastId(8000L);

    private final TipBagScheduler scheduler = new TipBagScheduler();
    private int tickCounter = 0;

    private PeriodicTipService() {
    }

    public void reset() {
        scheduler.reset();
        tickCounter = 0;
    }

    public void tick(Minecraft minecraft) {
        if (minecraft == null) {
            return;
        }
        TipsRebornConfig config = TipsRebornConfig.get();
        if (!config.enabled || !config.periodicTipsEnabled) {
            tickCounter = 0;
            return;
        }
        if (minecraft.player == null || minecraft.level == null) {
            tickCounter = 0;
            return;
        }
        if (minecraft.isPaused() || (minecraft.screen != null && minecraft.screen.isPauseScreen())) {
            return;
        }

        int intervalTicks = Math.max(TipsRebornConfig.MIN_PERIODIC_INTERVAL_SECONDS, config.periodicIntervalSeconds) * 20;
        tickCounter++;
        if (tickCounter < intervalTicks) {
            return;
        }
        tickCounter = 0;

        ConditionContext context = TipManager.INSTANCE.buildContext(minecraft, null);
        List<TipDefinition> eligible = TipManager.INSTANCE.getEligibleTips(context, config);
        if (eligible.isEmpty()) {
            return;
        }

        TipDefinition tip = scheduler.next(eligible);
        if (tip == null) {
            return;
        }
        presentTip(minecraft, tip, config.periodicStyle);
    }

    private void presentTip(Minecraft minecraft, TipDefinition tip, PeriodicTipStyle style) {
        TipComponentResolver.ResolvedTip resolved = TipComponentResolver.resolve(tip);
        if (style == PeriodicTipStyle.TOAST) {
            Component toastTitle = Component.translatable("text.tips_reborn.toast.title")
                    .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
            minecraft.getToasts().addToast(SystemToast.multiline(
                    minecraft,
                    PERIODIC_TOAST_ID,
                    toastTitle,
                    resolved.body()
            ));
        } else {
            MutableComponent message = Component.empty()
                    .append(Component.translatable("text.tips_reborn.periodic.prefix")
                            .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
                    .append(Component.literal(" "))
                    .append(resolved.body().copy());
            minecraft.gui.getChat().addMessage(message);
        }
    }
}
