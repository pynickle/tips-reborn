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
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.RegistryOps;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Resolves and caches Minecraft {@link Component} instances for loaded {@link TipDefinition}s
 * and {@link TipCategory} names so rendering never re-parses JSON every frame.
 */
public final class TipComponentResolver {
    private static final Map<TipId, ResolvedTip> CACHE = new ConcurrentHashMap<>();
    private static final Map<TipId, Component> CATEGORY_NAME_CACHE = new ConcurrentHashMap<>();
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
     * Recursively clones text component JSON for Minecraft 26.1.2 without mutating the input.
     * Native snake_case {@code click_event} and {@code hover_event} objects are preserved directly,
     * while legacy camelCase {@code clickEvent}/{@code hoverEvent} payloads are normalized to
     * 26.1.2's {@code ComponentSerialization.CODEC} schema.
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
            if ("clickEvent".equals(key) || "hoverEvent".equals(key)) {
                continue;
            }
            if ("click_event".equals(key) && entry.getValue() != null && entry.getValue().isJsonObject()) {
                out.add("click_event", normalizeClickEventObject(entry.getValue().getAsJsonObject()));
            } else if ("hover_event".equals(key) && entry.getValue() != null && entry.getValue().isJsonObject()) {
                out.add("hover_event", normalizeHoverEventObject(entry.getValue().getAsJsonObject()));
            } else {
                out.add(key, normalizeComponentJson(entry.getValue()));
            }
        }

        if (src.has("clickEvent") && !out.has("click_event")) {
            JsonElement clickEl = src.get("clickEvent");
            if (clickEl != null && clickEl.isJsonObject()) {
                out.add("click_event", normalizeClickEventObject(clickEl.getAsJsonObject()));
            } else {
                out.add("click_event", normalizeComponentJson(clickEl));
            }
        }

        if (src.has("hoverEvent") && !out.has("hover_event")) {
            JsonElement hoverEl = src.get("hoverEvent");
            if (hoverEl != null && hoverEl.isJsonObject()) {
                out.add("hover_event", normalizeHoverEventObject(hoverEl.getAsJsonObject()));
            } else {
                out.add("hover_event", normalizeComponentJson(hoverEl));
            }
        }

        return out;
    }

    private static JsonObject normalizeClickEventObject(JsonObject src) {
        String action = (src.has("action") && src.get("action").isJsonPrimitive())
                ? src.get("action").getAsString().toLowerCase(Locale.ROOT)
                : "";
        String targetValueKey = switch (action) {
            case "open_url" -> "url";
            case "open_file" -> "path";
            case "run_command", "suggest_command" -> "command";
            case "change_page" -> "page";
            default -> "value";
        };

        JsonObject out = new JsonObject();
        for (Map.Entry<String, JsonElement> entry : src.entrySet()) {
            String key = entry.getKey();
            if ("value".equals(key) && !"value".equals(targetValueKey)) {
                continue;
            }
            out.add(key, normalizeComponentJson(entry.getValue()));
        }

        if (!"value".equals(targetValueKey) && !out.has(targetValueKey) && src.has("value") && !src.get("value").isJsonNull()) {
            JsonElement legacyVal = src.get("value");
            if ("change_page".equals(action) && legacyVal.isJsonPrimitive()) {
                try {
                    out.add("page", new JsonPrimitive(Integer.parseInt(legacyVal.getAsString().trim())));
                } catch (NumberFormatException ignored) {
                    out.add("page", legacyVal.deepCopy());
                }
            } else {
                out.add(targetValueKey, normalizeComponentJson(legacyVal));
            }
        }
        return out;
    }

    private static JsonObject normalizeHoverEventObject(JsonObject src) {
        String action = (src.has("action") && src.get("action").isJsonPrimitive())
                ? src.get("action").getAsString().toLowerCase(Locale.ROOT)
                : "";
        boolean isShowText = "show_text".equals(action);

        JsonObject out = new JsonObject();
        for (Map.Entry<String, JsonElement> entry : src.entrySet()) {
            String key = entry.getKey();
            if (isShowText && "contents".equals(key)) {
                continue;
            }
            out.add(key, normalizeComponentJson(entry.getValue()));
        }

        if (isShowText && !out.has("value") && src.has("contents")) {
            out.add("value", normalizeComponentJson(src.get("contents")));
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
            RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, provider);
            DataResult<Component> result = ComponentSerialization.CODEC.parse(ops, normalized);
            Component parsed = result.resultOrPartial(err ->
                    TipsReborn.LOGGER.warn("Failed to deserialize text component for {}: {}", context, err)
            ).orElse(null);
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
