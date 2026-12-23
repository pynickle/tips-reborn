package com.euphony.tips_reborn.client;

import com.euphony.tips_reborn.TipsReborn;
import com.euphony.tips_reborn.model.TipCategory;
import com.euphony.tips_reborn.model.TipDefinition;
import com.euphony.tips_reborn.model.TipId;
import com.euphony.tips_reborn.service.TipCategoryRegistry;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Resolves and caches Minecraft {@link Component} instances for loaded {@link TipDefinition}s
 * and {@link TipCategory} names so rendering never re-parses JSON every frame.
 */
public final class TipComponentResolver {
    private static final Map<TipId, ResolvedTip> CACHE = new ConcurrentHashMap<>();
    private static final Map<TipId, Component> CATEGORY_NAME_CACHE = new ConcurrentHashMap<>();
    private static final List<String> MODERN_CLICK_VALUE_KEYS = List.of("url", "command", "path", "page");
    private static volatile long cachedCategoryVersion = -1L;

    private TipComponentResolver() {
    }

    public static final class ResolvedTip {
        private final Component title;
        private final Component body;
        private final int accentColor;
        private volatile String plainTitleText;
        private volatile String plainBodyText;

        public ResolvedTip(Component title, Component body, int accentColor) {
            this.title = title;
            this.body = body;
            this.accentColor = accentColor;
        }

        public Component title() {
            return title;
        }

        public Component body() {
            return body;
        }

        public int accentColor() {
            return accentColor;
        }

        public String plainTitleText() {
            String cached = plainTitleText;
            if (cached == null) {
                cached = title != null ? title.getString() : "";
                plainTitleText = cached;
            }
            return cached;
        }

        public String plainBodyText() {
            String cached = plainBodyText;
            if (cached == null) {
                cached = body != null ? body.getString() : "";
                plainBodyText = cached;
            }
            return cached;
        }
    }

    public static ResolvedTip resolve(TipDefinition tip) {
        ensureCacheFresh();
        if (tip == null) {
            return new ResolvedTip(defaultTitle(null), Component.empty(), TipCategory.GENERAL.accentColor());
        }
        return CACHE.computeIfAbsent(tip.id(), ignored -> buildResolvedTip(tip));
    }

    public static String getPlainText(TipDefinition tip) {
        return resolve(tip).plainBodyText();
    }

    /**
     * Returns an unstyled default title component for tips without an explicit custom {@code titleJson},
     * allowing periodic chat format templates (e.g. {@code &6&l[%title%]&r %text%}) to color built-in titles.
     */
    public static Component defaultTitleText(TipId categoryId) {
        ensureCacheFresh();
        if (categoryId == null) {
            return Component.translatable("tips_reborn.title.default");
        }
        return resolveCategoryName(categoryId);
    }

    /**
     * Resolves the title component for periodic chat formatting: tips with an explicit custom
     * {@code titleJson} preserve their custom styling, while default titles remain uncolored so
     * {@code periodicChatFormat} color codes apply cleanly (matching {@code ChatFormatEditorScreen}).
     */
    public static Component resolveChatTitle(TipDefinition tip) {
        if (tip == null) {
            return defaultTitleText(null);
        }
        if (tip.titleJson() != null) {
            return resolve(tip).title();
        }
        return defaultTitleText(tip.category());
    }

    public static int getAccentColor(TipDefinition tip) {
        return getCategoryAccentColor(tip == null ? null : tip.category());
    }

    public static int getCategoryAccentColor(TipId categoryId) {
        return TipCategoryRegistry.INSTANCE.resolve(categoryId).accentColor();
    }

    /**
     * Resolves a {@link TipCategory}'s display name with smart fallback so raw translation keys
     * are never leaked to the UI:
     * <ol>
     *   <li>Explicit {@code titleJson} on a registered category</li>
     *   <li>Registered or derived translation key if present in the active {@link Language}</li>
     *   <li>Humanized fallback derived from {@code id.path()}</li>
     * </ol>
     */
    public static Component resolveCategoryName(TipId categoryId) {
        ensureCacheFresh();
        TipId effectiveId = categoryId == null ? TipCategory.GENERAL.id() : categoryId;
        return CATEGORY_NAME_CACHE.computeIfAbsent(effectiveId, TipComponentResolver::buildCategoryName);
    }

    public static void clearCache() {
        CACHE.clear();
        CATEGORY_NAME_CACHE.clear();
        cachedCategoryVersion = TipCategoryRegistry.INSTANCE.getVersion();
    }

