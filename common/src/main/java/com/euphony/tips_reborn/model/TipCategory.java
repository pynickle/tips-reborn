package com.euphony.tips_reborn.model;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public record TipCategory(
        TipId id,
        JsonElement titleJson,
        String translationKey,
        int accentColor
) {
    public static final TipCategory GENERAL = builtIn("general", 0xE6C96E);
    public static final TipCategory COMBAT = builtIn("combat", 0xE05A5A);
    public static final TipCategory EXPLORATION = builtIn("exploration", 0x5AB87A);
    public static final TipCategory BUILDING = builtIn("building", 0xD99452);
    public static final TipCategory REDSTONE = builtIn("redstone", 0xE84343);
    public static final TipCategory MECHANICS = builtIn("mechanics", 0x5CA8E6);
    public static final TipCategory CONTROLS = builtIn("controls", 0xB07CE8);

    private static final List<TipCategory> BUILT_INS = List.of(
            GENERAL, COMBAT, EXPLORATION, BUILDING, REDSTONE, MECHANICS, CONTROLS
    );

    private static final Map<TipId, TipCategory> BUILT_IN_BY_ID = createBuiltInMap();

    public TipCategory {
        Objects.requireNonNull(id, "id");
        titleJson = (titleJson == null || titleJson.isJsonNull()) ? null : titleJson.deepCopy();
        translationKey = (translationKey == null || translationKey.isBlank())
                ? defaultTranslationKey(id)
                : translationKey.trim();
        accentColor = accentColor & 0xFFFFFF;
    }

    public static TipCategory of(TipId id, JsonElement titleJson, int accentColor) {
        return new TipCategory(id, titleJson, defaultTranslationKey(id), accentColor);
    }

    public static TipCategory of(TipId id, String titleText, int accentColor) {
        JsonElement title = (titleText == null || titleText.isBlank()) ? null : new JsonPrimitive(titleText);
        return new TipCategory(id, title, defaultTranslationKey(id), accentColor);
    }

    public static String defaultTranslationKey(TipId id) {
        Objects.requireNonNull(id, "id");
        return id.namespace() + ".category." + id.path();
    }

    private static TipCategory builtIn(String path, int accentColor) {
        TipId tipId = TipId.of("tips_reborn", path);
        return new TipCategory(tipId, null, "tips_reborn.category." + path, accentColor);
    }

    private static Map<TipId, TipCategory> createBuiltInMap() {
        Map<TipId, TipCategory> map = new LinkedHashMap<>();
        for (TipCategory category : BUILT_INS) {
            map.put(category.id(), category);
        }
        return Map.copyOf(map);
    }

    public static List<TipCategory> builtIns() {
        return BUILT_INS;
    }

    public static Optional<TipCategory> findBuiltIn(TipId id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(BUILT_IN_BY_ID.get(id));
    }

    /**
     * Resolves a category against built-in definitions, or synthesizes a clean fallback
     * with a deterministic accent color when unregistered. For full runtime resolution
     * including custom JSON/API categories, use {@link com.euphony.tips_reborn.service.TipCategoryRegistry}.
     */
    public static TipCategory resolveFallback(TipId id) {
        if (id == null) {
            return GENERAL;
        }
        TipCategory known = BUILT_IN_BY_ID.get(id);
        if (known != null) {
            return known;
        }
        return new TipCategory(id, null, defaultTranslationKey(id), deterministicAccentColor(id));
    }

    /**
     * Converts a category ID path into a human-readable title when neither an explicit title
     * nor a localized translation key is available (e.g. {@code combat/boss_tips} -> {@code Boss Tips}).
     */
    public static String humanizeId(TipId id) {
        if (id == null) {
            return "General";
        }
        String path = id.path();
        int lastSlash = path.lastIndexOf('/');
        String segment = (lastSlash >= 0 && lastSlash < path.length() - 1)
                ? path.substring(lastSlash + 1)
                : path;

        String[] tokens = segment.split("[_\\-.#]+");
        StringBuilder out = new StringBuilder();
        for (String token : tokens) {
            if (token.isEmpty()) {
                continue;
            }
            if (!out.isEmpty()) {
                out.append(' ');
            }
            out.append(Character.toUpperCase(token.charAt(0)));
            if (token.length() > 1) {
                out.append(token.substring(1).toLowerCase(Locale.ROOT));
            }
        }
        return out.isEmpty() ? segment : out.toString();
    }

    /**
     * Computes a deterministic, readable vibrant-pastel RGB color from a category ID
     * so unregistered custom categories remain visually distinct on dark UI panels.
     */
    public static int deterministicAccentColor(TipId id) {
        if (id == null) {
            return GENERAL.accentColor();
        }
        int hash = id.toString().hashCode();
        // Mix bits for well-distributed hues even across similar IDs
        hash ^= (hash >>> 16);
        hash *= 0x7feb352d;
        hash ^= (hash >>> 15);
        int positive = hash & 0x7FFFFFFF;

        float hue = (positive % 360) / 360.0f;
        float saturation = 0.56f + (((positive >>> 9) % 15) / 100.0f);  // 0.56 - 0.70
        float brightness = 0.80f + (((positive >>> 14) % 10) / 100.0f); // 0.80 - 0.89
        return hsbToRgb(hue, saturation, brightness);
    }

    private static int hsbToRgb(float hue, float saturation, float brightness) {
        float h = (hue - (float) Math.floor(hue)) * 6.0f;
        int sector = (int) Math.floor(h);
        float f = h - sector;
        float p = brightness * (1.0f - saturation);
        float q = brightness * (1.0f - saturation * f);
        float t = brightness * (1.0f - saturation * (1.0f - f));

        float r;
        float g;
        float b;
        switch (sector % 6) {
            case 0 -> { r = brightness; g = t; b = p; }
            case 1 -> { r = q; g = brightness; b = p; }
            case 2 -> { r = p; g = brightness; b = t; }
            case 3 -> { r = p; g = q; b = brightness; }
            case 4 -> { r = t; g = p; b = brightness; }
            default -> { r = brightness; g = p; b = q; }
        }

        int ri = Math.max(0, Math.min(255, Math.round(r * 255.0f)));
        int gi = Math.max(0, Math.min(255, Math.round(g * 255.0f)));
        int bi = Math.max(0, Math.min(255, Math.round(b * 255.0f)));
        return (ri << 16) | (gi << 8) | bi;
    }
}
