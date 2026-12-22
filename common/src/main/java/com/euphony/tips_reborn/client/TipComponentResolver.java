package com.euphony.tips_reborn.client;

import com.euphony.tips_reborn.TipsReborn;
import com.euphony.tips_reborn.model.TipCategory;
import com.euphony.tips_reborn.model.TipDefinition;
import com.euphony.tips_reborn.model.TipId;
import com.google.gson.JsonElement;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Resolves and caches Minecraft {@link Component} instances for loaded {@link TipDefinition}s
 * so rendering never re-parses JSON every frame.
 */
public final class TipComponentResolver {
    private static final Map<TipId, ResolvedTip> CACHE = new ConcurrentHashMap<>();

    private TipComponentResolver() {
    }

    public record ResolvedTip(Component title, Component body, int accentColor) {
    }

    public static ResolvedTip resolve(TipDefinition tip) {
        if (tip == null) {
            return new ResolvedTip(defaultTitle(null), Component.empty(), TipCategory.GENERAL.accentColor());
        }
        return CACHE.computeIfAbsent(tip.id(), ignored -> buildResolvedTip(tip));
    }

    public static String getPlainText(TipDefinition tip) {
        return resolve(tip).body().getString();
    }

    public static int getAccentColor(TipDefinition tip) {
        return TipCategory.resolve(tip == null ? null : tip.category()).accentColor();
    }

    public static void clearCache() {
        CACHE.clear();
    }

    private static ResolvedTip buildResolvedTip(TipDefinition tip) {
        HolderLookup.Provider provider = currentRegistryAccess();
        TipCategory category = TipCategory.resolve(tip.category());
        Component title = tip.titleJson() != null
                ? parseComponent(tip.titleJson(), provider, tip.id() + " (title)")
                : defaultTitle(tip.category());
        Component body = parseComponent(tip.textJson(), provider, tip.id() + " (text)");
        return new ResolvedTip(title, body, category.accentColor());
    }

    private static Component defaultTitle(TipId categoryId) {
        if (categoryId == null) {
            return Component.translatable("tips_reborn.title.default")
                    .withStyle(style -> style.withBold(true).withColor(TipCategory.GENERAL.accentColor()));
        }
        TipCategory category = TipCategory.resolve(categoryId);
        return Component.translatable(category.translationKey())
                .withStyle(style -> style.withBold(true).withColor(category.accentColor()));
    }

    private static Component parseComponent(JsonElement json, HolderLookup.Provider provider, String context) {
        try {
            MutableComponent parsed = Component.Serializer.fromJson(json, provider);
            if (parsed != null) {
                return parsed;
            }
        } catch (Exception e) {
            TipsReborn.LOGGER.warn("Failed to deserialize text component for {}: {}", context, e.getMessage());
        }
        if (json.isJsonPrimitive() && json.getAsJsonPrimitive().isString()) {
            return Component.literal(json.getAsString());
        }
        return Component.literal(json.toString());
    }

    private static HolderLookup.Provider currentRegistryAccess() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.level != null) {
            return mc.level.registryAccess();
        }
        return RegistryAccess.EMPTY;
    }
}