    private static void ensureCacheFresh() {
        long currentVersion = TipCategoryRegistry.INSTANCE.getVersion();
        if (cachedCategoryVersion != currentVersion) {
            CACHE.clear();
            CATEGORY_NAME_CACHE.clear();
            cachedCategoryVersion = currentVersion;
        }
    }

    /**
     * Recursively clones and normalizes modern snake_case text component JSON
     * ({@code click_event} with {@code url}/{@code command}/{@code path}/{@code page}, and {@code hover_event})
     * into Minecraft 1.21.1's camelCase {@code clickEvent}/{@code hoverEvent} structure without mutating the input.
     * Native 1.21.1 {@code clickEvent}/{@code hoverEvent} objects are preserved directly.
     */
    public static JsonElement normalizeComponentJson(JsonElement element) {
        if (element == null) {
            return null;
        }
        if (element.isJsonPrimitive() || element.isJsonNull()) {
            return element.deepCopy();
        }
        if (element.isJsonArray()) {
            JsonArray out = new JsonArray();
            for (JsonElement child : element.getAsJsonArray()) {
                out.add(normalizeComponentJson(child));
            }
            return out;
        }

        JsonObject src = element.getAsJsonObject();
        JsonObject out = new JsonObject();

        for (Map.Entry<String, JsonElement> entry : src.entrySet()) {
            String key = entry.getKey();
            if ("click_event".equals(key) || "hover_event".equals(key)) {
                continue;
            }
            out.add(key, normalizeComponentJson(entry.getValue()));
        }

        if (src.has("click_event") && !out.has("clickEvent")) {
            JsonElement clickEl = src.get("click_event");
            if (clickEl != null && clickEl.isJsonObject()) {
                out.add("clickEvent", normalizeClickEventObject(clickEl.getAsJsonObject()));
            } else {
                out.add("clickEvent", normalizeComponentJson(clickEl));
            }
        }

        if (src.has("hover_event") && !out.has("hoverEvent")) {
            out.add("hoverEvent", normalizeComponentJson(src.get("hover_event")));
        }

        return out;
    }

    private static JsonObject normalizeClickEventObject(JsonObject src) {
        JsonObject out = new JsonObject();
        for (Map.Entry<String, JsonElement> entry : src.entrySet()) {
            String key = entry.getKey();
            if (MODERN_CLICK_VALUE_KEYS.contains(key)) {
                continue;
            }
            out.add(key, normalizeComponentJson(entry.getValue()));
        }

        if (!out.has("value")) {
            for (String modernKey : MODERN_CLICK_VALUE_KEYS) {
                if (src.has(modernKey) && !src.get(modernKey).isJsonNull()) {
                    JsonElement val = src.get(modernKey);
                    if (val.isJsonPrimitive()) {
                        out.add("value", new JsonPrimitive(val.getAsString()));
                        break;
                    }
                }
            }
        }
        return out;
    }

    private static Component buildCategoryName(TipId categoryId) {
        TipCategory category = TipCategoryRegistry.INSTANCE.resolve(categoryId);
        if (category.titleJson() != null) {
            return parseComponent(category.titleJson(), currentRegistryAccess(), category.id() + " (category title)");
        }
        String key = category.translationKey();
        if (key != null && !key.isBlank() && hasTranslation(key)) {
            return Component.translatable(key);
        }
        return Component.literal(TipCategory.humanizeId(category.id()));
    }

    private static boolean hasTranslation(String key) {
        Language language = Language.getInstance();
        return language != null && language.has(key);
    }

    private static ResolvedTip buildResolvedTip(TipDefinition tip) {
        HolderLookup.Provider provider = currentRegistryAccess();
        TipCategory category = TipCategoryRegistry.INSTANCE.resolve(tip.category());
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
        TipCategory category = TipCategoryRegistry.INSTANCE.resolve(categoryId);
        Component base = resolveCategoryName(categoryId);
        return base.copy().withStyle(style -> {
            Style updated = style;
            if (!updated.isBold()) {
                updated = updated.withBold(true);
            }
            if (updated.getColor() == null) {
                updated = updated.withColor(category.accentColor());
            }
            return updated;
        });
    }

    private static Component parseComponent(JsonElement json, HolderLookup.Provider provider, String context) {
        try {
            JsonElement normalized = normalizeComponentJson(json);
            MutableComponent parsed = Component.Serializer.fromJson(normalized, provider);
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
